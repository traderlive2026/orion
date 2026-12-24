package com.traderlive.orion

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

const val M3U = 0
const val XTREAM = 1
const val PORTAL = 2

const val CANAL = 0
const val FILME = 1
const val SERIE = 2

data class Fonte(
    val id: Long = 0,
    val nome: String,
    val tipo: Int,
    val url: String,
    val usuario: String = "",
    val senha: String = "",
    val mac: String = "",
    val atualizada: Long = 0,
)

/** Um canal, filme ou série. [url] é o endereço direto (M3U) ou o identificador no servidor. */
data class Item(
    val id: Long = 0,
    val fonte: Long = 0,
    val tipo: Int = CANAL,
    val chave: String,
    val num: Int = 0,
    val nome: String,
    val categoria: String = "",
    val url: String,
    val ext: String = "",
    val adulto: Boolean = false,
    val favorito: Boolean = false,
    val logo: String = "",
    /** Cópias do mesmo canal que foram escondidas (ver [Repetidos]). */
    val outros: List<Item> = emptyList(),
) {
    fun tem(c: String?) = chave == c || outros.any { it.chave == c }
    fun temNumero(n: Int) = num == n || outros.any { it.num == n }
}

/** Tira do nome as marcas que as listas gratuitas acrescentam, como "(720p)" e "[Not 24/7]". */
object Nome {
    private val marcas = Regex("""\s*[(\[](\d{3,4}[pi]|not 24/7|geo-?blocked|offline)[)\]]""", RegexOption.IGNORE_CASE)
    fun limpar(n: String): String = if (n.indexOf('(') < 0 && n.indexOf('[') < 0) n else marcas.replace(n, "").trim().ifEmpty { n }
}

