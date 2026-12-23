package com.traderlive.orion

import android.content.Intent
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import kotlin.concurrent.thread

/** Atualização contra um servidor que derruba a conexão no meio. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class AtualizacaoTest {
    private val app get() = RuntimeEnvironment.getApplication() as App
    private val apk = ByteArray(1_500_000) { (it * 31 + it / 7).toByte() }
    private val soma = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private lateinit var srv: ServerSocket
    private val base get() = "http://127.0.0.1:${srv.localPort}"
    private var codigo = 999
    private var quedas = 0
    private val pedidos = java.util.Collections.synchronizedList(ArrayList<Int>())

    @Before fun subir() {
        app.enderecoPainel = ""
        srv = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (!srv.isClosed) runCatching { srv.accept().use { s ->
                val r = s.getInputStream().bufferedReader()
                val alvo = r.readLine().split(' ')[1]
                val cab = generateSequence { r.readLine()?.takeIf { it.isNotEmpty() } }.associate { it.substringBefore(':').lowercase() to it.substringAfter(": ") }
                val o = s.getOutputStream()
                if (alvo.startsWith("/v")) {
                    val j = """{"codigo":$codigo,"nome":"9.9","apk":"$base/a.apk","sha256":"$soma","novidades":"Lista de cima a baixo e atualização mais fácil."}""".toByteArray()
                    o.write("HTTP/1.1 200 OK\r\nContent-Length: ${j.size}\r\nConnection: close\r\n\r\n".toByteArray()); o.write(j)
                } else {
                    val de = cab["range"]?.substringAfter("bytes=")?.substringBefore('-')?.toInt() ?: 0
                    pedidos += de
                    val ate = if (quedas-- > 0) minOf(apk.size, de + 400_000) else apk.size
                    o.write("HTTP/1.1 ${if (de > 0) "206 Partial Content" else "200 OK"}\r\nContent-Length: ${apk.size - de}\r\nConnection: close\r\n\r\n".toByteArray())
                    o.write(apk, de, ate - de)
                }
                o.flush()
            } }
        }
        Atualizador.url = "$base/v"
        File(app.cacheDir, "atualizacao").deleteRecursively()
    }

    @After fun parar() { srv.close(); Atualizador.ouvinte = null }

    private fun esperar(seg: Int = 10, c: () -> Boolean) { repeat(seg * 25) { shadowOf(Looper.getMainLooper()).idle(); if (c()) return; Thread.sleep(40) }; fail("não aconteceu. Na tela: ${textos()}") }
    private lateinit var a: MainActivity
    private fun textos(v: View = a.window.decorView): String = when {
        v.visibility != View.VISIBLE -> ""
        v is TextView -> v.text.toString() + " | "
        v is ViewGroup -> (0 until v.childCount).joinToString("") { textos(v.getChildAt(it)) }
        else -> ""
    }
    private fun clicar(t: String, v: View = a.window.decorView): Boolean = when {
        v.visibility != View.VISIBLE -> false
        v is TextView && v.text.toString() == t -> v.performClick()
        v is ViewGroup -> (v.childCount - 1 downTo 0).any { clicar(t, v.getChildAt(it)) }
        else -> false
    }
    private fun foto(nome: String) {
        val v = a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b).apply { drawColor(0xFF31566B.toInt()) })
        File("build/telas").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun abrir() {
        val id = app.banco.salvar(Fonte(nome = "Casa", tipo = M3U, url = "http://127.0.0.1:9/l"))
        app.banco.substituir(id) { it(Item(chave = "c", nome = "Um", url = "http://127.0.0.1:9/1")) }
        app.ajustes.fonte = id
        a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
    }

    @Test fun continuaDeOndeParou() {
        quedas = 3
        var ultimo = 0L
        val f = Atualizador.baixar(app, Atualizador.procurar()!!) { feito, total -> ultimo = feito; assertEquals(apk.size.toLong(), total) }
        assertArrayEquals(apk, f.readBytes())
        assertTrue("nunca volta do zero: $pedidos", pedidos.size == 4 && pedidos.drop(1).all { it > 0 } && pedidos == pedidos.sorted())
        assertTrue(ultimo > 0)
        pedidos.clear()
        Atualizador.baixar(app, Atualizador.procurar()!!)
        assertEquals("já baixado: não baixa de novo", 0, pedidos.size)
        f.writeBytes(ByteArray(10))
        assertArrayEquals("arquivo estragado no aparelho: baixa de novo", apk, Atualizador.baixar(app, Atualizador.procurar()!!).readBytes())
    }

    @Test fun cancelarParaNaHora() {
        val t = System.currentTimeMillis()
        val r = runCatching { Atualizador.baixar(app, Atualizador.procurar()!!) { _, _ -> throw ErroLista("Cancelado") } }
        assertEquals("Cancelado", r.exceptionOrNull()?.message)
        assertTrue("não fica tentando de novo", System.currentTimeMillis() - t < 3_000 && pedidos.size == 1)
    }

    @Test fun jaEstaNaUltima() {
        codigo = BuildConfig.VERSION_CODE
        abrir()
        a.abrirAtualizacao()
        esperar { "Você já está na última versão" in textos() }
        foto("12-ja-na-ultima")
        assertTrue(clicar("Fechar"))
        assertFalse("última" in textos())
    }

    @Test fun semInternetExplica() {
        Atualizador.url = "http://127.0.0.1:9/v"
        abrir()
        a.abrirAtualizacao()
        esperar { "Não consegui procurar" in textos() }
        Atualizador.url = "$base/v"
        assertTrue(clicar("Tentar de novo"))
        esperar { "Versão 9.9 disponível" in textos() }
    }

    @Test fun caminhoInteiro() {
        abrir()
        a.abrirAtualizacao()
        esperar { "Versão 9.9 disponível" in textos() }
        foto("13-versao-nova")
        val pm = shadowOf(app.packageManager)
        pm.setCanRequestPackageInstalls(false)
        assertTrue(clicar("Atualizar agora"))
        assertTrue("Falta uma permissão" in textos())
        foto("14-permissao")
        shadowOf(app).clearNextStartedActivities()
        clicar("Abrir a permissão")
        assertEquals("android.settings.MANAGE_UNKNOWN_APP_SOURCES", shadowOf(app).nextStartedActivity.action)
        // Liberou e voltou: continua sem apertar nada
        pm.setCanRequestPackageInstalls(true)
        quedas = 1
        a.onResume()
        esperar { app.packageManager.packageInstaller.mySessions.isNotEmpty() }
        fun chega(estado: Int, msg: String? = null) = InstalacaoReceiver().onReceive(app, Intent().putExtra(PackageInstaller.EXTRA_STATUS, estado).putExtra(Intent.EXTRA_INTENT, Intent("instalador")).putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, msg))
        chega(PackageInstaller.STATUS_PENDING_USER_ACTION)
        assertTrue("Confirme na tela do aparelho" in textos())
        foto("15-confirmar")
        assertEquals("instalador", shadowOf(app).nextStartedActivity.action)
        assertTrue("perdeu a tela do instalador: dá para abrir de novo", clicar("Abrir a instalação de novo"))
        assertEquals("instalador", shadowOf(app).nextStartedActivity.action)
        chega(PackageInstaller.STATUS_FAILURE_ABORTED)
        assertTrue("A instalação foi cancelada" in textos())
        chega(PackageInstaller.STATUS_FAILURE_STORAGE)
        assertTrue("Falta espaço" in textos())
        chega(PackageInstaller.STATUS_FAILURE_INVALID, "INSTALL_FAILED")
        assertTrue("O aparelho não aceitou" in textos())
        // Segunda tentativa vai pela tela comum de abrir APK
        clicar("Tentar de novo")
        esperar { "Confirme na tela" in textos() }
        val i = shadowOf(app).nextStartedActivity
        assertEquals("application/vnd.android.package-archive", i.type)
        assertArrayEquals(apk, app.contentResolver.openInputStream(i.data!!)!!.readBytes())
    }

    /** Fecha no meio do download: nada aparece depois. */
    @Test fun fecharNoMeio() {
        abrir()
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        a.abrirAtualizacao()
        esperar { "disponível" in textos() }
        quedas = 9
        clicar("Atualizar agora")
        clicar("Cancelar")
        assertTrue("OK apertado duas vezes não cancela", "Baixando" in textos())
        Thread.sleep(1_300)
        clicar("Cancelar")
        repeat(90) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(30) }
        assertEquals(0, app.packageManager.packageInstaller.mySessions.size)
        assertFalse("Atualização do Órion" in textos())
    }
}
