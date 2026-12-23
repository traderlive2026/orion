package com.traderlive.orion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit

/** Usa o controle remoto nas telas de verdade e salva imagens em app/build/telas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TelasTest {
    private val app get() = RuntimeEnvironment.getApplication() as App
    private lateinit var a: MainActivity

    /** Testes nunca falam com o painel de verdade. */
    @org.junit.Before fun isolar() { app.enderecoPainel = "" }

    private fun esperar(ms: Long = 0) {
        repeat(6) { Thread.sleep(40); shadowOf(Looper.getMainLooper()).idle() }
        if (ms > 0) shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
    }

    private fun tecla(k: Int, segurar: Long = 0) {
        a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k))
        esperar(segurar)
        a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k))
        esperar()
    }

    private fun foto(nome: String) {
        val v = a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b).apply { drawColor(0xFF31566B.toInt()) })
        File("build/telas").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun <T : View> achar(c: Class<T>, v: View = a.window.decorView): T? {
        if (c.isInstance(v)) return c.cast(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) achar(c, v.getChildAt(i))?.let { return it }
        return null
    }

    private fun preparar(): Long {
        val b = app.banco
        val id = b.salvar(Fonte(nome = "Casa", tipo = M3U, url = "http://x/l"))
        val nomes = listOf("Canal Notícias", "Canal Esportes", "Canal Natureza", "Canal Cinema", "Canal Proibido", "Canal Infantil", "Canal Música", "Canal Cultura", "Canal Receitas", "Canal Viagem", "Canal História", "Canal Rural")
        b.substituir(id) { add ->
            nomes.forEachIndexed { i, n -> add(Item(chave = "c$i", nome = n, url = "http://127.0.0.1:9/$i", categoria = if (i == 4) "Adultos" else if (i % 2 == 0) "Abertos" else "Variedades")) }
            add(Item(tipo = FILME, chave = "f", nome = "Um filme", url = "http://127.0.0.1:9/f.mp4", categoria = "Drama"))
        }
        b.marcar(b.itens(id, CANAL)[0], favorito = true)
        app.ajustes.fonte = id
        return id
    }

    private fun abrir(toque: Boolean = false) { androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(toque); a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get(); esperar() }

    @Test fun atualizarSozinho() {
        abrir()
        val pm = org.robolectric.Shadows.shadowOf(app.packageManager)
        assertTrue("instalado por outro app: não pode", !Atualizador.podeSozinho(app))
        pm.setCanRequestPackageInstalls(true)
        pm.setInstallSourceInfo(app.packageName, app.packageName, app.packageName)
        assertTrue("instalado por ele mesmo: pode", Atualizador.podeSozinho(app))

        // Se o Android pedir confirmação no modo silencioso, não abre nada na frente do idoso
        val i = android.content.Intent().putExtra("sozinha", 9)
            .putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION)
            .putExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent("tela"))
        shadowOf(app).clearNextStartedActivities()
        InstalacaoReceiver().onReceive(app, i)
        assertEquals(null, shadowOf(app).nextStartedActivity)
        assertEquals(9, app.ajustes.versaoRecusada)
        InstalacaoReceiver().onReceive(app, i.putExtra("sozinha", 0))
        assertEquals("tela", shadowOf(app).nextStartedActivity.action)

        val apk = File(app.cacheDir, "x.apk").apply { writeText("teste") }
        Atualizador.instalar(app, apk, 9)
        assertEquals(1, app.packageManager.packageInstaller.mySessions.size)
    }

    @Test fun logoReduzida() {
        val g = android.graphics.Bitmap.createBitmap(900, 300, android.graphics.Bitmap.Config.ARGB_8888)
        val b = java.io.ByteArrayOutputStream().also { g.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        assertTrue(Logos.reduzir(b)!!.let { it.width <= 96 && it.height <= 96 })
        assertEquals(null, Logos.reduzir("isto não é imagem".toByteArray()))
    }

    @Test fun textosDoRodape() {
        assertEquals("6,2 Mb/s", Reprodutor.velocidade(6_200_000))
        assertEquals("480 kb/s", Reprodutor.velocidade(480_000))
        assertEquals("H.265", Reprodutor.nomeCodec("video/hevc"))
        abrir()
        val f = Faixa(a).apply { mostrar("003", Item(chave = "n", nome = "Canal Natureza", url = "")); qualidade("4K"); detalhe("3840 × 2160  ·  H.265  ·  50 fps  ·  18,4 Mb/s") }
        (a.window.decorView as ViewGroup).apply { removeAllViews(); addView(f, android.widget.FrameLayout.LayoutParams(1080, -2, android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL).apply { bottomMargin = 56 }) }
        esperar()
        foto("10-rodape")
    }

    @Test fun primeiraVez() {
        abrir()
        assertTrue(achar(Formulario::class.java) != null)
        foto("1-nova-lista")
    }

    @Test fun painel() {
        val base = System.getenv("PAINEL_TESTE").orEmpty()
        org.junit.Assume.assumeTrue(base.isNotEmpty())
        app.enderecoPainel = base
        abrir()
        foto("8-nova-lista-painel")
        a.abrirPainel()
        repeat(4) { esperar() }
        foto("9-codigo")
        tecla(KeyEvent.KEYCODE_BACK)
        assertTrue(achar(Parear::class.java) == null && achar(Formulario::class.java) != null)
    }

    @Test fun simplificado() {
        val id = preparar()
        app.ajustes.gravarUltimo(app.banco.itens(id, CANAL)[3])
        abrir()
        assertEquals("abre no último canal", "c3", a.rep.atual?.chave)
        foto("2-ao-ligar")
        val rodape = achar(Faixa::class.java)!!
        assertEquals(View.VISIBLE, rodape.visibility)
        esperar(5_200)
        assertEquals("some no tempo escolhido", View.GONE, rodape.visibility)

        tecla(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("pula o adulto", "c5", a.rep.atual?.chave)
        assertEquals(View.VISIBLE, achar(ListaSimples::class.java)!!.visibility)
        foto("3-lista-simples")
        assertEquals("lista e rodapé aparecem juntos", View.VISIBLE, rodape.visibility)
        esperar(4_200)
        assertEquals(View.GONE, achar(ListaSimples::class.java)!!.visibility)
        app.ajustes.tempoInfo = 0
        esperar(5_200)
        tecla(KeyEvent.KEYCODE_DPAD_DOWN)
        esperar(4_200)
        assertEquals("não mostrar", View.GONE, rodape.visibility)
        app.ajustes.tempoInfo = -1
        tecla(KeyEvent.KEYCODE_DPAD_UP)
        esperar(60_000)
        assertEquals("sempre", View.VISIBLE, rodape.visibility)

        // Nada além de cima e baixo funciona
        for (k in listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_MEDIA_PAUSE)) {
            tecla(k)
            assertEquals("c5", a.rep.atual?.chave)
            assertTrue(achar(MenuView::class.java) == null && achar(Navegador::class.java) == null && !a.isFinishing)
        }
        // OK mostra e esconde a lista
        esperar(20_000)
        val ls = achar(ListaSimples::class.java)!!
        assertEquals(View.GONE, ls.visibility)
        tecla(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("OK traz a lista", View.VISIBLE, ls.visibility)
        tecla(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(View.GONE, ls.visibility)

        tecla(KeyEvent.KEYCODE_MENU); tecla(KeyEvent.KEYCODE_MENU)
        assertTrue("botão de menu duas vezes", achar(MenuView::class.java) != null)
        tecla(KeyEvent.KEYCODE_BACK)

        // Direita duas vezes leva aos pontinhos; outra tecla desiste; OK abre
        tecla(KeyEvent.KEYCODE_DPAD_RIGHT)
        esperar(2_000)
        tecla(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("duas vezes devagar não vale", !achar(Pontinhos::class.java)!!.marcado)
        esperar(2_000)
        tecla(KeyEvent.KEYCODE_DPAD_RIGHT); tecla(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(achar(Pontinhos::class.java)!!.marcado)
        foto("11-pontinhos")
        tecla(KeyEvent.KEYCODE_DPAD_LEFT)
        assertTrue(!achar(Pontinhos::class.java)!!.marcado && achar(MenuView::class.java) == null)
        esperar(2_000)
        tecla(KeyEvent.KEYCODE_DPAD_RIGHT); tecla(KeyEvent.KEYCODE_DPAD_RIGHT)
        tecla(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue("OK nos pontinhos abre o menu", achar(MenuView::class.java) != null)
        tecla(KeyEvent.KEYCODE_BACK)
        assertTrue(achar(MenuView::class.java) == null)

        tecla(KeyEvent.KEYCODE_DPAD_CENTER, 2_000)
        assertTrue("2 segundos não abrem o menu", achar(MenuView::class.java) == null)

        tecla(KeyEvent.KEYCODE_DPAD_CENTER, 3_200)
        assertTrue("3 segundos abrem", achar(MenuView::class.java) != null)
        assertTrue("soltar o OK não escolhe nada", a.simples())
        foto("4-menu")

        achar(MenuView::class.java)!!.focar(4); esperar()
        tecla(KeyEvent.KEYCODE_DPAD_CENTER)
        foto("5-ajustes")
        tecla(KeyEvent.KEYCODE_BACK)
        achar(MenuView::class.java)!!.focar(0); esperar()
        tecla(KeyEvent.KEYCODE_DPAD_CENTER)
        esperar(500)
        assertTrue(!a.simples() && achar(Navegador::class.java) != null)
        foto("6-completo")

        // Tocar o canal adulto não muda o canal guardado
        a.tocar(app.banco.itens(id, CANAL)[4], app.banco.itens(id, CANAL))
        esperar()
        assertEquals("c4", a.rep.atual?.chave)
        assertEquals("c5", app.ajustes.ultimo(id))
    }

    @Test @Config(sdk = [35], qualifiers = "w800dp-h1280dp-port-hdpi")
    fun tablet() {
        preparar()
        app.ajustes.simplificado = false
        abrir(toque = true)
        a.abrirNavegador()
        esperar(500)
        foto("7-tablet")
    }
}
