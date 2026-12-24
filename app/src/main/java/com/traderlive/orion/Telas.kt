package com.traderlive.orion

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Janela do modo completo: categorias à esquerda, canais à direita. */
@SuppressLint("ViewConstructor")
class Navegador(private val m: MainActivity, private val fonte: Fonte) : FrameLayout(m) {
    private class Cat(val nome: String, val valor: String?, val fav: Boolean, val total: Int?)

    private var tipo = CANAL
    private var cat: Cat? = null
    private var serie: Item? = null
    private var pedido = 0
    private val abas = listOf("Canais", "Filmes", "Séries").mapIndexed { i, t -> m.botao(t) { trocarTipo(i) } }
    private val busca = m.campo("Buscar")
    private val vazio = m.texto(tam = 16f, cor = Cor.SUAVE).apply { gravity = Gravity.CENTER }

    private val cats = Linhas<Cat>(40, { LinhaView(it, false) }, { v, c, _ ->
        (v as LinhaView).apply {
            nome.text = c.nome
            detalhe.text = c.total?.toString().orEmpty()
            marcar(c === cat)
            cores(isFocused)
            aoFocar = { f -> if (f && !isInTouchMode) abrirCategoria(c, 250) }
        }
    }, { c, _ -> abrirCategoria(c, 0); itensView.focar(0) })

    private val itens = Linhas<Item>(42, { LinhaView(it, true) }, { v, i, _ ->
        (v as LinhaView).apply {
            numero.text = i.num.toString()
            logo.mostrar(i)
            nome.text = i.nome
            detalhe.text = listOfNotNull("Favorito".takeIf { i.favorito }, "18+".takeIf { i.adulto }).joinToString("  ")
            marcar(i.chave == m.rep.atual?.chave && i.fonte == m.rep.atual?.fonte)
            cores(isFocused)
        }
    }, { i, _ -> abrirItem(i) }, { i, p -> opcoes(i, p) })

    private val catsView = ListaView(m).apply { adapter = cats }
    private val itensView = ListaView(m).apply { adapter = itens }

