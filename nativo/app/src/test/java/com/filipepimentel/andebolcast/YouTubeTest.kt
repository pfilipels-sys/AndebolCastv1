package com.filipepimentel.andebolcast

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.ServerSocket

/** Um "Google" falso no computador, para confirmar a sequência de pedidos que a aplicação faz. */
class YouTubeTest {
    private lateinit var servidor: ServerSocket
    private val pedidos = mutableListOf<String>()
    private val corpos = mutableMapOf<String, String>()
    private var pendentes = 1
    private var estadoEmissao = "ready"
    private var streamExiste = false
    private val base get() = "http://127.0.0.1:${servidor.localPort}"

    @Before
    fun ligar() {
        servidor = ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
        Thread {
            while (!servidor.isClosed) {
                val s = try { servidor.accept() } catch (_: Exception) { break }
                Thread {
                    s.use { ligacao ->
                        val entrada = ligacao.getInputStream().buffered()
                        fun linha(): String {
                            val b = ByteArrayOutputStream()
                            while (true) {
                                val c = entrada.read()
                                if (c < 0 || c == '\n'.code) break
                                if (c != '\r'.code) b.write(c)
                            }
                            return b.toString(Charsets.UTF_8)
                        }
                        val pedido = linha().split(" ")
                        var tamanho = 0
                        var auth: String? = null
                        while (true) {
                            val h = linha()
                            if (h.isEmpty()) break
                            if (h.startsWith("Content-Length:", ignoreCase = true)) tamanho = h.substringAfter(":").trim().toInt()
                            if (h.startsWith("Authorization:", ignoreCase = true)) auth = h.substringAfter(":").trim()
                        }
                        val corpo = String(entrada.readNBytes(tamanho), Charsets.UTF_8)
                        val chave = pedido[0] + " " + pedido[1]
                        synchronized(pedidos) { pedidos += chave; corpos[chave] = corpo }
                        var codigo = 200
            val resposta = when {
                chave.startsWith("POST /device/code") ->
                    """{"user_code":"ABCD-EFGH","device_code":"dc","verification_url":"https://www.google.com/device","expires_in":600,"interval":1}"""
                chave.startsWith("POST /token") && corpo.contains("device_code=dc") ->
                    if (pendentes-- > 0) { codigo = 428; """{"error":"authorization_pending"}""" }
                    else """{"access_token":"acesso1","refresh_token":"renova1","expires_in":3600}"""
                chave.startsWith("POST /token") && corpo.contains("refresh_token=renova1") ->
                    """{"access_token":"acesso2","expires_in":3600}"""
                auth == null || !auth.startsWith("Bearer acesso") -> { codigo = 401; """{"error":{"message":"sem sessão"}}""" }
                chave.startsWith("GET /youtube/v3/liveStreams") ->
                    if (streamExiste) """{"items":[{"id":"S1","snippet":{"title":"AndebolCast"},"cdn":{"ingestionInfo":{"ingestionAddress":"rtmp://a.rtmp.youtube.com/live2","streamName":"chave-secreta"}}}]}"""
                    else """{"items":[]}"""
                chave.startsWith("POST /youtube/v3/liveStreams") -> {
                    streamExiste = true
                    """{"id":"S1","cdn":{"ingestionInfo":{"ingestionAddress":"rtmp://a.rtmp.youtube.com/live2","streamName":"chave-secreta"}}}"""
                }
                chave.startsWith("POST /youtube/v3/liveBroadcasts/bind") -> """{"id":"B1"}"""
                chave.startsWith("POST /youtube/v3/liveBroadcasts/transition") -> {
                    estadoEmissao = if (chave.contains("broadcastStatus=live")) "live" else "complete"
                    """{"id":"B1"}"""
                }
                chave.startsWith("POST /youtube/v3/liveBroadcasts") -> """{"id":"B1"}"""
                chave.startsWith("GET /youtube/v3/liveBroadcasts") -> """{"items":[{"status":{"lifeCycleStatus":"$estadoEmissao"}}]}"""
                else -> { codigo = 404; """{"error":{"message":"não existe"}}""" }
            }
                        val bytes = resposta.toByteArray()
                        val cabecalho = "HTTP/1.1 $codigo X\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                        ligacao.getOutputStream().apply { write(cabecalho.toByteArray()); write(bytes); flush() }
                    }
                }.start()
            }
        }.start()
    }

    @After
    fun desligar() = servidor.close()

    private fun conta(renovacao: String = "") = ContaYouTube("cliente", "segredo", renovacao, base, "$base/youtube/v3")

    @Test
    fun entraComCodigoEPreparaEFechaATransmissao() {
        val conta = conta()
        assertFalse(conta.ligada)
        val codigo = conta.pedirCodigo()
        assertEquals("ABCD-EFGH", codigo.codigo)
        assertTrue(conta.esperarAutorizacao(codigo))
        assertEquals("renova1", conta.fichaDeRenovacao)

        val t = conta.preparar("CASA vs FORA", "unlisted")
        assertEquals("rtmp://a.rtmp.youtube.com/live2", t.servidor)
        assertEquals("chave-secreta", t.chave)
        assertEquals("https://youtu.be/B1", t.ligacao)
        val emissao = JSONObject(corpos.entries.first { it.key.startsWith("POST /youtube/v3/liveBroadcasts?") }.value)
        assertEquals("CASA vs FORA", emissao.getJSONObject("snippet").getString("title"))
        assertEquals("unlisted", emissao.getJSONObject("status").getString("privacyStatus"))
        assertTrue(emissao.getJSONObject("contentDetails").getBoolean("enableAutoStart"))
        assertTrue(pedidos.any { it.startsWith("POST /youtube/v3/liveBroadcasts/bind") && it.contains("streamId=S1") })

        assertEquals("live", conta.garantirDireto(t))
        conta.terminar(t)
        assertEquals("complete", estadoEmissao)
        // uma só chave de emissão, reutilizada nas vezes seguintes
        conta.preparar("Outro jogo", "public")
        assertEquals(1, pedidos.count { it.startsWith("POST /youtube/v3/liveStreams") })
    }

    @Test
    fun renovaAFichaComAFichaGuardada() {
        val conta = conta("renova1")
        assertTrue(conta.ligada)
        conta.preparar("Jogo", "public")
        assertTrue(pedidos.any { it.startsWith("POST /token") })
    }

    @Test
    fun semContaLigadaPedeParaEntrar() {
        val erro = runCatching { conta().preparar("Jogo", "public") }.exceptionOrNull()
        assertTrue(erro is ErroYouTube)
    }
}
