package com.traderlive.orion

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.SubtitleView
import java.util.concurrent.Executors
import kotlin.math.abs

private const val SEGURAR_MENU = 3_000L
private const val SEGURAR_OPCOES = 700L
private const val SOME_LISTA = 4_000L
/** Aumentar quando [Adulto] mudar. */
private const val REGRA_ADULTOS = 1

/** Uma tela só: o vídeo fica atrás e as janelas abrem por cima. */
@OptIn(UnstableApi::class)
class MainActivity : Activity(), Reprodutor.Tela {
    /** Onde fica "Canais na lista" no menu. */
    private val POSICAO_FILTRO = 7
    val app get() = application as App
    lateinit var rep: Reprodutor
    private val mao = Handler(Looper.getMainLooper())
    private val exec = Executors.newFixedThreadPool(4)

    private lateinit var raiz: FrameLayout
    private lateinit var quadro: AspectRatioFrameLayout
    /** Onde o vídeo está: a tela toda, ou a imagem pequena ao lado da lista. */
    private lateinit var palco: FrameLayout
    private var navegador: Navegador? = null
    /** Cobre a imagem do canal anterior até a do novo chegar. */
    private lateinit var cortina: View
    private lateinit var legendas: SubtitleView
    private lateinit var avisoView: TextView
    private lateinit var lista: ListaSimples
    private lateinit var pontos: Pontinhos
    private lateinit var faixa: Faixa
    private lateinit var barra: TextView
    private lateinit var janelas: FrameLayout

    private val pilha = ArrayList<View>()
    private val focos = ArrayList<View?>()

    /** Canais percorridos por cima/baixo. No simplificado: todos os não adultos (ou só favoritos). */
    private var fila: List<Item> = emptyList()
    private var pos = 0
    private var fonte: Fonte? = null
    private var novaVersao: Versao? = null
    private var ultimoVoltar = 0L
    private var engolir = false

