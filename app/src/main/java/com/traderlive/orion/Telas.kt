package com.traderlive.orion

import android.content.res.Configuration
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Modo completo: categorias, canais e a imagem do canal ao lado. O vídeo é o mesmo da tela cheia, só
 * encolhido dentro de um espaço vazio desta tela, por isso ir e voltar não reabre o canal.
 */
@SuppressLint("ViewConstructor")
class Navegador(private val m: MainActivity, val fonte: Fonte) : LinearLayout(m) {
    private class Cat(val nome: String, val valor: String?, val total: Int?, val acao: Int = 0, val fav: Boolean = false)
    private val ABRIR_VOD = 1
    private val VOLTAR = 2

    private var tipo = CANAL
    private var cat: Cat? = null
    private var serie: Item? = null
    private var pedido = 0
    private var filmes = 0
    private val prefixo = Regex("""^\s*(canais|filmes|s[eé]ries)\s*[|:]\s*""", RegexOption.IGNORE_CASE)
    private var series = 0
    private val vazio = m.texto(tam = 15f, cor = Cor.SUAVE).apply { gravity = Gravity.CENTER }
    private val favoritos = m.botao("★  Favoritos") { verFavoritos() }
    private val cameras = m.botao("Câmeras") { m.menuCameras() }
    private val menu = m.botao("Menu") { m.menuPontos() }

    /** Com a letra do aparelho aumentada (comum em tablet), as linhas crescem para caber dois andares. */
    private val escala = m.resources.configuration.fontScale
    private val alturaGrupo = if (escala <= 1f) 40 else (42 * escala).toInt() + 5
    private val alturaCanal = if (escala <= 1f) 46 else (44 * escala).toInt() + 5

    private val cats = Linhas<Cat>(alturaGrupo, { LinhaView(it, false).apply { nome.textSize = 17f; nome.ateDuasLinhas() } }, { v, c, _ ->
        (v as LinhaView).apply {
            nome.text = c.nome
            detalhe.text = c.total?.toString().orEmpty()
            marcar(c === cat)
            cores(isFocused)
            aoFocar = { f -> if (f && !isInTouchMode && c.acao == 0) abrirCategoria(c, 120) }
        }
    }, { c, _ ->
        when (c.acao) {
            ABRIR_VOD -> abrirVod()
            VOLTAR -> trocarTipo(CANAL)
            else -> { abrirCategoria(c, 0); itensView.focar(0) }
        }
    })

    private val itens = Linhas<Item>(alturaCanal, {
        // Sem o número do canal: sobra lugar para o nome maior
        LinhaView(it, true).apply { numero.visibility = View.GONE; nome.textSize = 18f; nome.ateDuasLinhas() }
    }, { v, i, _ ->
        (v as LinhaView).apply {
            numero.text = i.num.toString()
            logo.mostrar(i)
            nome.text = i.nome
            detalhe.text = listOfNotNull("★".takeIf { i.favorito }, "18+".takeIf { i.adulto }).joinToString("  ")
            marcar(tocando(i))
            cores(isFocused)
            aoFocar = { f -> if (f && !isInTouchMode) verAoParar(i) }
        }
    }, { i, _ -> abrirItem(i) }, { i, p -> opcoes(i, p) })

    private val catsView = ListaView(m).apply { adapter = cats; passo = dp(alturaGrupo) + dp(2) }
    private val itensView = ListaView(m).apply { adapter = itens; passo = dp(alturaCanal) + dp(2) }

    /** Espaço vazio onde o vídeo aparece, sempre em 16:9. */
    private val janelaVideo = object : View(m) {
        override fun onMeasure(w: Int, h: Int) = MeasureSpec.getSize(w).let { setMeasuredDimension(it, it * 9 / 16) }
    }
    private val nomeCanal = m.texto(tam = 20f, forte = true).umaLinha().apply { gravity = Gravity.CENTER_HORIZONTAL }
    private val dadosCanal = m.texto(tam = 14f, cor = Cor.SUAVE).apply { gravity = Gravity.CENTER_HORIZONTAL }

    private val corpo = LinearLayout(m)
    private val listas = LinearLayout(m)
    private val lado = coluna(m)