/** Reconhece conteúdo adulto pelo nome da categoria ou do canal. */
object Adulto {
    private val palavras = Regex(
        """(\badult(o|os|a|as|s)?\b|\bxxx\b|\+\s?18|\b18\s?\+|porn|er[oó]tic|\bsex(y|o|ual)?\b|\bplayboy\b|\bhentai\b|\bonlyfans\b|\bbrasileirinhas\b|\bbrazzers\b|\bhustler\b|\bpenthouse\b|\bdorcel\b|\bsextreme\b|\bsexprive\b|\bredlight\b|\bxvideos\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val excecoes = Regex("""adult\s*swim""", RegexOption.IGNORE_CASE)

    // Quase nenhum canal tem estes pedaços: evita rodar a busca completa em listas de dezenas de milhares
    private val pistas = arrayOf("adult", "xxx", "18", "porn", "tic", "sex", "playboy", "hentai", "onlyfans", "brasileirinhas", "brazzers", "hustler", "penthouse", "dorcel", "redlight", "xvideos")

    private fun tem(t: String) = pistas.any { t.contains(it, ignoreCase = true) } && palavras.containsMatchIn(excecoes.replace(t, ""))

    fun reconhece(categoria: String, nome: String): Boolean = tem(categoria) || tem(nome)

    /** Guarda a resposta de cada categoria, que se repete em muitos canais. */
    class PorCategoria {
        private val vistas = HashMap<String, Boolean>()
        fun reconhece(categoria: String, nome: String) = vistas.getOrPut(categoria) { tem(categoria) } || tem(nome)
    }
}

private const val LOTE = 2000

class Banco(ctx: Context) : SQLiteOpenHelper(ctx, "listas.db", null, 3) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.enableWriteAheadLogging()
    }

    override fun onOpen(db: SQLiteDatabase) {
        if (!db.isReadOnly) db.execSQL("PRAGMA synchronous=NORMAL")
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE fonte(id INTEGER PRIMARY KEY AUTOINCREMENT, nome TEXT, tipo INT, url TEXT, usuario TEXT, senha TEXT, mac TEXT, atualizada INT DEFAULT 0, lote INT)")
        db.execSQL("CREATE TABLE item(id INTEGER PRIMARY KEY, fonte INT, tipo INT, chave TEXT, num INT, nome TEXT, categoria TEXT, url TEXT, ext TEXT, adulto INT, logo TEXT)")
        db.execSQL("CREATE INDEX item_cat ON item(fonte, tipo, categoria, num)")
        db.execSQL("CREATE INDEX item_num ON item(fonte, tipo, num)")
        db.execSQL("CREATE INDEX item_chave ON item(fonte, chave)")
        // Favoritos e marcações ficam separados para sobreviver à atualização da lista
        db.execSQL("CREATE TABLE marca(fonte INT, chave TEXT, favorito INT DEFAULT 0, adulto INT, PRIMARY KEY(fonte, chave))")
    }

    override fun onUpgrade(db: SQLiteDatabase, antiga: Int, nova: Int) {
        if (antiga < 2) {
            db.execSQL("CREATE INDEX IF NOT EXISTS item_num ON item(fonte, tipo, num)")
            db.execSQL("ALTER TABLE fonte ADD COLUMN lote INT")
            db.execSQL("UPDATE fonte SET lote=id")
        }
        if (antiga < 3) {
            db.execSQL("ALTER TABLE item ADD COLUMN logo TEXT")
            // Baixa as listas de novo logo ao abrir, para trazer as logos
            db.execSQL("UPDATE fonte SET atualizada=0")
        }
    }

    // ---- fontes ----

    fun fontes(): List<Fonte> =
        readableDatabase.rawQuery("SELECT id,nome,tipo,url,usuario,senha,mac,atualizada FROM fonte ORDER BY id", null).lista {
            Fonte(it.getLong(0), it.getString(1), it.getInt(2), it.getString(3), it.getString(4), it.getString(5), it.getString(6), it.getLong(7))
        }

    fun fonte(id: Long): Fonte? = fontes().firstOrNull { it.id == id }

    fun salvar(f: Fonte): Long {
        val v = ContentValues().apply {
            put("nome", f.nome); put("tipo", f.tipo); put("url", f.url)
            put("usuario", f.usuario); put("senha", f.senha); put("mac", f.mac)
        }
        if (f.id == 0L) return writableDatabase.insertOrThrow("fonte", null, v)
        writableDatabase.update("fonte", v, "id=?", arrayOf("${f.id}"))
        return f.id
    }

    fun apagar(id: Long) = transacao { db ->
        db.delete("item", "fonte=?", arrayOf("${lote(id)}"))
        db.delete("marca", "fonte=?", arrayOf("$id"))
        db.delete("fonte", "id=?", arrayOf("$id"))
        lotes.remove(id)
    }

    /**
     * Os itens de cada lista ficam em um "lote" (coluna item.fonte). Trocar a lista inteira é só apontar
     * a fonte para o lote novo: a tela nunca espera a internet nem a gravação.
     */
    // Trava própria: usar a do banco faria toda leitura esperar o download terminar
    private val trava = Any()
    private val lotes = java.util.concurrent.ConcurrentHashMap<Long, Long>()
    private fun lote(fonte: Long): Long = lotes.getOrPut(fonte) {
        readableDatabase.rawQuery("SELECT COALESCE(lote,0) FROM fonte WHERE id=?", arrayOf("$fonte")).use { if (it.moveToFirst()) it.getLong(0) else 0L }
    }

    /** Troca todo o conteúdo da fonte. Se [preencher] falhar ou vier vazio, a lista antiga continua. */
    fun substituir(fonte: Long, preencher: ((Item) -> Unit) -> Unit): Int = synchronized(trava) {
        val db = writableDatabase
        limparSobras(db)
        val novo = -System.nanoTime()
        var total = 0
        val nums = IntArray(3)
        val adultos = Adulto.PorCategoria()
        val pilha = ArrayList<Item>(LOTE)
        db.compileStatement("INSERT INTO item(fonte,tipo,chave,num,nome,categoria,url,ext,adulto,logo) VALUES(?,?,?,?,?,?,?,?,?,?)").use { st ->
            fun gravar() {
                if (pilha.isEmpty()) return
                transacao {
                    for (i in pilha) {
                        st.bindLong(1, novo)
                        st.bindLong(2, i.tipo.toLong())
                        st.bindString(3, i.chave)
                        st.bindLong(4, (++nums[i.tipo]).toLong())
                        st.bindString(5, Nome.limpar(i.nome))
                        st.bindString(6, i.categoria)
                        st.bindString(7, i.url)
                        st.bindString(8, i.ext)
                        st.bindLong(9, if (i.adulto || adultos.reconhece(i.categoria, i.nome)) 1 else 0)
                        st.bindString(10, i.logo)
                        st.executeInsert()
                    }
                }
                total += pilha.size
                pilha.clear()
            }
            preencher { i -> pilha += i; if (pilha.size == LOTE) gravar() }
            gravar()
        }
        if (total == 0) throw ErroLista("A lista veio vazia. Confira os dados.")
        db.execSQL("UPDATE fonte SET lote=?, atualizada=? WHERE id=?", arrayOf<Any>(novo, System.currentTimeMillis(), fonte))
        lotes[fonte] = novo
        limparSobras(db)
        total
    }

    /** Apaga listas antigas ou interrompidas aos poucos, para não segurar o banco. */
    private fun limparSobras(db: SQLiteDatabase) {
        val velhos = db.rawQuery("SELECT DISTINCT fonte FROM item WHERE fonte NOT IN (SELECT lote FROM fonte WHERE lote IS NOT NULL)", null).lista { it.getLong(0) }
        for (v in velhos) while (db.delete("item", "id IN (SELECT id FROM item WHERE fonte=? LIMIT 4000)", arrayOf("$v")) > 0) Unit
    }

    // ---- itens ----

    fun categorias(fonte: Long, tipo: Int, semAdultos: Boolean = false): List<Pair<String, Int>> = comLote(fonte) { lote ->
        if (semAdultos) readableDatabase.rawQuery(
            "SELECT i.categoria, COUNT(*) FROM item i LEFT JOIN marca m ON m.fonte=? AND m.chave=i.chave " +
                "WHERE i.fonte=? AND i.tipo=? AND COALESCE(m.adulto,i.adulto)=0 GROUP BY i.categoria ORDER BY MIN(i.num)",
            arrayOf("$fonte", lote, "$tipo"),
        ).lista { it.getString(0) to it.getInt(1) }
        else readableDatabase.rawQuery(
            "SELECT categoria, COUNT(*) FROM item WHERE fonte=? AND tipo=? GROUP BY categoria ORDER BY MIN(num)",
            arrayOf(lote, "$tipo"),
        ).lista { it.getString(0) to it.getInt(1) }
    }

    fun itens(
        fonte: Long,
        tipo: Int,
        categoria: String? = null,
        soFavoritos: Boolean = false,
        semAdultos: Boolean = false,
        busca: String = "",
    ): List<Item> = comLote(fonte) { lote ->
        val onde = StringBuilder("i.fonte=? AND i.tipo=?")
        val args = mutableListOf(lote, "$tipo")
        if (categoria != null) { onde.append(" AND i.categoria=?"); args += categoria }
        if (soFavoritos) onde.append(" AND m.favorito=1")
        if (semAdultos) onde.append(" AND COALESCE(m.adulto,i.adulto)=0")
        if (busca.isNotBlank()) {
            onde.append(" AND i.nome LIKE ? ESCAPE '\\'")
            args += "%" + busca.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        }
        consulta(fonte, onde.toString(), args)
    }

    fun porChave(fonte: Long, chave: String): Item? = comLote(fonte) { lote ->
        consulta(fonte, "i.fonte=? AND i.chave=?", listOf(lote, chave), " LIMIT 1").firstOrNull()
    }

    /** Refaz a leitura se a lista foi trocada bem no meio dela. */
    private inline fun <T> comLote(fonte: Long, ler: (String) -> T): T {
        while (true) {
            val l = lote(fonte)
            val r = ler("$l")
            if (l == lote(fonte)) return r
        }
    }

    private fun consulta(fonte: Long, onde: String, args: List<String>, fim: String = ""): List<Item> =
        readableDatabase.rawQuery(
            "SELECT i.id,i.tipo,i.chave,i.num,i.nome,i.categoria,i.url,i.ext,COALESCE(m.adulto,i.adulto),COALESCE(m.favorito,0),COALESCE(i.logo,'') " +
                "FROM item i LEFT JOIN marca m ON m.fonte=? AND m.chave=i.chave WHERE $onde ORDER BY i.num$fim",
            arrayOf("$fonte", *args.toTypedArray()),
        ).lista {
            Item(
                it.getLong(0), fonte, it.getInt(1), it.getString(2), it.getInt(3), it.getString(4),
                it.getString(5), it.getString(6), it.getString(7), it.getInt(8) == 1, it.getInt(9) == 1, it.getString(10),
            )
        }

    fun marcar(i: Item, favorito: Boolean = i.favorito, adulto: Boolean = i.adulto): Item {
        writableDatabase.execSQL(
            "INSERT OR REPLACE INTO marca(fonte,chave,favorito,adulto) VALUES(?,?,?,?)",
            arrayOf<Any>(i.fonte, i.chave, if (favorito) 1 else 0, if (adulto) 1 else 0),
        )
        return i.copy(favorito = favorito, adulto = adulto)
    }

    private inline fun transacao(bloco: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            bloco(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private inline fun <T> Cursor.lista(ler: (Cursor) -> T): List<T> = use {
        val r = ArrayList<T>(count)
        while (moveToNext()) r += ler(this)
        r
    }
}

/** Preferências simples do app. */
class Ajustes(ctx: Context) {
    private val p = ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    var simplificado: Boolean
        get() = p.getBoolean("simplificado", true)
        set(v) = p.edit().putBoolean("simplificado", v).apply()

    /** No modo simplificado, mostrar só os canais favoritos. */
    var soFavoritos: Boolean
        get() = p.getBoolean("soFavoritos", false)
        set(v) = p.edit().putBoolean("soFavoritos", v).apply()

    /** Canais, filmes e séries adultos: escondidos até alguém ligar, com a senha. */
    var mostrarAdultos: Boolean
        get() = p.getBoolean("mostrarAdultos", false)
        set(v) = p.edit().putBoolean("mostrarAdultos", v).apply()

    var senhaAdultos: String
        get() = p.getString("senhaAdultos", null) ?: "0000"
        set(v) = p.edit().putString("senhaAdultos", v).apply()

    /** Muda quando o app aprende a reconhecer mais canais adultos: a lista guardada precisa ser lida de novo. */
    var regraAdultos: Int
        get() = p.getInt("regraAdultos", 0)
        set(v) = p.edit().putInt("regraAdultos", v).apply()

    /** 0 = automática, 1 = sempre a máxima, ou a altura limite (1080, 720). */
    /** Quais canais aparecem na lista (ver [Filtro]). Quem já escondia os repetidos continua assim. */
    var filtro: Filtro
        get() = Filtro.values().getOrElse(p.getInt("filtro", if (p.getBoolean("semRepetidos", false)) 1 else 0)) { Filtro.TODOS }
        set(v) = p.edit().putInt("filtro", v.ordinal).apply()

    /** "Minha região": "" = Brasil inteiro, a sigla do estado ou o nome da região (ver [Regiao]). */
    var area: String
        get() = p.getString("area", "") ?: ""
        set(v) = p.edit().putString("area", v).apply()

    /** Mostra o botão "Câmeras" ao lado de "Favoritos". Vem desligado. */
    var menuCameras: Boolean
        get() = p.getBoolean("menuCameras", false)
        set(v) = p.edit().putBoolean("menuCameras", v).apply()

    var qualidade: Int
        get() = p.getInt("qualidade", 0)
        set(v) = p.edit().putInt("qualidade", v).apply()

    /** Segundos que as informações do canal ficam na tela. 0 = nunca, -1 = sempre. */
    var tempoInfo: Int
        get() = p.getInt("tempoInfo", 5)
        set(v) = p.edit().putInt("tempoInfo", v).apply()

    /** Instalar versões novas sem perguntar, onde o Android permite. */
    var atualizarSozinho: Boolean
        get() = p.getBoolean("atualizarSozinho", true)
        set(v) = p.edit().putBoolean("atualizarSozinho", v).apply()

    var abrirAoLigar: Boolean
        get() = p.getBoolean("abrirAoLigar", false)
        set(v) = p.edit().putBoolean("abrirAoLigar", v).apply()

    /** Versão que o Android não deixou instalar sozinho, para não insistir nela. */
    var versaoRecusada: Int
        get() = p.getInt("versaoRecusada", 0)
        set(v) = p.edit().putInt("versaoRecusada", v).apply()

    var fonte: Long
        get() = p.getLong("fonte", 0)
        set(v) = p.edit().putLong("fonte", v).apply()

    /** Último canal NÃO adulto. Canais adultos nunca são gravados aqui. */
    fun ultimo(fonte: Long): String? = p.getString("ultimo$fonte", null)
    fun gravarUltimo(i: Item) {
        if (i.tipo == CANAL && !i.adulto) p.edit().putString("ultimo${i.fonte}", i.chave).apply()
    }
}

open class ErroLista(msg: String) : Exception(msg)
class AcessoNegado : ErroLista("Acesso negado pelo servidor. Confira seus dados ou se o plano está ativo.")