    // ------------------------------------------------------------ montagem

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        rep = Reprodutor(this, app.catalogo, app.ajustes, this)
        testeVersao(intent)
        montar()
        setContentView(raiz)
        App.listaNova = false
        carregar(inicio = true)
        // Primeiro o canal; o resto espera o vídeo abrir
        mao.postDelayed(verVersao, 8_000)
        mao.postDelayed(verPainel, 3_000)
        if (android.os.Build.VERSION.SDK_INT >= 24) runCatching { rede.registerDefaultNetworkCallback(voltouRede) }
    }

    /** Assim que a internet volta, tenta o canal na hora, sem esperar a próxima tentativa. */
    private val rede by lazy { getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager }
    private val voltouRede = object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: android.net.Network) { mao.postDelayed({ if (!parado && !rep.comSinal && pilha.none { it is TelaCameras }) rep.tentarJa() }, 500) }
    }

    // TV que fica dias ligada também procura versão nova
    private val verVersao = object : Runnable {
        override fun run() {
            procurarAtualizacao()
            fonte?.let { if (it.atualizada > 0 && System.currentTimeMillis() - it.atualizada > 12 * 3_600_000L && !parado) atualizarCalado(it) }
            mao.postDelayed(this, 6 * 3_600_000L)
        }
    }

    /** APK já baixado, esperando a pessoa sair do app para ser instalado sem interromper nada. */
    private var pronta: Pair<Versao, java.io.File>? = null

    private fun instalarAoSair() {
        val (v, apk) = pronta ?: return
        pronta = null
        val ctx = applicationContext
        Thread { runCatching { if (apk.exists()) Atualizador.instalar(ctx, apk, v.codigo) } }.start()
    }

    /** Conversa com o painel ao abrir e a cada 30 segundos: se apresenta, recebe listas, ajustes e ordens. */
    private val verPainel = object : Runnable {
        override fun run() {
            mao.removeCallbacks(this)
            if (!app.painel.disponivel || parado) return
            if (App.listaNova) {
                App.listaNova = false
                if (rep.atual?.fonte == app.ajustes.fonte) carregar(inicio = false) else usarFonte(app.ajustes.fonte)
            }
            sincronizarPainel()
            mao.postDelayed(this, 30_000L)
        }
    }

    private var sincronizando = false
    private val podeSozinho by lazy { Atualizador.podeSozinho(this) }

    fun sincronizarPainel(fim: (String?) -> Unit = {}) {
        // No meio de uma atualização nada mexe nas janelas
        if (parado || sincronizando || pilha.lastOrNull() is TelaAtualizacao) return
        sincronizando = true
        contarAoPainel()
        fundo({ runCatching { Aparelho.medidas(this, app.painel.info) }; app.painel.sincronizar() }, { sincronizando = false; fim(it) }) { n ->
            sincronizando = false
            n.ajustes?.let(::aplicarAjustes)
            if (n.fonte != null) {
                app.ajustes.fonte = n.fonte
                // Se a lista que está tocando só mudou, não interrompe o canal
                if (rep.atual?.fonte == n.fonte) carregar(inicio = false) else usarFonte(n.fonte)
            }
            n.ordem?.let(::cumprir)
            fim(null)
        }
    }

    private fun contarAoPainel() {
        val aj = app.ajustes
        val pn = app.painel
        pn.canal = rep.atual?.let { (if (rep.comSinal) "1" else "0") + (if (it.adulto) "Canal adulto" else it.nome) }.orEmpty()
        val d = resources.displayMetrics
        pn.info = org.json.JSONObject()
            .put("nome", Painel.nomeAparelho(this)).put("android", android.os.Build.VERSION.RELEASE)
            .put("tela", "${maxOf(d.widthPixels, d.heightPixels)} × ${minOf(d.widthPixels, d.heightPixels)}")
            .put("lista", fonte?.nome.orEmpty()).put("modo", aj.simplificado).put("sf", aj.soFavoritos)
            .put("tempo", aj.tempoInfo).put("qual", aj.qualidade)
            .put("auto", aj.atualizarSozinho && podeSozinho)
            .put("inicio", if (!aj.abrirAoLigar) "Não" else if (Inicio.liberado(this)) "Sim" else "Falta liberar na TV")
            .put("canais", fila.size).put("num", if (rep.atual?.tipo == CANAL && fila.getOrNull(pos)?.chave == rep.atual?.chave) pos + 1 else 0)
        if (rep.atual != null) {
            val agora = SystemClock.elapsedRealtime()
            val b = rep.bytesRecebidos()
            if (contadoEm > 0 && agora - contadoEm > 5_000) velMedia = Reprodutor.velocidade((b - contados) * 8000 / (agora - contadoEm))
            if (agora - contadoEm > 5_000) { contadoEm = agora; contados = b }
            pn.info.put("video", rep.detalhes()).put("vel", velMedia).put("trav", rep.travadas).put("desde", rep.desde)
        }
    }

    private var contadoEm = 0L
    private var contados = 0L
    private var velMedia = ""

    private fun aplicarAjustes(j: org.json.JSONObject) {
        val aj = app.ajustes
        aj.simplificado = j.getBoolean("simplificado")
        aj.soFavoritos = j.getBoolean("soFavoritos")
        aj.tempoInfo = j.getInt("tempoInfo")
        aj.qualidade = j.getInt("qualidade")
        mudarQualidade()
        if (fonte != null) { fecharTudo(); carregar(inicio = false) }
    }

    /** Ordem vinda do painel. A resposta volta para lá na consulta seguinte. */
    private fun cumprir(o: org.json.JSONObject) {
        fun responder(t: String) { app.painel.resposta = t; mao.postDelayed({ sincronizarPainel() }, 1_000) }
        when (o.getString("tipo")) {
            "canal" -> {
                val i = procurarCanal(o.getString("valor"))
                if (i < 0) responder("Não achei o canal ${o.getString("valor")}") else if (fila[i].adulto) responder("Canal adulto só abre na TV, com a senha")
                else { fecharTudo(); irPara(i); responder("Mudou para ${fila[i].nome}") }
            }
            "recarregar" -> {
                val f = fonte ?: return responder("Esta TV está sem lista")
                fundo({ app.catalogo.atualizar(f) }, { responder(it) }) { n -> responder("$n itens recarregados"); carregar(inicio = false) }
            }
            "atualizar" -> fundo({ Atualizador.procurar() }, { responder("Não consegui procurar a versão nova") }) { v ->
                when {
                    v == null -> responder("Já está na versão mais nova")
                    Atualizador.podeSozinho(this) -> fundo({ Atualizador.baixar(this, v) }, { responder(it) }) {
                        pronta = v to it
                        responder("Versão ${v.nome} baixada. Instala quando saírem do app")
                    }
                    !Atualizador.podeInstalar(this) -> responder("Alguém precisa atualizar pelo menu da TV: falta a permissão de instalar")
                    else -> { responder("Versão ${v.nome}: esperando confirmarem na TV"); abrirAtualizacao(v, comecar = true) }
                }
            }
        }
    }

    private fun procurarCanal(t: String): Int {
        t.toIntOrNull()?.let { n -> return if (simples()) (n - 1).takeIf { it in fila.indices } ?: -1 else fila.indexOfFirst { it.temNumero(n) } }
        fun limpo(x: String) = java.text.Normalizer.normalize(x, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
        val q = limpo(t)
        val exato = fila.indexOfFirst { limpo(it.nome) == q }
        return if (exato >= 0) exato else fila.indexOfFirst { q in limpo(it.nome) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun montar() {
        raiz = FrameLayout(this).apply { isFocusable = true; isFocusableInTouchMode = true }
        palco = FrameLayout(this)
        quadro = AspectRatioFrameLayout(this)
        val sup = SurfaceView(this).apply { isFocusable = false }
        quadro.addView(sup, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        palco.addView(quadro, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER))
        raiz.addView(palco, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        rep.superficie(sup)

        cortina = View(this).apply { setBackgroundColor(android.graphics.Color.BLACK) }
        palco.addView(cortina, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        legendas = SubtitleView(this).apply { setUserDefaultStyle(); setUserDefaultTextSize() }
        raiz.addView(legendas, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        avisoView = texto(tam = 20f).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dp(6).toFloat(), 1f)
            background = caixa(Cor.JANELA, dp(14).toFloat())
            setPadding(dp(26), dp(18), dp(26), dp(18))
            visibility = View.GONE
        }
        raiz.addView(avisoView, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = dp(36) })

        val margem = dp(ListaSimples.BORDA)
        val larg = resources.displayMetrics.widthPixels
        faixa = Faixa(this)
        lista = ListaSimples(this) { irPara(it) }
        raiz.addView(lista.sombra, FrameLayout.LayoutParams(minOf(dp(ListaSimples.SOMBRA), larg), MATCH_PARENT, Gravity.START))
        raiz.addView(faixa, FrameLayout.LayoutParams(MATCH_PARENT, dp(228), Gravity.BOTTOM))

        barra = texto(tam = 18f, forte = true).apply {
            background = caixa(Cor.JANELA, dp(12).toFloat())
            setPadding(dp(20), dp(12), dp(20), dp(12))
            visibility = View.GONE
        }
        raiz.addView(barra, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(232) })

        raiz.addView(lista, FrameLayout.LayoutParams(minOf(dp(ListaSimples.LARGURA + ListaSimples.BORDA), larg), MATCH_PARENT, Gravity.START))
        arrumarFaixa()

        pontos = Pontinhos(this).apply { visibility = View.GONE }
        raiz.addView(pontos, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.END).apply { setMargins(0, margem, margem, 0) })
        pontos.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> comecarSegurar(if (simples()) SEGURAR_MENU else 0L)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> pararSegurar()
            }
            true
        }

        janelas = FrameLayout(this)
        raiz.addView(janelas, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        val gestos = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (simples()) mostrarLista() else abrirNavegador()
                return true
            }

            override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean {
                if (a == null || abs(b.y - a.y) < dp(60) || abs(vy) < abs(vx)) return false
                andar(if (b.y < a.y) 1 else -1)
                return true
            }

            override fun onLongPress(e: MotionEvent) { if (!simples()) menuCanal() }
        })
        raiz.setOnTouchListener { _, e -> gestos.onTouchEvent(e) }
    }

    override fun onWindowFocusChanged(f: Boolean) {
        super.onWindowFocusChanged(f)
        @Suppress("DEPRECATION")
        if (f) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    private var parado = false
    /** Falso com o app fora da tela. */
    val naFrente get() = !parado
    override fun onStop() { super.onStop(); if (pilha.lastOrNull() is TelaCameras) fecharTopo(); parado = true; App.naTela = false; liberado = false; mao.removeCallbacks(verPainel); mao.removeCallbacks(pedirAdulto); rep.parar(); instalarAoSair() }
    override fun onStart() {
        super.onStart()
        App.naTela = true
        if (app.ajustes.abrirAoLigar) Inicio.arrumar(this)
        if (!parado) return
        parado = false
        mao.post(verPainel)
        // Se o app voltar depois de ter ficado em um canal adulto, também não reabre nele
        val i = rep.atual ?: return
        if (i.adulto) { rep.esquecer(); carregar(inicio = true) } else rep.retomar()
    }

    override fun onDestroy() {
        if (android.os.Build.VERSION.SDK_INT >= 24) runCatching { rede.unregisterNetworkCallback(voltouRede) }
        mao.removeCallbacksAndMessages(null)
        exec.shutdown()
        rep.liberar()
        super.onDestroy()
    }

    fun simples() = app.ajustes.simplificado

    /** Faz [tarefa] fora da tela e entrega o resultado na tela. */
    fun <T> fundo(tarefa: () -> T, erro: (String) -> Unit = {}, fim: (T) -> Unit) {
        if (exec.isShutdown) return
        exec.execute {
            val r = runCatching(tarefa)
            mao.post { if (!isDestroyed) r.onSuccess(fim).onFailure { erro(Catalogo.explicar(it)) } }
        }
    }

    // ------------------------------------------------------------ canais

    /** Lê a lista ativa. Com [inicio], abre direto no último canal não adulto. */
    private fun carregar(inicio: Boolean) {
        emissoras = null // a lista pode ter mudado
        if (pilha.none { it === navegador }) navegador = null
        val b = app.banco
        val aj = app.ajustes
        // Abre o último canal sem esperar a lista inteira ser lida
        if (inicio) fundo({
            val f = aj.fonte.takeIf { it > 0 }
            f?.let { aj.ultimo(it) }?.let { b.porChave(f, it) }?.takeIf { !it.adulto }
        }) { i -> if (i != null && rep.atual == null && !parado) { rep.tocar(i); mostrarFaixa() } }
        fundo({
            val fs = b.fontes()
            val f = fs.firstOrNull { it.id == aj.fonte } ?: fs.firstOrNull()
            var l = emptyList<Item>()
            if (f != null) {
                val sem = !aj.mostrarAdultos
                if (aj.simplificado && aj.soFavoritos) l = b.itens(f.id, CANAL, soFavoritos = true, semAdultos = sem)
                if (l.isEmpty()) l = b.itens(f.id, CANAL, semAdultos = sem)
                l = juntar(l).ifEmpty { l } // o modo simplificado nunca fica sem canal
            }
            f to l
        }) { (f, l) ->
            fonte = f
            if (f == null) { if (pilha.isEmpty()) abrirFormulario(null); return@fundo }
            fila = l
            val atual = rep.atual
            pos = l.indexOfFirst { it.tem(atual?.chave ?: aj.ultimo(f.id)) }.coerceAtLeast(0)
            // O canal que abriu antes da lista ganha as cópias de reserva
            if (atual != null) l.getOrNull(pos)?.takeIf { it.tem(atual.chave) }?.let { rep.reservas(it) }
            // Trocar para o simplificado durante um canal adulto (ou filme) volta ao último canal normal
            val jaAberto = inicio && atual != null && l.getOrNull(pos)?.tem(atual.chave) == true
            if (jaAberto) mostrarFaixa()
            else if (inicio || atual == null || (atual.adulto && !(aj.mostrarAdultos && liberado)) || (simples() && atual.tipo != CANAL)) {
                if (atual != null) pos = l.indexOfFirst { it.tem(aj.ultimo(f.id)) }.coerceAtLeast(0)
                // Nunca começa em um adulto
                if (l.getOrNull(pos)?.adulto == true) pos = l.indexOfFirst { !it.adulto }.coerceAtLeast(0)
                if (l.isEmpty()) aviso("Esta lista não tem canais para mostrar.") else tocarPosicao(0)
            }
            // Espera o canal estar estável antes de baixar a lista de novo
            if (inicio && (System.currentTimeMillis() - f.atualizada > 12 * 3_600_000L || aj.regraAdultos < REGRA_ADULTOS)) mao.postDelayed({ if (!parado) atualizarCalado(f) }, if (f.atualizada == 0L) 12_000 else 90_000)
        }
    }

    private fun atualizarCalado(f: Fonte) = fundo({ app.catalogo.atualizar(f) }) { app.ajustes.regraAdultos = REGRA_ADULTOS; carregar(inicio = false) }

    fun usarFonte(id: Long) {
        app.ajustes.fonte = id
        fecharTudo()
        rep.esquecer()
        carregar(inicio = true)
    }

    fun tocar(i: Item, daLista: List<Item>) {
        passo = 0
        fila = daLista
        pos = daLista.indexOfFirst { it.chave == i.chave }.coerceAtLeast(0)
        tocarPosicao(0)
    }

    // ---- canais adultos: a senha vale até o app sair da tela

    private var liberado = false
    private var passo = 0

    /** Faz [certo] depois da senha dos adultos. [sempre]: pede mesmo que já tenha sido digitada. */
    fun comSenha(sempre: Boolean = false, desistir: () -> Unit = {}, certo: () -> Unit) {
        if (liberado && !sempre) return certo()
        pedirSenha("Conteúdo adulto", "Digite a senha", { s ->
            if (s != app.ajustes.senhaAdultos) "Senha errada. Tente de novo."
            else { liberado = true; fecharTopo(); certo(); null }
        }, desistir)
    }

    private fun pedirSenha(titulo: String, frase: String, digitou: (String) -> String?, desistir: () -> Unit = {}) {
        val v = TelaSenha(this, titulo, frase, digitou, desistir)
        abrir(v, FrameLayout.LayoutParams(minOf(dp(380), resources.displayMetrics.widthPixels - dp(32)), WRAP_CONTENT, Gravity.CENTER))
        v.focar()
    }

    /** Parou em um canal adulto. Sem a senha, segue para o próximo que não é, ou volta ao que estava tocando. */
    private val pedirAdulto: Runnable = Runnable {
        if (parado || pilha.isNotEmpty() || fila.getOrNull(pos)?.adulto != true) return@Runnable
        val p = passo
        comSenha(desistir = {
            if (!isFinishing && !isDestroyed && !parado) {
                var n = pos
                if (p != 0) for (k in fila.indices) { n = Math.floorMod(n + p, fila.size); if (!fila[n].adulto) break }
                else n = fila.indexOfFirst { it.chave == rep.atual?.chave }
                if (fila.getOrNull(n)?.adulto == false) { pos = n; if (fila[n].chave != rep.atual?.chave) mao.post { tocarPosicao(0) } }
            }
        }) { tocarPosicao(0) }
    }

    private fun trocarSenha() = comSenha(sempre = true) {
        pedirSenha("Senha nova", "Digite 4 números", { nova ->
            fecharTopo()
            pedirSenha("Senha nova", "Digite de novo para confirmar", { s ->
                if (s != nova) "Ficou diferente da primeira. Tente de novo."
                else { app.ajustes.senhaAdultos = nova; fecharTopo(); recado("Senha trocada"); null }
            })
            null
        })
    }

    private fun alternarAdultos(reabrir: (Int) -> Unit) {
        val aj = app.ajustes
        fun mudar(v: Boolean) {
            aj.mostrarAdultos = v
            if (!v) liberado = false
            pilha.filterIsInstance<Navegador>().forEach { it.recarregar() }
            carregar(inicio = false)
            refazer(reabrir)
        }
        if (aj.mostrarAdultos) mudar(false) else comSenha(sempre = true) { mudar(true) }
    }

    private fun opcaoAdultos(reabrir: (Int) -> Unit) =
        Opcao("Canais adultos", if (app.ajustes.mostrarAdultos) "Exibir" else "Não exibir", "Protegidos por senha") { alternarAdultos(reabrir) }

    private fun tocarPosicao(espera: Long) {
        val i = fila.getOrNull(pos) ?: return
        mao.removeCallbacks(pedirAdulto)
        if (i.adulto && !liberado) {
            // Passando depressa por cima dele, nem pergunta
            mao.postDelayed(pedirAdulto, if (espera > 0) 700 else 0)
            return
        }
        rep.tocar(i, espera)
        // Segurando a seta, só grava o canal em que parou
        mao.removeCallbacks(guardarUltimo)
        if (espera > 0) mao.postDelayed(guardarUltimo, espera) else guardarUltimo.run()
        mostrarFaixa()
    }

    private val guardarUltimo = Runnable { rep.atual?.let { app.ajustes.gravarUltimo(it) } }

    private fun andar(passo: Int) {
        if (fila.isEmpty()) return
        this.passo = passo
        pos = Math.floorMod(pos + passo, fila.size)
        tocarPosicao(300)
        if (simples()) mostrarLista()
    }

    private fun irPara(p: Int) {
        if (p !in fila.indices) return
        passo = 0
        pos = p
        tocarPosicao(0)
        if (simples()) mostrarLista()
    }

    /** Grava favorito e adulto fora da tela, sem esperar o banco. */
    fun marcar(i: Item, favorito: Boolean = i.favorito, adulto: Boolean = i.adulto): Item {
        // Com repetidos juntos, a marca vale para todas as cópias
        fundo({ (listOf(i) + i.outros).forEach { app.banco.marcar(it, favorito, adulto) } }) {}
        return i.copy(favorito = favorito, adulto = adulto, outros = i.outros.map { it.copy(favorito = favorito, adulto = adulto) })
    }

    /** A lista como deve aparecer, conforme a opção "Canais na lista". */
    fun juntar(l: List<Item>) = app.ajustes.filtro.aplicar(daRegiao(l), Repetidos.teto(app.ajustes.qualidade))

    fun filtrando() = app.ajustes.filtro != Filtro.TODOS || app.ajustes.area.isNotEmpty()

    /** Lista e área, e as emissoras que essa lista tem lá. Lido uma vez e guardado. */
    @Volatile private var emissoras: Pair<String, Set<String>>? = null

    private fun daRegiao(l: List<Item>): List<Item> {
        val area = app.ajustes.area
        val id = l.firstOrNull()?.fonte ?: return l
        if (area.isEmpty()) return l
        val chave = "$id $area"
        val tem = emissoras?.takeIf { it.first == chave }?.second
            ?: Regiao.presentes(app.banco.itens(id, CANAL), area).also { emissoras = chave to it }
        return Regiao.filtrar(l, area, tem)
    }

    private fun menuRegiao() {
        val atual = app.ajustes.area
        fun marca(sim: Boolean) = if (sim) "✓" else ""
        val ops = mutableListOf(Opcao("Brasil inteiro", marca(atual.isEmpty())) { escolherArea("") })
        for ((regiao, estados) in Regiao.regioes) ops += Opcao(regiao, marca(atual == regiao || estados.any { it.first == atual })) { fecharTopo(); menuEstados(regiao, estados) }
        abrirMenu("Minha região", ops)
    }

    private fun menuEstados(regiao: String, estados: List<Pair<String, String>>) {
        val atual = app.ajustes.area
        fun marca(sim: Boolean) = if (sim) "✓" else ""
        val ops = mutableListOf(Opcao("Toda a região $regiao", marca(atual == regiao)) { escolherArea(regiao) })
        for ((uf, nome) in estados) ops += Opcao(nome, marca(atual == uf)) { escolherArea(uf) }
        abrirMenu(regiao, ops)
    }

    private fun escolherArea(area: String) {
        app.ajustes.area = area
        fecharTopo()
        navegador?.recarregar()
        carregar(inicio = false)
        mao.post { menuPontos(POSICAO_FILTRO + 1) }
    }

    private fun menuFiltro(foco: Int = app.ajustes.filtro.ordinal) = abrirMenu("Canais na lista",
        Filtro.values().map { f -> Opcao(f.nome, if (f == app.ajustes.filtro) "✓" else "", f.explica) { escolherFiltro(f) } }, foco = foco)

    private fun escolherFiltro(f: Filtro) {
        val id = fonte?.id ?: return
        val teto = Repetidos.teto(app.ajustes.qualidade)
        // Um filtro que esvaziaria a lista não é aceito
        fundo({ app.banco.itens(id, CANAL).let { it.isEmpty() || f.aplicar(it, teto).isNotEmpty() } }) { sobra ->
            if (!sobra) { Toast.makeText(this, "Essa lista não tem canais desse tipo", Toast.LENGTH_LONG).show(); return@fundo }
            app.ajustes.filtro = f
            fecharTopo()
            navegador?.recarregar()
            carregar(inicio = false)
            mao.post { menuPontos(POSICAO_FILTRO) }
        }
    }

    fun marcado(i: Item) {
        if (pilha.none { it === navegador }) navegador = null
        fila = fila.map { if (it.chave == i.chave) i else it }
        if (i.adulto && !app.ajustes.mostrarAdultos) {
            val atual = fila.getOrNull(pos)?.chave
            fila = fila.filter { !it.adulto }
            pos = fila.indexOfFirst { it.chave == atual }.coerceAtLeast(0)
        }
        // Marcou como adulto o canal que estava guardado: escolhe outro para a próxima vez
        if (i.adulto && app.ajustes.ultimo(i.fonte) == i.chave)
            fila.firstOrNull { !it.adulto && it.tipo == CANAL }?.let { app.ajustes.gravarUltimo(it) }
    }

    private val sumirLista = Runnable {
        lista.visibility = View.GONE
        pontos.visibility = View.GONE
        arrumarFaixa()
    }

    private val sumirInfo = Runnable { faixa.visibility = View.GONE; mao.removeCallbacks(medir) }

    // Velocidade: média dos últimos 8 segundos, porque o vídeo chega em blocos. Só mede com o rodapé visível
    private val amostras = ArrayDeque<Pair<Long, Long>>()
    private val medir = object : Runnable {
        override fun run() {
            amostras.addLast(SystemClock.elapsedRealtime() to rep.bytesRecebidos())
            while (amostras.size > 9) amostras.removeFirst()
            val (t0, b0) = amostras.first()
            val (t1, b1) = amostras.last()
            faixa.medida(if (t1 - t0 >= 900) (b1 - b0) * 8000 / (t1 - t0) else null, rep.player.totalBufferedDuration)
            faixa.detalhe(if (!rep.comSinal) "Sem sinal, tentando de novo" else rep.detalhes().ifEmpty { "Carregando…" })
            mao.postDelayed(this, 1_000)
        }
    }

    /** Rodapé do canal, pelo tempo escolhido nos Ajustes. */
    private fun mostrarInfo() {
        val i = rep.atual ?: return
        val tempo = app.ajustes.tempoInfo
        if (tempo == 0 || pilha.isNotEmpty()) return
        // Logo ao ligar, a lista ainda está sendo lida e o número não é conhecido
        val n = if (i.tipo != CANAL || (simples() && fila.getOrNull(pos)?.chave != i.chave)) "" else ListaSimples.numero(if (simples()) pos + 1 else i.num)
        faixa.mostrar(n, i)
        mao.removeCallbacks(medir)
        amostras.clear()
        medir.run()
        contarInfo()
    }

    private fun contarInfo() {
        mao.removeCallbacks(sumirInfo)
        val tempo = app.ajustes.tempoInfo
        if (tempo > 0) mao.postDelayed(sumirInfo, tempo * 1_000L)
    }

    private fun mostrarLista() {
        if (fila.isEmpty()) return
        lista.mostrar(fila, pos)
        mostrarInfo()
        arrumarFaixa()
        if (toque && !simples()) pontos.visibility = View.VISIBLE
        mao.removeCallbacks(sumirLista)
        mao.postDelayed(sumirLista, SOME_LISTA)
    }

    /** O rodapé fica sempre no meio da tela, com ou sem a lista. */
    private fun arrumarFaixa() = faixa.margem(
        if (lista.visibility == View.VISIBLE) dp(ListaSimples.EMBAIXO) else 0,
        raiz.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels)

    private fun mostrarFaixa() {
        // Com a lista aberta o vídeo é a imagem pequena: nada vai por cima
        if (pilha.isNotEmpty()) return
        mostrarInfo()
        if (toque && !simples()) pontos.visibility = View.VISIBLE
        mao.removeCallbacks(sumirLista)
        mao.postDelayed(sumirLista, SOME_LISTA)
    }

    // ------------------------------------------------------------ controle remoto

    private fun ok(k: Int) = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_BUTTON_A

    /** Teclas que são do aparelho, não do app. */
    private fun doSistema(k: Int) = k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE ||
        k == KeyEvent.KEYCODE_POWER || k == KeyEvent.KEYCODE_HOME || k == KeyEvent.KEYCODE_TV_INPUT || k == KeyEvent.KEYCODE_BRIGHTNESS_UP || k == KeyEvent.KEYCODE_BRIGHTNESS_DOWN

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val k = e.keyCode
        if (doSistema(k)) return super.dispatchKeyEvent(e)
        // O OK que abriu o menu ainda está apertado: não pode clicar na primeira opção
        if (engolir && ok(k)) { if (e.action == KeyEvent.ACTION_UP) engolir = false; return true }
        if (pilha.isNotEmpty()) {
            if (k == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP) voltar(); return true }
            return super.dispatchKeyEvent(e)
        }
        val desceu = e.action == KeyEvent.ACTION_DOWN
        if (ok(k)) {
            if (desceu && e.repeatCount == 0) comecarSegurar(if (simples()) SEGURAR_MENU else SEGURAR_OPCOES)
            if (!desceu && pararSegurar()) { if (simples()) okSimples() else okCurto() }
            return true
        }
        if (simples() && k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (desceu && e.repeatCount == 0) direitaSimples(); return true }
        if (simples() && k == KeyEvent.KEYCODE_MENU) {
            // Botão ☰ do controle duas vezes: abre o menu direto
            if (desceu && e.repeatCount == 0) {
                val agora = SystemClock.uptimeMillis()
                if (agora - ultimoMenu < 1_500) { ultimoMenu = 0; soltarPontos(); menuPontos() } else ultimoMenu = agora
            }
            return true
        }
        if (simples() && desceu && pontosProntos) soltarPontos()
        if (desceu) when (k) {
            KeyEvent.KEYCODE_DPAD_UP -> if (podeAndar()) andar(-1) else if (!simples()) menuCanal()
            KeyEvent.KEYCODE_DPAD_DOWN -> if (podeAndar()) andar(1) else if (!simples()) abrirNavegador()
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> if (podeAndar()) andar(1)
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> if (podeAndar()) andar(-1)
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> if (podeAndar() && e.repeatCount == 0) digito(k - KeyEvent.KEYCODE_0)
            else -> if (!simples()) return teclaCompleto(e) || super.dispatchKeyEvent(e)
        } else if (k == KeyEvent.KEYCODE_BACK && !simples()) voltar()
        // No simplificado, esquerda, voltar, pausa e o resto não fazem nada
        return true
    }

    private fun podeAndar() = simples() || rep.atual == null || rep.aoVivo()

    private fun teclaCompleto(e: KeyEvent): Boolean {
        val vod = rep.atual != null && !rep.aoVivo()
        when (e.keyCode) {
            KeyEvent.KEYCODE_BACK -> Unit
            KeyEvent.KEYCODE_MENU -> menuCanal()
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> if (vod) pular(-10_000L * (1 + e.repeatCount / 10)) else abrirNavegador()
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if (vod) pular(10_000L * (1 + e.repeatCount / 10)) else menuCanal()
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> pausar()
            else -> return false
        }
        return true
    }

    // Modo simples: OK mostra a lista; direita três vezes chama os 3 pontinhos, e aí o OK abre o menu
    private var ultimaDireita = 0L
    private var direitas = 0
    private var ultimoMenu = 0L
    private var pontosProntos = false
    private val largarPontos = Runnable { soltarPontos() }

    private fun okSimples() {
        if (pontosProntos) { soltarPontos(); menuPontos(); return }
        if (lista.visibility == View.VISIBLE) { mao.removeCallbacks(sumirLista); sumirLista.run() } else mostrarLista()
    }

    private fun direitaSimples() {
        val agora = SystemClock.uptimeMillis()
        direitas = if (agora - ultimaDireita < 1_500) direitas + 1 else 1
        ultimaDireita = agora
        if (direitas < 3 || pontosProntos) return
        direitas = 0
        pontosProntos = true
        pontos.marcado = true
        pontos.visibility = View.VISIBLE
        mao.removeCallbacks(sumirLista)
        mao.postDelayed(largarPontos, 5_000)
    }

    private fun soltarPontos() {
        mao.removeCallbacks(largarPontos)
        pontosProntos = false
        pontos.marcado = false
        if (!toque) pontos.visibility = View.GONE
        mao.removeCallbacks(sumirLista)
        mao.postDelayed(sumirLista, 1_500)
    }

    private fun okCurto() { if (rep.atual != null && !rep.aoVivo()) pausar() else abrirNavegador() }

    private fun pausar() {
        if (rep.player.isPlaying) rep.player.pause() else rep.player.play()
        mostrarTempo()
    }

    private fun pular(ms: Long) {
        val p = rep.player
        val fim = p.duration.takeIf { it > 0 } ?: return
        p.seekTo((p.currentPosition + ms).coerceIn(0, fim))
        mostrarTempo()
    }

    private val sumirBarra = Runnable { barra.visibility = View.GONE }
    private fun mostrarTempo() {
        fun t(ms: Long) = (ms.coerceAtLeast(0) / 1000).let { "%d:%02d:%02d".format(it / 3600, it / 60 % 60, it % 60) }
        val p = rep.player
        barra.text = (if (p.playWhenReady) "" else "Pausado   ") + t(p.currentPosition) + " / " + t(p.duration)
        mostrarBarra(3_000)
    }

    private fun mostrarBarra(ms: Long) {
        barra.visibility = View.VISIBLE
        mao.removeCallbacks(sumirBarra)
        mao.postDelayed(sumirBarra, ms)
    }

    // Número digitado no controle
    private var digitado = ""
    private val confirmarNumero = Runnable {
        val n = digitado.toIntOrNull() ?: 0
        digitado = ""
        irPara(if (simples()) n - 1 else fila.indexOfFirst { it.temNumero(n) })
    }

    private fun digito(d: Int) {
        digitado = (digitado + d).takeLast(5)
        barra.text = digitado
        mostrarBarra(1_500)
        mao.removeCallbacks(confirmarNumero)
        mao.postDelayed(confirmarNumero, 1_500)
    }

    // ---- segurar OK (ou os pontinhos, no toque)

    private var segurandoDesde = 0L
    private var tempoSegurar = 0L
    private val girar = object : Runnable {
        override fun run() {
            val t = SystemClock.uptimeMillis() - segurandoDesde
            if (t >= tempoSegurar) {
                segurandoDesde = 0
                pontos.progresso = 0f
                engolir = tempoSegurar > 0 && !toque
                if (simples() || tempoSegurar == 0L) menuPontos() else menuCanal()
                return
            }
            if (simples() && t > 700) {
                pontos.visibility = View.VISIBLE
                pontos.progresso = t / tempoSegurar.toFloat()
                mao.removeCallbacks(sumirLista)
            }
            mao.postDelayed(this, 50)
        }
    }
    private var toque = false

    private fun comecarSegurar(tempo: Long) {
        segurandoDesde = SystemClock.uptimeMillis()
        tempoSegurar = tempo
        mao.removeCallbacks(girar)
        mao.post(girar)
    }

    /** @return verdadeiro se soltou antes de completar o tempo. */
    private fun pararSegurar(): Boolean {
        mao.removeCallbacks(girar)
        val antes = segurandoDesde > 0
        segurandoDesde = 0
        pontos.progresso = 0f
        if (!toque && !pontosProntos) pontos.visibility = View.GONE
        mao.removeCallbacks(sumirLista)
        mao.postDelayed(sumirLista, 1_500)
        return antes
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        // Os toques no canto são só para o menu: não abrem a lista nem fazem outra coisa
        if (e.actionMasked == MotionEvent.ACTION_DOWN) noCanto = noCantoDoMenu(e)
        if (noCanto) {
            if (e.actionMasked == MotionEvent.ACTION_UP && contarToqueNoCanto()) { toque = true; menuPontos(); toque = false }
            return true
        }
        toque = true
        return super.dispatchTouchEvent(e).also { if (e.actionMasked == MotionEvent.ACTION_UP) toque = false }
    }

    private var noCanto = false
    private var toquesNoCanto = 0
    private var ultimoToqueNoCanto = 0L

    private fun noCantoDoMenu(e: MotionEvent) = simples() && pilha.isEmpty() && pontos.visibility != View.VISIBLE &&
        e.x >= raiz.width - dp(110) && e.y <= dp(110)

    /** No modo simplificado, três toques no canto de cima à direita abrem o menu. */
    private fun contarToqueNoCanto(): Boolean {
        val agora = SystemClock.uptimeMillis()
        toquesNoCanto = if (agora - ultimoToqueNoCanto < 900) toquesNoCanto + 1 else 1
        ultimoToqueNoCanto = agora
        if (toquesNoCanto < 3) return false
        toquesNoCanto = 0
        return true
    }

    // ------------------------------------------------------------ janelas

    private fun abrir(v: View, lp: FrameLayout.LayoutParams) {
        mao.removeCallbacks(sumirLista)
        sumirLista.run()
        sumirInfo.run()
        focos += window.decorView.findFocus()
        (pilha.lastOrNull() as? ViewGroup)?.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        // Um menu aberto por outro toma o lugar dele, em vez de ficar por cima
        pilha.lastOrNull()?.takeIf { it is MenuView || it is Formulario || it is FormularioDvr }?.visibility = View.INVISIBLE
        raiz.isFocusable = false
        pilha += v
        mostrarAviso()
        // Fundo que segura o toque fora da janela; tocar fora fecha
        val fundo = FrameLayout(this).apply { isClickable = true; isFocusable = false; setOnClickListener { voltar() } }
        fundo.addView(v, lp)
        janelas.addView(fundo, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    fun fecharTopo() {
        if (pilha.isEmpty()) return
        janelas.removeViewAt(janelas.childCount - 1)
        val saiu = pilha.removeAt(pilha.size - 1)
        if (saiu is TelaVelocidade) { saiu.cancelar(); continuarVideo() }
        if (saiu is TelaCameras) { saiu.soltar(); continuarVideo() }
        if (saiu is Navegador) { previa(null); raiz.background = null; mao.post { if (pilha.isEmpty()) mostrarInfo() } }
        mostrarAviso()
        val foco = focos.removeAt(focos.size - 1)
        (pilha.lastOrNull() as? ViewGroup)?.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        pilha.lastOrNull()?.visibility = View.VISIBLE
        if (pilha.isEmpty()) { raiz.isFocusable = true; raiz.isFocusableInTouchMode = true; raiz.requestFocus(); if (app.ajustes.tempoInfo < 0) mostrarInfo() } else foco?.requestFocus()
    }

    fun fecharTudo() { while (pilha.isNotEmpty()) fecharTopo() }

    fun voltar() {
        val topo = pilha.lastOrNull()
        if (topo is Navegador && topo.voltar()) return
        if (topo != null && !(pilha.size == 1 && fonte == null)) { fecharTopo(); return }
        val agora = SystemClock.uptimeMillis()
        if (agora - ultimoVoltar < 2_000) { rep.parar(); finish() } else {
            ultimoVoltar = agora
            Toast.makeText(this, "Aperte Voltar de novo para sair", Toast.LENGTH_SHORT).show()
        }
    }

    fun abrirNavegador() {
        val f = fonte ?: return abrirFormulario(null)
        // A tela fica pronta na memória: voltar da tela cheia é na hora e no mesmo lugar
        val guardado = navegador?.takeIf { it.fonte.id == f.id }
        val n = guardado ?: Navegador(this, f).also { navegador = it }
        if (pilha.any { it === n }) return
        (n.parent as? ViewGroup)?.removeView(n)
        n.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        raiz.setBackgroundColor(0xFF16171C.toInt())
        abrir(n, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        n.estado()
        if (guardado != null) n.reaparecer()
    }

    /** Encolhe o vídeo para dentro de [alvo]; sem alvo, volta à tela toda. */
    fun previa(alvo: View?) {
        val lp = if (alvo == null) FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT) else {
            if (alvo.width == 0 || pilha.none { it is Navegador }) return
            val r = android.graphics.Rect(0, 0, alvo.width, alvo.height)
            raiz.offsetDescendantRectToMyCoords(alvo, r)
            FrameLayout.LayoutParams(r.width(), r.height(), Gravity.TOP or Gravity.START).apply { leftMargin = r.left; topMargin = r.top }
        }
        val at = palco.layoutParams as FrameLayout.LayoutParams
        if (at.width != lp.width || at.height != lp.height || at.leftMargin != lp.leftMargin || at.topMargin != lp.topMargin) palco.layoutParams = lp
        legendas.visibility = if (alvo == null) View.VISIBLE else View.GONE
    }

    fun avisoAtual() = avisoView.text.toString()

    private fun estadoDaPrevia() { pilha.forEach { (it as? Navegador)?.estado() } }

    private fun abrirFormulario(f: Fonte?) =
        abrir(Formulario(this, f), FrameLayout.LayoutParams(minOf(dp(560), resources.displayMetrics.widthPixels - dp(32)), WRAP_CONTENT, Gravity.CENTER).apply { setMargins(0, dp(12), 0, dp(12)) })

    fun abrirPainel() = abrir(Parear(this), FrameLayout.LayoutParams(minOf(dp(520), resources.displayMetrics.widthPixels - dp(32)), WRAP_CONTENT, Gravity.CENTER))

    fun abrirMenu(titulo: String?, ops: List<Opcao>, canto: Boolean = false, foco: Int = 0) {
        // O teclado da busca não pode ficar por cima do menu
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(window.decorView.windowToken, 0)
        val v = MenuView(this, titulo, ops)
        val lp = FrameLayout.LayoutParams(minOf(dp(420), resources.displayMetrics.widthPixels - dp(32)), WRAP_CONTENT, if (canto) Gravity.TOP or Gravity.END else Gravity.CENTER)
        lp.setMargins(dp(28), dp(if (canto) 28 else 16), dp(28), dp(16))
        abrir(v, lp)
        v.focar(foco)
    }

    /** Reabre o menu com os valores novos, mantendo a opção em foco. */
    private fun refazer(abrirDeNovo: (Int) -> Unit) {
        val i = (pilha.lastOrNull() as? MenuView)?.indiceFocado() ?: 0
        fecharTopo()
        abrirDeNovo(i)
    }

    fun menuPontos(foco: Int = 0) {
        val ops = ArrayList<Opcao>()
        ops += if (simples()) Opcao("Modo completo") { trocarModo(false) }
        else Opcao("Modo simples") { trocarModo(true) }
        ops += Opcao("Minhas listas", fonte?.nome.orEmpty()) { menuListas() }
        ops += Opcao("Áudio") { menuFaixas(C.TRACK_TYPE_AUDIO) }
        ops += Opcao("Legenda") { menuFaixas(C.TRACK_TYPE_TEXT) }
        ops += opcaoAdultos(::menuPontos)
        ops += Opcao("Ajustes") { menuAjustes() }
        ops += Opcao("Velocidade da internet", detalhe = "Medir agora") { abrirVelocidade() }
        ops += Opcao("Canais na lista", app.ajustes.filtro.nome, "Sem repetidos, só HD, Full HD ou 4K") { fecharTopo(); menuFiltro() }
        ops += Opcao("Minha região", Regiao.nome(app.ajustes.area), "Globo, Record e outras só do seu lugar") { fecharTopo(); menuRegiao() }
        ops += Opcao("Menu Câmeras", if (app.ajustes.menuCameras) "Ativado" else "Desativado", "Botão ao lado de Favoritos, no modo completo") {
            app.ajustes.menuCameras = !app.ajustes.menuCameras
            fecharTopo()
            navegador?.botaoCameras()
            menuPontos(POSICAO_FILTRO + 2)
        }
        ops += Opcao("Atualizar o app", novaVersao?.nome ?: BuildConfig.VERSION_NAME, if (novaVersao != null) "Versão nova disponível" else "Procurar versão nova") { abrirAtualizacao() }
        abrirMenu("Menu", ops, canto = true, foco = foco)
    }

    fun menuCameras() {
        val dvr = Dvr(this)
        if (!dvr.cadastrado) return abrirDvr()
        val ops = (1..dvr.cameras).map { n -> Opcao("Câmera $n") { abrirCamera(n) } } + Opcao("Configurar o DVR") { fecharTopo(); abrirDvr() }
        abrirMenu("Câmeras", ops)
    }

    private fun abrirDvr() = abrir(FormularioDvr(this) { fecharTopo(); menuCameras() },
        FrameLayout.LayoutParams(minOf(dp(560), resources.displayMetrics.widthPixels - dp(32)), WRAP_CONTENT, Gravity.CENTER).apply { setMargins(0, dp(12), 0, dp(12)) })

    /** O canal para enquanto a câmera está na tela. */
    private fun abrirCamera(n: Int) {
        fecharTopo()
        pausarVideo()
        abrir(TelaCameras(this, n), FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    /** O canal para enquanto mede, senão ele disputa a internet com o medidor. */
    private fun abrirVelocidade() {
        fecharTopo()
        pausarVideo()
        abrir(TelaVelocidade(this), FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun trocarModo(simplificado: Boolean) {
        app.ajustes.simplificado = simplificado
        fecharTudo()
        carregar(inicio = false)
        if (!simplificado) abrirNavegador() else mostrarFaixa()
    }

    private fun mudarQualidade() { rep.aplicarQualidade(); arrumarSaida(rep.player.videoSize.width) }

    // ---- saída em 4K ----

    @Suppress("DEPRECATION")
    private fun modos4k() = windowManager.defaultDisplay.supportedModes.filter { it.physicalWidth >= 3840 && it.physicalHeight >= 2160 }

    private fun saida4k() = if (modos4k().isNotEmpty()) "Abre na maior resolução do canal. Esta tela aceita 4K"
        else "Abre na maior resolução do canal. O aparelho informa que esta tela não é 4K"

    /**
     * Canal 4K com a saída do aparelho em 1080p sairia reduzido: pede para a TV passar para 4K, na velocidade
     * mais próxima da atual. Depois fica assim até sair do app, para a tela não piscar a cada troca de canal.
     */
    @Suppress("DEPRECATION")
    private fun arrumarSaida(largura: Int) {
        val at = window.attributes
        val id = when {
            app.ajustes.qualidade != 1 -> 0
            largura < 3200 -> return
            else -> {
                val m = windowManager.defaultDisplay.mode
                if (m.physicalWidth >= 3840) return
                modos4k().minByOrNull { kotlin.math.abs(it.refreshRate - m.refreshRate) }?.modeId ?: return
            }
        }
        if (at.preferredDisplayModeId != id) { at.preferredDisplayModeId = id; window.attributes = at }
    }

    private fun nomeQualidade() = when (app.ajustes.qualidade) { 0 -> "Automática"; 1 -> "4K"; else -> "Até ${app.ajustes.qualidade}p" }

    private fun nomeTempo(t: Int) = when (t) { 0 -> "Não mostrar"; -1 -> "Sempre"; else -> "$t segundos" }

    private fun menuAjustes(foco: Int = 0) {
        val aj = app.ajustes
        abrirMenu(
            "Ajustes",
            listOf(
                Opcao("Modo do app", if (aj.simplificado) "Simplificado" else "Completo", "O simplificado tem só a lista de canais") {
                    trocarModo(!aj.simplificado)
                },
                Opcao("Canais do simplificado", if (aj.soFavoritos) "Só favoritos" else "Todos", "Favorite no modo completo para montar uma lista curta") {
                    aj.soFavoritos = !aj.soFavoritos
                    carregar(inicio = false)
                    refazer(::menuAjustes)
                },
                Opcao("Informações do canal", nomeTempo(aj.tempoInfo), "Tempo do rodapé com resolução e velocidade") {
                    val t = listOf(3, 5, 10, 20, -1, 0)
                    aj.tempoInfo = t[(t.indexOf(aj.tempoInfo) + 1) % t.size]
                    refazer(::menuAjustes)
                },
                Opcao("Qualidade do vídeo", nomeQualidade(), if (aj.qualidade == 1) saida4k() else "Vale para canais com mais de uma qualidade") {
                    aj.qualidade = when (aj.qualidade) { 0 -> 1; 1 -> 1080; 1080 -> 720; else -> 0 }
                    mudarQualidade()
                    refazer(::menuAjustes)
                },
                Opcao("Abrir ao ligar a TV", if (!aj.abrirAoLigar) "Não" else if (Inicio.liberado(this)) "Sim" else "Falta liberar", "A TV já liga no Órion") {
                    if (aj.abrirAoLigar && !Inicio.liberado(this)) { pedirInicio(); return@Opcao }
                    aj.abrirAoLigar = !aj.abrirAoLigar
                    Inicio.arrumar(this)
                    refazer(::menuAjustes)
                    if (aj.abrirAoLigar && !Inicio.liberado(this)) pedirInicio()
                },
                opcaoAdultos(::menuAjustes),
                Opcao("Senha dos canais adultos", detalhe = "Trocar os 4 números") { trocarSenha() },
                Opcao("Atualizar sozinho", if (aj.atualizarSozinho) "Ligado" else "Desligado",
                    if (Atualizador.podeSozinho(this)) "Instala quando você sai do app" else if (android.os.Build.VERSION.SDK_INT < 31) "Este aparelho sempre pede confirmação" else "Começa depois da próxima atualização pelo menu") {
                    aj.atualizarSozinho = !aj.atualizarSozinho
                    if (!aj.atualizarSozinho) pronta = null
                    refazer(::menuAjustes)
                },
                Opcao("Atualizar o app", "Versão ${BuildConfig.VERSION_NAME}") { abrirAtualizacao() },
                Opcao("Sair do app") { rep.parar(); finish() },
            ),
            foco = foco,
        )
    }

    private fun pedirInicio() {
        val fire = Inicio.fireTv(this)
        abrirMenu("Falta uma liberação", listOfNotNull(
            Opcao("Abrir a tela de liberar", detalhe = "Procure o Órion e ligue a chave ao lado dele") {
                fecharTopo()
                if (!Inicio.pedir(this)) recado("Este aparelho não tem essa tela")
            }.takeIf { !fire },
            Opcao(if (fire) "A Fire TV só libera pelo computador" else "Se não achar a tela, use o computador",
                detalhe = "No Mac, abra a pasta 6 e clique duas vezes em liberar-tv.command") { fecharTopo() },
            Opcao("Desligar esta opção") { app.ajustes.abrirAoLigar = false; Inicio.arrumar(this); fecharTopo(); refazer(::menuAjustes) },
        ))
    }

    private fun menuListas() = fundo({ app.banco.fontes() }) { fs ->
        val tipos = listOf("M3U", "Xtream Codes", "Portal / MAC")
        abrirMenu("Minhas listas", fs.map { f -> Opcao(f.nome, if (f.id == fonte?.id) "Em uso" else "", tipos[f.tipo]) { menuLista(f) } } +
            listOfNotNull(
                Opcao("Receber do painel", app.painel.nome, "Envie a lista pelo celular ou computador") { abrirPainel() }.takeIf { app.painel.disponivel },
                Opcao("Adicionar lista") { abrirFormulario(null) },
            ))
    }

    private fun menuLista(f: Fonte) = abrirMenu(
        f.nome,
        listOf(
            Opcao("Usar esta lista") { usarFonte(f.id) },
            Opcao("Atualizar canais") {
                fecharTudo()
                aviso("Atualizando ${f.nome}…")
                fundo({ app.catalogo.atualizar(f) }, { aviso(null); recado(it) }) { n ->
                    aviso(null); recado("$n itens atualizados"); if (f.id == fonte?.id) carregar(inicio = false)
                }
            },
            Opcao("Editar") { abrirFormulario(f) },
            Opcao("Apagar") {
                abrirMenu("Apagar ${f.nome}?", listOf(
                    Opcao("Cancelar") { fecharTopo() },
                    Opcao("Apagar", detalhe = "Os favoritos dela também somem") {
                        fecharTudo()
                        rep.esquecer()
                        fundo({ app.banco.apagar(f.id) }) { carregar(inicio = true) }
                    },
                ))
            },
        ),
    )

    private fun menuCanal() {
        val i = rep.atual ?: return menuPontos()
        val formatos = listOf("Normal", "Preencher a tela", "Aproximar")
        abrirMenu(i.nome, listOfNotNull(
            Opcao(if (i.favorito) "Tirar dos favoritos" else "Favoritar") {
                val novo = marcar(fila.firstOrNull { it.chave == i.chave } ?: i, favorito = !i.favorito)
                marcado(novo); fecharTopo(); recado(if (novo.favorito) "Adicionado aos favoritos" else "Tirado dos favoritos")
            }.takeIf { !i.chave.startsWith("ep:") },
            Opcao("Áudio") { menuFaixas(C.TRACK_TYPE_AUDIO) },
            Opcao("Legenda") { menuFaixas(C.TRACK_TYPE_TEXT) },
            Opcao("Formato", formatos[formato]) {
                formato = (formato + 1) % 3
                quadro.resizeMode = intArrayOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_FILL, AspectRatioFrameLayout.RESIZE_MODE_ZOOM)[formato]
                fecharTopo(); recado("Formato: ${formatos[formato]}")
            },
            Opcao("Menu do app") { fecharTopo(); menuPontos() },
        ))
    }

    private var formato = 0

    private fun menuFaixas(tipo: Int) {
        val fs = rep.faixas(tipo)
        val audio = tipo == C.TRACK_TYPE_AUDIO
        val ops = ArrayList<Opcao>()
        if (!audio) ops += Opcao("Sem legenda", if (fs.none { it.first.isTrackSelected(it.second) }) "Em uso" else "") { rep.escolher(tipo, null); fecharTopo() }
        fs.forEachIndexed { n, f ->
            val fmt = f.first.getTrackFormat(f.second)
            val nome = fmt.label ?: fmt.language?.takeIf { it != "und" }?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale("pt", "BR")).replaceFirstChar(Char::uppercase) } ?: "Faixa ${n + 1}"
            ops += Opcao(nome, if (f.first.isTrackSelected(f.second)) "Em uso" else "") { rep.escolher(tipo, f); fecharTopo() }
        }
        if (ops.isEmpty()) ops += Opcao("Nenhum áudio disponível neste canal") { fecharTopo() }
        abrirMenu(if (audio) "Áudio" else "Legenda", ops)
    }

    fun recado(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    // ------------------------------------------------------------ atualização do app

    fun anotarVersao(v: Versao?) { novaVersao = v }
    fun pausarVideo() { rep.parar(); aviso(null) }
    fun continuarVideo() { if (!parado && !isFinishing) rep.retomar() }

    fun abrirAtualizacao(v: Versao? = null, comecar: Boolean = false) {
        if (pilha.lastOrNull() is TelaAtualizacao) fecharTopo()
        pronta = null
        abrir(TelaAtualizacao(this, v, comecar), FrameLayout.LayoutParams(minOf(dp(520), resources.displayMetrics.widthPixels - dp(32)), WRAP_CONTENT, Gravity.CENTER))
    }

    /** Só nos testes: abre a atualização apontando para o servidor de teste. */
    private fun testeVersao(i: android.content.Intent) { if (BuildConfig.DEBUG) i.getStringExtra("versao")?.let { Atualizador.url = it; mao.postDelayed({ abrirAtualizacao() }, 1_500) } }

    public override fun onResume() { super.onResume(); (pilha.lastOrNull() as? TelaAtualizacao)?.voltou() }

    /** Ao ligar, sem a pessoa pedir. */
    private fun procurarAtualizacao() {
        fundo({ Atualizador.procurar() }) { v ->
            novaVersao = v
            when {
                v == null || pilha.lastOrNull() is TelaAtualizacao -> Unit
                app.ajustes.atualizarSozinho && app.ajustes.versaoRecusada != v.codigo && Atualizador.podeSozinho(this) ->
                    if (pronta?.first != v) fundo({ Atualizador.baixar(this, v) }) { pronta = v to it }
                // No simplificado o aviso fica só dentro do menu, para não atrapalhar
                // Sem lista cadastrada não há como chegar ao menu, então avisa já na primeira tela
                (!simples() && pilha.isEmpty()) || (fonte == null && pilha.lastOrNull() is Formulario) -> abrirAtualizacao(v)
            }
        }
    }

    // ------------------------------------------------------------ avisos do reprodutor

    override fun aviso(texto: String?) {
        avisoView.text = texto.orEmpty()
        mostrarAviso()
        estadoDaPrevia()
    }

    /** O aviso do canal não aparece por trás de menus e janelas. */
    private fun mostrarAviso() { avisoView.visibility = if (avisoView.text.isEmpty() || pilha.isNotEmpty()) View.GONE else View.VISIBLE }

    override fun qualidade(texto: String) {
        // Canal que demora a abrir: o tempo só começa a contar quando a imagem chega
        if (texto.isNotEmpty() && faixa.visibility == View.VISIBLE) contarInfo()
        estadoDaPrevia()
    }
    override fun proporcao(largura: Int, altura: Int, pixel: Float) {
        quadro.setAspectRatio(largura * pixel / altura)
        arrumarSaida(largura)
    }
    override fun legenda(c: CueGroup) = legendas.setCues(c.cues)
    override fun tocando(sim: Boolean) = Unit
    override fun imagem(sim: Boolean) { cortina.visibility = if (sim) View.GONE else View.VISIBLE }
}