    init {
        orientation = VERTICAL
        isClickable = true
        val topo = linha(m).apply { setPadding(dp(18), dp(10), dp(18), dp(8)) }
        topo.addView(favoritos, lp(WRAP_CONTENT, dp(40)))
        topo.addView(cameras, lp(WRAP_CONTENT, dp(40), esq = dp(10)))
        botaoCameras()
        topo.addView(View(m), lp(0, 1, 1f))
        topo.addView(menu, lp(WRAP_CONTENT, dp(40)))
        addView(topo, lp(MATCH_PARENT))

        lado.addView(janelaVideo, lp(MATCH_PARENT, WRAP_CONTENT))
        lado.addView(nomeCanal, lp(MATCH_PARENT, topo = dp(12)))
        lado.addView(dadosCanal, lp(MATCH_PARENT, topo = dp(4)))
        corpo.setPadding(dp(18), 0, dp(18), 0)
        listas.addView(catsView)
        val meio = FrameLayout(m)
        meio.addView(vazio, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))
        meio.addView(itensView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.TOP))
        listas.addView(meio)
        arrumar(resources.configuration.orientation)
        addView(corpo, lp(MATCH_PARENT, 0, 1f))

        janelaVideo.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> avisarPrevia() }
        janelaVideo.isFocusable = false
        janelaVideo.setOnClickListener { if (m.rep.atual != null) m.fecharTudo() }
        trocarTipo(CANAL)
    }

    private var sentido = Configuration.ORIENTATION_UNDEFINED

    /** Deitada (TV e tablet de lado): listas à esquerda, imagem à direita. Em pé: imagem em cima. */
    private fun arrumar(novo: Int) {
        if (novo == sentido) return
        sentido = novo
        val deitada = novo != Configuration.ORIENTATION_PORTRAIT
        val meio = listas.getChildAt(1)
        if (deitada) {
            catsView.layoutParams = lp(dp(200), WRAP_CONTENT)
            meio.layoutParams = lp(0, MATCH_PARENT, 1f, esq = dp(12))
        } else {
            // Em pé as duas listas dividem a largura
            catsView.layoutParams = lp(0, WRAP_CONTENT, 2f)
            meio.layoutParams = lp(0, MATCH_PARENT, 3f, esq = dp(12))
        }
        corpo.removeAllViews()
        corpo.orientation = if (deitada) HORIZONTAL else VERTICAL
        // A imagem fica no meio do lado direito; a folga embaixo compensa a barra de cima
        lado.gravity = if (deitada) Gravity.CENTER_VERTICAL else Gravity.TOP
        lado.setPadding(0, 0, 0, if (deitada) dp(48) else 0)
        // Sempre duas linhas de altura, para a imagem não pular quando aparece um aviso
        dadosCanal.minLines = if (deitada) 2 else 1
        if (deitada) {
            corpo.addView(listas, lp(0, MATCH_PARENT, 1.08f))
            corpo.addView(lado, lp(0, MATCH_PARENT, 1f, esq = dp(12)))
        } else {
            corpo.addView(lado, lp(MATCH_PARENT, WRAP_CONTENT))
            corpo.addView(listas, lp(MATCH_PARENT, 0, 1f, topo = dp(10)))
        }
    }

    /** Girou o tablet: a tela se rearruma sem perder o lugar. */
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        arrumar(c.orientation)
        post { avisarPrevia() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Pode ter girado enquanto a tela estava guardada
        arrumar(resources.configuration.orientation)
    }

    fun avisarPrevia() { post { if (isAttachedToWindow) m.previa(janelaVideo) } }

    private fun tocando(i: Item) = i.fonte == m.rep.atual?.fonte && i.tem(m.rep.atual?.chave)

    /** Nome, resolução e avisos do canal que está na imagem. */
    fun estado() {
        val i = m.rep.atual
        nomeCanal.text = i?.nome.orEmpty()
        dadosCanal.text = if (i == null) "" else m.avisoAtual().ifEmpty {
            listOfNotNull(i.num.takeIf { i.tipo == CANAL && it > 0 }?.toString(), m.rep.detalhes().ifEmpty { "Carregando…" }).joinToString("  ·  ")
        }
    }

    private fun remarcar() {
        if (itens.itemCount > 0) itens.notifyItemRangeChanged(0, itens.itemCount, 0)
        estado()
    }

    /** Voltou da tela cheia: a mesma tela, no canal que está passando. */
    fun reaparecer() {
        remarcar()
        avisarPrevia()
        val p = itens.dados.indexOfFirst { tocando(it) }
        when {
            p >= 0 -> itensView.focar(p)
            itens.dados.isNotEmpty() -> itensView.focar(0)
            else -> focarCategoria()
        }
    }

    private fun focarCategoria() = catsView.focar(cats.dados.indexOf(cat).coerceAtLeast(0))

    private fun trocarTipo(t: Int) {
        tipo = t
        serie = null
        val n = ++pedido
        val b = m.app.banco
        val sem = !m.app.ajustes.mostrarAdultos
        m.fundo({
            // Sem repetidos, os números ao lado das categorias contam o que vai aparecer
            val juntos = m.filtrando() && t == CANAL
            var total = -1
            val l = b.categorias(fonte.id, t, sem).let { cs ->
                if (!juntos) cs else {
                    val todos = b.itens(fonte.id, t, semAdultos = sem)
                    total = m.juntar(todos).size
                    val por = todos.groupBy { it.categoria }
                    cs.map { it.first to (por[it.first]?.let { g -> m.juntar(g).size } ?: it.second) }.filter { it.second > 0 }
                }
            }
            val vod = if (t == CANAL) b.categorias(fonte.id, FILME, sem).sumOf { it.second } to b.categorias(fonte.id, SERIE, sem).sumOf { it.second } else null
            Triple(l, vod, total)
        }) { (l, vod, total) ->
            if (tipo != t || n != pedido) return@fundo
            if (vod != null) { filmes = vod.first; series = vod.second }
            val todos = Cat("Todos", null, if (total >= 0) total else l.sumOf { it.second })
            val lista = ArrayList<Cat>()
            if (t != CANAL) lista += Cat("‹  Canais", null, null, VOLTAR)
            lista += todos
            l.forEach { lista += Cat(semPrefixo(it.first), it.first, it.second) }
            if (t == CANAL && filmes + series > 0) lista += Cat(nomeVod(), null, filmes + series, ABRIR_VOD)
            cats.dados = lista
            val atual = m.rep.atual?.takeIf { it.tipo == t && it.fonte == fonte.id }
            cat = lista.firstOrNull { it.valor != null && it.valor == atual?.categoria } ?: todos
            catsView.scrollToPosition(lista.indexOf(cat))
            marcarFavoritos()
            carregar(0, focarAtual = true)
        }
    }

    /** "Canais | Globo" vira "Globo": o começo repetido só ocupava lugar. */
    private fun semPrefixo(n: String) = prefixo.replace(n, "").trim().ifEmpty { n }

    private fun nomeVod() = if (series == 0) "Filmes" else if (filmes == 0) "Séries" else "Filmes e séries"

    private fun abrirVod() {
        if (filmes == 0 || series == 0) return trocarTipo(if (filmes > 0) FILME else SERIE)
        m.abrirMenu(nomeVod(), listOf(
            Opcao("Filmes", filmes.toString()) { m.fecharTopo(); trocarTipo(FILME) },
            Opcao("Séries", series.toString()) { m.fecharTopo(); trocarTipo(SERIE) },
        ))
    }

    private fun verFavoritos() {
        if (tipo != CANAL) { tipo = CANAL; trocarTipo(CANAL); post { postDelayed({ verFavoritos() }, 150) }; return }
        abrirCategoria(Cat("Favoritos", null, null, fav = true), 0, focar = true)
    }

    private fun marcarFavoritos() {
        val r = dp(9).toFloat()
        favoritos.background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), caixa(Cor.AZUL, r, Color.WHITE, dp(2)))
            addState(intArrayOf(), caixa(if (cat?.fav == true) 0x52FFFFFF else 0x1FFFFFFF, r))
        }
    }

    private fun abrirCategoria(c: Cat, espera: Long, focar: Boolean = false) {
        if (c === cat && serie == null && !focar) return
        val antes = cats.dados.indexOf(cat)
        cat = c
        serie = null
        catsView.post {
            if (antes >= 0) cats.notifyItemChanged(antes, 0)
            cats.dados.indexOf(c).let { if (it >= 0) cats.notifyItemChanged(it, 0) }
        }
        marcarFavoritos()
        carregar(espera, focarItens = focar)
    }

    private fun carregar(espera: Long, focarAtual: Boolean = false, focarItens: Boolean = false) {
        val n = ++pedido
        val c = cat
        postDelayed({
            if (n != pedido) return@postDelayed
            val b = m.app.banco
            val t = tipo
            val sem = !m.app.ajustes.mostrarAdultos
            m.fundo({ m.juntar(b.itens(fonte.id, t, c?.valor, soFavoritos = c?.fav == true, semAdultos = sem)) }) { l ->
                if (n != pedido) return@fundo
                // Quem já passou para os canais enquanto a lista carregava continua neles
                val estavaNosCanais = itensView.hasFocus()
                itens.dados = l
                vazio.text = when {
                    l.isNotEmpty() -> ""
                    c?.fav == true -> "Segure OK em um canal para favoritar"
                    t == CANAL -> "Nenhum canal nesta lista"
                    else -> "Esta lista não tem ${if (t == FILME) "filmes" else "séries"}"
                }
                itensView.scrollToPosition(0)
                estado()
                val i = l.indexOfFirst { tocando(it) }
                if (focarItens && l.isNotEmpty()) itensView.focar(0)
                if (focarAtual || estavaNosCanais) { if (l.isEmpty()) focarCategoria() else itensView.focar(i.coerceAtLeast(0)) }
            }
        }, espera)
    }

    /** Mudou o que pode aparecer (canais adultos): lê tudo de novo. */
    fun recarregar() = trocarTipo(tipo)

    fun botaoCameras() { cameras.visibility = if (m.app.ajustes.menuCameras) VISIBLE else GONE }

    private fun abrirItem(i: Item) { if (i.adulto) m.comSenha { abrirLiberado(i) } else abrirLiberado(i) }

    /**
     * Parou em um canal com as setas: abre na imagem ao lado. A espera evita abrir todos os canais do
     * caminho. Adulto só abre com OK.
     */
    private var porAbrir: Runnable? = null
    private fun verAoParar(i: Item) {
        porAbrir?.let { removeCallbacks(it) }
        if (i.tipo != CANAL || i.adulto) return
        val r = Runnable {
            val marcado = itens.dados.getOrNull(itensView.posicaoFocada())
            if (!isAttachedToWindow || !m.naFrente || marcado?.chave != i.chave || tocando(i)) return@Runnable
            m.tocar(i, itens.dados)
            remarcar()
        }
        porAbrir = r
        postDelayed(r, 500)
    }

    /**
     * No controle, OK joga o canal na tela inteira. No toque, o primeiro passa o canal na imagem ao lado e
     * o segundo abre em tela cheia.
     */
    private fun abrirLiberado(i: Item) {
        if (i.tipo == SERIE && i.chave.startsWith("series:")) {
            vazio.text = "Carregando episódios…"
            itens.dados = emptyList()
            val n = ++pedido
            m.fundo({ m.app.catalogo.episodios(i) }, { if (n == pedido) vazio.text = it }) { eps ->
                if (n != pedido) return@fundo
                serie = i
                itens.dados = eps
                vazio.text = if (eps.isEmpty()) "Nenhum episódio encontrado" else ""
                itensView.focar(0)
            }
            return
        }
        val jaEsta = tocando(i)
        if (!jaEsta) m.tocar(i, itens.dados)
        if (jaEsta || i.tipo != CANAL || !isInTouchMode) m.fecharTudo() else remarcar()
    }

    private fun opcoes(i: Item, pos: Int) {
        if (serie != null) return
        fun trocar(novo: Item) {
            val some = (novo.adulto && !m.app.ajustes.mostrarAdultos) || (cat?.fav == true && !novo.favorito)
            itens.dados = itens.dados.toMutableList().also { if (some) it.removeAt(pos) else it[pos] = novo }
            m.marcado(novo)
            m.fecharTopo()
            if (itens.dados.isNotEmpty()) itensView.focar(minOf(pos, itens.dados.size - 1)) else focarCategoria()
        }
        m.abrirMenu(
            i.nome,
            listOf(
                Opcao(if (i.favorito) "Tirar dos favoritos" else "Favoritar") { trocar(m.marcar(i, favorito = !i.favorito)) },
                Opcao(
                    if (i.adulto) "Não é canal adulto" else "Marcar como adulto",
                    detalhe = if (i.adulto) "Deixa de pedir senha" else if (m.app.ajustes.mostrarAdultos) "Passa a pedir senha" else "Some das listas",
                ) { if (i.adulto) m.comSenha { trocar(m.marcar(i, adulto = false)) } else trocar(m.marcar(i, adulto = true)) },
            ),
        )
    }

    /** Esquerda e direita trocam de coluna, sempre para o mesmo lugar. */
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val k = e.keyCode
        val desceu = e.action == KeyEvent.ACTION_DOWN
        fun ir(acao: () -> Unit): Boolean { if (desceu) acao(); return true }
        return when {
            itensView.hasFocus() && k == KeyEvent.KEYCODE_DPAD_LEFT -> ir { focarCategoria() }
            itensView.hasFocus() && k == KeyEvent.KEYCODE_DPAD_RIGHT -> true
            catsView.hasFocus() && k == KeyEvent.KEYCODE_DPAD_RIGHT ->
                ir { if (itens.itemCount > 0) itensView.focar(itens.dados.indexOfFirst { tocando(it) }.coerceAtLeast(0)) }
            catsView.hasFocus() && k == KeyEvent.KEYCODE_DPAD_LEFT -> true
            (favoritos.isFocused || cameras.isFocused) && k == KeyEvent.KEYCODE_DPAD_DOWN -> ir { focarCategoria() }
            menu.isFocused && k == KeyEvent.KEYCODE_DPAD_DOWN -> ir { if (itens.itemCount > 0) itensView.focar(0) else focarCategoria() }
            else -> super.dispatchKeyEvent(e)
        }
    }

    /** Voltar: sai dos episódios ou dos filmes antes de ir para a tela cheia. */
    fun voltar(): Boolean {
        if (serie != null) { serie = null; carregar(0, focarAtual = true); return true }
        if (tipo != CANAL) { trocarTipo(CANAL); return true }
        return false
    }
}

