package com.traderlive.orion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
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

    @Test fun colarLinkCompleto() {
        abrir()
        esperar()
        val f = achar(Formulario::class.java)!!
        val campos = ArrayList<android.widget.EditText>()
        fun ver(v: View) { if (v is android.widget.EditText) campos += v; if (v is ViewGroup) for (k in 0 until v.childCount) ver(v.getChildAt(k)) }
        ver(f)
        campos[1].setText("Link: http://srv.com:80/get.php?username=ana&password=1234&type=m3u_plus&output=hls")
        esperar()
        assertEquals(listOf("http://srv.com:80", "ana", "1234"), campos.subList(1, 4).map { it.text.toString() })
        foto("20-link")
    }

    @Test fun abrirAoLigarATv() {
        preparar()
        abrir()
        val m = RuntimeEnvironment.getApplication()
        fun abriuSozinho(): Boolean { while (shadowOf(m).nextStartedActivity != null) Unit; Inicio.abrir(m); return shadowOf(m).nextStartedActivity != null }
        App.naTela = false
        assertEquals("desligado de fábrica", false, abriuSozinho())
        app.ajustes.abrirAoLigar = true
        assertEquals(true, abriuSozinho())
        App.naTela = true
        assertEquals("já aberto", false, abriuSozinho())
    }

    @Test fun textosDoRodape() {
        assertEquals("6,2 Mb/s", Reprodutor.velocidade(6_200_000))
        assertEquals("480 kb/s", Reprodutor.velocidade(480_000))
        assertEquals("H.265", Reprodutor.nomeCodec("video/hevc"))
        abrir()
        val f = Faixa(a).apply { mostrar("003", Item(chave = "n", nome = "Canal Natureza", url = "")); margem(0, 1920); detalhe("3840 × 2160  ·  H.265  ·  50 fps"); medida(18_400_000, 14_000) }
        (a.window.decorView as ViewGroup).apply { removeAllViews(); addView(f, android.widget.FrameLayout.LayoutParams(-1, 456, android.view.Gravity.BOTTOM)) }
        esperar()
        foto("10-rodape")
        // Pior caso: imagem clara atrás e nomes compridos
        val canais = (1..40).map { Item(chave = "l$it", nome = "TV Comunitária da Cidade $it HD Alternativo", url = "") }
        val l = ListaSimples(a) {}
        f.mostrar("039", canais[38]); f.margem(ListaSimples.EMBAIXO * 2, 1920); f.medida(5_800_000, 9_000)
        (a.window.decorView as ViewGroup).apply {
            setBackgroundColor(0xFFC8D4DC.toInt())
            addView(l.sombra, 0, android.widget.FrameLayout.LayoutParams(ListaSimples.SOMBRA * 2, -1)); addView(l, android.widget.FrameLayout.LayoutParams((ListaSimples.LARGURA + ListaSimples.BORDA) * 2, -1)); l.mostrar(canais, 38)
        }
        esperar(800)
        foto("10-claro")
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

        // Trocar de canal não mostra os pontinhos
        assertEquals(View.GONE, achar(Pontinhos::class.java)!!.visibility)
        // Direita três vezes leva aos pontinhos; outra tecla desiste; OK abre
        tecla(KeyEvent.KEYCODE_DPAD_RIGHT)
        esperar(2_000)
        tecla(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("duas vezes devagar não vale", !achar(Pontinhos::class.java)!!.marcado)
        esperar(2_000)
        tecla(KeyEvent.KEYCODE_DPAD_RIGHT); tecla(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("duas vezes não bastam", !achar(Pontinhos::class.java)!!.marcado)
        tecla(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(achar(Pontinhos::class.java)!!.marcado)
        foto("11-pontinhos")
        tecla(KeyEvent.KEYCODE_DPAD_LEFT)
        assertTrue(!achar(Pontinhos::class.java)!!.marcado && achar(MenuView::class.java) == null)
        esperar(2_000)
        tecla(KeyEvent.KEYCODE_DPAD_RIGHT); tecla(KeyEvent.KEYCODE_DPAD_RIGHT); tecla(KeyEvent.KEYCODE_DPAD_RIGHT)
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

        achar(MenuView::class.java)!!.focar(5); esperar()
        tecla(KeyEvent.KEYCODE_DPAD_CENTER)
        foto("5-ajustes")
        tecla(KeyEvent.KEYCODE_BACK)
        achar(MenuView::class.java)!!.focar(0); esperar()
        tecla(KeyEvent.KEYCODE_DPAD_CENTER)
        esperar(500)
        assertTrue(!a.simples() && achar(Navegador::class.java) != null)
        foto("6-completo")

        // Tocar o canal adulto pede a senha e não muda o canal guardado
        a.fecharTudo()
        a.tocar(app.banco.itens(id, CANAL)[4], app.banco.itens(id, CANAL))
        esperar()
        assertEquals("sem senha não toca", "c5", a.rep.atual?.chave)
        senha("0000")
        assertEquals("c4", a.rep.atual?.chave)
        assertEquals("c5", app.ajustes.ultimo(id))
    }

    private fun senha(s: String) { assertTrue("pede a senha", achar(TelaSenha::class.java) != null); s.forEach { tecla(KeyEvent.KEYCODE_0 + (it - '0')) }; esperar(300) }

    @Test fun adultos() {
        val id = preparar()
        TelaSenha.zerar()
        app.ajustes.gravarUltimo(app.banco.itens(id, CANAL)[3])
        abrir()
        esperar(2_000)
        val total = app.banco.itens(id, CANAL).size
        // Escondido de fábrica: nem na lista, nem por número, nem no modo completo
        repeat(total + 2) { tecla(KeyEvent.KEYCODE_DPAD_DOWN); esperar(800); assertTrue(a.rep.atual?.adulto == false && achar(TelaSenha::class.java) == null) }
        assertTrue(app.banco.categorias(id, CANAL, semAdultos = true).none { it.first == "Adultos" })
        assertEquals(total - 1, app.banco.categorias(id, CANAL, semAdultos = true).sumOf { it.second })

        // Ligar pede a senha; errada não liga, voltar também não
        a.menuPontos(); achar(MenuView::class.java)!!.focar(4); esperar()
        foto("16-menu-adultos")
        tecla(KeyEvent.KEYCODE_DPAD_CENTER)
        foto("17-senha")
        senha("1234")
        assertTrue(!app.ajustes.mostrarAdultos && achar(TelaSenha::class.java) != null)
        tecla(KeyEvent.KEYCODE_BACK)
        assertTrue(!app.ajustes.mostrarAdultos && achar(TelaSenha::class.java) == null && achar(MenuView::class.java) != null)
        tecla(KeyEvent.KEYCODE_DPAD_CENTER)
        senha("0000")
        assertTrue(app.ajustes.mostrarAdultos && achar(MenuView::class.java) != null)
        a.fecharTudo()

        // Saiu do app e voltou: a senha volta a ser pedida
        val ctl = org.robolectric.util.ReflectionHelpers.getField<Boolean>(a, "liberado")
        assertTrue(ctl)
        org.robolectric.util.ReflectionHelpers.setField(a, "liberado", false)
        fun ir(n: String) { n.forEach { tecla(KeyEvent.KEYCODE_0 + (it - '0')) }; esperar(1_600); esperar(800) }
        ir("4")
        assertEquals("c3", a.rep.atual?.chave)
        tecla(KeyEvent.KEYCODE_DPAD_DOWN); esperar(300)
        assertTrue("passando depressa não pergunta", achar(TelaSenha::class.java) == null)
        esperar(800)
        assertEquals("o canal de antes continua", "c3", a.rep.atual?.chave)
        assertTrue(achar(TelaSenha::class.java) != null)
        tecla(KeyEvent.KEYCODE_BACK); esperar(300)
        assertEquals("sem senha pula o adulto", "c5", a.rep.atual?.chave)
        ir("5")
        tecla(KeyEvent.KEYCODE_BACK); esperar(300)
        assertEquals("digitou o número e desistiu: fica onde estava", "c5", a.rep.atual?.chave)
        ir("5")
        senha("9999"); assertEquals("c5", a.rep.atual?.chave)
        senha("0000"); assertEquals("c4", a.rep.atual?.chave)

        // Esconder de novo tira do ar na hora
        a.menuPontos(); achar(MenuView::class.java)!!.focar(4); esperar(); tecla(KeyEvent.KEYCODE_DPAD_CENTER); esperar(500)
        assertTrue(!app.ajustes.mostrarAdultos && a.rep.atual?.adulto == false)
        a.fecharTudo()

        // Cinco erros seguidos: espera
        a.menuPontos(); achar(MenuView::class.java)!!.focar(4); esperar(); tecla(KeyEvent.KEYCODE_DPAD_CENTER)
        repeat(5) { senha("1111") }
        senha("0000")
        assertTrue("bloqueado por 30 segundos", !app.ajustes.mostrarAdultos)
        esperar(31_000)
        senha("0000")
        assertTrue(app.ajustes.mostrarAdultos)
    }

    @Test fun canaisRepetidos() {
        val id = preparar()
        // Servidor que anota o que foi pedido e responde sempre "não existe"
        val pedidos = java.util.Collections.synchronizedList(ArrayList<String>())
        val servidor = java.net.ServerSocket(0)
        Thread {
            runCatching {
                while (true) servidor.accept().use { s ->
                    pedidos += s.getInputStream().bufferedReader().readLine().orEmpty().split(' ').getOrElse(1) { "" }
                    s.getOutputStream().write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                }
            }
        }.start()
        val nomes = listOf("Globo SD", "Globo HD", "Globo FHD", "Band HD", "Band SD", "SBT")
        app.banco.substituir(id) { add -> nomes.forEachIndexed { n, s -> add(Item(chave = "c$n", num = n + 1, nome = s, categoria = "Abertos", url = "http://127.0.0.1:${servidor.localPort}/c$n")) } }
        app.ajustes.simplificado = false
        app.ajustes.filtro = Filtro.SEM_REPETIDOS
        abrir()
        a.abrirNavegador(); esperar(600); esperar(600)
        foto("20-sem-repetidos")
        fun textos(v: android.view.View): List<String> = when (v) {
            is android.widget.TextView -> listOf(v.text.toString())
            is android.view.ViewGroup -> (0 until v.childCount).flatMap { textos(v.getChildAt(it)) }
            else -> emptyList()
        }
        val naTela = textos(a.window.decorView)
        assertTrue(naTela.toString(), "Globo" in naTela && "Band" in naTela && "SBT" in naTela && naTela.none { it.startsWith("Globo ") })
        assertTrue("o nome da lista não aparece", "Casa" !in naTela)

        // Não abriu a melhor: tenta as outras cópias do mesmo canal
        var voltas = 0
        while (voltas++ < 90 && !listOf("/c2", "/c1", "/c0").all { it in pedidos }) { esperar(1_000); Thread.sleep(50) }
        assertTrue(pedidos.toString(), listOf("/c2", "/c1", "/c0").all { it in pedidos })
        assertTrue("só as cópias do mesmo canal: $pedidos", pedidos.none { it in listOf("/c3", "/c4", "/c5") })
        servidor.close()
    }

    private fun toqueEm(x: Float, y: Float) {
        val t = android.os.SystemClock.uptimeMillis()
        for (acao in intArrayOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP))
            android.view.MotionEvent.obtain(t, t, acao, x, y, 0).let { a.dispatchTouchEvent(it); it.recycle() }
        esperar()
    }

    @Test @Config(sdk = [35], qualifiers = "w800dp-h1280dp-port-hdpi", fontScale = 1.2f)
    fun tabletGiraETresToques() {
        preparar()
        app.ajustes.simplificado = false
        val c = Robolectric.buildActivity(MainActivity::class.java)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        a = c.setup().visible().get(); esperar()
        a.abrirNavegador(); esperar(600); esperar(600)
        foto("22-tablet-em-pe")
        val nav = achar(Navegador::class.java)!!
        val corpo = nav.getChildAt(1) as android.widget.LinearLayout
        assertEquals(android.widget.LinearLayout.VERTICAL, corpo.orientation)
        RuntimeEnvironment.setQualifiers("+w1280dp-h800dp-land")
        c.configurationChange(); esperar(600); esperar(600)
        foto("23-tablet-deitado")
        assertTrue("a mesma tela", achar(Navegador::class.java) === nav)
        assertEquals("girou: igual à TV", android.widget.LinearLayout.HORIZONTAL, corpo.orientation)
        assertTrue("imagem à direita", corpo.getChildAt(1).left > corpo.getChildAt(0).left)

        // Modo simplificado: três toques no canto de cima à direita abrem o menu
        app.ajustes.simplificado = true
        a.fecharTudo(); esperar(600)
        val x = a.window.decorView.width - 40f
        toqueEm(x, 40f); toqueEm(x, 40f)
        assertTrue("dois toques ainda não", achar(MenuView::class.java) == null)
        toqueEm(x, 40f); esperar(600)
        assertTrue("três toques abrem o menu", achar(MenuView::class.java) != null)
        foto("24-tres-toques")
    }

    @Test fun filtroDeQualidade() {
        val l = listOf("Globo SD", "Globo HD", "Globo FHD", "Globo 4K", "Band HD", "SBT", "TNT UHD")
            .mapIndexed { n, s -> Item(chave = "c$n", num = n + 1, nome = s, url = "u") }
        fun nomes(f: Filtro) = f.aplicar(l, 3).map { it.chave }
        assertEquals(7, nomes(Filtro.TODOS).size)
        assertEquals(listOf("c2", "c4", "c5", "c6"), nomes(Filtro.SEM_REPETIDOS))
        assertEquals(listOf("c1", "c4", "c5"), nomes(Filtro.HD))
        assertEquals(listOf("c2"), nomes(Filtro.FULL_HD))
        assertEquals(listOf("c3", "c6"), nomes(Filtro.UHD))
        assertEquals(listOf("c2", "c6"), nomes(Filtro.FULL_HD_E_4K))
        assertEquals("o 4K fica de reserva", listOf("c3"), Filtro.FULL_HD_E_4K.aplicar(l, 3)[0].outros.map { it.chave })
    }

    @Test fun resolucaoRealValeMaisQueONome() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("teste-res", 0)
        Repetidos.lembrarEm(prefs)
        val falso = Item(chave = "a", num = 1, nome = "Band UHD", url = "u")
        val escondido = Item(chave = "b", num = 2, nome = "Canal Sem Marca", url = "u")
        val l = listOf(falso, escondido)
        assertEquals(listOf("a"), Filtro.UHD.aplicar(l, 3).map { it.chave })
        Repetidos.medir(falso, 1920, 1080)
        Repetidos.medir(escondido, 3840, 2160)
        assertEquals(listOf("b"), Filtro.UHD.aplicar(l, 3).map { it.chave })
        assertEquals(listOf("a"), Filtro.FULL_HD.aplicar(l, 3).map { it.chave })
        Repetidos.lembrarEm(prefs)
        assertEquals("continua guardado", listOf("b"), Filtro.UHD.aplicar(l, 3).map { it.chave })
        prefs.edit().clear().commit()
        Repetidos.lembrarEm(prefs)
    }

    @Test fun minhaRegiao() {
        val nomes = listOf("Globo SP FHD", "Globo RPC Cascavel FHD", "Globo TV Verdes Mares HD", "Globo Rede Amazonica Rio Branco",
            "Globo HD", "GloboNews", "Record News", "Record CE", "Record RBS Pelotas", "SBT SP", "BBB Camera 1", "BBB Camera 2", "Record Fazenda Cam 3", "Globo RBS TV Santa Maria")
        val l = nomes.mapIndexed { n, s -> Item(chave = s, num = n + 1, nome = s, url = "u") }
        val tem = Regiao.presentes(l, "CE")
        assertEquals(setOf("globo", "record"), tem)
        assertEquals(listOf("Globo TV Verdes Mares HD", "Globo HD", "GloboNews", "Record News", "Record CE",
            "SBT SP", "BBB Camera 1", "BBB Camera 2", "Record Fazenda Cam 3"), Regiao.filtrar(l, "CE", tem).map { it.nome })
        assertEquals("a lista não tem SBT do Sul: ele fica", listOf("Globo RPC Cascavel FHD", "Globo HD", "GloboNews", "Record News",
            "Record RBS Pelotas", "SBT SP", "BBB Camera 1", "BBB Camera 2", "Record Fazenda Cam 3", "Globo RBS TV Santa Maria"),
            Regiao.filtrar(l, "Sul", Regiao.presentes(l, "Sul")).map { it.nome })
        assertEquals(setOf("AC"), Regiao.ler("Globo Rede Amazonica Rio Branco")?.second)
        assertEquals(setOf("MS"), Regiao.ler("SBT Mato Grosso do Sul")?.second)
        assertEquals(l, Regiao.filtrar(l, "", emptySet()))
    }

    /** Nomes como vieram na lista dele: "RecordTV" tudo junto. */
    @Test fun regiaoComRecordTvJunto() {
        val nomes = listOf("RecordTV SP FHD", "RecordTV SP INTERIOR FHD", "RecordTV RJ FHD", "RecordTV RJ INTERIOR FHD",
            "RecordTV Belem do Para FHD", "RecordTV Brasilia DF FHD", "RecordTV Cabralia FHD", "RecordTV Cidade CE FHD",
            "RecordTV Franca e Ribeirao FHD", "Record News")
        val l = nomes.mapIndexed { n, s -> Item(chave = s, num = n + 1, nome = s, url = "u") }
        assertEquals(listOf("RecordTV Cidade CE FHD", "Record News"), Regiao.filtrar(l, "CE", Regiao.presentes(l, "CE")).map { it.nome })
        val resto = listOf("GO FHD", "Itapoan FHD", "Leste FHD", "Litoral Vale do Paraiba FHD", "Manaus FHD", "Minas MG FHD", "NDTV Floripa SC FHD", "Paraiba Correio FHD")
        for (n in resto) assertTrue(n, Regiao.ler("RecordTV $n")?.second?.let { it.isNotEmpty() && "CE" !in it } == true)
        assertEquals(setOf("BA"), Regiao.ler("RecordTV Cabralia FHD")?.second)
        assertEquals(setOf("PA"), Regiao.ler("RecordTV Belem do Para FHD")?.second)
    }

    @Test fun camerasDoDvr() {
        preparar(); abrir()
        app.getSharedPreferences("dvr", 0).edit().clear().commit()
        a.menuPontos(); esperar()
        assertEquals("192.168.1.108" to 554, Dvr.endereco("http://192.168.1.108:554/"))
        assertEquals("192.168.1.108" to null, Dvr.endereco(" 192.168.1.108 "))
        Dvr(a).salvar("192.168.1.108", 554, "admin", "se@nha:1#", 8)
        val u = android.net.Uri.parse(Dvr(a).url(3))
        assertEquals("admin:se@nha:1#", u.userInfo)
        assertEquals("192.168.1.108", u.host)
        assertEquals("3", u.getQueryParameter("channel"))
        assertEquals("0", u.getQueryParameter("subtype"))
        val item = fun(t: String): android.view.View {
            val todas = ArrayList<android.view.View>()
            a.window.decorView.findViewsWithText(todas, t, android.view.View.FIND_VIEWS_WITH_TEXT)
            var v = todas.first()
            while (!v.isClickable) v = v.parent as android.view.View
            return v
        }
        assertTrue("vem desativado", !app.ajustes.menuCameras)
        item("Menu Câmeras").performClick(); esperar(300)
        assertTrue("ativou", app.ajustes.menuCameras)
        a.fecharTudo(); app.ajustes.simplificado = false; a.abrirNavegador(); esperar(600)
        foto("28-botao-cameras")
        item("Câmeras").performClick(); esperar(300)
        foto("25-cameras")
        item("Câmera 2").performClick(); esperar(600)
        assertTrue("abriu a câmera", achar(TelaCameras::class.java) != null)
        foto("26-camera-aberta")
        a.voltar(); esperar(300)
        assertTrue("fechou", achar(TelaCameras::class.java) == null)
        item("Câmeras").performClick(); esperar(300)
        item("Configurar o DVR").performClick(); esperar(300)
        foto("27-dvr")
        app.getSharedPreferences("dvr", 0).edit().clear().commit()
        app.ajustes.menuCameras = false
        app.ajustes.simplificado = true
    }

    @Test fun listaComImagem() {
        val id = preparar()
        app.banco.substituir(id) { add -> repeat(40) { add(Item(chave = "c$it", nome = if (it == 21) "Canal 21 Discovery Channel Full HD Alternativo" else "Canal $it", url = "http://127.0.0.1:9/$it", categoria = if (it < 30) "Canais | Abertos" else "Canais | Documentários e Variedades")) } }
        app.ajustes.simplificado = false
        abrir()
        a.abrirNavegador(); esperar(600); esperar(600)
        val nav = achar(Navegador::class.java)!!
        fun focada(): String = (a.window.decorView.findFocus() as? LinhaView)?.nome?.text?.toString() ?: a.window.decorView.findFocus().toString()

        // Desce além do fim: nunca perde o foco, e do último volta ao primeiro
        // Nenhuma linha aparece pela metade, descendo ou subindo
        fun inteiras() {
            var v = a.window.decorView.findFocus().parent as ViewGroup
            for (k in 0 until v.childCount) v.getChildAt(k).let {
                if (it.bottom > 0 && it.top < v.height) assertTrue("cortada: ${it.top}..${it.bottom} de ${v.height}", it.top >= 0 && it.bottom <= v.height)
            }
        }
        val vistos = (1..45).map { tecla(KeyEvent.KEYCODE_DPAD_DOWN); esperar(30); inteiras(); focada() }
        repeat(20) { tecla(KeyEvent.KEYCODE_DPAD_UP); esperar(30); inteiras() }
        repeat(20) { tecla(KeyEvent.KEYCODE_DPAD_DOWN) }
        assertEquals("do último volta ao primeiro $vistos", "Canal 0", vistos[vistos.indexOf("Canal 29") + 1])
        assertTrue(vistos.toString(), vistos.all { it.startsWith("Canal ") })

        // Parou no canal: abre sozinho na imagem ao lado, sem OK. Passando depressa, não abre nenhum
        esperar(800)
        val antes = a.rep.atual?.nome
        repeat(3) { tecla(KeyEvent.KEYCODE_DPAD_DOWN) }
        shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS)
        assertEquals("ainda não parou", antes, a.rep.atual?.nome)
        esperar(800)
        val escolhido = focada()
        assertEquals(escolhido, a.rep.atual?.nome)
        assertTrue("continua na lista", achar(Navegador::class.java) != null)
        foto("6b-com-imagem")
        // OK: tela cheia. OK de novo: volta ao mesmo lugar
        tecla(KeyEvent.KEYCODE_DPAD_CENTER); esperar(600)
        assertTrue("tela cheia", achar(Navegador::class.java) == null)
        tecla(KeyEvent.KEYCODE_DPAD_CENTER); esperar(600)
        assertTrue("a mesma tela", achar(Navegador::class.java) === nav)
        assertEquals(escolhido, focada())
        // Apertou OK antes de o canal abrir sozinho: vai direto para a tela cheia nele
        tecla(KeyEvent.KEYCODE_DPAD_DOWN)
        val direto = focada()
        tecla(KeyEvent.KEYCODE_DPAD_CENTER); esperar(900)
        assertTrue(achar(Navegador::class.java) == null)
        assertEquals(direto, a.rep.atual?.nome)
        tecla(KeyEvent.KEYCODE_DPAD_CENTER); esperar(600)

        // Esquerda vai para as categorias, direita volta para os canais
        tecla(KeyEvent.KEYCODE_DPAD_LEFT); esperar(400)
        assertEquals("Abertos", focada())
        val trilha = (1..6).map { tecla(KeyEvent.KEYCODE_DPAD_DOWN); focada() }
        assertTrue(trilha.toString(), trilha.all { it in listOf("Todos", "Abertos", "Documentários e Variedades") })
        tecla(KeyEvent.KEYCODE_DPAD_RIGHT); esperar(600)
        assertTrue(focada(), focada().startsWith("Canal "))
        // Trocando de categoria e indo para os canais sem esperar, o foco não pode escapar
        repeat(4) {
            tecla(KeyEvent.KEYCODE_DPAD_LEFT); esperar(400)
            tecla(KeyEvent.KEYCODE_DPAD_DOWN); shadowOf(Looper.getMainLooper()).idleFor(130, TimeUnit.MILLISECONDS)
            tecla(KeyEvent.KEYCODE_DPAD_RIGHT); esperar(600)
            assertTrue(focada(), focada().startsWith("Canal "))
        }
        tecla(KeyEvent.KEYCODE_BACK)
        assertTrue(achar(Navegador::class.java) == null)
    }

    @Test fun velocidade() {
        preparar()
        val s = java.net.ServerSocket(0)
        kotlin.concurrent.thread(isDaemon = true) {
            while (!s.isClosed) runCatching {
                val c = s.accept()
                kotlin.concurrent.thread(isDaemon = true) {
                    runCatching {
                        c.use {
                            val pedido = c.getInputStream().bufferedReader()
                            val n = pedido.readLine().substringAfter("bytes=").substringBefore(' ').toInt()
                            while (pedido.readLine().isNotEmpty()) Unit
                            val o = c.getOutputStream()
                            o.write("HTTP/1.1 200 OK\r\nContent-Length: $n\r\nConnection: close\r\n\r\n".toByteArray())
                            // Devagar de propósito, como uma internet comum
                            val b = ByteArray(50_000)
                            repeat(n / b.size) { o.write(b); o.flush(); Thread.sleep(10) }
                        }
                    }
                }
            }
        }
        TelaVelocidade.url = "http://127.0.0.1:${s.localPort}/d?bytes="
        TelaVelocidade.duracao = 1_500
        try {
            abrir()
            // Barras do rodapé com um valor conhecido
            val barras = Velocimetro(a)
            barras.measure(View.MeasureSpec.makeMeasureSpec(760, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(180, View.MeasureSpec.EXACTLY))
            barras.layout(0, 0, 760, 180)
            barras.mostrar(8_400_000L, 18_000L)
            val bmp = Bitmap.createBitmap(760, 180, Bitmap.Config.ARGB_8888)
            barras.draw(Canvas(bmp).apply { drawColor(0xFF101014.toInt()) })
            File("build/telas").apply { mkdirs() }.resolve("19-barras.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            a.menuPontos(); esperar(); achar(MenuView::class.java)!!.focar(6); esperar()
            tecla(KeyEvent.KEYCODE_DPAD_CENTER)
            val tela = achar(TelaVelocidade::class.java)!!
            val ate = System.currentTimeMillis() + 20_000
            while (System.currentTimeMillis() < ate && tela.qualidade() == "–") esperar(200)
            assertTrue(tela.contentDescription.toString(), tela.qualidade().startsWith("até"))
            esperar(1_000); esperar(1_000)
            repeat(40) { foto("18-velocidade") }
            tecla(KeyEvent.KEYCODE_BACK)
            assertTrue(achar(TelaVelocidade::class.java) == null)
        } finally { s.close() }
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
