package com.traderlive.orion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

        // A TV aparece sozinha no painel, mas não recebe nada até ser aceita
        p.info = JSONObject().put("nome", nome)
        assertEquals(false, p.apresentar())
        assertNull(p.sincronizar().fonte)
        val nova = tudo().getJSONArray("novas").let { l -> (0 until l.length()).map(l::getJSONObject).first { it.getJSONObject("info").optString("nome") == nome } }
        assertEquals(p.codigo, nova.getString("codigo"))
        api("POST", "/api/aceitar", JSONObject().put("id", nova.getString("id")).put("nome", nome).put("lista", lista))
        val id = p.sincronizar().fonte!!
        assertEquals("Primeiro", app.banco.itens(id, CANAL).single().nome)
        assertEquals("ok", estado().getString("estado"))
        assertNull(p.sincronizar().fonte)

        // Segunda lista na mesma TV: chega sem trocar a que está em uso, e sai quando é tirada
        api("POST", "/api/lista", m3u("Reserva").put("nome", nome + "b"))
        val outra = tudo().getJSONArray("listas").let { l -> (0 until l.length()).map(l::getJSONObject).first { it.getString("nome") == nome + "b" }.getInt("id") }
        val tv = "/api/aparelho/" + estado().getString("id")
        fun por(principal: Int, vararg extras: Int) = api("PUT", tv, JSONObject().put("nome", nome).put("lista", principal).put("extras", org.json.JSONArray(extras.toList())))
        por(lista, outra)
        assertNull(p.sincronizar().fonte)
        assertEquals(setOf(nome, nome + "b"), app.banco.fontes().map { it.nome }.toSet())
        por(outra, lista)
        val id2 = p.sincronizar().fonte!!
        assertEquals("Reserva", app.banco.itens(id2, CANAL).single().nome)
        por(lista)
        assertEquals(id, p.sincronizar().fonte)
        assertEquals(listOf(nome), app.banco.fontes().map { it.nome })

        // Ajustes e ordens chegam uma vez só
        api("PUT", tv, JSONObject().put("nome", nome).put("lista", lista).put("ajustes", JSONObject().put("simplificado", false).put("soFavoritos", false).put("tempoInfo", 10).put("qualidade", 0)))
        assertEquals(10, p.sincronizar().ajustes!!.getInt("tempoInfo"))
        api("POST", "$tv/ordem", JSONObject().put("tipo", "canal").put("valor", "Cultura"))
        assertEquals("Cultura", p.sincronizar().ordem!!.getString("valor"))
        p.sincronizar().let { assertNull(it.ordem); assertNull(it.ajustes) }
        p.resposta = "Mudou"
        p.sincronizar()
        assertEquals("Mudou", estado().getJSONObject("info").getString("resp"))

        api("PUT", "/api/lista/$lista", m3u("Segundo"))
        assertEquals("atualiza a mesma lista", id, p.sincronizar().fonte)
        assertEquals("Segundo", app.banco.itens(id, CANAL).single().nome)

        // Lista quebrada: avisa o painel e mantém os canais que funcionavam
        api("PUT", "/api/lista/$lista", JSONObject().put("nome", nome).put("tipo", 1).put("url", "http://127.0.0.1:9").put("usuario", "a").put("senha", "b"))
        assertNull(p.sincronizar().fonte)
        assertEquals("Segundo", app.banco.itens(id, CANAL).single().nome)
        assertEquals("Não consegui conectar ao servidor.", estado().getString("estado"))

        // Voltar para uma lista que já funcionava limpa o erro no painel
        api("PUT", "/api/lista/$lista", m3u("Terceiro"))
        p.canal = "1Canal é bom"
        assertEquals(id, p.sincronizar().fonte)
        assertEquals("Canal é bom", estado().getString("canal"))
        p.canal = "0Canal é bom"
        p.sincronizar()
        assertEquals(0, estado().getInt("sinal"))

        api("DELETE", "/api/aparelho/" + estado().getString("id"))
        // Removida: volta como nova. Recusada: some de vez
        assertEquals(false, p.apresentar())
        val de = tudo().getJSONArray("novas").let { l -> (0 until l.length()).map(l::getJSONObject).first { it.getJSONObject("info").optString("nome") == nome } }
        api("POST", "/api/recusar", JSONObject().put("id", de.getString("id")))
        assertEquals(false, p.apresentar())
        assertEquals("", p.codigo)
        assertEquals("Terceiro", app.banco.itens(id, CANAL).single().nome)
    }
}
