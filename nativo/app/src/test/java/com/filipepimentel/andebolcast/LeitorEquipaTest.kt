package com.filipepimentel.andebolcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeitorEquipaTest {
    private fun palavra(texto: String, x: Int, y: Int, h: Int): PalavraLida {
        val w = (texto.length * h * 0.55).toInt()
        return PalavraLida(texto, listOf(x, y, x + w, y, x + w, y + h, x, y + h))
    }

    private fun linha(texto: String, x: Int, y: Int, h: Int): List<PalavraLida> {
        var em = x
        return texto.split(" ").map { p ->
            palavra(p, em, y, h).also { em += (p.length * h * 0.55 + h * 0.4).toInt() }
        }
    }

    @Test
    fun cabecalhoComLogotipoAEsquerda() {
        val palavras = linha("12:30", 40, 20, 30) +
            linha("Equipas", 400, 120, 60) +
            linha("Sporting Clube de Portugal", 300, 400, 48) +
            linha("Seniores Masculinos", 300, 500, 30) +
            linha("Jogadores (11)", 40, 900, 40)
        val r = LeitorEquipa.ler(palavras, 1080, 2400)
        assertEquals("Sporting Clube de Portugal", r.nome)
        val c = assertNotNull(r.logo).let { r.logo!! }
        assertTrue(c.cx < 300)
        assertEquals(144.0, c.lado, 1.0)
        assertEquals(424.0, c.cy, 1.0)
    }

    @Test
    fun nomeEmDuasLinhasJuntaSe() {
        val palavras = linha("ABC de Braga", 300, 400, 48) + linha("Andebol", 300, 458, 48)
        val r = LeitorEquipa.ler(palavras, 1080, 2400)
        assertEquals("ABC de Braga Andebol", r.nome)
    }

    @Test
    fun semLugarAEsquerdaOLogotipoFicaPorCima() {
        val r = LeitorEquipa.ler(linha("Lusitanos", 30, 700, 48), 1080, 2400)
        assertEquals("Lusitanos", r.nome)
        val c = r.logo!!
        assertTrue(c.cy < 700)
    }

    @Test
    fun imagemSemTextoNaoTemNomeNemCaixa() {
        val r = LeitorEquipa.ler(emptyList(), 1080, 2400)
        assertEquals("", r.nome)
        assertNull(r.logo)
    }
}
