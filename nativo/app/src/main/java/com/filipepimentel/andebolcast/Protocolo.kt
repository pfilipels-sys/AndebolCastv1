package com.filipepimentel.andebolcast

import org.json.JSONArray
import org.json.JSONObject

/** Um pedido vindo do telemóvel que serve de comando. */
sealed class Pedido {
    data class Golo(val lado: Lado, val diferenca: Int) : Pedido()
    data class Exclusao(val lado: Lado) : Pedido()
    object Tempo : Pedido()
    object Parte : Pedido()
    object Gravacao : Pedido()
    data class Destaque(val tipo: String? = null) : Pedido()
}

/** As mesmas mensagens que a aplicação web usa, para os comandos serem compatíveis. */
object Protocolo {
    private const val LETRAS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun novoCodigo(): String = (1..6).map { LETRAS.random() }.joinToString("")

    /** Devolve null para tudo o que não seja um pedido conhecido. */
    fun ler(texto: String): Pedido? = runCatching {
        val mensagem = JSONObject(texto)
        val dados = mensagem.optJSONObject("payload") ?: JSONObject()
        val lado = when (dados.optString("team")) {
            "home" -> Lado.CASA
            "away" -> Lado.FORA
            else -> null
        }
        when (mensagem.optString("action")) {
            "goal" -> {
                val diferenca = dados.optInt("delta")
                if (lado != null && (diferenca == 1 || diferenca == -1)) Pedido.Golo(lado, diferenca) else null
            }
            "penalty" -> lado?.let { Pedido.Exclusao(it) }
            "toggleClock" -> Pedido.Tempo
            "cyclePeriod" -> Pedido.Parte
            "toggleRecording" -> Pedido.Gravacao
            "highlight" -> Pedido.Destaque(dados.optString("type").takeIf { it in Jogo.TIPOS_DESTAQUE })
            else -> null
        }
    }.getOrNull()

    fun estado(jogo: Jogo, aGravar: Boolean, destaquePronto: Boolean, destaqueADecorrer: Boolean): String =
        JSONObject()
            .put("homeName", jogo.casa.nome)
            .put("awayName", jogo.fora.nome)
            .put("homeColor", Equipas.corParaTexto(jogo.casa.cor))
            .put("awayColor", Equipas.corParaTexto(jogo.fora.cor))
            .put("homeScore", jogo.casa.golos)
            .put("awayScore", jogo.fora.golos)
            .put("periodLabel", Jogo.PARTES[jogo.parte])
            .put("elapsedSeconds", jogo.segundos)
            .put("clockRunning", jogo.aContar)
            .put("homePenalties", JSONArray(jogo.casa.exclusoes))
            .put("awayPenalties", JSONArray(jogo.fora.exclusoes))
            .put("isRecording", aGravar)
            .put("highlightReady", destaquePronto)
            .put("highlightPending", destaqueADecorrer)
            .toString()
}
