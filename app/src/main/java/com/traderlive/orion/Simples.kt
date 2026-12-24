package com.traderlive.orion

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Lista do modo simplificado: uma roda, com o canal atual grande no meio e os vizinhos menores e mais apagados.
 * Fica sobre uma sombra na lateral esquerda, sem caixa. Só existem as linhas que cabem na altura.
 */
@SuppressLint("ViewConstructor")
class ListaSimples(c: Context, private val escolher: (Int) -> Unit) : LinearLayout(c) {
    private inner class Linha(c: Context) : LinearLayout(c) {
        val marca = View(c).apply { background = caixa(AZUL_CLARO, dp(3).toFloat()) }
        val logo = LogoView(c)
        val nome = c.texto(tam = 16f).umaLinha()
        val num = c.texto(tam = 13f, cor = CLARO).umaLinha()

        /** [d]: distância do canal atual. */
        fun arrumar(d: Int) {
            val atual = d == 0
            alpha = floatArrayOf(1f, .95f, .85f, .74f, .62f)[minOf(d, 4)]
            marca.visibility = if (atual) VISIBLE else INVISIBLE
            nome.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, floatArrayOf(22f, 17f, 16f, 15f, 14f)[minOf(d, 4)])
            nome.typeface = if (atual) Letra.forte else Letra.normal
            num.visibility = if (atual) VISIBLE else GONE
            // As linhas de baixo terminam antes, para não encostar no rodapé
            nome.maxWidth = dp(if (d < 2) 270 else 212)
            val t = dp(if (atual) 45 else 29)
            if (logo.layoutParams.width != t) logo.layoutParams = lp(t, t, esq = dp(12))
        }

