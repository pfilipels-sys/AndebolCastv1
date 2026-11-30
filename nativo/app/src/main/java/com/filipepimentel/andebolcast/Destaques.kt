package com.filipepimentel.andebolcast

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.nio.ByteBuffer

/** Um destaque pedido durante a gravação. [instanteMs] conta a partir do início do vídeo. */
data class Marca(val instanteMs: Long, val nome: String) {
    companion object {
        const val ANTES = 15_000L
        const val DEPOIS = 15_000L
    }
}

data class Destaque(val uri: Uri, val nome: String, val bytes: Long)

/**
 * Cria, para cada marca, um vídeo independente com 15 s antes e 15 s depois, copiado do
 * vídeo do jogo sem voltar a comprimir (por isso é rápido e não perde qualidade).
 */
class Destaques(private val contexto: Context) {
    private val pasta = Environment.DIRECTORY_MOVIES + "/AndebolCast/Destaques"

    private fun pastaAntiga() =
        File(contexto.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: contexto.filesDir, "Destaques")

    fun cortar(origem: Uri, marca: Marca): Boolean {
        var destino: Uri? = null
        var ficheiro: File? = null
        val extratores = mutableListOf<MediaExtractor>()
        var misturador: MediaMuxer? = null
        return try {
            val de = maxOf(0L, marca.instanteMs - Marca.ANTES) * 1000
            val ate = (marca.instanteMs + Marca.DEPOIS) * 1000

            /** Abre o vídeo do jogo só com a faixa que começa por [tipo]. */
            fun faixa(tipo: String): Pair<MediaExtractor, MediaFormat>? {
                val extrator = MediaExtractor()
                extratores.add(extrator)
                extrator.setDataSource(contexto, origem, null)
                for (i in 0 until extrator.trackCount) {
                    val formato = extrator.getTrackFormat(i)
                    if (formato.getString(MediaFormat.KEY_MIME)?.startsWith(tipo) == true) {
                        extrator.selectTrack(i)
                        return extrator to formato
                    }
                }
                return null
            }
            val imagem = faixa("video/") ?: error("sem imagem")
            val som = faixa("audio/")
            // A imagem só pode começar numa imagem completa, até 1 s antes do pedido
            imagem.first.seekTo(de, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val inicio = imagem.first.sampleTime
            check(inicio >= 0) { "fora do vídeo" }
            som?.first?.let { e ->
                e.seekTo(inicio, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                while (e.sampleTime in 0 until inicio) e.advance()
            }

            val saida = if (Build.VERSION.SDK_INT >= 29) {
                val valores = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "${marca.nome}.mp4")
                    put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, pasta)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = contexto.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, valores)!!
                destino = uri
                contexto.contentResolver.openFileDescriptor(uri, "rw")!!
            } else {
                val dir = pastaAntiga().apply { mkdirs() }
                var n = 1
                var f = File(dir, "${marca.nome}.mp4")
                while (f.exists()) f = File(dir, "${marca.nome} (${++n}).mp4")
                ficheiro = f
                android.os.ParcelFileDescriptor.open(
                    f, android.os.ParcelFileDescriptor.MODE_CREATE or android.os.ParcelFileDescriptor.MODE_READ_WRITE,
                )
            }
            saida.use { descritor ->
                val m = MediaMuxer(descritor.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                misturador = m
                rotacaoDe(origem)?.let(m::setOrientationHint)
                val faixas = listOfNotNull(imagem, som).map { (extrator, formato) -> extrator to m.addTrack(formato) }
                m.start()
                val dados = ByteBuffer.allocate(8 * 1024 * 1024)
                val info = MediaCodec.BufferInfo()
                while (true) {
                    // Escreve imagem e som intercalados, pela ordem do tempo
                    val (extrator, numero) = faixas
                        .filter { it.first.sampleTime in inicio..ate }
                        .minByOrNull { it.first.sampleTime } ?: break
                    val tamanho = extrator.readSampleData(dados, 0)
                    if (tamanho < 0) break
                    val completa = extrator.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                    info.set(
                        0, tamanho, extrator.sampleTime - inicio,
                        if (completa) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0,
                    )
                    m.writeSampleData(numero, dados, info)
                    extrator.advance()
                }
                m.stop()
                m.release()
                misturador = null
            }
            destino?.let { uri ->
                val pronto = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                contexto.contentResolver.update(uri, pronto, null, null)
            }
            true
        } catch (e: Exception) {
            Log.e("AndebolCast", "Não foi possível criar o destaque", e)
            runCatching { misturador?.release() }
            destino?.let { runCatching { contexto.contentResolver.delete(it, null, null) } }
            ficheiro?.delete()
            false
        } finally {
            extratores.forEach { it.release() }
        }
    }

    private fun rotacaoDe(uri: Uri): Int? {
        val leitor = MediaMetadataRetriever()
        return try {
            leitor.setDataSource(contexto, uri)
            leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
        } finally {
            leitor.release()
        }
    }

    /** Do mais recente para o mais antigo. */
    fun listar(): List<Destaque> {
        if (Build.VERSION.SDK_INT < 29) {
            return pastaAntiga().listFiles().orEmpty().sortedByDescending { it.lastModified() }
                .map { Destaque(Uri.fromFile(it), it.name, it.length()) }
        }
        val colunas = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE,
        )
        val lista = mutableListOf<Destaque>()
        contexto.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, colunas,
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("$pasta%"),
            "${MediaStore.MediaColumns._ID} DESC",
        )?.use {
            while (it.moveToNext()) {
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, it.getLong(0))
                lista.add(Destaque(uri, it.getString(1), it.getLong(2)))
            }
        }
        return lista
    }

    fun apagar(destaque: Destaque): Boolean = runCatching {
        if (destaque.uri.scheme == "file") {
            File(destaque.uri.path!!).delete()
        } else {
            contexto.contentResolver.delete(destaque.uri, null, null) > 0
        }
    }.getOrDefault(false)
}
