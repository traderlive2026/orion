package com.traderlive.orion

import java.text.Normalizer

/**
 * "Minha região": das emissoras abertas, mostra só as do lugar escolhido. Só esconde o que o nome diz
 * claramente ser de outro estado. Canais que não são regionais (filmes, esportes, notícias, câmeras de
 * reality) aparecem sempre.
 */
object Regiao {
    val regioes: List<Pair<String, List<Pair<String, String>>>> = listOf(
        "Norte" to listOf("AC" to "Acre", "AP" to "Amapá", "AM" to "Amazonas", "PA" to "Pará", "RO" to "Rondônia", "RR" to "Roraima", "TO" to "Tocantins"),
        "Nordeste" to listOf("AL" to "Alagoas", "BA" to "Bahia", "CE" to "Ceará", "MA" to "Maranhão", "PB" to "Paraíba", "PE" to "Pernambuco", "PI" to "Piauí", "RN" to "Rio Grande do Norte", "SE" to "Sergipe"),
        "Centro-Oeste" to listOf("DF" to "Distrito Federal", "GO" to "Goiás", "MT" to "Mato Grosso", "MS" to "Mato Grosso do Sul"),
        "Sudeste" to listOf("ES" to "Espírito Santo", "MG" to "Minas Gerais", "RJ" to "Rio de Janeiro", "SP" to "São Paulo"),
        "Sul" to listOf("PR" to "Paraná", "RS" to "Rio Grande do Sul", "SC" to "Santa Catarina"),
    )

    private val cidades = mapOf(
        "AC" to "acre,rio branco", "AP" to "amapa,macapa", "AM" to "amazonas,manaus", "PA" to "para,belem,santarem,maraba,tapajos,liberal",
        "RO" to "rondonia,porto velho,ji parana", "RR" to "roraima,boa vista", "TO" to "tocantins,palmas,araguaina",
        "AL" to "alagoas,maceio,arapiraca", "BA" to "bahia,salvador,feira de santana,vitoria da conquista,itabuna,cabralia,itapoan,juazeiro,santa cruz,subae",
        "CE" to "ceara,fortaleza,cariri,sobral,verdes mares", "MA" to "maranhao,sao luis,imperatriz,mirante",
        "PB" to "paraiba,joao pessoa,campina grande,cabo branco,correio", "PE" to "pernambuco,recife,caruaru,petrolina,asa branca,guararapes,grande rio,nordeste",
        "PI" to "piaui,teresina,antena 10", "RN" to "rio grande do norte,natal,mossoro,cabugi", "SE" to "sergipe,aracaju",
        "DF" to "distrito federal,brasilia", "GO" to "goias,goiania,anapolis", "MT" to "mato grosso,cuiaba,rondonopolis,centro america",
        "MS" to "mato grosso do sul,campo grande,dourados,corumba,ponta pora,morena",
        "ES" to "espirito santo,vitoria", "MG" to "minas gerais,minas,belo horizonte,uberlandia,uberaba,juiz de fora,montes claros,divinopolis,varginha,governador valadares,record ?tv leste,triangulo,zona da mata",
        "RJ" to "rio de janeiro,rio,niteroi,campos dos goytacazes,resende,cabo frio",
        "SP" to "sao paulo,campinas,santos,sorocaba,ribeirao preto,ribeirao,sao carlos,bauru,rio preto,aracatuba,presidente prudente,itapetininga,sao jose dos campos,vale do paraiba,franca,paulista,litoral,vanguarda,tv tem",
        "PR" to "parana,curitiba,londrina,maringa,cascavel,toledo,ponta grossa,paranavai,foz do iguacu,guarapuava",
        "RS" to "rio grande do sul,porto alegre,caxias do sul,pelotas,santa maria,passo fundo,santa rosa,erechim,uruguaiana,santa cruz do sul,bage,guaiba",
        "SC" to "santa catarina,florianopolis,floripa,joinville,blumenau,chapeco,criciuma,joacaba,itajai,xanxere",
    )