        init {
            gravity = Gravity.CENTER_VERTICAL
            addView(marca, lp(dp(5), dp(43)))
            addView(logo, lp(dp(29), dp(29), esq = dp(12)))
            val col = LinearLayout(c).apply { orientation = VERTICAL }
            col.addView(nome, lp())
            col.addView(num, lp(topo = dp(2)))
            addView(col, lp(esq = dp(12)))
        }
    }

    /** Fica atrás da lista e também do rodapé, para não escurecer as letras dele. */
    val sombra = View(c).apply {
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xF20C0C10.toInt(), 0xE00C0C10.toInt(), 0xB80C0C10.toInt(), 0x000C0C10))
        visibility = GONE
    }
    private val linhas = ArrayList<Linha>()
    private var primeiro = 0
    private var canais = emptyList<Item>()
    private var sel = 0

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(BORDA), 0, 0, 0)
        criarLinhas(resources.displayMetrics.heightPixels)
        visibility = GONE
    }

    /** Sempre um número ímpar, para o atual ficar no meio exato. */
    private fun criarLinhas(altura: Int) {
        val n = (((altura - dp(72)) / dp(51)) / 2).coerceAtLeast(1) * 2 + 1
        if (n == linhas.size) return
        while (linhas.size > n) removeView(linhas.removeAt(linhas.size - 1))
        while (linhas.size < n) {
            val l = Linha(context)
            val k = linhas.size
            l.setOnClickListener { escolher(indice(k)) }
            linhas += l
            addView(l, lp(dp(LARGURA)))
        }
        linhas.forEachIndexed { k, l ->
            val d = kotlin.math.abs(k - n / 2)
            l.layoutParams = lp(dp(LARGURA), dp(if (d == 0) 72 else 51))
            l.arrumar(d)
        }
    }

    /** Lista grande dá a volta, como as setas; pequena deixa vazio em cima e embaixo. */
    private fun indice(k: Int) = (primeiro + k).let { if (canais.size >= linhas.size) Math.floorMod(it, canais.size) else it }

    override fun onSizeChanged(w: Int, h: Int, aw: Int, ah: Int) {
        super.onSizeChanged(w, h, aw, ah)
        // Tablet virado: muda a quantidade de linhas
        if (h > 0) post { val n = linhas.size; criarLinhas(height); if (n != linhas.size && visibility == VISIBLE) mostrar(canais, sel) }
    }

    override fun setVisibility(v: Int) { super.setVisibility(v); sombra.visibility = v }

    fun mostrar(canais: List<Item>, sel: Int) {
        this.canais = canais
        this.sel = sel
        primeiro = sel - linhas.size / 2
        linhas.forEachIndexed { k, l ->
            val i = indice(k)
            l.visibility = if (i in canais.indices) VISIBLE else INVISIBLE
            if (i !in canais.indices) return@forEachIndexed
            l.nome.text = canais[i].nome
            if (i == sel) l.num.text = "Canal ${numero(i + 1)}"
            l.logo.mostrar(canais[i])
        }
        visibility = VISIBLE
    }

    companion object {
        /** Distância das bordas da tela: de 1,5 a 2 cm em TVs de 32 a 43 polegadas. */
        const val BORDA = 21
        const val LARGURA = 346
        /** Até onde a sombra vai, já sem texto. */
        const val SOMBRA = 500
        /** Parte ocupada perto do rodapé. */
        const val EMBAIXO = 292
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

private const val CLARO = 0xFFD8D8DE.toInt()
private const val AZUL_CLARO = 0xFF4DA3FF.toInt()
private const val VERDE_CLARO = 0xFF52D273.toInt()

/** Em barras: as que sobem são a internet que está chegando; a fileira de baixo, o vídeo já guardado. */
class Velocimetro(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var escala = 12f
    private var alvo = 0f to 0f
    private var de = 0f to 0f
    private var agora = 0f to 0f
    private var numero = "0"
    private var unidade = "Mb/s"
    private val anima = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 500
        addUpdateListener {
            val f = it.animatedValue as Float
            agora = (de.first + (alvo.first - de.first) * f) to (de.second + (alvo.second - de.second) * f)
            invalidate()
        }
    }

    fun zerar() { anima.cancel(); escala = 12f; alvo = 0f to 0f; agora = alvo; numero = "–"; unidade = "Mb/s"; invalidate() }

    /** [bps] nulo: ainda medindo. */
    fun mostrar(bps: Long?, guardadoMs: Long) {
        val mb = (bps ?: 0) / 1_000_000f
        // A escala só cresce no mesmo canal: 12 para HD, 30 para 4K
        for (e in floatArrayOf(12f, 30f, 60f, 120f)) if (mb <= e || e == 120f) { escala = maxOf(escala, e); break }
        val t = bps?.let { Reprodutor.velocidade(it) }?.split(' ')
        numero = t?.get(0) ?: "–"
        unidade = t?.getOrNull(1) ?: "Mb/s"
        contentDescription = "Internet $numero $unidade"
        val novo = (mb / escala).coerceIn(0f, 1f) to (guardadoMs / CHEIO).coerceIn(0f, 1f)
        if (novo == alvo) { invalidate(); return }
        de = agora
        alvo = novo
        anima.cancel()
        if (isShown) anima.start() else { agora = novo; invalidate() }
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); anima.cancel() }

    override fun onDraw(g: Canvas) {
        val cx = width / 2f
        p.style = Paint.Style.FILL

        // Internet: barras cada vez mais altas, como o sinal do celular
        val vao = dp(3).toFloat()
        val larg = (width - vao * (BARRAS - 1)) / BARRAS
        val base = dp(44).toFloat()
        val acesas = Math.ceil((agora.first * BARRAS).toDouble() - .05).toInt()
        for (i in 0 until BARRAS) {
            val alt = dp(10) + (base - dp(10)) * i / (BARRAS - 1)
            val x = i * (larg + vao)
            p.color = if (i < acesas) AZUL_CLARO else 0x40FFFFFF
            g.drawRoundRect(x, base - alt, x + larg, base, larg / 3, larg / 3, p)
        }

        // Vídeo guardado: fileira fina embaixo
        val guardadas = Math.ceil((agora.second * BARRAS).toDouble() - .05).toInt()
        val y = height - dp(5).toFloat()
        for (i in 0 until BARRAS) {
            val x = i * (larg + vao)
            p.color = if (i < guardadas) VERDE_CLARO else 0x33FFFFFF
            g.drawRoundRect(x, y, x + larg, y + dp(5), dp(2).toFloat(), dp(2).toFloat(), p)
        }

        p.setShadowLayer(dp(4).toFloat(), 0f, 0f, 0xB3000000.toInt())
        p.typeface = Letra.forte
        p.textSize = dp(28).toFloat()
        val w = p.measureText(numero)
        p.typeface = Letra.normal
        p.textSize = dp(13).toFloat()
        val total = w + dp(5) + p.measureText(unidade)
        p.textAlign = Paint.Align.LEFT
        p.color = CLARO
        g.drawText(unidade, cx - total / 2 + w + dp(5), dp(72).toFloat(), p)
        p.color = Color.WHITE
        p.typeface = Letra.forte
        p.textSize = dp(28).toFloat()
        g.drawText(numero, cx - total / 2, dp(72).toFloat(), p)
        p.clearShadowLayer()
    }

    private companion object { const val CHEIO = 15_000f; const val BARRAS = 20 }
}

