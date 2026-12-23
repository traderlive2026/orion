package com.traderlive.orion

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Lista grande (60 mil itens): mede as partes que pesam em aparelho fraco. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VelocidadeTest {
    private val app get() = RuntimeEnvironment.getApplication() as App
    private fun <T> medir(n: String, f: () -> T): T { val t = System.nanoTime(); return f().also { println("TEMPO $n ${(System.nanoTime() - t) / 1_000_000} ms") } }

    @Test fun listaGrande() {
        app.enderecoPainel = ""
        val txt = buildString {
            append("#EXTM3U\n")
            for (i in 0 until 60_000) append("#EXTINF:-1 tvg-id=\"c$i\" tvg-name=\"Canal $i\" tvg-logo=\"http://logo.exemplo.com/img/$i.png\" group-title=\"Grupo ${i % 80}\",Canal numero $i HD\nhttp://servidor.exemplo.com:8080/live/usuario/senha/$i${if (i % 3 == 0) ".ts" else ".mp4"}\n")
        }
        val id = app.banco.salvar(Fonte(nome = "g", tipo = M3U, url = "x"))
        repeat(3) { medir("so leitura$it") { var n = 0; ListaM3u.ler(txt.reader().buffered()) { n++ } } }
        repeat(4) { v -> medir("importar$v") { app.banco.substituir(id) { add -> ListaM3u.ler(txt.reader().buffered(), add) } } }
        val l = medir("todos os canais") { app.banco.itens(id, CANAL, semAdultos = true) }
        assertEquals(20_000, l.size)
        medir("ultimo canal") { app.banco.porChave(id, l[15_000].chave) }
        medir("categorias") { app.banco.categorias(id, FILME) }
        medir("busca") { app.banco.itens(id, FILME, busca = "59999") }
    }

    /** Favoritar e trocar de canal enquanto uma lista demorada baixa não pode esperar. */
    @Test fun naoTravaBaixandoLista() {
        val b = app.banco
        val id = b.salvar(Fonte(nome = "t", tipo = M3U, url = "x"))
        b.substituir(id) { add -> repeat(3000) { add(Item(chave = "k$it", nome = "Canal $it", url = "u")) } }
        val t = Thread { b.substituir(id) { add -> repeat(9000) { add(Item(chave = "k$it", nome = "Novo $it", url = "u")); if (it % 1000 == 0) Thread.sleep(300) } } }
        t.start()
        Thread.sleep(700)
        val ini = System.nanoTime()
        b.marcar(b.itens(id, CANAL)[0], favorito = true)
        val ms = (System.nanoTime() - ini) / 1_000_000
        println("TEMPO favoritar durante download $ms ms")
        org.junit.Assert.assertTrue("demorou $ms ms", ms < 1000 && t.isAlive)
        assertEquals("a lista antiga continua até a nova ficar pronta", 3000, b.itens(id, CANAL).size)
        t.join()
        assertEquals("Novo 0", b.itens(id, CANAL, soFavoritos = true).single().nome)
    }

    /** Quem já usa a 1.5 não pode perder listas nem favoritos. */
    @Test fun bancoAntigo() {
        app.banco.fontes(); app.banco.close()
        app.deleteDatabase("listas.db")
        app.openOrCreateDatabase("listas.db", 0, null).use { db ->
            db.execSQL("CREATE TABLE fonte(id INTEGER PRIMARY KEY AUTOINCREMENT, nome TEXT, tipo INT, url TEXT, usuario TEXT, senha TEXT, mac TEXT, atualizada INT DEFAULT 0)")
            db.execSQL("CREATE TABLE item(id INTEGER PRIMARY KEY, fonte INT, tipo INT, chave TEXT, num INT, nome TEXT, categoria TEXT, url TEXT, ext TEXT, adulto INT)")
            db.execSQL("CREATE INDEX item_cat ON item(fonte, tipo, categoria, num)")
            db.execSQL("CREATE INDEX item_chave ON item(fonte, chave)")
            db.execSQL("CREATE TABLE marca(fonte INT, chave TEXT, favorito INT DEFAULT 0, adulto INT, PRIMARY KEY(fonte, chave))")
            db.execSQL("INSERT INTO fonte(id,nome,tipo,url,usuario,senha,mac) VALUES(7,'Casa',0,'u','','','')")
            db.execSQL("INSERT INTO item(fonte,tipo,chave,num,nome,categoria,url,ext,adulto) VALUES(7,0,'k',1,'Cultura','A','u','',0)")
            db.execSQL("INSERT INTO marca VALUES(7,'k',1,0)")
            db.version = 1
        }
        val b = Banco(app)
        assertEquals("Cultura", b.itens(7, CANAL, soFavoritos = true).single().nome)
        b.substituir(7) { add -> add(Item(chave = "k", nome = "Cultura HD", url = "u")); add(Item(chave = "z", nome = "Outro", url = "u")) }
        assertEquals("Cultura HD", b.itens(7, CANAL, soFavoritos = true).single().nome)
        assertEquals(2, b.itens(7, CANAL).size)
        assertEquals(2L, android.database.DatabaseUtils.longForQuery(b.readableDatabase, "SELECT COUNT(*) FROM item", null))
        b.apagar(7)
        assertEquals(0L, android.database.DatabaseUtils.longForQuery(b.readableDatabase, "SELECT COUNT(*) FROM item", null))
    }
}