/** Janela para cadastrar ou editar uma lista. */
@SuppressLint("ViewConstructor")
class Formulario(private val m: MainActivity, private val antiga: Fonte?) : FrameLayout(m) {
    private var tipo = antiga?.tipo ?: XTREAM
    private val nome = m.campo("Ex.: Casa", valor = antiga?.nome.orEmpty())
    private val url = m.campo("", valor = antiga?.url.orEmpty())
    private val usuario = m.campo("Seu usuário", valor = antiga?.usuario.orEmpty())
    private val senha = m.campo("Sua senha", senha = true, valor = antiga?.senha.orEmpty())
    private val mac = m.campo("00:1A:79:00:00:00", valor = antiga?.mac.orEmpty())
    private val rotUrl = rotulo("")
    private val rotUsuario = rotulo("Usuário")
    private val rotSenha = rotulo("Senha")
    private val rotMac = rotulo("MAC cadastrado no seu provedor")
    private val estado = m.texto(tam = 14f, cor = Cor.SUAVE)
    private val salvar = m.botao("Salvar e abrir", principal = true) { salvar() }
    private val abas = listOf("M3U / M3U8", "Xtream Codes", "Portal / MAC").mapIndexed { i, t -> m.botao(t) { mostrar(i) } }
    private var ocupado = false