/** Rodapé do canal: velocímetro, nome e detalhes no meio exato da tela, sobre uma sombra suave. */
@SuppressLint("ViewConstructor")
class Faixa(c: Context) : FrameLayout(c) {
    private val velocimetro = Velocimetro(c)
    private val guardado = c.texto(tam = 13f, cor = CLARO)
    private val nome = c.texto(tam = 20f, forte = true).umaLinha().apply { gravity = Gravity.CENTER }
    private val detalhe = c.texto(tam = 13f, cor = CLARO).umaLinha().apply { gravity = Gravity.CENTER }
    private var livre = 0
    private var num = ""

    init {
        background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xEB0C0C10.toInt(), 0xB80C0C10.toInt(), 0x000C0C10))
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(velocimetro, lp(dp(162), dp(90)))
        val leg = linha(c)
        fun bolinha(cor: Int) = View(c).apply { background = caixa(cor, dp(4).toFloat()) }
        leg.addView(bolinha(AZUL_CLARO), lp(dp(8), dp(8)))
        leg.addView(c.texto("Internet", 13f, CLARO), lp(esq = dp(6)))
        leg.addView(bolinha(VERDE_CLARO), lp(dp(8), dp(8), esq = dp(16)))
        leg.addView(guardado, lp(esq = dp(6)))
        col.addView(leg, lp(topo = dp(5)))
        col.addView(nome, lp(topo = dp(10)))
        col.addView(detalhe, lp(topo = dp(3)))
        addView(col, LayoutParams(MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply { bottomMargin = dp(21) })
        visibility = GONE
    }

    /** [lado]: espaço ocupado pela lista à esquerda. Reserva o mesmo dos dois lados, para o texto não sair do meio. */
    fun margem(lado: Int, tela: Int) {
        val l = tela - 2 * (lado + dp(12))
        if (l == livre) return
        livre = l
        // Em tela estreita (celular, tablet em pé) não sobra lugar no meio: fica só a lista
        alpha = if (l >= dp(240)) 1f else 0f
        nome.maxWidth = l.coerceAtLeast(dp(80))
        detalhe.maxWidth = nome.maxWidth
    }

    fun mostrar(n: String, i: Item) {
        num = n
        if (nome.text.toString() != i.nome) { nome.text = i.nome; velocimetro.zerar() }
        visibility = VISIBLE
    }

    fun medida(bps: Long?, guardadoMs: Long) {
        velocimetro.mostrar(bps, guardadoMs)
        val t = "Vídeo guardado: ${guardadoMs / 1000} s"
        if (guardado.text.toString() != t) guardado.text = t
    }

    fun detalhe(t: String) {
        val d = if (num.isEmpty()) t else "$num  ·  $t"
        if (detalhe.text.toString() != d) detalhe.text = d
    }
}
