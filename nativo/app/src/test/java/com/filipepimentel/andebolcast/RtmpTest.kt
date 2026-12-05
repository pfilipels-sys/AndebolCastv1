package com.filipepimentel.andebolcast

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RtmpTest {
    @Test
    fun enderecoDoYouTubeComChaveSeparada() {
        val e = EnderecoRtmp.ler("rtmp://a.rtmp.youtube.com/live2", "abcd-1234")!!
        assertEquals("a.rtmp.youtube.com", e.servidor)
        assertEquals(1935, e.porta)
        assertEquals("live2", e.aplicacao)
        assertEquals("abcd-1234", e.nome)
        assertEquals("rtmp://a.rtmp.youtube.com:1935/live2", e.tcUrl)
    }

    @Test
    fun enderecoCompletoComChaveNoFimEPortaPropria() {
        val e = EnderecoRtmp.ler("rtmps://a.rtmps.youtube.com:443/live2/chave/", "")!!
        assertEquals(true, e.seguro)
        assertEquals(443, e.porta)
        assertEquals("live2", e.aplicacao)
        assertEquals("chave", e.nome)
        assertEquals(19350, EnderecoRtmp.ler("rtmp://10.0.2.2:19350/live", "teste")!!.porta)
    }

    @Test
    fun enderecosInvalidosSaoRecusados() {
        assertNull(EnderecoRtmp.ler("http://exemplo.pt/live", "x"))
        assertNull(EnderecoRtmp.ler("rtmp://servidor", "x"))
        assertNull(EnderecoRtmp.ler("rtmp://servidor/live", "")) // falta a chave
    }

    @Test
    fun separaUnidadesComPrefixoDeTresEQuatroBytes() {
        val d = byteArrayOf(0, 0, 0, 1, 0x67, 1, 2, 0, 0, 1, 0x68, 3, 0, 0, 0, 1, 0x65, 9, 9, 9)
        val u = Flv.unidades(d)
        assertEquals(listOf(4 to 7, 10 to 12, 16 to 20), u)
    }

    @Test
    fun imagemPassaAComprimentosDeQuatroBytes() {
        val d = byteArrayOf(0, 0, 0, 1, 0x65, 9, 8, 0, 0, 1, 0x06, 5)
        val f = Flv.videoQuadro(d, true)
        assertArrayEquals(
            byteArrayOf(0x17, 1, 0, 0, 0, 0, 0, 0, 3, 0x65, 9, 8, 0, 0, 0, 2, 0x06, 5),
            f,
        )
        assertEquals(0x27, Flv.videoQuadro(d, false)[0].toInt())
    }

    @Test
    fun cabecalhoDoVideoLevaSpsEPps() {
        val sps = byteArrayOf(0x67, 0x42, 0x00, 0x1f, 0x11)
        val pps = byteArrayOf(0x68, 0x22)
        val c = Flv.videoConfig(sps, pps)
        assertEquals(0x17, c[0].toInt())
        assertEquals(1, c[5].toInt()) // versão da configuração
        assertEquals(0x42, c[6].toInt()) // perfil
        assertEquals(0xE1, c[10].toInt() and 0xFF) // um SPS
        assertEquals(sps.size, c[12].toInt())
        assertEquals(pps.size, c[c.size - 1 - pps.size].toInt())
    }
}
