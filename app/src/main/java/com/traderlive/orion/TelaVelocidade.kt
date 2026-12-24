package com.traderlive.orion

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import okhttp3.Call
import okhttp3.Request
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Medidor de velocidade da internet: baixa dados de verdade de um servidor de teste por alguns segundos.
 * Desenhado inteiro em uma tela de 1280 × 720 e ajustado ao aparelho.
 */
@SuppressLint("ViewConstructor")
class TelaVelocidade(private val m: MainActivity) : View(m) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val area = RectF()

    private var mbps = -1f
    private var ping = -1
    private var oscilacao = -1
    private var frase = ""
    private var medindo = false

    /** Posição do ponteiro, de 0 a 1, andando suave até o valor medido. */
    private var ponteiro = 0f
    private var alvo = 0f

    private var parar = AtomicBoolean(true)
    private val chamadas = CopyOnWriteArrayList<Call>()

    init {
        setBackgroundColor(0xFF16171C.toInt())
        isFocusable = true
        isFocusableInTouchMode = true
        setOnClickListener { if (!medindo) medir() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post { requestFocus() }
        medir()
    }

    override fun onDetachedFromWindow() {
        cancelar()
        super.onDetachedFromWindow()
    }

    fun cancelar() {
        parar.set(true)
        chamadas.forEach { it.cancel() }
        chamadas.clear()
        medindo = false
    }

    private fun medir() {
        cancelar()
        val fim = AtomicBoolean(false)
        parar = fim
        medindo = true
        mbps = -1f; ping = -1; oscilacao = -1; alvo = 0f
        frase = "Medindo…"
        atualizar()
        val cliente = Rede.cliente.newBuilder().connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(8, java.util.concurrent.TimeUnit.SECONDS).build()

        fun chamar(bytes: Long): Call = cliente.newCall(Request.Builder().url("$url$bytes").header("Cache-Control", "no-store").build())
            .also { chamadas += it }

        /** Só mostra se esta medição ainda vale. */
        fun tela(acao: () -> Unit) { post { if (parar === fim && !fim.get()) { acao(); atualizar() } } }

        Thread {
            try {
                // Resposta: o menor pedido possível, várias vezes. A primeira abre a conexão e não conta
                val tempos = ArrayList<Int>()
                repeat(7) { n ->
                    if (fim.get()) return@Thread
                    val c = chamar(0)
                    val t = SystemClock.elapsedRealtimeNanos()
                    c.execute().use { if (!it.isSuccessful) error("HTTP ${it.code}"); it.body?.bytes() }
                    chamadas -= c
                    if (n > 0) tempos += ((SystemClock.elapsedRealtimeNanos() - t) / 1_000_000).toInt()
                }
                val ordem = tempos.sorted()
                val meio = ordem[ordem.size / 2]
                val varia = tempos.zipWithNext { a, b -> abs(a - b) }.average().toInt()
                tela { ping = meio; oscilacao = varia }

                // Velocidade: quatro conexões ao mesmo tempo, para encher o caminho
                val total = AtomicLong()
                val baixando = (1..4).map {
                    Thread {
                        val buf = ByteArray(65_536)
                        var erros = 0
                        while (!fim.get() && medindo && erros < 3) {
                            val c = chamar(PEDACO)
                            try {
                                c.execute().use { r ->
                                    if (!r.isSuccessful) error("HTTP ${r.code}")
                                    val fluxo = r.body!!.byteStream()
                                    while (!fim.get() && medindo) {
                                        val n = fluxo.read(buf)
                                        if (n < 0) break
                                        total.addAndGet(n.toLong())
                                    }
                                    if (!medindo) c.cancel()
                                }
                            } catch (_: Exception) { erros++ }
                            chamadas -= c
                        }
                    }.also { t -> t.isDaemon = true; t.start() }
                }
                val inicio = SystemClock.elapsedRealtime()
                val amostras = ArrayDeque<Pair<Long, Long>>()
                var base: Pair<Long, Long>? = null
                while (!fim.get() && SystemClock.elapsedRealtime() - inicio < duracao && baixando.any { it.isAlive }) {
                    Thread.sleep(200)
                    val agora = SystemClock.elapsedRealtime() to total.get()
                    amostras.addLast(agora)
                    while (amostras.size > 6) amostras.removeFirst()
                    // A média final ignora o começo, quando a conexão ainda está acelerando
                    if (base == null && agora.first - inicio >= duracao / 5) base = agora
                    val (t0, b0) = amostras.first()
                    if (agora.first > t0 && agora.second > 0) {
                        val v = (agora.second - b0) * 8f / (agora.first - t0) / 1000f
                        tela { mbps = v; alvo = posicao(v) }
                    }
                }
                val t = SystemClock.elapsedRealtime()
                val (t0, b0) = base ?: (inicio to 0L)
                val media = if (t > t0) (total.get() - b0) * 8f / (t - t0) / 1000f else 0f
                tela {
                    medindo = false
                    chamadas.forEach { it.cancel() }
                    if (total.get() == 0L) { mbps = -1f; alvo = 0f; frase = "Não consegui medir agora. Aperte OK para tentar de novo" }
                    else { mbps = media; alvo = posicao(media); frase = "" }
                }
            } catch (_: Exception) {
                tela { medindo = false; frase = "Sem internet ou servidor de teste fora do ar. Aperte OK para tentar de novo" }
            }
        }.apply { isDaemon = true }.start()
    }

    private fun atualizar() {
        contentDescription = "Velocidade ${numero()} Mbps, ping $ping, ${qualidade()}. $frase"
        invalidate()
    }

    private fun numero() = if (mbps < 0) "–" else if (mbps >= 100) "%.0f".format(BR, mbps) else "%.1f".format(BR, mbps)

    fun qualidade() = when {
        mbps < 0 || medindo -> "–"
        mbps >= 25 -> "até 4K"
        mbps >= 10 -> "até Full HD"
        mbps >= 5 -> "até HD"
        mbps >= 3 -> "só SD"
        else -> "fraca demais"
    }

    override fun onDraw(g: Canvas) {
        val e = minOf(width / 1280f, height / 720f)
        g.translate((width - 1280 * e) / 2, (height - 720 * e) / 2)
        g.scale(e, e)
        p.textAlign = Paint.Align.CENTER

        texto(g, "Velocidade da internet", 640f, 66f, 30f, Color.WHITE, true)

        // Arco e ponteiro, sem números em volta: a velocidade aparece escrita no meio
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = 30f
        area.set(410f, 160f, 870f, 620f)
        p.color = 0x1AFFFFFF
        g.drawArc(area, 150f, 240f, false, p)
        p.color = Cor.AZUL
        if (ponteiro > .003f) g.drawArc(area, 150f, 240f * ponteiro, false, p)
        val a = Math.toRadians(150.0 + 240 * ponteiro)
        p.color = Color.WHITE
        p.strokeWidth = 7f
        // Começa afastado do centro para não passar por cima do número
        g.drawLine(640 + 100 * cos(a).toFloat(), 390 + 100 * sin(a).toFloat(), 640 + 190 * cos(a).toFloat(), 390 + 190 * sin(a).toFloat(), p)
        p.style = Paint.Style.FILL

        texto(g, numero(), 640f, 438f, 84f, Color.WHITE, true)
        texto(g, "Mbps", 640f, 480f, 22f, Cor.SUAVE)

        cartao(g, 250f, "Resposta (ping)", if (ping < 0) "–" else "$ping ms", Color.WHITE)
        cartao(g, 515f, "Oscilação", if (oscilacao < 0) "–" else "$oscilacao ms", Color.WHITE)
        cartao(g, 780f, "Dá para assistir", qualidade(), if (mbps >= 5 && !medindo) 0xFF4CD964.toInt() else Color.WHITE)

        texto(g, frase.ifEmpty { "OK mede de novo  ·  Voltar sai" }, 640f, 694f, 19f, Cor.SUAVE)

        if (abs(alvo - ponteiro) > .002f) { ponteiro += (alvo - ponteiro) * .18f; postInvalidateOnAnimation() } else ponteiro = alvo
    }

    private fun cartao(g: Canvas, x: Float, titulo: String, valor: String, cor: Int) {
        p.color = 0x12FFFFFF
        g.drawRoundRect(x, 556f, x + 250, 652f, 16f, 16f, p)
        texto(g, titulo, x + 125, 588f, 17f, Cor.SUAVE)
        texto(g, valor, x + 125, 630f, 30f, cor, true)
    }

    private fun texto(g: Canvas, t: String, x: Float, y: Float, tam: Float, cor: Int, forte: Boolean = false) {
        p.color = cor
        p.textSize = tam
        p.typeface = if (forte) Letra.forte else Letra.normal
        g.drawText(t, x, y, p)
    }

    companion object {
        private val BR = java.util.Locale("pt", "BR")
        private const val PEDACO = 25_000_000L

        /** Os testes trocam o servidor e o tempo. */
        @Volatile var url = "https://speed.cloudflare.com/__down?bytes="
        @Volatile var duracao = 10_000L

        private val ESCALA = floatArrayOf(0f, 5f, 10f, 25f, 50f, 100f, 250f, 1000f)

        /** Onde o ponteiro fica: os trechos lentos ocupam mais arco, para dar para ver a diferença. */
        fun posicao(v: Float): Float {
            for (i in 0 until ESCALA.size - 1)
                if (v <= ESCALA[i + 1]) return (i + (v - ESCALA[i]).coerceAtLeast(0f) / (ESCALA[i + 1] - ESCALA[i])) / (ESCALA.size - 1)
            return 1f
        }
    }
}
