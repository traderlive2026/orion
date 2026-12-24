package com.traderlive.orion

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import org.json.JSONObject
import java.security.SecureRandom

/** O que mudou em uma consulta ao painel. */
class Novidade(
    /** Lista principal nova ou atualizada, já gravada no banco. */
    val fonte: Long? = null,
    val ajustes: JSONObject? = null,
    val ordem: JSONObject? = null,
)

/**
 * Conversa com o painel privado no Cloudflare. A TV se apresenta sozinha com um segredo criado nela mesma,
 * mas só recebe alguma coisa depois que o dono aceita no painel.
 */
class Painel(private val ctx: Context, private val banco: Banco, base: String, private val importar: (Fonte) -> Int) {
    private val base = base.trimEnd('/')
    private val p = ctx.getSharedPreferences("painel", Context.MODE_PRIVATE)

    val disponivel get() = base.startsWith("http")
    val endereco get() = base.substringAfter("://")
    val nome get() = p.getString("nome", "").orEmpty()
    val codigo get() = p.getString("codigo", "").orEmpty()
    private val registrada get() = p.contains("id")

    /** "1Nome" se o canal está tocando, "0Nome" se está sem sinal. O painel mostra isso ao lado da TV. */
    @Volatile var canal = ""

    /** Nome do aparelho, ajustes atuais e resposta à última ordem, em JSON. */
    @Volatile var info = JSONObject()

    var resposta: String
        get() = p.getString("resposta", "").orEmpty()
        set(v) = p.edit().putString("resposta", v).apply()

    private fun enc(s: String) = Rede.enc(s).replace("+", "%20")

    /** Consulta feita com o app fechado: não conta como TV ligada nem mexe em ajustes e ordens. */
    private var emFundo = false

    private fun cab() = mapOf(
        "Authorization" to "Bearer ${p.getString("id", "")}.${p.getString("segredo", "")}",
        "X-App" to BuildConfig.VERSION_NAME,
        "X-Estado" to enc(p.getString("estado", "").orEmpty()),
    ) + if (emFundo) mapOf("X-Fundo" to "1") else mapOf(
        "X-Canal" to enc(canal),
        "X-Info" to enc(JSONObject(info.toString()).put("resp", resposta).toString()),
    )

    /** A credencial só acompanha o endereço do próprio painel. */
    fun credencial(url: String): Map<String, String> =
        if (disponivel && url.substringBefore('?') == "$base/tv/m3u") cab() else emptyMap()

    // ---- registro

    @Synchronized
    fun registrar(): String {
        val r = SecureRandom()
        fun novo(n: Int) = ByteArray(n).also(r::nextBytes).joinToString("") { "%02x".format(it) }
        val id = novo(16)
        val segredo = novo(32)
        val pedido = JSONObject().put("id", id).put("segredo", segredo).put("modelo", modelo()).toString()
        val codigo = JSONObject(Rede.enviar("$base/tv/registrar", pedido)).getString("codigo")
        p.edit().putString("id", id).putString("segredo", segredo).putString("codigo", codigo)
            .remove("nome").remove("estado").remove("resposta").remove("ajustesN").remove("ordemN").apply()
        return codigo
    }

    private fun consultar(): JSONObject {
        val tem = listas().values.joinToString(",") { it.versao }
        val j = JSONObject(Rede.abrir("$base/tv/lista?l=${Rede.enc(tem)}", cab()) { it.bufferedReader().readText() })
        if (j.optBoolean("ligado")) p.edit().putString("nome", j.optString("nome")).remove("codigo").apply()
        else p.edit().putString("codigo", j.optString("codigo")).remove("nome").apply()
        return j
    }

    /** Apresenta esta TV ao painel, se ainda não fez isso. @return verdadeiro se já foi aceita. */
    @Synchronized
    fun apresentar(): Boolean = conversar().getBoolean("ligado")

