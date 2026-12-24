package com.traderlive.orion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import kotlin.concurrent.thread

/** Testa as três fontes contra servidores simulados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FontesTest {
    private lateinit var srv: ServerSocket
    private lateinit var base: String
    private val app get() = RuntimeEnvironment.getApplication() as App
    private var sessaoVencida = false

    @Before fun subir() {
        srv = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        base = "http://127.0.0.1:${srv.localPort}"
        thread(isDaemon = true) {
            while (!srv.isClosed) runCatching { srv.accept().use { s ->
                val r = s.getInputStream().bufferedReader()
                val u = URI(r.readLine().split(' ')[1])
                val cab = generateSequence { r.readLine()?.takeIf { it.isNotEmpty() } }.associate { it.substringBefore(':').lowercase() to it.substringAfter(": ") }
                val q = u.query.orEmpty()
                val corpo = when {
                    u.path == "/lista.m3u" -> M3U_TXT
                    u.path == "/velho/get.php" && "username=eu&password=certa" in q -> M3U_TXT
                    u.path == "/pagina" -> "<html>oi</html>"
                    u.path == "/player_api.php" -> xtream(q)
                    u.path == "/portal.php" && "00%3A1A%3A79" in cab["cookie"].orEmpty() -> portal(q, cab["authorization"])
                    else -> null
                }
                val estado = if (u.path == "/redir") "302 Found\r\nLocation: /lista.m3u" else if (corpo == null) "404 Not Found" else "200 OK"
                val b = corpo.orEmpty().toByteArray()
                s.getOutputStream().apply { write("HTTP/1.1 $estado\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(b); flush() }
            } }
        }
    }

    @After fun descer() = srv.close()

    private fun xtream(q: String) = when {
        "password=certa" !in q -> """{"user_info":{"auth":0}}"""
        "get_live_categories" in q -> """[{"category_id":"1","category_name":"Abertos","parent_id":0},{"category_id":"9","category_name":"Adultos","parent_id":0}]"""
        "get_live_streams" in q -> """[{"num":1,"name":"Um HD","stream_id":10,"category_id":"1","is_adult":"0","category_ids":[1]},{"num":2,"name":"Noite","stream_id":11,"category_id":"9"},{"num":3,"name":"Dois","stream_id":12,"category_id":1,"is_adult":1}]"""
        "get_vod_categories" in q -> """[{"category_id":"3","category_name":"Drama"}]"""
        "get_vod_streams" in q -> """[{"name":"Filme A","stream_id":77,"category_id":"3","container_extension":"mkv","rating":null}]"""
        "get_series_categories" in q -> "[]"
        "get_series_info" in q -> """{"info":{"name":"S"},"episodes":{"1":[{"id":"501","episode_num":1,"title":"Piloto","container_extension":"mp4","season":1,"info":{}}],"2":[{"id":"502","episode_num":1,"title":"Volta","container_extension":"mkv","season":2}]}}"""
        "get_series" in q -> """[{"name":"Serie S","series_id":5,"category_id":"4"}]"""
        else -> """{"user_info":{"auth":1,"status":"Active"},"server_info":{"url":"x"}}"""
    }

    private fun portal(q: String, auth: String?): String = when {
        "handshake" in q -> { sessaoVencida = false; """{"js":{"token":"ABC"}}""" }
        auth != "Bearer ABC" || sessaoVencida -> "Authorization failed."
        "get_profile" in q -> """{"js":{"id":1}}"""
        "get_genres" in q -> """{"js":[{"id":"*","title":"All"},{"id":"1","title":"Notícias"}]}"""
        "get_all_channels" in q -> """{"js":{"total_items":2,"data":[{"id":"1","name":"Canal P","cmd":"ffmpeg http://localhost/ch/1_","tv_genre_id":"1","censored":0,"cmds":[{"id":1}]},{"id":"2","name":"Canal Q","cmd":"ffmpeg http://localhost/ch/2_","tv_genre_id":"1","censored":1}]}}"""
        "create_link" in q -> """{"js":{"cmd":"ffmpeg http://srv/live/1.ts?play_token=z"}}"""
        else -> """{"js":[]}"""
    }

    private fun nova(f: Fonte) = f.copy(id = app.banco.salvar(f))

    @Test fun m3u() {
        val f = nova(Fonte(nome = "m", tipo = M3U, url = "$base/redir"))
        assertEquals(5, app.catalogo.atualizar(f))
        val c = app.banco.itens(f.id, CANAL)
        assertEquals(listOf("Canal, com vírgula", "Dois", "Quente", "Desenhos"), c.map { it.nome })
        assertEquals("Abertos", c[0].categoria)
        assertEquals("Grupo B", c[1].categoria)
        assertEquals(1, app.banco.itens(f.id, FILME).size)
        assertEquals(listOf("Canal, com vírgula", "Dois", "Desenhos"), app.banco.itens(f.id, CANAL, semAdultos = true).map { it.nome })
        val t = app.catalogo.transmissao(c[1])
        assertEquals("http://x/2", t.url)
        assertEquals("Teste/1", t.cabecalhos["User-Agent"])
    }

    @Test fun listaRuimNaoApagaAAntiga() {
        val f = nova(Fonte(nome = "m", tipo = M3U, url = "$base/lista.m3u"))
        app.catalogo.atualizar(f)
        app.banco.marcar(app.banco.itens(f.id, CANAL)[0], favorito = true)
        val e = assertThrows(ErroLista::class.java) { app.catalogo.atualizar(f.copy(url = "$base/pagina")) }
        assertEquals("Esse endereço não é uma lista M3U.", e.message)
        app.catalogo.atualizar(f)
        assertEquals(1, app.banco.itens(f.id, CANAL, soFavoritos = true).size)
    }

    @Test fun xtream() {
        val f = nova(Fonte(nome = "x", tipo = XTREAM, url = "$base/", usuario = "eu", senha = "certa"))
        assertEquals(5, app.catalogo.atualizar(f))
        val c = app.banco.itens(f.id, CANAL)
        assertEquals(listOf(false, true, true), c.map { it.adulto })
        assertEquals("$base/live/eu/certa/10.ts", app.catalogo.transmissao(c[0]).url)
        assertEquals("$base/live/eu/certa/10.m3u8", app.catalogo.transmissao(c[0]).reserva)
        assertEquals("$base/movie/eu/certa/77.mkv", app.catalogo.transmissao(app.banco.itens(f.id, FILME)[0]).url)
        val eps = app.catalogo.episodios(app.banco.itens(f.id, SERIE)[0])
        assertEquals(listOf("T1 E1  Piloto", "T2 E1  Volta"), eps.map { it.nome })
        assertEquals("$base/series/eu/certa/502.mkv", app.catalogo.transmissao(eps[1]).url)
        val e = assertThrows(ErroLista::class.java) { app.catalogo.atualizar(f.copy(senha = "errada")) }
        assertEquals("Usuário ou senha incorretos.", e.message)
    }

    @Test fun linkCompleto() {
        fun ver(t: String) = Link.ler(t)?.let { listOf(it.tipo, it.url, it.usuario, it.senha) }
        val certo = listOf(XTREAM, "http://srv.com:8080", "ana", "a b")
        assertEquals(certo, ver("http://srv.com:8080/get.php?username=ana&password=a%20b&type=m3u_plus&output=hls"))
        assertEquals("com texto em volta", certo, ver("Link (HLS):  http://srv.com:8080/get.php?username=ana&password=a%20b&type=m3u_plus&output=mpegts \n"))
        assertEquals(certo, ver("http://srv.com:8080/player_api.php?username=ana&password=a%20b"))
        assertEquals(listOf(M3U, "http://srv.com/x.m3u8", "", ""), ver("http://srv.com/x.m3u8"))
        assertEquals(listOf(PORTAL, "http://srv.com/c/", "", ""), ver("http://srv.com/c/"))
        assertEquals(null, ver("http://srv.com:8080"))
        assertEquals(null, ver("srv.com"))
        assertEquals(null, ver("http://srv.com/get.php?username=ana"))
    }

    /** Servidor sem a consulta do Xtream, que só entrega a lista pronta pelo link. */
    @Test fun xtreamSoComLink() {
        val f = nova(Fonte(nome = "v", tipo = XTREAM, url = "$base/velho", usuario = "eu", senha = "certa"))
        assertTrue(app.catalogo.atualizar(f) > 0)
        val c = app.banco.itens(f.id, CANAL).first()
        assertTrue(app.catalogo.transmissao(c).url.startsWith("http"))
    }

    @Test fun portalMac() {
        val f = nova(Fonte(nome = "p", tipo = PORTAL, url = "$base/c/", mac = "00:1A:79:00:00:01"))
        assertEquals(2, app.catalogo.atualizar(f))
        val c = app.banco.itens(f.id, CANAL)
        assertEquals("Notícias", c[0].categoria)
        assertTrue(c[1].adulto)
        assertEquals("http://srv/live/1.ts?play_token=z", app.catalogo.transmissao(c[0]).url)
        sessaoVencida = true
        assertEquals("http://srv/live/1.ts?play_token=z", app.catalogo.transmissao(c[0]).url)
    }

    @Test fun nomesLogosEReserva() {
        assertEquals("TV Clube", Nome.limpar("TV Clube (720p)"))
        assertEquals("Nova Era TV", Nome.limpar("Nova Era TV (1080p) [Not 24/7]"))
        assertEquals("Canal (Sul)", Nome.limpar("Canal (Sul)"))
        assertEquals("(720p)", Nome.limpar("(720p)"))
        val f = nova(Fonte(nome = "m", tipo = M3U, url = "$base/lista.m3u"))
        app.catalogo.atualizar(f)
        assertEquals("http://l/a,b.png", app.banco.itens(f.id, CANAL)[0].logo)
        assertEquals(listOf(2000, 6000, 10000, 14000, 14000), listOf(0, 1, 2, 3, 40).map { Folga.exigida(it) })
        assertEquals(4000, Folga.exigida(0, instavel = true))
        assertEquals(listOf("C", "R", "T"), listOf("TV Cultura", "Record News", "TV").map { LogoView.inicial(it) })
    }

    @Test fun adulto() {
        for (s in listOf("Adultos", "ADULTO | 24h", "XXX", "Filmes +18", "18+ Vip", "Erótico", "Sexy Hot")) assertTrue(s, Adulto.reconhece(s, ""))
        for (s in listOf("Adult Swim", "Canal 18", "Notícias", "Essex TV", "Sexta Show")) assertFalse(s, Adulto.reconhece("", s))
    }

    @Test fun ultimoCanalNuncaEAdulto() {
        val a = Item(fonte = 1, chave = "a", nome = "A", url = "")
        app.ajustes.gravarUltimo(a)
        app.ajustes.gravarUltimo(a.copy(chave = "b", adulto = true))
        assertEquals("a", app.ajustes.ultimo(1))
    }

    private companion object {
        val M3U_TXT = """
            #EXTM3U
            #EXTINF:-1 tvg-id="1" group-title="Abertos" tvg-logo="http://l/a,b.png",Canal, com vírgula
            http://x/1.m3u8
            #EXTINF:-1,Dois
            #EXTGRP:Grupo B
            #EXTVLCOPT:http-user-agent=Teste/1
            http://x/2
            #EXTINF:-1 group-title="CANAIS ADULTOS",Quente
            http://x/3.ts
            #EXTINF:-1 group-title="Filmes",Filme
            http://x/f.mp4
            #EXTINF:-1 group-title="Infantil",Desenhos
            http://x/4.ts
        """.trimIndent()
    }
}
