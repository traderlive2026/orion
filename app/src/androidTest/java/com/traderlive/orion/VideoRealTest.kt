package com.traderlive.orion

import android.app.Instrumentation
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Toca vídeo de verdade em um aparelho ou emulador, contra testes/servidor.py. */
@RunWith(AndroidJUnit4::class)
class VideoRealTest {
    private val ins: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app get() = ins.targetContext.applicationContext as App
    private val base = InstrumentationRegistry.getArguments().getString("servidor") ?: "http://10.0.2.2:8900"
    private lateinit var a: MainActivity
    private var fonte = 0L

    private fun <T> naTela(f: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
    private fun contar(t: String) { Log.i("ORION_TESTE", t); println(t) }
    private fun ate(ms: Long, c: () -> Boolean): Long {
        val i = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - i < ms) { if (naTela(c)) return SystemClock.elapsedRealtime() - i; Thread.sleep(40) }
        return -1
    }

    private val canais = listOf(
        "HLS H264" to "/hls/h264/index.m3u8", "HLS H265" to "/hls/h265/index.m3u8", "TS H264" to "/ts/h264/a.ts", "TS H265" to "/ts/h265/a.ts",
        "Rede fraca HLS" to "/hls/fraca/index.m3u8", "Rede falha TS" to "/ts/h264/b.ts?pausa=4&cada=18", "Cai TS" to "/ts/h264/c.ts?cai=12",
        "Mudo" to "/mudo.ts", "Nao existe" to "/nada.m3u8", "Pessima HLS" to "/hls/pessima/index.m3u8", "Oscila HLS" to "/hls/oscila/index.m3u8", "Sem extensao" to "/semext/canal", "Redireciona" to "/vai/canal.ts", "Quatro K" to "/hls/uhd/index.m3u8",
    ) + List(60) { "Extra $it" to "/hls/h264/index.m3u8?$it" }

