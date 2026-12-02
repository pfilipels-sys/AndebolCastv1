package com.filipepimentel.andebolcast

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocoloTest {
    @Test
    fun entendeOsPedidosDoComandoWeb() {
        assertEquals(
            Pedido.Golo(Lado.CASA, 1),
            Protocolo.ler("""{"action":"goal","payload":{"team":"home","delta":1}}"""),
        )
        assertEquals(
            Pedido.Exclusao(Lado.FORA),
            Protocolo.ler("""{"action":"penalty","payload":{"team":"away"}}"""),
        )
        assertEquals(Pedido.Tempo, Protocolo.ler("""{"action":"toggleClock","payload":{}}"""))
        assertEquals(Pedido.Parte, Protocolo.ler("""{"action":"cyclePeriod"}"""))
        assertEquals(Pedido.Gravacao, Protocolo.ler("""{"action":"toggleRecording"}"""))
        assertEquals(Pedido.Destaque(null), Protocolo.ler("""{"action":"highlight"}"""))
        assertEquals(Pedido.Destaque("7 metros"), Protocolo.ler("""{"action":"highlight","payload":{"type":"7 metros"}}"""))
        assertEquals(Pedido.Destaque(null), Protocolo.ler("""{"action":"highlight","payload":{"type":"outro"}}"""))
    }

    @Test
    fun ignoraPedidosEstranhos() {
        assertNull(Protocolo.ler("isto não é JSON"))
        assertNull(Protocolo.ler("""{"action":"apagarTudo"}"""))
        assertNull(Protocolo.ler("""{"action":"goal","payload":{"team":"home","delta":50}}"""))
        assertNull(Protocolo.ler("""{"action":"penalty","payload":{"team":"arbitro"}}"""))
    }

    @Test
    fun enviaOEstadoComOsNomesDaWeb() {
        val jogo = Jogo()
        jogo.golo(Lado.FORA, 1)
        jogo.excluir(Lado.CASA, 0)
        val estado = JSONObject(Protocolo.estado(jogo, aGravar = true, destaquePronto = true, destaqueADecorrer = false))
        assertEquals("CASFM", estado.getString("homeName"))
        assertEquals("#dc2626", estado.getString("awayColor"))
        assertEquals(1, estado.getInt("awayScore"))
        assertEquals(120, estado.getJSONArray("homePenalties").getInt(0))
        assertTrue(estado.getBoolean("isRecording"))
        assertEquals("1ª PARTE", estado.getString("periodLabel"))
    }

    @Test
    fun codigoDeSeisLetrasSemConfusoes() {
        repeat(50) { assertTrue(Protocolo.novoCodigo().matches(Regex("[A-HJ-NP-Z2-9]{6}"))) }
    }
}
