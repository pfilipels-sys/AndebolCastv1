package com.filipepimentel.andebolcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JogoTest {
    @Test
    fun comecaEmPausaEContaPeloRelogio() {
        val j = Jogo()
        assertFalse(j.aContar)
        assertFalse(j.sincronizar(5_000))
        j.iniciar(10_000)
        j.sincronizar(11_400)
        assertEquals(1, j.segundos)
        j.sincronizar(12_000) // as frações de segundo não se perdem
        assertEquals(2, j.segundos)
        j.pausar(75_000)
        j.sincronizar(99_000)
        assertEquals(65, j.segundos)
        assertEquals("01:05", j.quadro().tempo)
    }

    @Test
    fun exclusaoParaOTempoAteRetomar() {
        val j = Jogo()
        j.iniciar(0)
        assertTrue(j.excluir(Lado.CASA, 30_000))
        assertFalse(j.aContar)
        assertEquals(30, j.segundos)
        j.sincronizar(100_000)
        assertEquals(listOf(120), j.casa.exclusoes)
        j.iniciar(100_000)
        j.sincronizar(150_000)
        assertEquals(listOf(70), j.casa.exclusoes)
        j.sincronizar(220_000) // terminou: desaparece
        assertTrue(j.casa.exclusoes.isEmpty())
    }

    @Test
    fun noMaximoTresExclusoesPorEquipa() {
        val j = Jogo()
        repeat(3) { assertTrue(j.excluir(Lado.FORA, 0)) }
        assertFalse(j.excluir(Lado.FORA, 0))
        j.anularExclusao(Lado.FORA, 1)
        assertEquals(2, j.fora.exclusoes.size)
    }

    @Test
    fun nomeDoVideo() {
        val j = Jogo()
        j.fora.nome = "GARRETT"
        j.casa.golos = 23
        j.fora.golos = 20
        assertEquals("CASFM 23 - GARRETT 20 1ª parte", j.nomeFicheiro())
        j.proximaParte()
        j.proximaParte()
        j.casa.nome = "..A/B?"
        assertEquals("AB 23 - GARRETT 20 prolongamento 1", j.nomeFicheiro())
    }

    @Test
    fun resultadoNuncaNegativo() {
        val j = Jogo()
        j.golo(Lado.CASA, -1)
        assertEquals(0, j.casa.golos)
    }
}
