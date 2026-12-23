package com.traderlive.orion

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom

/** Conversa com o painel privado no Cloudflare. A TV se identifica com um segredo criado nela mesma. */
class Painel(ctx: Context, private val banco: Banco, base: String, private val importar: (Fonte) -> Int) {
    private val base = base.trimEnd('/')
    private val p = ctx.getSharedPreferences("painel", Context.MODE_PRIVATE)

    val disponivel get() = base.startsWith("http")
    val endereco get() = base.substringAfter("://")
    val nome get() = p.getString("nome", "").orEmpty()

    /** Já pediu um código alguma vez, então vale a pena consultar. */
    val ativo get() = disponivel && p.contains("id")

    /** "1Nome" se o canal está tocando, "0Nome" se está sem sinal. O painel mostra isso ao lado da TV. */
    @Volatile var canal = ""

    private fun cab() = mapOf(
        "Authorization" to "Bearer ${p.getString("id", "")}.${p.getString("segredo", "")}",
        "X-App" to BuildConfig.VERSION_NAME,
        "X-Canal" to Rede.enc(canal).replace("+", "%20"),
        "X-Estado" to Rede.enc(p.getString("estado", "").orEmpty()).replace("+", "%20"),
    )

    /** A credencial só acompanha o endereço do próprio painel. */
    fun credencial(url: String): Map<String, String> = if (disponivel && url == "$base/tv/m3u") cab() else emptyMap()

    fun pedirCodigo(): String {
        val r = SecureRandom()
        fun novo(n: Int) = ByteArray(n).also(r::nextBytes).joinToString("") { "%02x".format(it) }
        val id = novo(16)
        val segredo = novo(32)
        val c = URL("$base/tv/registrar").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("id", id).put("segredo", segredo).put("modelo", "${Build.MANUFACTURER} ${Build.MODEL}").toString().toByteArray()) }
            if (c.responseCode == 429) throw ErroLista("Muitos códigos pedidos. Espere um pouco e tente de novo.")
            if (c.responseCode != 200) throw ErroLista("O painel não respondeu. Tente de novo.")
            val codigo = JSONObject(c.inputStream.bufferedReader().readText()).getString("codigo")
            p.edit().clear().putLong("fonte", p.getLong("fonte", 0)).putString("id", id).putString("segredo", segredo).apply()
            return codigo
        } finally {
            c.disconnect()
        }
    }

    private fun consultar() = JSONObject(Rede.abrir("$base/tv/lista?v=${Rede.enc(p.getString("versao", "").orEmpty())}", cab()) { it.bufferedReader().readText() })

    /** Verdadeiro se o painel já aceitou esta TV. */
    fun ligado(): Boolean = consultar().also(::guardarNome).getBoolean("ligado")

    private fun guardarNome(j: JSONObject) { if (j.optBoolean("ligado")) p.edit().putString("nome", j.optString("nome")).apply() }

    /** @return o id da lista recebida, ou nulo se nada mudou. */
    @Synchronized
    fun sincronizar(): Long? {
        val j = consultar()
        guardarNome(j)
        val versao = j.getString("versao")
        val f = j.optJSONObject("fonte")
        if (f == null) {
            // Voltou para a lista que já estava aqui: confirma no painel
            if (versao.isNotEmpty() && versao == p.getString("versao", "") && p.getString("estado", "") != "$versao|ok")
                p.edit().putString("estado", "$versao|ok").remove("falhou").apply()
            return null
        }
        // Lista com erro: tenta de novo de hora em hora, sem insistir a cada consulta
        if (versao == p.getString("falhou", "") && System.currentTimeMillis() - p.getLong("falhouEm", 0) < 3_600_000L) return null
        val antiga = banco.fonte(p.getLong("fonte", 0))
        val nova = Fonte(antiga?.id ?: 0, f.getString("nome"), f.getInt("tipo"), f.getString("url"), f.optString("usuario"), f.optString("senha"), f.optString("mac"))
        val id = banco.salvar(nova)
        try {
            importar(nova.copy(id = id))
        } catch (e: Exception) {
            // Mantém a lista que já funcionava
            if (antiga == null) banco.apagar(id) else banco.salvar(antiga)
            val motivo = Catalogo.explicar(e)
            p.edit().putString("falhou", versao).putLong("falhouEm", System.currentTimeMillis()).putString("estado", "$versao|$motivo").apply()
            runCatching { consultar() } // avisa o painel na hora
            throw ErroLista(motivo)
        }
        p.edit().putLong("fonte", id).putString("versao", versao).remove("falhou").putString("estado", "$versao|ok").apply()
        runCatching { consultar() }
        return id
    }
}

/** Janela que mostra o código para digitar no painel. */
@SuppressLint("ViewConstructor")
class Parear(private val m: MainActivity) : FrameLayout(m) {
    private val codigo = m.texto(tam = 46f, forte = true).apply { gravity = Gravity.CENTER; letterSpacing = .08f }
    private val passos = m.texto(tam = 16f, cor = Cor.SUAVE).apply { gravity = Gravity.CENTER; setLineSpacing(m.dp(5).toFloat(), 1f) }
    private val botao = m.botao("Fechar", principal = true) { m.voltar() }
    private var vence = 0L

    init {
        val j = m.janela()
        j.addView(m.barraTitulo("Receber do painel") { m.voltar() }, lp(MATCH_PARENT, dp(44)))
        val c = coluna(m).apply { setPadding(dp(24), dp(12), dp(24), dp(20)) }
        c.addView(codigo, lp(MATCH_PARENT))
        c.addView(passos, lp(MATCH_PARENT, topo = dp(14)))
        c.addView(botao, lp(MATCH_PARENT, dp(44), topo = dp(18)))
        j.addView(c, lp(MATCH_PARENT))
        addView(j, LayoutParams(MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        passos.text = "Conectando ao painel…"
        post { botao.requestFocus() }
        if (m.app.painel.ativo) conferir() else pedir()
    }

    private fun pedir() = m.fundo({ m.app.painel.pedirCodigo() }, ::erro) {
        vence = System.currentTimeMillis() + 14 * 60_000
        codigo.text = it
        passos.text = "No celular ou computador, abra o seu painel:\n${m.app.painel.endereco}\ne digite este código em Ligar aparelho."
        aguardar()
    }

    private fun aguardar() { postDelayed({ if (isAttachedToWindow) conferir() }, 4_000) }

    private fun conferir() = m.fundo({
        try { if (m.app.painel.ligado()) 1 else 0 } catch (e: AcessoNegado) { -1 }
    }, { if (vence == 0L) erro(it) else aguardar() }) { r ->
        when {
            !isAttachedToWindow -> Unit
            r == 1 -> receber()
            r == -1 || vence == 0L || System.currentTimeMillis() > vence -> pedir()
            else -> aguardar()
        }
    }

    private fun receber() {
        codigo.text = m.app.painel.nome
        passos.text = "Ligado ao painel. Buscando a lista…"
        // Se vier lista nova, o app fecha esta janela e abre o canal
        m.sincronizarPainel { e ->
            passos.text = e ?: "Ligado ao painel.\nPara trocar a lista, escolha outra no painel. Ela chega em até 1 minuto."
        }
    }

    private fun erro(t: String) { codigo.text = ""; passos.text = t }
}