    private fun conversar(): JSONObject {
        if (!registrada) registrar()
        return try {
            consultar()
        } catch (e: AcessoNegado) {
            // Foi removida do painel: volta a aparecer como nova
            registrar()
            consultar()
        }
    }

    // ---- listas recebidas

    /** Qual lista do painel corresponde a qual lista desta TV. */
    private class Recebida(val fonte: Long, val versao: String)

    private fun listas(): LinkedHashMap<String, Recebida> {
        val r = LinkedHashMap<String, Recebida>()
        val j = JSONObject(p.getString("listas", "{}")!!)
        for (k in j.keys()) j.getJSONObject(k).let { r[k] = Recebida(it.getLong("f"), it.getString("v")) }
        // Veio da versão 1.4 ou anterior, que só tinha uma lista
        val v = p.getString("versao", "").orEmpty()
        if (r.isEmpty() && v.isNotEmpty()) r[v.substringBefore('.')] = Recebida(p.getLong("fonte", 0), v)
        return r
    }

    private fun gravar(l: Map<String, Recebida>) {
        val j = JSONObject()
        for ((k, v) in l) j.put(k, JSONObject().put("f", v.fonte).put("v", v.versao))
        p.edit().putString("listas", j.toString()).remove("versao").remove("fonte").apply()
    }

    @Synchronized
    fun sincronizar(fundo: Boolean = false): Novidade {
        emFundo = fundo
        try { return trazer(fundo) } finally { emFundo = false }
    }

    private fun trazer(fundo: Boolean): Novidade {
        // Quem ainda não foi aceita só se apresenta com o app aberto
        if (fundo && (!registrada || nome.isEmpty())) return Novidade()
        val j = conversar()
        if (!j.optBoolean("ligado")) return Novidade()
        val pedidas = j.optJSONArray("listas")
        var mudou: Long? = null
        val total = pedidas?.length() ?: 0
        for (n in 0 until total) {
            val o = pedidas!!.getJSONObject(n)
            val versao = o.getString("versao")
            val chave = versao.substringBefore('.')
            val f = o.optJSONObject("fonte")
            val veio = if (f != null) receber(chave, versao, f, principal = n == 0) else null
            if (n > 0) continue
            val atual = veio ?: listas()[chave]?.takeIf { it.versao == versao }?.fonte ?: continue
            if (f == null && p.getString("estado", "") != "$versao|ok") p.edit().putString("estado", "$versao|ok").apply()
            if (veio != null || (p.contains("principal") && p.getString("principal", "") != chave)) mudou = atual
            p.edit().putString("principal", chave).apply()
        }
        if (total > 0) limparRetiradas((0 until total).map { pedidas!!.getJSONObject(it).getString("versao").substringBefore('.') })
        if (mudou != null || p.getBoolean("avisar", false)) { p.edit().remove("avisar").apply(); runCatching { consultar() } }

        if (fundo) return Novidade(mudou)
        val aj = j.optJSONObject("ajustes")?.takeIf { it.getInt("n") != p.getInt("ajustesN", 0) }
        if (aj != null) p.edit().putInt("ajustesN", aj.getInt("n")).apply()
        val or = j.optJSONObject("ordem")?.takeIf { it.getInt("n") != p.getInt("ordemN", 0) }
        if (or != null) p.edit().putInt("ordemN", or.getInt("n")).apply()
        return Novidade(mudou, aj, or)
    }

