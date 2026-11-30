package com.filipepimentel.andebolcast

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Resultado de uma gravação terminada. [nome] é null se não ficou nada guardado. */
data class VideoGuardado(
    val nome: String?,
    val uri: Uri?,
    val aviso: String?,
    /** Tamanho real do vídeo, por exemplo "1920×1080". */
    val resolucao: String? = null,
)

/**
 * Grava para Filmes/AndebolCast com um nome provisório e, no fim, muda o nome para
 * o das equipas, resultado e parte do jogo.
 */
class Gravador(private val contexto: Context) {
    private var gravacao: Recording? = null
    private var comSom = false
    private var nomeFinal: String? = null
    private var nomeAtual: () -> String = { "AndebolCast" }

    var segundos = 0L
        private set
    private var inicioMs = 0L
    /**
     * Tempo desde o início da gravação, medido pelo relógio, para saber onde cortar os
     * destaques (as informações da câmara podem chegar atrasadas num telemóvel ocupado).
     */
    val decorridoMs get() = if (aGravar) SystemClock.elapsedRealtime() - inicioMs else 0L
    val aGravar get() = gravacao != null
    val temSom get() = comSom

    var semSom = false
        set(valor) {
            field = valor
            if (comSom) gravacao?.mute(valor)
        }

    @SuppressLint("MissingPermission")
    fun iniciar(
        video: VideoCapture<Recorder>,
        nome: () -> String,
        aoMudar: () -> Unit,
        aoTerminar: (VideoGuardado) -> Unit,
    ) {
        if (gravacao != null) return
        val provisorio = "AndebolCast " + SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.ROOT).format(Date())
        val recorder = video.output

        var pedido = if (Build.VERSION.SDK_INT >= 29) {
            val valores = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$provisorio.mp4")
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/AndebolCast")
            }
            val saida = MediaStoreOutputOptions
                .Builder(contexto.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                .setContentValues(valores)
                .build()
            recorder.prepareRecording(contexto, saida)
        } else {
            val pasta = contexto.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: contexto.filesDir
            recorder.prepareRecording(contexto, FileOutputOptions.Builder(File(pasta, "$provisorio.mp4")).build())
        }

        comSom = ContextCompat.checkSelfPermission(contexto, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (comSom) pedido = pedido.withAudioEnabled()

        segundos = 0
        inicioMs = SystemClock.elapsedRealtime()
        nomeFinal = null
        nomeAtual = nome
        gravacao = pedido.start(ContextCompat.getMainExecutor(contexto)) { evento ->
            when (evento) {
                is VideoRecordEvent.Status -> {
                    val s = evento.recordingStats.recordedDurationNanos / 1_000_000_000
                    if (s != segundos) {
                        segundos = s
                        aoMudar()
                    }
                }
                is VideoRecordEvent.Finalize -> {
                    gravacao = null
                    aoTerminar(concluir(evento, provisorio))
                    aoMudar()
                }
            }
        }
        if (semSom && comSom) gravacao?.mute(true)
        aoMudar()
    }

    /** Termina a gravação; [nome] é o nome que o vídeo vai ter (sem extensão). */
    fun parar(nome: String) {
        val atual = gravacao ?: return
        nomeFinal = nome
        atual.stop()
    }

    private fun concluir(evento: VideoRecordEvent.Finalize, provisorio: String): VideoGuardado {
        val uri = evento.outputResults.outputUri
        val semDados = evento.error == VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA
        if (semDados || uri == Uri.EMPTY) {
            return VideoGuardado(null, null, "A gravação não ficou guardada (erro ${evento.error}).")
        }
        val aviso = when (evento.error) {
            VideoRecordEvent.Finalize.ERROR_NONE -> null
            VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE ->
                "A gravação parou porque saiu da aplicação."
            VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE ->
                "A gravação parou: o telemóvel está sem espaço."
            else -> "A gravação terminou com o erro ${evento.error}."
        }
        // Se a gravação parou sozinha, usa o resultado deste momento
        val base = nomeFinal ?: nomeAtual()
        if (Build.VERSION.SDK_INT >= 29) {
            val nome = renomearNaGaleria(uri, base) ?: "$provisorio.mp4"
            return VideoGuardado(nome, uri, aviso, resolucaoDe(uri))
        }
        val ficheiro = renomearFicheiro(uri, base)
        val novo = Uri.fromFile(ficheiro)
        return VideoGuardado(ficheiro.name, novo, aviso, resolucaoDe(novo))
    }

    private fun resolucaoDe(uri: Uri): String? = runCatching {
        val leitor = MediaMetadataRetriever()
        try {
            leitor.setDataSource(contexto, uri)
            val largura = leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val altura = leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            // Alguns telemóveis guardam o vídeo deitado com a indicação de o rodar
            val rotacao = leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            val rodado = rotacao == "90" || rotacao == "270"
            when {
                largura == null || altura == null -> null
                rodado -> "$altura×$largura"
                else -> "$largura×$altura"
            }
        } finally {
            leitor.release()
        }
    }.getOrNull()

    private fun candidato(base: String, n: Int) = if (n == 1) "$base.mp4" else "$base ($n).mp4"

    private fun renomearNaGaleria(uri: Uri, base: String): String? {
        for (n in 1..30) {
            val valores = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, candidato(base, n))
            }
            val mudou = runCatching { contexto.contentResolver.update(uri, valores, null, null) > 0 }
            if (mudou.getOrDefault(false)) break
        }
        return contexto.contentResolver
            .query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }

    private fun renomearFicheiro(uri: Uri, base: String): File {
        val origem = File(requireNotNull(uri.path))
        var n = 1
        var destino = File(origem.parentFile, candidato(base, n))
        while (destino.exists()) destino = File(origem.parentFile, candidato(base, ++n))
        return if (origem.renameTo(destino)) destino else origem
    }
}
