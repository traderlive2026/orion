package com.traderlive.orion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class RepetidosTest {
    private fun item(n: Int, nome: String) = Item(chave = "c$n", num = n, nome = nome, url = "u$n")

    @Test fun juntaQualidadesSemMisturarCanais() {
        val l = listOf("DISNEY+ 04 HD", "DISNEY+ 04 SD", "DISNEY+ 05 HD", "DISNEY+ 05 SD", "Globo SP SD", "GLOBO SP [FHD]", "Globo SP 4K", "Globo SP HD²", "ESPN", "ESPN 2")
            .mapIndexed { n, s -> item(n + 1, s) }
        val j = Repetidos.filtrar(l, Repetidos.teto(0))
        assertEquals(listOf("DISNEY+ 04", "DISNEY+ 05", "GLOBO SP", "ESPN", "ESPN 2"), j.map { it.nome })
        assertEquals("automática abre Full HD", "c6", j[2].chave)
        assertEquals(listOf("c8", "c5", "c7"), j[2].outros.map { it.chave })
        assertEquals(listOf(1, 3, 5, 9, 10), j.map { it.num })
        assertEquals("c7", Repetidos.filtrar(l, Repetidos.teto(1))[2].chave)
        assertEquals("c8", Repetidos.filtrar(l, Repetidos.teto(720))[2].chave)
        assertNotEquals(Repetidos.chave("Disney"), Repetidos.chave("Disney+"))
        assertNotEquals(Repetidos.chave("Canal SDX"), Repetidos.chave("Canal X"))
    }
}
