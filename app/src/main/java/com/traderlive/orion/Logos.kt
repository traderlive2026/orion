package com.traderlive.orion

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.LruCache
import android.view.View
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Logos dos canais, com peso mínimo: imagens reduzidas ao tamanho da linha, poucas na memória, guardadas
 * em disco e baixadas em prioridade baixa. As últimas pedidas (as que estão na tela) vêm primeiro.
 */
object Logos {
    private const val LADO = 96
    private lateinit var cliente: OkHttpClient
    private val mao = Handler(Looper.getMainLooper())
    private val memoria = object : LruCache<String, Bitmap>(5 * 1024 * 1024) {
        override fun sizeOf(k: String, b: Bitmap) = b.byteCount
    }
    /** Logo que falhou e quando: a internet pode ter caído, então vale tentar de novo depois de 10 minutos. */
    private val ruins = LruCache<String, Long>(500)

    private class Pilha : LinkedBlockingDeque<Runnable>(40) {
        override fun offer(e: Runnable): Boolean { while (!offerFirst(e)) pollLast(); return true }
    }

    private val fila = ThreadPoolExecutor(2, 2, 20, TimeUnit.SECONDS, Pilha()) { r ->
        Thread { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); r.run() }.apply { isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }

    fun iniciar(c: Context) {
        val app = c.applicationContext
        cliente = Rede.cliente.newBuilder().cache(Cache(File(app.cacheDir, "logos"), 30L * 1024 * 1024))
            .connectTimeout(6, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS)
            .addNetworkInterceptor { c -> c.proceed(c.request()).let { r -> if (r.isSuccessful) r.newBuilder().removeHeader("Pragma").header("Cache-Control", "max-age=604800").build() else r } }.build()
    }

    /** O aparelho ficou sem memória: as logos voltam do disco quando precisar. */
    fun soltar() = memoria.evictAll()

    fun pronta(url: String): Bitmap? = memoria.get(url)

    fun pedir(url: String, fim: (Bitmap) -> Unit) {
        if (!url.startsWith("http") || ruins.get(url)?.let { SystemClock.elapsedRealtime() - it < 600_000 } == true) return
        fila.execute {
            val b = memoria.get(url) ?: runCatching { baixar(url) }.getOrNull()
            if (b == null) { ruins.put(url, SystemClock.elapsedRealtime()); return@execute }
            memoria.put(url, b)
            mao.post { fim(b) }
        }
    }

    private fun baixar(url: String): Bitmap? {
        // Logos quase nunca mudam: guarda por uma semana mesmo que o servidor peça para não guardar
        val r = Request.Builder().url(url).header("User-Agent", Rede.AGENTE)
            .cacheControl(okhttp3.CacheControl.Builder().maxStale(30, TimeUnit.DAYS).build()).build()
        val bytes = cliente.newCall(r).execute().use { x ->
            if (!x.isSuccessful || x.body.contentLength() > 3_000_000) return null
            x.body.source().let { s -> s.request(3_000_001); if (s.buffer.size > 3_000_000) return null; s.buffer.readByteArray() }
        }
        return reduzir(bytes)
    }

    fun reduzir(bytes: ByteArray): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        val maior = maxOf(o.outWidth, o.outHeight)
        if (maior <= 0) return null
        o.inJustDecodeBounds = false
        o.inSampleSize = 1
        while (maior / (o.inSampleSize * 2) >= LADO) o.inSampleSize *= 2
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o) ?: return null
        if (maxOf(b.width, b.height) <= LADO) return b
        val e = LADO / maxOf(b.width, b.height).toFloat()
        return Bitmap.createScaledBitmap(b, maxOf(1, (b.width * e).toInt()), maxOf(1, (b.height * e).toInt()), true)
    }
}

/** Quadrinho da logo. Enquanto não chega, ou se o canal não tem, mostra a primeira letra do nome. */
@SuppressLint("ViewConstructor")
class LogoView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val area = RectF()
    private val de = Rect()
    private var url = ""
    private var letra = ""
    private var img: Bitmap? = null

    fun mostrar(i: Item) {
        if (url == i.logo && letra.isNotEmpty() && i.logo.isNotEmpty()) return
        url = i.logo
        letra = inicial(i.nome)
        img = if (url.isEmpty()) null else Logos.pronta(url)
        invalidate()
        if (img == null && url.isNotEmpty()) {
            val pedida = url
            Logos.pedir(pedida) { if (url == pedida) { img = it; invalidate() } }
        }
    }

    companion object {
        private val comuns = setOf("tv", "canal", "rede", "a", "o", "radio", "rádio")

        /** "TV Cultura" vira C, e não T: metade dos canais começa com TV. */
        fun inicial(nome: String): String {
            val p = nome.split(' ').filter { x -> x.any { it.isLetterOrDigit() } }
            val w = p.firstOrNull { it.lowercase() !in comuns } ?: p.firstOrNull() ?: return "?"
            return w.first { it.isLetterOrDigit() }.uppercase()
        }
    }

    override fun onDraw(g: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        area.set(0f, 0f, w, h)
        val b = img
        p.color = if (b != null) 0xFFE9EAEE.toInt() else 0x2EFFFFFF
        g.drawRoundRect(area, w * .2f, w * .2f, p)
        if (b != null) {
            // Fundo claro: a maioria das logos foi feita para fundo claro ou é colorida
            val m = w * .09f
            val e = minOf((w - 2 * m) / b.width, (h - 2 * m) / b.height)
            val lw = b.width * e
            val lh = b.height * e
            de.set(0, 0, b.width, b.height)
            area.set((w - lw) / 2, (h - lh) / 2, (w + lw) / 2, (h + lh) / 2)
            p.color = Color.WHITE
            g.drawBitmap(b, de, area, p)
        } else {
            p.color = Color.WHITE
            p.textAlign = Paint.Align.CENTER
            p.typeface = Letra.forte
            p.textSize = h * .46f
            g.drawText(letra, w / 2, h / 2 - (p.ascent() + p.descent()) / 2, p)
        }
    }
}
