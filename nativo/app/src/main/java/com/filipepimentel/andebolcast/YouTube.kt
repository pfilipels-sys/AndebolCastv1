package com.filipepimentel.andebolcast

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Erro devolvido pelo Google/YouTube, já com a mensagem que ele deu. */
class ErroYouTube(mensagem: String) : IOException(mensagem)

/** Código que se escreve em google.com/device para autorizar a aplicação. */
class CodigoDispositivo(val codigo: String, val endereco: String, val validoSegundos: Int, val intervaloSegundos: Int, val ficha: String)

/** Uma emissão pronta no YouTube: para onde enviar o vídeo e como a seguir. */
class TransmissaoYouTube(val idEmissao: String, val idStream: String, val servidor: String, val chave: String) {
    val ligacao: String get() = "https://youtu.be/$idEmissao"
}

/**
 * Entrar com a conta Google e criar/terminar a transmissão em direto no YouTube.
 * Usa o início de sessão para "dispositivos de entrada limitada": a app mostra um código
 * que se escreve em google.com/device, sem precisar de assinaturas nem de serviços da Google no telemóvel.
 */
class ContaYouTube(
    private val clienteId: String,
    private val segredo: String,
    private var renovacao: String = "",
    private val enderecoOAuth: String = "https://oauth2.googleapis.com",
    private val enderecoApi: String = "https://www.googleapis.com/youtube/v3",
) {
    private var acesso = ""
    private var validoAte = 0L

    val ligada: Boolean get() = renovacao.isNotBlank()
    val fichaDeRenovacao: String get() = renovacao

    // ---- início de sessão

    fun pedirCodigo(): CodigoDispositivo {
        val r = JSONObject(publicar("$enderecoOAuth/device/code", mapOf("client_id" to clienteId, "scope" to ESCOPO)))
        return CodigoDispositivo(
            r.getString("user_code"), r.optString("verification_url", "https://www.google.com/device"),
            r.optInt("expires_in", 1800), r.optInt("interval", 5), r.getString("device_code"),
        )
    }

    /** Espera (a bloquear) que a pessoa autorize no Google. [continuar] devolve false para desistir. */
    fun esperarAutorizacao(c: CodigoDispositivo, continuar: () -> Boolean = { true }): Boolean {
        val fim = System.currentTimeMillis() + c.validoSegundos * 1000L
        var intervalo = c.intervaloSegundos.coerceAtLeast(1)
        while (continuar() && System.currentTimeMillis() < fim) {
            Thread.sleep(intervalo * 1000L)
            val r = JSONObject(
                publicar(
                    "$enderecoOAuth/token",
                    mapOf(
                        "client_id" to clienteId, "client_secret" to segredo, "device_code" to c.ficha,
                        "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                    ),
                    aceitarErros = true,
                ),
            )
            when (r.optString("error")) {
                "" -> {
                    renovacao = r.getString("refresh_token")
                    guardarAcesso(r)
                    return true
                }
                "authorization_pending" -> {}
                "slow_down" -> intervalo += 5
                "access_denied" -> throw ErroYouTube("A autorização foi recusada.")
                "expired_token" -> return false
                else -> throw ErroYouTube(r.optString("error_description", r.optString("error")))
            }
        }
        return false
    }

    private fun guardarAcesso(r: JSONObject) {
        acesso = r.getString("access_token")
        validoAte = System.currentTimeMillis() + (r.optLong("expires_in", 3600) - 60) * 1000
    }

    private fun ficha(): String {
        if (!ligada) throw ErroYouTube("Falta entrar com a conta Google (Opções).")
        if (acesso.isBlank() || System.currentTimeMillis() >= validoAte) {
            val r = JSONObject(
                publicar(
                    "$enderecoOAuth/token",
                    mapOf("client_id" to clienteId, "client_secret" to segredo, "refresh_token" to renovacao, "grant_type" to "refresh_token"),
                    aceitarErros = true,
                ),
            )
            if (r.has("error")) {
                if (r.optString("error") == "invalid_grant") {
                    renovacao = ""
                    throw ErroYouTube("A sessão da conta Google caducou. Entre outra vez nas Opções.")
                }
                throw ErroYouTube(r.optString("error_description", r.optString("error")))
            }
            guardarAcesso(r)
        }
        return acesso
    }

    // ---- transmissão

    /** Cria (ou reutiliza) a chave de emissão, cria a transmissão e liga as duas. */
    fun preparar(titulo: String, privacidade: String): TransmissaoYouTube {
        val stream = streamReutilizavel() ?: criarStream()
        val idStream = stream.getString("id")
        val info = stream.getJSONObject("cdn").getJSONObject("ingestionInfo")
        val agora = formatoIso.format(Date())
        val corpo = JSONObject()
            .put("snippet", JSONObject().put("title", titulo).put("scheduledStartTime", agora).put("description", "Emitido com o AndebolCast"))
            .put("status", JSONObject().put("privacyStatus", privacidade).put("selfDeclaredMadeForKids", false))
            .put(
                "contentDetails",
                JSONObject().put("enableAutoStart", true).put("enableAutoStop", true).put("enableDvr", true)
                    .put("monitorStream", JSONObject().put("enableMonitorStream", false)),
            )
        val emissao = JSONObject(api("POST", "/liveBroadcasts?part=snippet,status,contentDetails", corpo))
        val idEmissao = emissao.getString("id")
        api("POST", "/liveBroadcasts/bind?id=$idEmissao&part=id,contentDetails&streamId=$idStream", null)
        return TransmissaoYouTube(idEmissao, idStream, info.getString("ingestionAddress"), info.getString("streamName"))
    }

    private fun streamReutilizavel(): JSONObject? {
        val r = JSONObject(api("GET", "/liveStreams?part=snippet,cdn,status&mine=true&maxResults=50", null))
        val itens = r.optJSONArray("items") ?: return null
        for (i in 0 until itens.length()) {
            val s = itens.getJSONObject(i)
            if (s.getJSONObject("snippet").optString("title") == TITULO_STREAM) return s
        }
        return null
    }

    private fun criarStream(): JSONObject {
        val corpo = JSONObject()
            .put("snippet", JSONObject().put("title", TITULO_STREAM))
            .put("cdn", JSONObject().put("ingestionType", "rtmp").put("resolution", "variable").put("frameRate", "variable"))
            .put("contentDetails", JSONObject().put("isReusable", true))
        return JSONObject(api("POST", "/liveStreams?part=snippet,cdn,contentDetails,status", corpo))
    }

    /** Estado da transmissão: ready, testing, live, complete... */
    fun estado(t: TransmissaoYouTube): String {
        val r = JSONObject(api("GET", "/liveBroadcasts?part=status&id=${t.idEmissao}", null))
        return r.optJSONArray("items")?.optJSONObject(0)?.getJSONObject("status")?.optString("lifeCycleStatus").orEmpty()
    }

    /** Se o YouTube ainda não a pôs em direto sozinho, passa-a a direto. Devolve o estado final. */
    fun garantirDireto(t: TransmissaoYouTube): String {
        var atual = estado(t)
        if (atual == "ready" || atual == "testing") {
            try {
                api("POST", "/liveBroadcasts/transition?broadcastStatus=live&id=${t.idEmissao}&part=status", null)
                atual = "live"
            } catch (e: ErroYouTube) {
                atual = estado(t) // pode ter passado a direto entretanto
            }
        }
        return atual
    }

    fun terminar(t: TransmissaoYouTube) {
        val atual = estado(t)
        if (atual == "live" || atual == "testing") {
            api("POST", "/liveBroadcasts/transition?broadcastStatus=complete&id=${t.idEmissao}&part=status", null)
        }
    }

    // ---- HTTP

    private fun api(metodo: String, caminho: String, corpo: JSONObject?): String {
        val c = URL(enderecoApi + caminho).openConnection() as HttpURLConnection
        try {
            c.requestMethod = metodo
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("Authorization", "Bearer ${ficha()}")
            c.setRequestProperty("Accept", "application/json")
            if (corpo != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(corpo.toString().toByteArray(Charsets.UTF_8)) }
            } else if (metodo == "POST") {
                c.doOutput = true
                c.setRequestProperty("Content-Length", "0")
            }
            val ok = c.responseCode in 200..299
            val texto = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (!ok) throw ErroYouTube(mensagemDeErro(texto, c.responseCode))
            return texto
        } finally {
            c.disconnect()
        }
    }

    private fun publicar(endereco: String, campos: Map<String, String>, aceitarErros: Boolean = false): String {
        val c = URL(endereco).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            val dados = campos.entries.joinToString("&") { "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}" }
            c.outputStream.use { it.write(dados.toByteArray(Charsets.UTF_8)) }
            val ok = c.responseCode in 200..299
            val texto = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (!ok && !aceitarErros) throw ErroYouTube(mensagemDeErro(texto, c.responseCode))
            return texto.ifBlank { "{}" }
        } finally {
            c.disconnect()
        }
    }

    private fun mensagemDeErro(texto: String, codigo: Int): String = try {
        val e = JSONObject(texto).get("error")
        when (e) {
            is JSONObject -> {
                val razao = e.optJSONArray("errors")?.optJSONObject(0)?.optString("reason").orEmpty()
                val base = e.optString("message", "Erro $codigo")
                when (razao) {
                    "liveStreamingNotEnabled" -> "O canal ainda não tem as transmissões em direto ativadas (no YouTube Studio, em Criar → Transmitir em direto; pode demorar até 24 h)."
                    "insufficientPermissions" -> "A conta não deu permissão ao YouTube. Entre outra vez nas Opções."
                    "quotaExceeded", "rateLimitExceeded" -> "O limite diário do YouTube foi atingido. Tente amanhã."
                    else -> base
                }
            }
            else -> JSONObject(texto).optString("error_description", e.toString())
        }
    } catch (_: Exception) {
        "Erro $codigo do YouTube"
    }

    companion object {
        const val ESCOPO = "https://www.googleapis.com/auth/youtube"
        const val TITULO_STREAM = "AndebolCast"
        private val formatoIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    }
}