    /** Redes que cobrem vários estados: só valem quando o nome não diz a cidade. */
    private val redes = mapOf(
        "rede amazonica" to listOf("AM", "AC", "AP", "RO", "RR"), "anhanguera" to listOf("GO", "TO"), "eptv" to listOf("SP", "MG"),
        "rbs" to listOf("RS"), "nsc" to listOf("SC"), "rpc" to listOf("PR"), "ric" to listOf("PR", "SC"),
    )

    private fun palavra(p: String) = Regex("(?<![a-z0-9])$p(?![a-z0-9])")
    // Os nomes compridos primeiro: "rio branco" não é "rio", "mato grosso do sul" não é "mato grosso"
    private val lugares = cidades.flatMap { (uf, l) -> l.split(',').map { it to uf } }.sortedByDescending { it.first.length }.map { palavra(it.first) to it.second }
    private val grupos = redes.map { palavra(it.key) to it.value }
    private val emissora = Regex("^\\W*(?:tv |rede )?(globo|record|sbt|band|redetv)(?: ?tv)?(?![a-z0-9])")
    private val outroCanal = palavra("(?:news|sports?|camera|cam|bbb|fazenda|reality|kids|play|internacional)")
    private val sigla = Regex("(?<![\\p{L}\\p{N}])(AC|AL|AM|AP|BA|CE|DF|ES|GO|MA|MG|MS|MT|PA|PB|PE|PI|PR|RJ|RN|RO|RR|RS|SC|SE|SP|TO)(?![\\p{L}\\p{N}])")
    private val acentos = Regex("\\p{M}")

    private fun plano(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKD).replace(acentos, "")

    /** Emissora aberta e estados de um canal, ou nulo quando ele não é claramente regional. */
    fun ler(nome: String): Pair<String, Set<String>>? {
        val original = plano(nome)
        val p = original.lowercase()
        val rede = emissora.find(p)?.groupValues?.get(1) ?: return null
        if (outroCanal.containsMatchIn(p)) return null
        var resto = p
        val ufs = HashSet<String>()
        for ((r, uf) in lugares) if (r.containsMatchIn(resto)) { ufs += uf; resto = r.replace(resto, " ") }
        // Sigla só em maiúsculas, para "se" e "to" do meio de uma frase não virarem estado
        if (ufs.isEmpty()) sigla.findAll(original).forEach { ufs += it.value }
        if (ufs.isEmpty()) for ((r, l) in grupos) if (r.containsMatchIn(p)) ufs += l
        return if (ufs.isEmpty()) null else rede to ufs
    }

    /** [area] é "" (Brasil inteiro), a sigla do estado ou o nome da região. */
    fun estados(area: String): Set<String> = regioes.firstOrNull { it.first == area }?.second?.map { it.first }?.toSet()
        ?: if (area.isEmpty()) emptySet() else setOf(area)

    fun nome(area: String) = if (area.isEmpty()) "Brasil inteiro"
        else regioes.flatMap { it.second }.firstOrNull { it.first == area }?.second ?: area

    /** As emissoras que a lista tem na área. */
    fun presentes(lista: List<Item>, area: String): Set<String> {
        val e = estados(area)
        return lista.mapNotNullTo(HashSet()) { i -> ler(i.nome)?.takeIf { r -> r.second.any { it in e } }?.first }
    }

    /**
     * Tira os canais de outros estados. Uma emissora que a lista não tem na área fica como está,
     * para ninguém ficar sem ela. [presentes] vem da lista inteira, mesmo filtrando uma categoria só.
     */
    fun filtrar(lista: List<Item>, area: String, presentes: Set<String>): List<Item> {
        val e = estados(area)
        if (e.isEmpty()) return lista
        return lista.filter { i ->
            if (i.tipo != CANAL || i.adulto) return@filter true
            val r = ler(i.nome) ?: return@filter true
            r.first !in presentes || r.second.any { it in e }
        }
    }
}