    init {
        val j = m.janela()
        j.addView(m.barraTitulo(if (antiga == null) "Nova lista" else "Editar lista"), lp(MATCH_PARENT, dp(44)))
        val c = coluna(m).apply { setPadding(dp(20), dp(4), dp(20), dp(18)) }
        val seg = linha(m)
        abas.forEachIndexed { i, b -> seg.addView(b.apply { setPadding(dp(4), 0, dp(4), 0) }, lp(0, dp(40), 1f, esq = if (i == 0) 0 else dp(8))) }
        c.addView(seg, lp(MATCH_PARENT))
        fun par(r: TextView, v: View) { c.addView(r, lp(topo = dp(9))); c.addView(v, lp(MATCH_PARENT, topo = dp(5))) }
        par(rotulo("Nome"), nome)
        par(rotUrl, url)
        par(rotUsuario, usuario)
        par(rotSenha, senha)
        par(rotMac, mac)
        c.addView(salvar, lp(MATCH_PARENT, dp(44), topo = dp(16)))
        if (antiga == null && m.app.painel.disponivel) c.addView(m.botao("Receber do painel") { m.abrirPainel() }, lp(MATCH_PARENT, dp(44), topo = dp(8)))
        c.addView(estado, lp(MATCH_PARENT, topo = dp(10)))
        j.addView(ScrollView(m).apply { addView(c); isFocusable = false }, lp(MATCH_PARENT))
        addView(j, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        mostrar(tipo)
        url.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            // Só na hora de colar: digitando letra por letra, espera o Salvar
            override fun afterTextChanged(e: android.text.Editable) { if (e.length - tamanho > 8) reconhecer(e.toString()); tamanho = e.length }
        })
        post { abas[tipo].requestFocus() }
    }

    private var tamanho = 0

    /** Link completo colado em qualquer aba: escolhe o tipo e preenche os campos. */
    private fun reconhecer(t: String) {
        val f = Link.ler(t) ?: return
        if (f.tipo == tipo && f.url == t.trim()) return
        mostrar(f.tipo)
        if (f.tipo == XTREAM) { usuario.setText(f.usuario); senha.setText(f.senha) }
        tamanho = Int.MAX_VALUE / 2
        url.setText(f.url)
        estado.setTextColor(Cor.SUAVE)
        estado.text = if (f.tipo == XTREAM) "Link reconhecido. Preenchi o servidor, o usuário e a senha." else "Link reconhecido."
    }

    private fun rotulo(t: String) = m.texto(t, 13f, Cor.SUAVE)

    private fun mostrar(t: Int) {
        tipo = t
        abas.forEachIndexed { i, b ->
            b.background = android.graphics.drawable.StateListDrawable().apply {
                val r = dp(7).toFloat()
                addState(intArrayOf(android.R.attr.state_focused), caixa(if (i == t) Cor.AZUL else Cor.CONTROLE, r, Color.WHITE, dp(2)))
                addState(intArrayOf(), caixa(if (i == t) Cor.AZUL else Cor.CONTROLE, r))
            }
        }
        rotUrl.text = when (t) { M3U -> "Link da lista"; XTREAM -> "Servidor, ou cole aqui o link completo"; else -> "Endereço do portal" }
        url.hint = when (t) { M3U -> "http://exemplo.com/lista.m3u"; XTREAM -> "http://exemplo.com:8080"; else -> "http://exemplo.com/c/" }
        for (v in listOf(usuario, senha, rotUsuario, rotSenha)) v.visibility = if (t == XTREAM) VISIBLE else GONE
        for (v in listOf(mac, rotMac)) v.visibility = if (t == PORTAL) VISIBLE else GONE
    }

    private fun erro(t: String) { estado.setTextColor(0xFFFF8A80.toInt()); estado.text = t }

    private fun salvar() {
        if (ocupado) return
        if (usuario.text.isEmpty() || tipo != XTREAM) reconhecer(url.text.toString())
        val f = Fonte(
            antiga?.id ?: 0, nome.text.toString().trim().ifEmpty { "Minha lista" }, tipo, url.text.toString().trim(),
            usuario.text.toString().trim(), senha.text.toString().trim(), mac.text.toString().trim().uppercase(),
        )
        when {
            f.url.isEmpty() -> return erro("Falta o endereço.")
            tipo == XTREAM && (f.usuario.isEmpty() || f.senha.isEmpty()) -> return erro("Faltam o usuário e a senha.")
            tipo == PORTAL && !Portal.macValido(f.mac) -> return erro("O MAC precisa ter este formato: 00:1A:79:00:00:00")
        }
        ocupado = true
        salvar.text = "Carregando a lista…"
        estado.setTextColor(Cor.SUAVE)
        estado.text = "Listas grandes podem levar alguns minutos na primeira vez."
        val b = m.app.banco
        m.fundo({
            val id = b.salvar(f)
            try {
                m.app.catalogo.atualizar(f.copy(id = id))
            } catch (e: Exception) {
                // Não deixa para trás um cadastro que não funciona
                if (antiga == null) b.apagar(id) else b.salvar(antiga)
                throw e
            }
            id
        }, { ocupado = false; salvar.text = "Salvar e abrir"; erro(it) }) { m.usarFonte(it) }
    }
}
