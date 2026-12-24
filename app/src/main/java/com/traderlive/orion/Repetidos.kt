package com.traderlive.orion

import java.text.Normalizer

/**
 * Junta o mesmo canal repetido e nas várias qualidades (SD, HD, FHD, 4K) em um só. Nada é apagado da
 * lista: as outras cópias ficam guardadas no canal, de reserva para quando ele falhar.
 */
object Repetidos {
    private const val PALAVRAS = "full ?hd|fhd|uhd|hd|sd|4k|h\\.?26[45]|hevc|1080p|720p|480p"
    private val qualidades = Regex("(?<![\\p{L}\\p{N}])($PALAVRAS)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    /** A qualidade com os parênteses e traços em volta, para tirar do nome que aparece. */
    private val noNome = Regex("\\s*[\\[(|\\-–]*\\s*(?<![\\p{L}\\p{N}])($PALAVRAS)(?![\\p{L}\\p{N}])\\s*[\\])]?", RegexOption.IGNORE_CASE)
    private val enfeites = Regex("[¹²³⁴⁵⁶⁷⁸⁹⁰*]")
    private val acentos = Regex("\\p{M}")
    private val separadores = Regex("[\\[\\](){}|:_./\\-–]+")
    private val espacos = Regex("\\s+")

    private fun plano(nome: String) = Normalizer.normalize(enfeites.replace(nome, ""), Normalizer.Form.NFKD).replace(acentos, "")

    /** O que faz dois nomes serem o mesmo canal. Os números continuam: ESPN 2 não é ESPN 3. */
    fun chave(nome: String): String {
        val p = plano(nome).lowercase()
        val c = qualidades.replace(separadores.replace(p, " "), " ").replace(espacos, " ").trim()
        return c.ifEmpty { p.trim().ifEmpty { nome } }
    }

    /** 1 = SD, 2 = HD (ou sem marca), 3 = Full HD, 4 = 4K. */
    fun nivel(nome: String): Int {
        val m = qualidades.findAll(plano(nome).lowercase()).map { it.value.replace(" ", "") }.toSet()
        return when {
            "4k" in m || "uhd" in m -> 4
            "fhd" in m || "fullhd" in m || "1080p" in m -> 3
            "hd" in m || "720p" in m -> 2
            "sd" in m || "480p" in m -> 1
            else -> 2
        }
    }

    fun nomeLimpo(nome: String) = noNome.replace(enfeites.replace(nome, ""), " ").replace(espacos, " ").trim().trimEnd('-', '|', ':', ' ').ifEmpty { nome }

    /** [ajuste] é o da tela "Qualidade": 0 automática, 1 = 4K, ou o limite 720/1080. */
    fun teto(ajuste: Int) = when (ajuste) { 1 -> 4; 720 -> 2; else -> 3 }

    /**
     * Um item por canal, no lugar da primeira cópia. Abre a melhor qualidade até o [teto]; as outras ficam em
     * [Item.outros], na ordem em que serão tentadas. Favorito vem na frente.
     */
    fun filtrar(lista: List<Item>, teto: Int): List<Item> {
        val grupos = LinkedHashMap<String, ArrayList<Item>>(lista.size)
        for (i in lista) grupos.getOrPut(if (i.tipo == CANAL) "${i.adulto} ${chave(i.nome)}" else "item ${i.chave}") { ArrayList(1) } += i
        return grupos.values.map { g ->
            if (g.size == 1) g[0] else {
                val ordem = g.sortedWith(compareBy<Item> { !it.favorito }.thenBy { nivel(it.nome).let { n -> if (n <= teto) teto - n else 10 + n } })
                ordem[0].copy(nome = nomeLimpo(ordem[0].nome), num = g[0].num, outros = ordem.drop(1))
            }
        }
    }
}
