package com.filipepimentel.andebolcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LicencaTest {
    @Test
    fun codigosGeradosSaoValidos() {
        val c = Licenca.gerar("ab12")
        assertEquals(9, c.length)
        assertTrue(Licenca.valido(c))
        assertTrue(Licenca.valido(" " + c.lowercase() + " "))
    }

    @Test
    fun codigosErradosNaoSaoValidos() {
        assertFalse(Licenca.valido(""))
        assertFalse(Licenca.valido("ABCD-0000"))
        assertFalse(Licenca.valido("ABCD"))
        val c = Licenca.gerar("ABCD")
        assertFalse(Licenca.valido(c.replaceFirst('A', 'B')))
    }
}
