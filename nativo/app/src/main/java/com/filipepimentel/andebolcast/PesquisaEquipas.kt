package com.filipepimentel.andebolcast

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Um resultado da pesquisa: o nome e o endereço de uma miniatura (normalmente o emblema). */
data class ResultadoEquipa(val titulo: String, val imagem: String)

/** Procura o nome e o emblema de uma equipa na Wikipédia e no Wikimedia Commons (abertos, sem chave). */
object PesquisaEquipas {
    private const val AGENTE = "AndebolCast/1.0 (https://github.com/pfilipels-sys/AndebolCastv1)"

    private fun codificar(t: String) = URLEncoder.encode(t, "UTF-8")

    /** "Real Madrid (futebol)" → "Real Madrid"; "File:Logo ABC.svg" → "Logo ABC". */
    fun limparTitulo(t: String): String =
        t.removePrefix("File:").removePrefix("Ficheiro:")
            .replace(Regex("\\.(svg|png|jpe?g|gif|webp)$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*\\([^)]*\\)\\s*$"), "")
            .replace('_', ' ').trim()

    /** Resposta de pageimages (Wikipédia): páginas com miniatura, pela ordem da pesquisa. */
    fun lerWikipedia(json: String): List<ResultadoEquipa> = runCatching {
        val paginas = JSONObject(json).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        paginas.keys().asSequence().map { paginas.getJSONObject(it) }
            .filter { it.optJSONObject("thumbnail")?.optString("source").orEmpty().isNotEmpty() }
            .sortedBy { it.optInt("index", 999) }
            .map { ResultadoEquipa(limparTitulo(it.getString("title")), it.getJSONObject("thumbnail").getString("source")) }
            .toList()
    }.getOrDefault(emptyList())

    /** Resposta de imageinfo (Commons): ficheiros com miniatura, pela ordem da pesquisa. */
    fun lerCommons(json: String): List<ResultadoEquipa> = runCatching {
        val paginas = JSONObject(json).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        paginas.keys().asSequence().map { paginas.getJSONObject(it) }
            .sortedBy { it.optInt("index", 999) }
            .mapNotNull { p ->
                val url = p.optJSONArray("imageinfo")?.optJSONObject(0)?.optString("thumburl").orEmpty()
                if (url.isEmpty()) null else ResultadoEquipa(limparTitulo(p.getString("title")), url)
            }.toList()
    }.getOrDefault(emptyList())

    private fun obter(endereco: String): ByteArray? = runCatching {
        val ligacao = URL(endereco).openConnection() as HttpURLConnection
        ligacao.connectTimeout = 8_000
        ligacao.readTimeout = 10_000
        ligacao.setRequestProperty("User-Agent", AGENTE)
        try {
            if (ligacao.responseCode != 200) null else ligacao.inputStream.use { it.readBytes() }
        } finally {
            ligacao.disconnect()
        }
    }.getOrNull()

    /** Bloqueia: chamar fora da thread principal. Devolve até 12 resultados, sem repetidos. */
    fun procurar(termo: String): List<ResultadoEquipa> {
        val t = termo.trim()
        if (t.isEmpty()) return emptyList()
        fun wikipedia(consulta: String) = obter(
            "https://pt.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=8" +
                "&gsrsearch=${codificar(consulta)}&prop=pageimages&piprop=thumbnail&pithumbsize=300",
        )?.toString(Charsets.UTF_8)?.let(::lerWikipedia).orEmpty()
        val commons = obter(
            "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6" +
                "&gsrlimit=8&gsrsearch=${codificar("$t logo")}&prop=imageinfo&iiprop=url&iiurlwidth=300",
        )?.toString(Charsets.UTF_8)?.let(::lerCommons).orEmpty()
        val todos = wikipedia("$t andebol") + wikipedia(t) + commons
        return todos.distinctBy { it.imagem }.take(12)
    }

    /** Obtém uma imagem ("data:" ou endereço) e reduz para no máximo 128 pontos, em PNG ("data:"). */
    fun descarregar(endereco: String): String? = runCatching {
        val bytes = if (endereco.startsWith("data:")) {
            Base64.decode(endereco.substringAfter("base64,"), Base64.DEFAULT)
        } else {
            obter(endereco) ?: return null
        }
        val grande = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val k = min(1f, 128f / max(grande.width, grande.height))
        val pequena = Bitmap.createScaledBitmap(
            grande, max(1, (grande.width * k).roundToInt()), max(1, (grande.height * k).roundToInt()), true,
        )
        val saida = ByteArrayOutputStream()
        pequena.compress(Bitmap.CompressFormat.PNG, 100, saida)
        "data:image/png;base64," + Base64.encodeToString(saida.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    fun miniatura(endereco: String): Bitmap? = runCatching {
        obter(endereco)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    }.getOrNull()
}
