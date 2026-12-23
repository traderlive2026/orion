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
)

/** Reconhece conteúdo adulto pelo nome da categoria ou do canal. */
object Adulto {
    private val palavras = Regex(
        """(\badult(o|os|a|as|s)?\b|\bxxx\b|\+\s?18|\b18\s?\+|porn|er[oó]tic|\bsex(y|o|ual)?\b|\bplayboy\b|\bhentai\b|\bonlyfans\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val excecoes = Regex("""adult\s*swim""", RegexOption.IGNORE_CASE)

    fun reconhece(categoria: String, nome: String): Boolean =
        palavras.containsMatchIn(excecoes.replace(categoria, "")) ||
            palavras.containsMatchIn(excecoes.replace(nome, ""))
}

class Banco(ctx: Context) : SQLiteOpenHelper(ctx, "listas.db", null, 1) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE fonte(id INTEGER PRIMARY KEY AUTOINCREMENT, nome TEXT, tipo INT, url TEXT, usuario TEXT, senha TEXT, mac TEXT, atualizada INT DEFAULT 0)")
        db.execSQL("CREATE TABLE item(id INTEGER PRIMARY KEY, fonte INT, tipo INT, chave TEXT, num INT, nome TEXT, categoria TEXT, url TEXT, ext TEXT, adulto INT)")
        db.execSQL("CREATE INDEX item_cat ON item(fonte, tipo, categoria, num)")
        db.execSQL("CREATE INDEX item_chave ON item(fonte, chave)")
        // Favoritos e marcações ficam separados para sobreviver à atualização da lista
        db.execSQL("CREATE TABLE marca(fonte INT, chave TEXT, favorito INT DEFAULT 0, adulto INT, PRIMARY KEY(fonte, chave))")
    }

    override fun onUpgrade(db: SQLiteDatabase, antiga: Int, nova: Int) = Unit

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
        for (t in listOf("item" to "fonte", "marca" to "fonte", "fonte" to "id"))
            db.delete(t.first, "${t.second}=?", arrayOf("$id"))
    }

    /** Troca todo o conteúdo da fonte. Se [preencher] falhar ou vier vazio, a lista antiga continua. */
    fun substituir(fonte: Long, preencher: ((Item) -> Unit) -> Unit): Int {
        var total = 0
        transacao { db ->
            db.delete("item", "fonte=?", arrayOf("$fonte"))
            val nums = IntArray(3)
            db.compileStatement("INSERT INTO item(fonte,tipo,chave,num,nome,categoria,url,ext,adulto) VALUES(?,?,?,?,?,?,?,?,?)").use { st ->
                preencher { i ->
                    st.bindLong(1, fonte)
                    st.bindLong(2, i.tipo.toLong())
                    st.bindString(3, i.chave)
                    st.bindLong(4, (++nums[i.tipo]).toLong())
                    st.bindString(5, i.nome)
                    st.bindString(6, i.categoria)
                    st.bindString(7, i.url)
                    st.bindString(8, i.ext)
                    st.bindLong(9, if (i.adulto || Adulto.reconhece(i.categoria, i.nome)) 1 else 0)
                    st.executeInsert()
                    total++
                }
            }
            if (total == 0) throw ErroLista("A lista veio vazia. Confira os dados.")
            db.execSQL("UPDATE fonte SET atualizada=? WHERE id=?", arrayOf<Any>(System.currentTimeMillis(), fonte))
        }
        return total
    }

    // ---- itens ----

    fun categorias(fonte: Long, tipo: Int): List<Pair<String, Int>> =
        readableDatabase.rawQuery(
            "SELECT categoria, COUNT(*) FROM item WHERE fonte=? AND tipo=? GROUP BY categoria ORDER BY MIN(num)",
            arrayOf("$fonte", "$tipo"),
        ).lista { it.getString(0) to it.getInt(1) }

    fun itens(
        fonte: Long,
        tipo: Int,
        categoria: String? = null,
        soFavoritos: Boolean = false,
        semAdultos: Boolean = false,
        busca: String = "",
    ): List<Item> {
        val onde = StringBuilder("i.fonte=? AND i.tipo=?")
        val args = mutableListOf("$fonte", "$tipo")
        if (categoria != null) { onde.append(" AND i.categoria=?"); args += categoria }
        if (soFavoritos) onde.append(" AND m.favorito=1")
        if (semAdultos) onde.append(" AND COALESCE(m.adulto,i.adulto)=0")
        if (busca.isNotBlank()) {
            onde.append(" AND i.nome LIKE ? ESCAPE '\\'")
            args += "%" + busca.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        }
        return consulta(onde.toString(), args)
    }

    fun porChave(fonte: Long, chave: String): Item? =
        consulta("i.fonte=? AND i.chave=?", listOf("$fonte", chave), " LIMIT 1").firstOrNull()

    private fun consulta(onde: String, args: List<String>, fim: String = ""): List<Item> =
        readableDatabase.rawQuery(
            "SELECT i.id,i.fonte,i.tipo,i.chave,i.num,i.nome,i.categoria,i.url,i.ext,COALESCE(m.adulto,i.adulto),COALESCE(m.favorito,0) " +
                "FROM item i LEFT JOIN marca m ON m.fonte=i.fonte AND m.chave=i.chave WHERE $onde ORDER BY i.num$fim",
            args.toTypedArray(),
        ).lista {
            Item(
                it.getLong(0), it.getLong(1), it.getInt(2), it.getString(3), it.getInt(4), it.getString(5),
                it.getString(6), it.getString(7), it.getString(8), it.getInt(9) == 1, it.getInt(10) == 1,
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

    /** 0 = automática, 1 = sempre a máxima, ou a altura limite (1080, 720). */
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
