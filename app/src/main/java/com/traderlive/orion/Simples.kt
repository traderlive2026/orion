package com.traderlive.orion

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Lista do modo simplificado: número, logo e nome, na lateral esquerda, de cima a baixo da tela.
 * Só existem as linhas que cabem na altura, reaproveitadas mesmo com milhares de canais.
 */
@SuppressLint("ViewConstructor")
class ListaSimples(c: Context, private val escolher: (Int) -> Unit) : LinearLayout(c) {
    private inner class Linha(c: Context) : LinearLayout(c) {
        val num = c.texto(tam = 16f, cor = Cor.SUAVE).apply { gravity = Gravity.CENTER }
        val logo = LogoView(c)
        val nome = c.texto(tam = 18f).umaLinha()
        val sel = caixa(Cor.AZUL, dp(9).toFloat())

        init {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(10), 0)
            addView(num, lp(dp(48)))
            addView(logo, lp(dp(32), dp(32)))
            addView(nome, lp(0, peso = 1f, esq = dp(12)))
        }
    }

    private val linhas = ArrayList<Linha>()
    private var primeiro = 0
    private var canais = emptyList<Item>()
    private var sel = 0

    init {
        orientation = VERTICAL
        setBackgroundColor(Cor.JANELA)
        setPadding(dp(12), dp(10), dp(8), dp(10))
        isClickable = true
        criarLinhas(resources.displayMetrics.heightPixels)
        visibility = GONE
    }

    /** Quantas linhas cabem; elas dividem a altura por igual, sem sobra embaixo. */
    private fun criarLinhas(altura: Int) {
        val n = ((altura - paddingTop - paddingBottom) / dp(47)).coerceAtLeast(3)
        while (linhas.size > n) removeView(linhas.removeAt(linhas.size - 1))
        while (linhas.size < n) {
            val l = Linha(context)
            val k = linhas.size
            l.setOnClickListener { escolher(primeiro + k) }
            linhas += l
            addView(l, lp(MATCH_PARENT, 0, 1f).apply { topMargin = dp(1); bottomMargin = dp(1) })
        }
    }

    override fun onSizeChanged(w: Int, h: Int, aw: Int, ah: Int) {
        super.onSizeChanged(w, h, aw, ah)
        // Tablet virado: muda a quantidade de linhas
        if (h > 0) post { val n = linhas.size; criarLinhas(height); if (n != linhas.size && visibility == VISIBLE) mostrar(canais, sel) }
    }

    fun mostrar(canais: List<Item>, sel: Int) {
        this.canais = canais
        this.sel = sel
        primeiro = (sel - linhas.size / 2).coerceIn(0, (canais.size - linhas.size).coerceAtLeast(0))
        linhas.forEachIndexed { k, l ->
            val i = primeiro + k
            l.visibility = if (i < canais.size) VISIBLE else INVISIBLE
            if (i >= canais.size) return@forEachIndexed
            val on = i == sel
            l.background = if (on) l.sel else null
            val letra = if (on) Letra.forte else Letra.normal
            l.num.text = numero(i + 1)
            l.num.setTextColor(if (on) Color.WHITE else Cor.SUAVE)
            l.nome.text = canais[i].nome
            if (l.nome.typeface !== letra) l.nome.typeface = letra
            l.logo.mostrar(canais[i])
        }
        visibility = VISIBLE
    }

    companion object {
        fun numero(n: Int) = n.toString().padStart(3, '0')
    }
}

/** Os 3 pontinhos. Abrem com direita duas vezes e OK, ou segurando por 3 segundos (o anel mostra o progresso). */
class Pontinhos(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var progresso = 0f
        set(v) { field = v; invalidate() }

    /** Selecionado pelo controle remoto: o próximo OK abre o menu. */
    var marcado = false
        set(v) { field = v; invalidate() }

    init { contentDescription = "Menu. Segure por 3 segundos" }

    override fun onDraw(g: Canvas) {
        val m = width / 2f
        p.style = Paint.Style.FILL
        p.color = if (marcado) Color.WHITE else Cor.JANELA
        g.drawCircle(m, m, m, p)
        if (marcado) { p.color = Cor.AZUL; g.drawCircle(m, m, m - dp(3), p) }
        p.color = if (progresso > 0 || marcado) Color.WHITE else Cor.SUAVE
        for (k in -1..1) g.drawCircle(m, m + k * dp(8), dp(2.5f).toFloat(), p)
        if (progresso > 0) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(3).toFloat()
            p.color = 0xFF4DA3FF.toInt()
            val d = dp(3).toFloat()
            g.drawArc(d, d, width - d, height - d, -90f, 360 * progresso, false, p)
        }
    }
}

/** Rodapé centralizado: logo, número, nome, resolução e velocidade. Aparece ao entrar em um canal. */
class Faixa(c: Context) : FrameLayout(c) {
    private val logo = LogoView(c)
    private val num = c.texto(tam = 26f, forte = true)
    private val nome = c.texto(tam = 21f, forte = true).umaLinha()
    private val selo = c.texto(tam = 12f, forte = true)
    private val detalhe = c.texto(tam = 14f, cor = Cor.SUAVE).umaLinha().apply { gravity = Gravity.CENTER }

    init {
        background = caixa(Cor.JANELA, dp(14).toFloat(), 0x33FFFFFF, dp(1))
        setPadding(dp(14), dp(12), dp(14), dp(12))
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val l = linha(c).apply { gravity = Gravity.CENTER }
        l.addView(num, lp())
        nome.maxWidth = dp(270)
        l.addView(nome, lp(esq = dp(12)))
        selo.background = caixa(Cor.CONTROLE, dp(5).toFloat())
        selo.setPadding(dp(7), dp(4), dp(7), dp(4))
        selo.visibility = GONE
        l.addView(selo, lp(esq = dp(12)))
        col.addView(l, lp(MATCH_PARENT))
        col.addView(detalhe, lp(MATCH_PARENT, topo = dp(6)))
        // O texto fica no centro exato da caixa; a logo ocupa a esquerda sem deslocar nada
        addView(col, LayoutParams(MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply { setMargins(dp(58), 0, dp(58), 0) })
        addView(logo, LayoutParams(dp(48), dp(48), Gravity.START or Gravity.CENTER_VERTICAL))
        visibility = GONE
    }

    fun mostrar(n: String, i: Item) {
        num.text = n
        num.visibility = if (n.isEmpty()) GONE else VISIBLE
        nome.text = i.nome
        logo.mostrar(i)
        visibility = VISIBLE
    }

    fun detalhe(t: String) { if (detalhe.text.toString() != t) detalhe.text = t }

    fun qualidade(q: String) { selo.text = q; selo.visibility = if (q.isEmpty()) GONE else VISIBLE }
}
