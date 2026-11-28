package com.filipepimentel.andebolcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomTest {
    private val principal = Lente("0", 1.0f, 1f, 8f)
    private val larga = Lente("2", 0.6f, 1f, 4f)

    @Test
    fun principalQueJaVaiAbaixoDeUmTrataDeTudo() {
        val p = PlanoZoom.planear(Lente("0", 1.0f, 0.6f, 10f), listOf(larga))
        assertNull(p.larga)
        assertEquals(0.6f, p.min, 0.001f)
        assertFalse(p.usaLarga(0.6f, false))
        assertEquals(0.6f, p.razao(0.6f, false), 0.001f)
    }

    @Test
    fun usaAGrandeAngularSeparada() {
        val tele = Lente("3", 2.5f, 1f, 4f)
        val p = PlanoZoom.planear(principal, listOf(tele, larga))
        assertEquals("2", p.larga?.id)
        assertEquals(0.6f, p.min, 0.001f)
        assertEquals(8f, p.max, 0.001f)
        assertTrue(p.usaLarga(0.6f, false))
        assertTrue(p.usaLarga(0.99f, true))
        assertFalse(p.usaLarga(1.0f, true))
        assertFalse(p.usaLarga(0.98f, false))
        assertEquals(1f, p.razao(0.6f, true), 0.001f)
        assertEquals(1.5f, p.razao(0.9f, true), 0.001f)
        assertEquals(2.4f, p.faixa(true).endInclusive, 0.001f)
        assertEquals(1f, p.faixa(false).start, 0.001f)
    }

    @Test
    fun semGrandeAngularFicaNaPrincipal() {
        val p = PlanoZoom.planear(principal, listOf(Lente("3", 2.5f, 1f, 4f)))
        assertNull(p.larga)
        assertEquals(1f, p.min, 0.001f)
    }

    @Test
    fun prefereACamaraCompletaALenteInterna() {
        val interna = Lente("0", 0.5f, 1f, 4f, fisica = "5")
        val p = PlanoZoom.planear(principal, listOf(interna, larga))
        assertEquals("2", p.larga?.id)
        assertEquals("5", PlanoZoom.planear(principal, listOf(interna)).larga?.fisica)
    }
}