    @Before fun abrir() {
        app.enderecoPainel = ""
        ins.setInTouchMode(false)
        val b = app.banco
        b.fontes().forEach { b.apagar(it.id) }
        fonte = b.salvar(Fonte(nome = "Teste", tipo = M3U, url = "$base/x"))
        b.substituir(fonte) { add -> canais.forEachIndexed { i, (n, u) -> add(Item(chave = "c$i", nome = n, url = base + u, categoria = "A", logo = "$base/logo/$i.png")) } }
        app.ajustes.fonte = fonte
        app.ajustes.simplificado = true
        app.ajustes.gravarUltimo(b.itens(fonte, CANAL)[0])
        val t = SystemClock.elapsedRealtime()
        a = ins.startActivitySync(Intent(ins.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        contar("tela pronta em ${SystemClock.elapsedRealtime() - t} ms")
    }

    @After fun fechar() { naTela { a.finish() }; ins.waitForIdleSync() }

    private fun tocar(n: String) = naTela { val l = app.banco.itens(fonte, CANAL); a.tocar(l.first { it.nome == n }, l) }
    private fun abriu(ms: Long) = ate(ms) { a.rep.player.playbackState == Player.STATE_READY && a.rep.player.videoSize.width > 0 && a.rep.player.isPlaying }
    private fun cortina(v: View = a.window.decorView): Boolean {
        if (v.background is android.graphics.drawable.ColorDrawable && (v.background as android.graphics.drawable.ColorDrawable).color == android.graphics.Color.BLACK && v.javaClass == View::class.java) return v.visibility == View.VISIBLE
        return v is ViewGroup && (0 until v.childCount).any { cortina(v.getChildAt(it)) }
    }

    /** Assiste por [seg] segundos e confere se o vídeo realmente andou. */
    private fun assistir(n: String, seg: Int, maxTravadas: Int) {
        tocar(n)
        val t = abriu(30_000)
        assertTrue("$n não abriu", t >= 0)
        val preta = ate(12_000) { !cortina() }
        assertTrue("$n: a tela preta não saiu", preta >= 0)
        val p0 = naTela { a.rep.player.currentPosition }
        val i = SystemClock.elapsedRealtime()
        var parado = 0L
        while (SystemClock.elapsedRealtime() - i < seg * 1000L) { if (!naTela { a.rep.player.isPlaying }) parado += 100; Thread.sleep(100) }
        val r = naTela {
            val c = a.rep.player.videoDecoderCounters
            c?.ensureUpdated()
            contar("$n: abriu em $t ms, travadas ${a.rep.travadas}, congelou ${a.rep.congeladas}, parado $parado ms em ${seg}s, quadros perdidos ${c?.droppedBufferCount} de ${c?.renderedOutputBufferCount}, guardado ${a.rep.player.totalBufferedDuration} ms, ${a.rep.detalhes()}")
            a.rep.travadas to a.rep.player.currentPosition
        }
        assertTrue("$n travou ${r.first} vezes", r.first <= maxTravadas)
        assertTrue("$n ficou parado $parado ms", parado <= 3_500 + maxTravadas * 8_000 + 5_000 * (seg / 30))
        assertTrue("$n não andou", r.second != p0)
    }

    /** Canal com 720p e 4K: a opção 4K abre em 4K mesmo com a tela do emulador em 1080p; "Até 1080p" fica no 720p. */
    @Test fun a9_quatroK() {
        try {
            for ((q, altura) in listOf(1 to 2160, 1080 to 720)) {
                naTela { app.ajustes.qualidade = q; a.rep.aplicarQualidade() }
                tocar("Quatro K")
                val t = abriu(40_000)
                Thread.sleep(6_000)
                val h = naTela { a.rep.player.videoSize.height }
                contar("4K, opção $q: abriu em $t ms em ${naTela { a.rep.detalhes() }}, tela ${naTela { a.windowManager.defaultDisplay.mode }}")
                if (android.os.Build.VERSION.SDK_INT >= 30) assertEquals("opção $q", altura, h)
            }
        } finally { naTela { app.ajustes.qualidade = 0; a.rep.aplicarQualidade() } }
    }

    @Test fun a1_formatos() {
        assertTrue("não abriu sozinho no último canal", abriu(30_000) >= 0)
        for (n in listOf("HLS H264", "HLS H265", "TS H264", "TS H265")) assistir(n, 20, 0)
    }

    @Test fun a2_redeFraca() {
        assistir("Rede fraca HLS", 60, 1)
        assistir("Oscila HLS", 60, 2)
        // Internet mais lenta que o canal: impossível não pausar, mas não pode desistir nem dizer que caiu
        tocar("Pessima HLS")
        assertTrue("não abriu na internet péssima", abriu(60_000) >= 0)
        var tocando = 0; var caiu = 0
        repeat(600) { naTela { if (a.rep.player.isPlaying) tocando++; if (!a.rep.comSinal) caiu++ }; Thread.sleep(100) }
        contar("Pessima HLS: congelou ${naTela { a.rep.congeladas }}, tocou ${tocando / 10} s de 60, travadas ${naTela { a.rep.travadas }}, disse que caiu $caiu vezes")
        assertTrue("tocou pouco: $tocando", tocando > 220)
        assertEquals("tratou lentidão como queda", 0, caiu)
    }

    @Test fun a7_enderecosDiferentes() { assistir("Sem extensao", 8, 0); assistir("Redireciona", 8, 0) }

    /** A rede para 4 segundos a cada 18: pode travar no começo, mas precisa aprender e parar de travar. */
    @Test fun a3_redeComFalhas() {
        assistir("Rede falha TS", 60, 2)
        val antes = naTela { a.rep.travadas }
        Thread.sleep(60_000)
        val depois = naTela { a.rep.travadas }
        contar("Rede falha TS: $antes travadas no 1o minuto, ${depois - antes} no 2o")
        assertTrue("continuou travando", depois - antes == 0)
    }

    @Test fun a4_servidorQueCai() {
        tocar("Cai TS")
        assertTrue(abriu(30_000) >= 0)
        // A conexão cai a cada 12 segundos: mede a maior falta de imagem em 45 segundos
        var falta = 0L; var maior = 0L
        repeat(450) { if (naTela { a.rep.player.isPlaying }) falta = 0 else { falta += 100; maior = maxOf(maior, falta) }; Thread.sleep(100) }
        contar("Cai TS: maior parada depois de queda $maior ms")
        assertTrue("demorou $maior ms para voltar", maior < 6_000)
        naTela { a.tocar(app.banco.itens(fonte, CANAL)[7], app.banco.itens(fonte, CANAL)) }
        assertTrue("servidor mudo precisa avisar", ate(25_000) { !a.rep.comSinal } >= 0)
        tocar("Nao existe")
        assertTrue("canal que não existe precisa avisar", ate(20_000) { !a.rep.comSinal } >= 0)
        assertTrue("imagem do canal anterior ficou na tela", naTela { cortina() })
        assistir("HLS H264", 8, 0)
    }

    @Test fun a5_trocaRapida() {
        abriu(30_000)
        repeat(3) {
            repeat(25) { ins.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN); Thread.sleep(60) }
            Thread.sleep(300)
            repeat(25) { ins.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP); Thread.sleep(60) }
        }
        val t = abriu(20_000)
        contar("depois de 150 trocas seguidas abriu em $t ms no canal ${naTela { a.rep.atual?.nome }}")
        assertTrue(t >= 0)
        assertEquals("HLS H264", naTela { a.rep.atual?.nome })
        val tempos = (1..8).map { ins.sendKeyDownUpSync(if (it % 2 == 1) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP); Thread.sleep(320); abriu(20_000) + 320 }
        contar("troca de canal: $tempos ms")
        assertTrue(tempos.none { it < 320 })
    }

