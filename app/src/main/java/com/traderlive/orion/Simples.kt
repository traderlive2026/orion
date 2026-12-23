package com.traderlive.orion

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Lista do modo simplificado: só número e nome, no meio da tela.
 * São sempre no máximo 8 linhas reaproveitadas, mesmo com milhares de canais.
 */
@SuppressLint("ViewConstructor")
class ListaSimples(c: Context, private val escolher: (Int) -> Unit) : LinearLayout(c) {
    private val fundoSel = List(8) { caixa(Cor.AZUL, dp(10).toFloat()) }
    private val linhas = List(8) { criarLinha() }
    private var primeiro = 0

    init {
        orientation = VERTICAL
        background = caixa(Cor.JANELA, dp(16).toFloat(), 0x33FFFFFF, dp(1))
        setPadding(dp(12), dp(12), dp(12), dp(10))
        isClickable = true
        linhas.forEach { addView(it, lp(MATCH_PARENT, dp(52)).apply { bottomMargin = dp(2) }) }
        visibility = GONE
    }

    private fun criarLinha() = linha(context).apply {
        setPadding(dp(18), 0, dp(18), 0)
        addView(context.texto(tam = 24f), lp(dp(86)))
        addView(context.texto(tam = 24f).umaLinha(), lp(0, peso = 1f))
        setOnClickListener { v -> escolher(primeiro + indexOfChild(v)) }
    }

    fun mostrar(canais: List<Item>, sel: Int) {
        primeiro = (sel - 3).coerceIn(0, (canais.size - linhas.size).coerceAtLeast(0))
        linhas.forEachIndexed { k, l ->
            val i = primeiro + k
            l.visibility = if (i < canais.size) VISIBLE else GONE
            if (i >= canais.size) return@forEachIndexed
            val on = i == sel
            l.background = if (on) fundoSel[k] else null
            val letra = if (on) Letra.forte else Letra.normal
            (l.getChildAt(0) as TextView).apply { text = numero(i + 1); if (typeface !== letra) typeface = letra }
            (l.getChildAt(1) as TextView).apply { text = canais[i].nome; if (typeface !== letra) typeface = letra }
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

/** Rodapé centralizado com número, nome, resolução e velocidade, que aparece ao entrar em um canal. */
class Faixa(c: Context) : LinearLayout(c) {
    private val num = c.texto(tam = 30f, forte = true)
    private val nome = c.texto(tam = 24f, forte = true).umaLinha()
    private val selo = c.texto(tam = 13f, forte = true)
    private val detalhe = c.texto(tam = 15f, cor = Cor.SUAVE).umaLinha().apply { gravity = Gravity.CENTER }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        background = caixa(Cor.JANELA, dp(14).toFloat(), 0x33FFFFFF, dp(1))
        setPadding(dp(24), dp(14), dp(24), dp(14))
        val l = linha(c).apply { gravity = Gravity.CENTER }
        l.addView(num, lp())
        // Nome comprido encolhe com reticências, sem empurrar o número nem o selo
        l.addView(nome, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, 0f).apply { leftMargin = dp(14) })
        nome.maxWidth = dp(360)
        selo.background = caixa(Cor.CONTROLE, dp(5).toFloat())
        selo.setPadding(dp(8), dp(5), dp(8), dp(5))
        selo.visibility = GONE
        l.addView(selo, lp(esq = dp(14)))
        addView(l, lp(MATCH_PARENT))
        addView(detalhe, lp(MATCH_PARENT, topo = dp(7)))
        visibility = GONE
    }

    fun mostrar(n: String, t: String) {
        num.text = n
        num.visibility = if (n.isEmpty()) GONE else VISIBLE
        nome.text = t
        visibility = VISIBLE
    }

    fun detalhe(t: String) { detalhe.text = t }

    fun qualidade(q: String) { selo.text = q; selo.visibility = if (q.isEmpty()) GONE else VISIBLE }
}