    init {
        val j = m.janela()
        val topo = linha(m)
        topo.addView(m.barraTitulo(fonte.nome) { m.fecharTopo() }, lp(0, dp(56), 1f))
        val seg = linha(m).apply { background = caixa(0x14FFFFFF, dp(8).toFloat()) }
        abas.forEach { seg.addView(it, lp(WRAP_CONTENT, dp(36))) }
        topo.addView(seg, lp())
        topo.addView(busca, lp(dp(150), dp(38), esq = dp(10)))
        topo.addView(m.botao("Menu") { m.menuPontos() }, lp(WRAP_CONTENT, dp(38), esq = dp(10)).apply { rightMargin = dp(12) })
        j.addView(topo, lp(MATCH_PARENT, dp(56)))
        j.addView(View(m).apply { setBackgroundColor(Cor.LINHA) }, lp(MATCH_PARENT, 1))

        val corpo = LinearLayout(m)
        catsView.background = caixa(Cor.LATERAL, 0f).apply { dp(13).toFloat().let { cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, it, it) } }
        catsView.setPadding(dp(8), dp(8), dp(8), dp(8))
        itensView.setPadding(dp(8), dp(8), dp(8), dp(8))
        corpo.addView(catsView, lp(dp(230), MATCH_PARENT))
        val direita = FrameLayout(m)
        direita.addView(vazio, LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))
        direita.addView(itensView, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        corpo.addView(direita, lp(0, MATCH_PARENT, 1f))
        j.addView(corpo, lp(MATCH_PARENT, 0, 1f))
        addView(j, LayoutParams(MATCH_PARENT, MATCH_PARENT))

        busca.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { serie = null; carregar(300) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        })
        trocarTipo(CANAL)
    }

    private fun trocarTipo(t: Int) {
        tipo = t
        serie = null
        abas.forEachIndexed { i, b ->
            b.background = android.graphics.drawable.StateListDrawable().apply {
                val r = dp(7).toFloat()
                addState(intArrayOf(android.R.attr.state_focused), caixa(Cor.AZUL, r, Color.WHITE, dp(2)))
                addState(intArrayOf(), caixa(if (i == t) 0x40FFFFFF else Color.TRANSPARENT, r))
            }
            b.typeface = if (i == t) Letra.forte else Letra.normal
        }
        val b = m.app.banco
        val sem = !m.app.ajustes.mostrarAdultos
        m.fundo({ b.categorias(fonte.id, t, sem) }) { l ->
            if (tipo != t) return@fundo
            cats.dados = listOf(Cat("Todos", null, false, l.sumOf { it.second }), Cat("Favoritos", null, true, null)) +
                l.map { Cat(it.first, it.first, false, it.second) }
            val tocando = m.rep.atual?.takeIf { it.tipo == t && it.fonte == fonte.id }
            cat = cats.dados.firstOrNull { it.valor != null && it.valor == tocando?.categoria } ?: cats.dados[0]
            cats.notifyItemRangeChanged(0, cats.itemCount)
            catsView.scrollToPosition(cats.dados.indexOf(cat))
            carregar(0, focarAtual = !busca.isFocused && abas.none { it.isFocused })
        }
    }

    private fun abrirCategoria(c: Cat, espera: Long) {
        if (c === cat && serie == null) return
        val antes = cats.dados.indexOf(cat)
        cat = c
        serie = null
        catsView.post { cats.notifyItemChanged(antes, 0); cats.notifyItemChanged(cats.dados.indexOf(c), 0) }
        if (busca.text.isNotEmpty()) busca.setText("")
        carregar(espera)
    }

    private fun carregar(espera: Long, focarAtual: Boolean = false) {
        val n = ++pedido
        val c = cat
        postDelayed({
            if (n != pedido) return@postDelayed
            val q = busca.text.toString()
            val b = m.app.banco
            val t = tipo
            val sem = !m.app.ajustes.mostrarAdultos
            m.fundo({
                if (q.isNotBlank()) b.itens(fonte.id, t, semAdultos = sem, busca = q)
                else b.itens(fonte.id, t, c?.valor, soFavoritos = c?.fav == true, semAdultos = sem)
            }) { l ->
                if (n != pedido) return@fundo
                itens.dados = l
                vazio.text = when {
                    l.isNotEmpty() -> ""
                    q.isNotBlank() -> "Nada encontrado para “$q”"
                    c?.fav == true -> "Segure OK em um canal para favoritar"
                    t == CANAL -> "Nenhum canal nesta lista"
                    else -> "Esta lista não tem ${if (t == FILME) "filmes" else "séries"}"
                }
                itensView.scrollToPosition(0)
                if (focarAtual) {
                    val i = l.indexOfFirst { it.chave == m.rep.atual?.chave }
                    if (l.isEmpty()) catsView.focar(0) else itensView.focar(i.coerceAtLeast(0))
                }
            }
        }, espera)
    }

    /** Mudou o que pode aparecer (canais adultos): lê tudo de novo. */
    fun recarregar() = trocarTipo(tipo)

    private fun abrirItem(i: Item) { if (i.adulto) m.comSenha { abrirLiberado(i) } else abrirLiberado(i) }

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
        m.tocar(i, itens.dados)
        m.fecharTudo()
    }

    private fun opcoes(i: Item, pos: Int) {
        if (serie != null) return
        fun trocar(novo: Item) {
            val some = novo.adulto && !m.app.ajustes.mostrarAdultos
            itens.dados = itens.dados.toMutableList().also { if (some) it.removeAt(pos) else it[pos] = novo }
            m.marcado(novo)
            m.fecharTopo()
            if (itens.dados.isNotEmpty()) itensView.focar(minOf(pos, itens.dados.size - 1)) else catsView.focar(0)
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

    /** Voltar: sai da busca ou dos episódios antes de fechar a janela. */
    fun voltar(): Boolean {
        if (serie != null) { serie = null; carregar(0, focarAtual = true); return true }
        if (busca.text.isNotEmpty()) { busca.setText(""); return true }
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
        j.addView(m.barraTitulo(if (antiga == null) "Nova lista" else "Editar lista") { m.voltar() }, lp(MATCH_PARENT, dp(44)))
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