    /** 20 minutos ligado, trocando de canal às vezes: não pode parar nem ir enchendo a memória. */
    @Test fun a8_maratona() {
        fun mem(): Int { Runtime.getRuntime().gc(); Thread.sleep(500); return (android.os.Debug.getPss() / 1024).toInt() }
        abriu(30_000)
        val nomes = listOf("HLS H264", "TS H264", "HLS H265", "Extra 7", "TS H265")
        val m = ArrayList<Int>(); var maior = 0L
        for (min in 0 until 20) {
            tocar(nomes[min % nomes.size])
            assertTrue("não abriu no minuto $min", abriu(20_000) >= 0)
            var falta = 0L
            repeat(550) { if (naTela { a.rep.player.isPlaying }) falta = 0 else { falta += 100; maior = maxOf(maior, falta) }; Thread.sleep(100) }
            m += mem()
        }
        contar("maratona de 20 min: maior parada $maior ms, memória por minuto em MB $m")
        assertTrue("ficou parado $maior ms", maior < 8_000)
        assertTrue("memória crescendo: $m", m.takeLast(5).average() < m.subList(3, 8).average() * 1.25 + 10)
    }

    @Test fun a6_sairEVoltar() {
        abriu(30_000)
        repeat(4) {
            ins.uiAutomation.executeShellCommand("input keyevent KEYCODE_HOME").close()
            // Logo depois de voltar, o sistema pode ignorar o botão Início: aperta de novo
            for (x in 1..4) if (ate(4_000) { a.window.decorView.windowVisibility != View.VISIBLE } >= 0) break else ins.uiAutomation.executeShellCommand("input keyevent KEYCODE_HOME").close()
            assertTrue("continuou tocando em segundo plano", ate(3_000) { !a.rep.player.isPlaying } >= 0)
            ins.targetContext.startActivity(Intent(ins.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            assertTrue("não voltou", abriu(20_000) >= 0)
        }
        contar("saiu e voltou 4 vezes sem problema")
    }
}
