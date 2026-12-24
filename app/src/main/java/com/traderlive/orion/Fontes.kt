package com.traderlive.orion

import android.util.JsonReader
import android.util.JsonToken
import java.io.BufferedReader
import java.io.InputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Endereço pronto para tocar, com os cabeçalhos que o servidor exige e uma alternativa se falhar. */
data class Transmissao(val url: String, val cabecalhos: Map<String, String> = emptyMap(), val reserva: String? = null)

object Rede {
    const val AGENTE = "Orion/1.0"

    /**
     * Uma conexão compartilhada para tudo: HTTP/2, reaproveitamento de conexões e tentativa de IPv4 e IPv6
     * ao mesmo tempo (muitas redes no Brasil têm IPv6 quebrado, o que atrasava cada abertura).
     */
    val cliente: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
            .fastFallback(true)
            .build()
    }

    /** Cabeçalho com acento ou caractere estranho derrubaria a conexão. */
    fun limpos(c: Map<String, String>) = c.filter { (k, v) -> k.isNotBlank() && k.all { it in '!'..'~' && it != ':' } && v.all { it in ' '..'~' } }

    fun <T> abrir(endereco: String, cabecalhos: Map<String, String> = emptyMap(), ler: (InputStream) -> T): T {
        val r = Request.Builder().url(endereco).header("User-Agent", AGENTE)
        limpos(cabecalhos).forEach { (k, v) -> r.header(k, v) }
        return chamar(r.build(), ler)
    }

    fun enviar(endereco: String, json: String): String =
        chamar(Request.Builder().url(endereco).header("User-Agent", AGENTE).post(json.toRequestBody("application/json".toMediaType())).build()) { it.bufferedReader().readText() }

    private fun <T> chamar(r: Request, ler: (InputStream) -> T): T = cliente.newCall(r).execute().use { x ->
        when {
            x.code == 401 || x.code == 403 -> throw AcessoNegado()
            x.code == 429 -> throw ErroLista("Muitos pedidos ao servidor. Espere um pouco e tente de novo.")
            !x.isSuccessful -> throw ErroLista("O servidor respondeu com erro ${x.code}.")
            else -> ler(x.body.byteStream())
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

// ---------------------------------------------------------------- JSON

/** Lê um objeto guardando só valores simples; objetos aninhados são ignorados ou entregues a [aninhado]. */
fun JsonReader.objeto(aninhado: (String) -> Boolean = { false }): Map<String, String> {
    val r = HashMap<String, String>()
    beginObject()
    while (hasNext()) {
        val k = nextName()
        when (peek()) {
            JsonToken.STRING, JsonToken.NUMBER -> r[k] = nextString()
            JsonToken.BOOLEAN -> r[k] = if (nextBoolean()) "1" else "0"
            JsonToken.NULL -> nextNull()
            else -> if (!aninhado(k)) skipValue()
        }
    }
    endObject()
    return r
}

/** Percorre uma lista de objetos sem carregar tudo na memória. */
fun JsonReader.cada(f: (Map<String, String>) -> Unit) {
    when (peek()) {
        JsonToken.BEGIN_ARRAY -> {
            beginArray()
            while (hasNext()) if (peek() == JsonToken.BEGIN_OBJECT) f(objeto()) else skipValue()
            endArray()
        }
        JsonToken.BEGIN_OBJECT -> {
            beginObject()
            while (hasNext()) { nextName(); if (peek() == JsonToken.BEGIN_OBJECT) f(objeto()) else skipValue() }
            endObject()
        }
        else -> skipValue()
    }
}

private fun json(i: InputStream) = JsonReader(i.bufferedReader()).apply { isLenient = true }

// ---------------------------------------------------------------- M3U

object ListaM3u {
    /** Pega só o atributo pedido, sem analisar a linha inteira. */
    private fun atributo(l: String, nome: String): String {
        val i = l.indexOf("$nome=\"", ignoreCase = true)
        if (i < 0) return ""
        val a = i + nome.length + 2
        val b = l.indexOf('"', a)
        return if (b < 0) "" else l.substring(a, b)
    }

    private val filme = Regex("""\.(mp4|mkv|avi|mov|m4v|wmv|flv)(\?|\||$)""", RegexOption.IGNORE_CASE)

    fun ler(r: BufferedReader, add: (Item) -> Unit) {
        var nome = ""
        var grupo = ""
        var logo = ""
        var agente = ""
        var temInfo = false
        var primeira = true
        while (true) {
            val l = (r.readLine() ?: break).trim().removePrefix("\uFEFF")
            if (l.isEmpty()) continue
            if (primeira) {
                primeira = false
                if (l.startsWith("<") || l.startsWith("{")) throw ErroLista("Esse endereço não é uma lista M3U.")
            }
            when {
                l.startsWith("#EXTINF", true) -> {
                    nome = aposVirgula(l).ifEmpty { atributo(l, "tvg-name") }
                    grupo = atributo(l, "group-title")
                    logo = atributo(l, "tvg-logo")
                    agente = ""
                    temInfo = true
                }
                l.startsWith("#EXTGRP:", true) -> if (grupo.isEmpty()) grupo = l.substring(8).trim()
                l.startsWith("#EXTVLCOPT:http-user-agent=", true) -> agente = l.substringAfter('=').trim()
                l.startsWith("#EXT-X-", true) -> throw ErroLista("Esse endereço é de um único canal, não de uma lista.")
                l.startsWith("#") -> Unit
                temInfo && "://" in l -> {
                    val url = if (agente.isNotEmpty() && '|' !in l) "$l|User-Agent=$agente" else l
                    val tipo = when {
                        "/series/" in l -> SERIE
                        "/movie/" in l || filme.containsMatchIn(l) -> FILME
                        else -> CANAL
                    }
                    add(Item(tipo = tipo, chave = l, nome = nome.ifEmpty { "Sem nome" }, categoria = grupo.ifEmpty { "Sem categoria" }, url = url, logo = logo))
                    temInfo = false
                }
            }
        }
    }

    /** O nome vem depois da primeira vírgula fora das aspas. */
    private fun aposVirgula(l: String): String {
        var aspas = false
        l.forEachIndexed { i, c ->
            if (c == '"') aspas = !aspas
            if (c == ',' && !aspas) return l.substring(i + 1).trim()
        }
        return l.substringAfterLast(',', "").trim()
    }

    /** Formato "url|User-Agent=x&Referer=y", comum em listas. */
    fun transmissao(url: String): Transmissao {
        val p = url.split('|', limit = 2)
        val cab = p.getOrNull(1)?.split('&')?.mapNotNull {
            val kv = it.split('=', limit = 2)
            if (kv.size == 2) kv[0].trim() to kv[1].trim() else null
        }?.toMap().orEmpty()
        return Transmissao(p[0].trim(), Rede.limpos(cab))
    }
}

// ---------------------------------------------------------------- Xtream Codes

private class NaoXtream(m: String) : ErroLista(m)

/** Link recebido por mensagem: descobre o tipo e separa servidor, usuário e senha. */
object Link {
    fun ler(texto: String): Fonte? {
        // Muitas vezes vem com palavras em volta, como "Link (HLS): http://…"
        val t = Regex("""https?://\S+""", RegexOption.IGNORE_CASE).find(texto)?.value ?: return null
        val u = runCatching { android.net.Uri.parse(t) }.getOrNull() ?: return null
        val fim = u.path.orEmpty().lowercase()
        fun p(n: String) = runCatching { u.getQueryParameter(n) }.getOrNull().orEmpty()
        return when {
            fim.endsWith("/get.php") || fim.endsWith("/player_api.php") || fim.endsWith("/xmltv.php") ->
                if (p("username").isEmpty() || p("password").isEmpty()) null
                else Fonte(nome = "", tipo = XTREAM, url = Xtream.base(t).removeSuffix("/xmltv.php"), usuario = p("username"), senha = p("password"))
            fim.endsWith(".m3u") || fim.endsWith(".m3u8") || "m3u" in p("type") -> Fonte(nome = "", tipo = M3U, url = t)
            fim.endsWith("/c") || fim.endsWith("/c/") || fim.endsWith("/portal.php") -> Fonte(nome = "", tipo = PORTAL, url = t)
            else -> null
        }
    }
}

class Xtream(private val f: Fonte) {
    private val base = base(f.url)
    private val api = "$base/player_api.php?username=${Rede.enc(f.usuario)}&password=${Rede.enc(f.senha)}"

    fun importar(add: (Item) -> Unit) {
        try {
            conferirLogin()
        } catch (e: NaoXtream) {
            // Servidor que só entrega a lista pronta, no endereço que as pessoas recebem como link
            Rede.abrir("$base/get.php?username=${Rede.enc(f.usuario)}&password=${Rede.enc(f.senha)}&type=m3u_plus&output=ts") { ListaM3u.ler(it.bufferedReader(), add) }
            return
        }
        bloco("live", CANAL, add)
        // Filmes e séries são opcionais: se o servidor não tiver, os canais continuam valendo
        runCatching { lerBloco("vod", FILME) }.getOrNull()?.forEach(add)
        runCatching { lerBloco("series", SERIE) }.getOrNull()?.forEach(add)
    }

    private fun conferirLogin() {
        var auth: String? = null
        var status: String? = null
        try {
            Rede.abrir(api) { s ->
                val j = json(s)
                j.objeto { k ->
                    if (k == "user_info" && j.peek() == JsonToken.BEGIN_OBJECT) {
                        val u = j.objeto(); auth = u["auth"]; status = u["status"]; true
                    } else false
                }
            }
        } catch (e: AcessoNegado) {
            throw e
        } catch (e: ErroLista) {
            throw NaoXtream(e.message!!)
        } catch (e: java.net.UnknownHostException) {
            throw e
        } catch (e: java.net.SocketException) {
            throw e
        } catch (e: java.net.SocketTimeoutException) {
            throw e
        } catch (e: Exception) {
            throw NaoXtream("Esse servidor não respondeu como Xtream Codes.")
        }
        if (auth != "1") throw ErroLista("Usuário ou senha incorretos.")
        if (status.equals("Expired", true)) throw ErroLista("O plano dessa conta está vencido.")
        if (status.equals("Banned", true) || status.equals("Disabled", true)) throw ErroLista("Essa conta está desativada no servidor.")
    }

    private fun lerBloco(nome: String, tipo: Int): List<Item> = ArrayList<Item>().also { l -> bloco(nome, tipo) { l += it } }

    private fun bloco(nome: String, tipo: Int, add: (Item) -> Unit) {
        val cats = HashMap<String, String>()
        Rede.abrir("$api&action=get_${nome}_categories") { s ->
            json(s).cada { cats[it["category_id"].orEmpty()] = it["category_name"].orEmpty() }
        }
        val acao = if (tipo == SERIE) "get_series" else "get_${nome}_streams"
        Rede.abrir("$api&action=$acao") { s ->
            json(s).cada { o ->
                val id = o[if (tipo == SERIE) "series_id" else "stream_id"] ?: return@cada
                add(
                    Item(
                        tipo = tipo, chave = "$nome:$id", nome = o["name"].orEmpty().trim().ifEmpty { "Sem nome" },
                        categoria = cats[o["category_id"]].orEmpty().ifEmpty { "Sem categoria" }, url = id,
                        ext = o["container_extension"].orEmpty(), adulto = o["is_adult"] == "1",
                        logo = (o["stream_icon"] ?: o["cover"]).orEmpty(),
                    ),
                )
            }
        }
    }

    fun episodios(serie: Item): List<Item> {
        val r = ArrayList<Item>()
        Rede.abrir("$api&action=get_series_info&series_id=${serie.url}") { s ->
            val j = json(s)
            j.objeto { k ->
                if (k != "episodes") return@objeto false
                fun temporada(t: String?) {
                    if (j.peek() != JsonToken.BEGIN_ARRAY) { j.skipValue(); return }
                    j.cada { o ->
                        val temp = o["season"] ?: t ?: "1"
                        val num = o["episode_num"].orEmpty()
                        r += Item(
                            fonte = serie.fonte, tipo = SERIE, chave = "ep:${o["id"]}", num = r.size + 1,
                            nome = "T$temp E$num  " + o["title"].orEmpty(), url = o["id"].orEmpty(),
                            ext = o["container_extension"].orEmpty().ifEmpty { "mp4" }, adulto = serie.adulto,
                        )
                    }
                }
                if (j.peek() == JsonToken.BEGIN_OBJECT) {
                    j.beginObject()
                    while (j.hasNext()) temporada(j.nextName())
                    j.endObject()
                } else if (j.peek() == JsonToken.BEGIN_ARRAY) {
                    j.beginArray()
                    while (j.hasNext()) temporada(null)
                    j.endArray()
                } else j.skipValue()
                true
            }
        }
        return r
    }

    fun transmissao(i: Item): Transmissao {
        if ("://" in i.url) return ListaM3u.transmissao(i.url)
        val u = "${caminho(f.usuario)}/${caminho(f.senha)}/${i.url}"
        return when (i.tipo) {
            CANAL -> Transmissao("$base/live/$u.ts", reserva = "$base/live/$u.m3u8")
            FILME -> Transmissao("$base/movie/$u.${i.ext.ifEmpty { "mp4" }}")
            else -> Transmissao("$base/series/$u.${i.ext.ifEmpty { "mp4" }}")
        }
    }

    private fun caminho(s: String) = Rede.enc(s).replace("+", "%20")

    companion object {
        fun base(url: String): String {
            val u = url.trim().let { if ("://" in it) it else "http://$it" }
            return u.substringBefore('?').removeSuffix("/player_api.php").removeSuffix("/get.php").trimEnd('/')
        }
    }
}

// ---------------------------------------------------------------- Portal Stalker / MAC

class Portal(private val f: Fonte) {
    private var api = ""
    private var token = ""

    // Cabeçalhos que o protocolo do portal espera
    private fun cab() = buildMap {
        put("User-Agent", "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3")
        put("X-User-Agent", "Model: MAG250; Link: WiFi")
        put("Referer", raiz(f.url) + "/c/")
        put("Cookie", "mac=${Rede.enc(f.mac.trim().uppercase())}; stb_lang=en; timezone=America%2FSao_Paulo")
        if (token.isNotEmpty()) put("Authorization", "Bearer $token")
    }

    private fun <T> chamar(q: String, ler: (JsonReader) -> T): T =
        Rede.abrir("$api?$q&JsHttpRequest=1-xml", cab()) { ler(json(it)) }

    /** A resposta útil vem dentro de "js". */
    private fun js(q: String): Map<String, String> {
        var r = emptyMap<String, String>()
        chamar(q) { j -> j.objeto { k -> if (k == "js" && j.peek() == JsonToken.BEGIN_OBJECT) { r = j.objeto(); true } else false } }
        return r
    }

    fun conectar() {
        val raiz = raiz(f.url)
        var ultimo: Exception? = null
        for (c in listOf("/portal.php", "/server/load.php", "/stalker_portal/server/load.php")) {
            if (raiz.endsWith("/stalker_portal") && c.startsWith("/stalker_portal")) continue
            api = raiz + c
            token = ""
            try {
                val t = js("type=stb&action=handshake&token=")["token"]
                if (!t.isNullOrEmpty()) {
                    token = t
                    js("type=stb&action=get_profile&hd=1&auth_second_step=0")
                    return
                }
            } catch (e: Exception) {
                ultimo = e
                if (e is java.net.UnknownHostException || e is java.net.ConnectException) throw e
            }
        }
        throw (ultimo as? ErroLista) ?: ErroLista("O portal não respondeu. Confira o endereço e se o MAC está cadastrado.")
    }

    fun importar(add: (Item) -> Unit) {
        conectar()
        val cats = HashMap<String, String>()
        chamar("type=itv&action=get_genres") { j ->
            j.objeto { k -> if (k == "js") { j.cada { cats[it["id"].orEmpty()] = it["title"].orEmpty() }; true } else false }
        }
        chamar("type=itv&action=get_all_channels") { j ->
            j.objeto { k ->
                if (k != "js" || j.peek() != JsonToken.BEGIN_OBJECT) return@objeto false
                j.objeto { d ->
                    if (d != "data") return@objeto false
                    j.cada { o ->
                        add(
                            Item(
                                tipo = CANAL, chave = "itv:${o["id"]}", nome = o["name"].orEmpty().trim().ifEmpty { "Sem nome" },
                                categoria = cats[o["tv_genre_id"]].orEmpty().ifEmpty { "Sem categoria" },
                                url = o["cmd"].orEmpty(), adulto = o["censored"] == "1",
                                logo = o["logo"].orEmpty().takeIf { "://" in it }.orEmpty(),
                            ),
                        )
                    }
                    true
                }
                true
            }
        }
    }

    /** O portal cria um endereço temporário a cada vez que o canal é aberto. */
    fun transmissao(i: Item): Transmissao {
        if (token.isEmpty()) conectar()
        fun link() = js("type=itv&action=create_link&cmd=${Rede.enc(i.url)}&series=0&forced_storage=0&disable_ad=0")["cmd"].orEmpty()
        var cmd = runCatching { link() }.getOrDefault("")
        if (cmd.isEmpty()) { conectar(); cmd = link() } // a sessão pode ter vencido
        val url = limpar(cmd).ifEmpty { limpar(i.url) }
        if ("://" !in url || "://localhost" in url) throw ErroLista("O portal não liberou esse canal.")
        return Transmissao(url, mapOf("User-Agent" to cab().getValue("User-Agent")))
    }

    companion object {
        fun raiz(url: String): String {
            val u = url.trim().let { if ("://" in it) it else "http://$it" }.substringBefore('?').trimEnd('/')
            return u.removeSuffix("/index.html").removeSuffix("/portal.php").removeSuffix("/server/load.php").trimEnd('/').removeSuffix("/c")
        }

        fun limpar(cmd: String) = cmd.trim().substringAfterLast(' ')
        fun macValido(m: String) = Regex("""([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}""").matches(m.trim())
    }
}

// ---------------------------------------------------------------- Ponto único usado pelas telas

class Catalogo(private val banco: Banco, private val credencial: (String) -> Map<String, String> = { emptyMap() }) {
    private var portal: Pair<Fonte, Portal>? = null

    /** Baixa a lista e grava no banco. Roda fora da tela principal. */
    fun atualizar(f: Fonte): Int = try {
        // Prioridade baixa: baixar a lista não pode atrapalhar o vídeo
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        banco.substituir(f.id) { add ->
            when (f.tipo) {
                XTREAM -> Xtream(f).importar(add)
                PORTAL -> Portal(f).importar(add)
                else -> Rede.abrir(f.url.trim().let { if ("://" in it) it else "http://$it" }, credencial(f.url)) { ListaM3u.ler(it.bufferedReader(), add) }
            }
        }
    } catch (e: Exception) {
        throw ErroLista(explicar(e))
    } finally {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT)
    }

    @Synchronized
    fun transmissao(i: Item): Transmissao {
        val f = banco.fonte(i.fonte) ?: throw ErroLista("Lista não encontrada.")
        return when (f.tipo) {
            XTREAM -> Xtream(f).transmissao(i)
            PORTAL -> {
                val p = portal?.takeIf { it.first == f }?.second ?: Portal(f).also { portal = f to it }
                p.transmissao(i)
            }
            else -> ListaM3u.transmissao(i.url)
        }
    }

    fun episodios(i: Item): List<Item> = try {
        Xtream(banco.fonte(i.fonte)!!).episodios(i)
    } catch (e: Exception) {
        throw ErroLista(explicar(e))
    }

    companion object {
        fun explicar(e: Throwable): String = when (e) {
            is ErroLista -> e.message!!
            is java.net.UnknownHostException -> "Endereço não encontrado. Confira o servidor e a internet."
            is java.net.SocketTimeoutException -> "O servidor demorou demais para responder."
            is java.io.IOException -> "Não consegui conectar ao servidor."
            is IllegalArgumentException -> "Endereço inválido."
            else -> "Não consegui ler essa lista."
        }
    }
}
