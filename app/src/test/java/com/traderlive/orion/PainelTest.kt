package com.traderlive.orion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL

/** App e painel conversando de verdade. Só roda com o painel local: PAINEL_TESTE=http://localhost:8799 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PainelTest {
    private val base = System.getenv("PAINEL_TESTE").orEmpty()
    private var cookie = ""

    private fun api(m: String, c: String, corpo: JSONObject? = null): JSONObject {
        val u = URL(base + c).openConnection() as HttpURLConnection
        u.requestMethod = m
        u.setRequestProperty("Origin", base)
        u.setRequestProperty("Cookie", cookie)
        if (corpo != null) { u.doOutput = true; u.outputStream.use { it.write(corpo.toString().toByteArray()) } }
        assertEquals("$m $c", 200, u.responseCode)
        u.getHeaderField("Set-Cookie")?.let { cookie = it.substringBefore(';') }
        return JSONObject(u.inputStream.bufferedReader().readText())
    }

    @Test fun completo() {
        assumeTrue(base.isNotEmpty())
        val app = RuntimeEnvironment.getApplication() as App
        app.enderecoPainel = base
        val p = app.painel
        api("POST", "/api/entrar", JSONObject().put("senha", "senha-de-teste"))
        val nome = "T" + System.nanoTime()
        fun m3u(n: String) = JSONObject().put("nome", nome).put("tipo", 0).put("arquivo", "#EXTM3U\n#EXTINF:-1 group-title=\"A\",$n\nhttp://x/1.ts\n")
        api("POST", "/api/lista", m3u("Primeiro"))
        fun tudo() = api("GET", "/api/tudo")
        val lista = tudo().getJSONArray("listas").let { l -> (0 until l.length()).map(l::getJSONObject).first { it.getString("nome") == nome }.getInt("id") }
        fun estado() = tudo().getJSONArray("aparelhos").let { l -> (0 until l.length()).map(l::getJSONObject).first { it.getString("nome") == nome } }

        val codigo = p.pedirCodigo()
        assertEquals(false, p.ligado())
        api("POST", "/api/ligar", JSONObject().put("codigo", codigo).put("nome", nome).put("lista", lista))
        assertEquals(true, p.ligado())
        val id = p.sincronizar()!!
        assertEquals("Primeiro", app.banco.itens(id, CANAL).single().nome)
        assertEquals("ok", estado().getString("estado"))
        assertNull(p.sincronizar())

        api("PUT", "/api/lista/$lista", m3u("Segundo"))
        assertEquals("atualiza a mesma lista", id, p.sincronizar())
        assertEquals("Segundo", app.banco.itens(id, CANAL).single().nome)

        // Lista quebrada: avisa o painel e mantém os canais que funcionavam
        api("PUT", "/api/lista/$lista", JSONObject().put("nome", nome).put("tipo", 1).put("url", "http://127.0.0.1:9").put("usuario", "a").put("senha", "b"))
        assertThrows(ErroLista::class.java) { p.sincronizar() }
        assertEquals("Segundo", app.banco.itens(id, CANAL).single().nome)
        assertEquals("Não consegui conectar ao servidor.", estado().getString("estado"))

        // Voltar para uma lista que já funcionava limpa o erro no painel
        api("PUT", "/api/lista/$lista", m3u("Terceiro"))
        p.canal = "1Canal é bom"
        assertEquals(id, p.sincronizar())
        assertEquals("Canal é bom", estado().getString("canal"))
        p.canal = "0Canal é bom"
        p.sincronizar()
        assertEquals(0, estado().getInt("sinal"))

        api("DELETE", "/api/aparelho/" + estado().getString("id"))
        assertThrows(AcessoNegado::class.java) { p.ligado() }
    }
}
