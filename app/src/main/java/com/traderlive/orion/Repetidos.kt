package com.traderlive.orion

import java.text.Normalizer

/** O que aparece na lista de canais. [niveis] são os de [Repetidos.nivel]; a ordem não pode mudar. */
enum class Filtro(val nome: String, val explica: String, val niveis: Set<Int>?) {
    TODOS("Todos", "A lista inteira, como veio", null),
    SEM_REPETIDOS("Sem repetidos", "Cada canal uma vez só", null),
    HD("Só HD", "Canais HD e sem marca de qualidade", setOf(2)),
    FULL_HD("Só Full HD", "Canais FHD", setOf(3)),
    UHD("Só 4K", "Imagem acima de 1080p", setOf(4)),
    FULL_HD_E_4K("Full HD e 4K", "1080p para cima", setOf(3, 4));

    /** A lista como deve aparecer. Fora do [TODOS], o mesmo canal nunca aparece duas vezes. */
    fun aplicar(lista: List<Item>, teto: Int): List<Item> {
        if (this == TODOS) return lista
        val n = niveis ?: return Repetidos.filtrar(lista, teto)
        return Repetidos.filtrar(lista.filter { it.tipo != CANAL || Repetidos.nivel(it) in n }, teto)
    }
}

/**
 * Junta o mesmo canal repetido e nas várias qualidades (SD, HD, FHD, 4K) em um só. Nada é apagado da
 * lista: as outras cópias ficam guardadas no canal, de reserva para quando ele falhar.
 */
object Repetidos {
    /** A resolução que cada canal mostrou de verdade, da última vez que abriu. Vale mais que o nome. */
    private val medidos = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private var guarda: android.content.SharedPreferences? = null

    fun lembrarEm(p: android.content.SharedPreferences) {
        guarda = p
        medidos.clear()
        for ((k, v) in p.all) if (v is Int) medidos[k] = v
    }

    fun medir(i: Item, largura: Int, altura: Int) {
        if (i.tipo != CANAL || largura <= 0 || altura <= 0) return
        // "4K" aqui é qualquer imagem maior que 1080p
        val n = when { largura > 1920 || altura > 1088 -> 4; largura >= 1800 || altura >= 1000 -> 3; largura >= 1200 || altura >= 700 -> 2; else -> 1 }
        val k = "${i.fonte}:${i.chave}"
        if (medidos.put(k, n) != n) guarda?.edit()?.putInt(k, n)?.apply()
    }

    fun nivel(i: Item) = medidos["${i.fonte}:${i.chave}"] ?: nivel(i.nome)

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
                val ordem = g.sortedWith(compareBy<Item> { !it.favorito }.thenBy { nivel(it).let { n -> if (n <= teto) teto - n else 10 + n } })
                ordem[0].copy(nome = nomeLimpo(ordem[0].nome), num = g[0].num, outros = ordem.drop(1))
            }
        }
    }
}