    /** Baixa uma lista. Se falhar, mantém a que já funcionava e avisa o painel. */
    private fun receber(chave: String, versao: String, f: JSONObject, principal: Boolean): Long? {
        // Lista com erro: tenta de novo em 1 minuto, depois 2, 4, 8… até de hora em hora
        val erros = if (p.getString("falhouLista$chave", "") == versao) p.getInt("falhas$chave", 0) else 0
        if (erros > 0 && System.currentTimeMillis() - p.getLong("falhou$chave", 0) < espera(erros)) return null
        val todas = listas()
        val antiga = todas[chave]?.let { banco.fonte(it.fonte) }
        val nova = Fonte(antiga?.id ?: 0, f.getString("nome"), f.getInt("tipo"), f.getString("url"), f.optString("usuario"), f.optString("senha"), f.optString("mac"))
        val id = banco.salvar(nova)
        try {
            importar(nova.copy(id = id))
        } catch (e: Exception) {
            if (antiga == null) banco.apagar(id) else banco.salvar(antiga)
            val motivo = Catalogo.explicar(e)
            val ed = p.edit().putString("falhouLista$chave", versao).putInt("falhas$chave", erros + 1).putLong("falhou$chave", System.currentTimeMillis()).putBoolean("avisar", true)
            if (principal) ed.putString("estado", "$versao|$motivo") else ed.putString("resposta", "Lista ${nova.nome}: $motivo")
            ed.apply()
            return null
        }
        p.edit().remove("falhouLista$chave").remove("falhas$chave").remove("falhou$chave").apply()
        todas[chave] = Recebida(id, versao)
        gravar(todas)
        if (principal) p.edit().putString("estado", "$versao|ok").apply()
        return id
    }

    /** Listas tiradas desta TV no painel saem daqui também, menos se a principal ainda não chegou. */
    private fun limparRetiradas(pedidas: List<String>) {
        val todas = listas()
        if (pedidas.first() !in todas) return
        val sair = todas.keys.filter { it !in pedidas }
        if (sair.isEmpty()) return
        for (k in sair) banco.apagar(todas.remove(k)!!.fonte)
        gravar(todas)
    }

    companion object {
        fun espera(erros: Int) = minOf(60_000L shl minOf(erros - 1, 6), 3_600_000L) - 10_000L

        fun modelo() = "${Build.MANUFACTURER} ${Build.MODEL}"

        /** O nome que a pessoa deu ao aparelho, como "Fire TV da Sala". */
        fun nomeAparelho(c: Context): String =
            runCatching { Settings.Global.getString(c.contentResolver, "device_name") }.getOrNull()?.takeIf { it.isNotBlank() } ?: modelo()
    }
}

/** Janela que mostra a situação desta TV no painel. */
@SuppressLint("ViewConstructor")
class Parear(private val m: MainActivity) : FrameLayout(m) {
    private val codigo = m.texto(tam = 46f, forte = true).apply { gravity = Gravity.CENTER; letterSpacing = .08f }
    private val passos = m.texto(tam = 16f, cor = Cor.SUAVE).apply { gravity = Gravity.CENTER; setLineSpacing(m.dp(5).toFloat(), 1f) }
    private val botao = m.botao("Fechar", principal = true) { m.voltar() }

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
        conferir(primeira = true)
    }

    private fun conferir(primeira: Boolean = false) {
        val pn = m.app.painel
        m.fundo({
            val aceita = pn.apresentar()
            // Recusada no painel e a pessoa abriu esta janela: pede de novo
            if (!aceita && primeira && pn.codigo.isEmpty()) { pn.registrar(); false } else aceita
        }, { codigo.text = ""; passos.text = it; aguardar() }) { aceita ->
            if (!isAttachedToWindow && !primeira) return@fundo
            if (aceita) {
                codigo.text = pn.nome
                passos.text = "Ligada ao painel. Buscando a lista…"
                m.sincronizarPainel { e ->
                    passos.text = e ?: "Ligada ao painel.\nPara trocar a lista, use o painel. A mudança chega em até 1 minuto."
                }
            } else {
                codigo.text = pn.codigo
                passos.text = "Esta TV já aparece no seu painel como nova:\n${pn.endereco}\nConfira se o código é este e clique em Aceitar."
                aguardar()
            }
        }
    }

    private fun aguardar() { postDelayed({ if (isAttachedToWindow) conferir() }, 5_000) }
}
