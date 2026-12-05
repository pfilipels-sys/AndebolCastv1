package com.filipepimentel.andebolcast

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.util.Log
import android.view.Surface
import androidx.camera.core.ImageProxy
import kotlin.math.min

enum class EstadoEmissao { A_LIGAR, EM_DIRETO, FALHOU, PARADA }

/**
 * Emite em direto (por exemplo para o YouTube) a imagem da câmara com o marcador.
 * A CameraX entrega as imagens em [quadro]; aqui juntam-se o marcador, codificam-se em H.264
 * com o som em AAC e enviam-se por RTMP.
 */
class Emissao(
    private val contexto: android.content.Context,
    private val endereco: EnderecoRtmp,
    private val comSom: Boolean,
    private val largura: Int,
    private val altura: Int,
    private val marcador: Marcador,
    private val quadroAtual: () -> Quadro,
    private val aoMudar: (EstadoEmissao, String?) -> Unit,
) {
    @Volatile var estado = EstadoEmissao.PARADA
        private set
    @Volatile private var ativa = false
    private var cliente: ClienteRtmp? = null
    private var codecVideo: MediaCodec? = null
    private var codecSom: MediaCodec? = null
    private var gravadorSom: AudioRecord? = null
    @Volatile private var superficie: Surface? = null
    private var bitmap: Bitmap? = null
    private val tracos = ArrayList<Thread>()
    private var baseUs = 0L
    private val destino = RectF()

    private fun passo(texto: String) = Diagnostico.registar(contexto, "emissão: $texto")
    private var imagens = 0

    private fun mudar(novo: EstadoEmissao, texto: String? = null) {
        passo("estado $novo ${texto.orEmpty()}")
        estado = novo
        aoMudar(novo, texto)
    }

    /** Liga ao servidor e começa a emitir (numa linha própria, porque a ligação demora). */
    fun iniciar() {
        if (ativa) return
        ativa = true
        mudar(EstadoEmissao.A_LIGAR)
        Thread({ arrancar() }, "emissao-arranque").apply { isDaemon = true }.start()
    }

    private fun arrancar() {
        try {
            val rtmp = ClienteRtmp(endereco) { erro ->
                Log.e("AndebolCast", "A emissão caiu", erro)
                if (ativa) {
                    libertar()
                    mudar(EstadoEmissao.FALHOU, erro.message)
                }
            }
            cliente = rtmp
            val som = if (comSom) prepararSom() else null
            passo("a ligar a ${endereco.servidor}, som=${som != null}")
            rtmp.ligar(largura, altura, FPS, KBPS_VIDEO, som != null)
            passo("ligado")
            baseUs = System.nanoTime() / 1000
            prepararVideo(rtmp)
            passo("codificador de vídeo pronto")
            if (som != null) {
                try { arrancarSom(som, rtmp); passo("som pronto") } catch (e: Throwable) { passo("sem som: ${e.message}") }
            }
            if (!ativa) { libertar(); return }
            mudar(EstadoEmissao.EM_DIRETO)
        } catch (e: Throwable) {
            Log.e("AndebolCast", "Não foi possível emitir", e)
            libertar()
            mudar(EstadoEmissao.FALHOU, e.message ?: e.javaClass.simpleName)
        }
    }

    // ---- vídeo

    private fun prepararVideo(rtmp: ClienteRtmp) {
        val formato = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, largura, altura).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, KBPS_VIDEO * 1000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(formato, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        superficie = codec.createInputSurface()
        codec.start()
        codecVideo = codec
        val t = Thread({ escoarVideo(codec, rtmp) }, "emissao-video").apply { isDaemon = true }
        tracos += t
        t.start()
    }

    private fun escoarVideo(codec: MediaCodec, rtmp: ClienteRtmp) {
        val info = MediaCodec.BufferInfo()
        try {
            while (ativa) {
                val i = codec.dequeueOutputBuffer(info, 20_000)
                when {
                    i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = codec.outputFormat
                        val sps = f.getByteBuffer("csd-0")?.let { bytes(it) }
                        val pps = f.getByteBuffer("csd-1")?.let { bytes(it) }
                        if (sps != null && pps != null) {
                            val s = semPrefixo(sps)
                            val p = semPrefixo(pps)
                            rtmp.enviarVideo(0, Flv.videoConfig(s, p), true)
                        }
                    }
                    i >= 0 -> {
                        val dados = codec.getOutputBuffer(i)
                        if (dados != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            dados.position(info.offset)
                            dados.limit(info.offset + info.size)
                            val b = ByteArray(info.size)
                            dados.get(b)
                            val chave = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                            val ms = ((info.presentationTimeUs - baseUs) / 1000).coerceAtLeast(0)
                            rtmp.enviarVideo(ms, Flv.videoQuadro(b, chave), chave)
                        }
                        codec.releaseOutputBuffer(i, false)
                    }
                }
            }
        } catch (e: Throwable) {
            if (ativa) Log.e("AndebolCast", "Erro a codificar o vídeo da emissão", e)
        }
    }

    private fun bytes(b: java.nio.ByteBuffer): ByteArray {
        val c = b.duplicate()
        c.rewind()
        return ByteArray(c.remaining()).also { c.get(it) }
    }

    /** Tira o prefixo 00 00 00 01 de um SPS ou PPS. */
    private fun semPrefixo(d: ByteArray): ByteArray {
        val u = Flv.unidades(d).firstOrNull() ?: return d
        return d.copyOfRange(u.first, u.second)
    }

    /** Desenha uma imagem da câmara (já com o marcador) na entrada do codificador. */
    fun quadro(imagem: ImageProxy) {
        if (estado != EstadoEmissao.EM_DIRETO) return
        val alvo = superficie ?: return
        try {
            val plano = imagem.planes[0]
            val larguraBuffer = plano.rowStride / 4
            var b = bitmap
            if (b == null || b.width != larguraBuffer || b.height != imagem.height) {
                b = Bitmap.createBitmap(larguraBuffer, imagem.height, Bitmap.Config.ARGB_8888)
                bitmap = b
            }
            plano.buffer.rewind()
            b.copyPixelsFromBuffer(plano.buffer)
            if (imagens++ % 300 == 0) passo("imagem $imagens, ${imagem.width}x${imagem.height} rot ${imagem.imageInfo.rotationDegrees} corte ${imagem.cropRect}")
            val canvas = alvo.lockCanvas(null)
            try {
                desenhar(canvas, b, imagem)
            } finally {
                alvo.unlockCanvasAndPost(canvas)
            }
        } catch (e: Exception) {
            Log.w("AndebolCast", "Imagem da emissão perdida: ${e.message}")
        }
    }

    private fun desenhar(canvas: Canvas, b: Bitmap, imagem: ImageProxy) {
        val w = largura.toFloat()
        val h = altura.toFloat()
        canvas.drawColor(Color.BLACK)
        val corte = imagem.cropRect
        val cw = corte.width().toFloat()
        val ch = corte.height().toFloat()
        val rotacao = ((imagem.imageInfo.rotationDegrees % 360) + 360) % 360
        val rw = if (rotacao % 180 == 0) cw else ch
        val rh = if (rotacao % 180 == 0) ch else cw
        val escala = min(w / rw, h / rh)
        canvas.save()
        canvas.translate(w / 2f, h / 2f)
        canvas.rotate(rotacao.toFloat())
        canvas.scale(escala, escala)
        canvas.translate(-cw / 2f, -ch / 2f)
        destino.set(0f, 0f, cw, ch)
        canvas.drawBitmap(b, corte, destino, null)
        canvas.restore()
        // O marcador usa as medidas do vídeo que se vê, tal como no vídeo gravado
        canvas.save()
        canvas.translate((w - rw * escala) / 2f, (h - rh * escala) / 2f)
        marcador.desenhar(canvas, (rw * escala).toInt(), (rh * escala).toInt(), quadroAtual())
        canvas.restore()
    }

    // ---- som

    private fun prepararSom(): AudioRecord? {
        return try {
            val minimo = AudioRecord.getMinBufferSize(TAXA, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val r = AudioRecord(
                MediaRecorder.AudioSource.MIC, TAXA, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minimo * 2, 16384),
            )
            if (r.state == AudioRecord.STATE_INITIALIZED) r else { r.release(); null }
        } catch (e: Exception) {
            Log.w("AndebolCast", "Sem microfone para a emissão: ${e.message}")
            null
        }
    }

    private fun arrancarSom(entrada: AudioRecord, rtmp: ClienteRtmp) {
        val formato = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, TAXA, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(formato, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        codecSom = codec
        gravadorSom = entrada
        entrada.startRecording()
        val t = Thread({ escoarSom(entrada, codec, rtmp) }, "emissao-som").apply { isDaemon = true }
        tracos += t
        t.start()
    }

    private fun escoarSom(entrada: AudioRecord, codec: MediaCodec, rtmp: ClienteRtmp) {
        val info = MediaCodec.BufferInfo()
        val bloco = ByteArray(4096)
        var amostras = 0L
        try {
            while (ativa) {
                val n = entrada.read(bloco, 0, bloco.size)
                if (n > 0) {
                    val i = codec.dequeueInputBuffer(20_000)
                    if (i >= 0) {
                        val b = codec.getInputBuffer(i)!!
                        b.clear()
                        b.put(bloco, 0, n)
                        val pts = baseUs + amostras * 1_000_000L / TAXA
                        codec.queueInputBuffer(i, 0, n, pts, 0)
                        amostras += n / 2
                    }
                }
                while (true) {
                    val o = codec.dequeueOutputBuffer(info, 0)
                    if (o < 0) break
                    val dados = codec.getOutputBuffer(o)
                    if (dados != null && info.size > 0) {
                        dados.position(info.offset)
                        dados.limit(info.offset + info.size)
                        val b = ByteArray(info.size)
                        dados.get(b)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                            rtmp.enviarAudio(0, Flv.audioConfig(b))
                        } else {
                            rtmp.enviarAudio(((info.presentationTimeUs - baseUs) / 1000).coerceAtLeast(0), Flv.audioQuadro(b))
                        }
                    }
                    codec.releaseOutputBuffer(o, false)
                }
            }
        } catch (e: Throwable) {
            if (ativa) Log.e("AndebolCast", "Erro a codificar o som da emissão", e)
        }
    }

    // ---- fim

    fun parar() {
        if (!ativa) return
        libertar()
        mudar(EstadoEmissao.PARADA)
    }

    private fun libertar() {
        ativa = false
        val linhas = tracos.toList()
        tracos.clear()
        linhas.forEach { runCatching { it.join(1500) } }
        runCatching { gravadorSom?.stop() }
        runCatching { gravadorSom?.release() }
        runCatching { codecSom?.stop() }
        runCatching { codecSom?.release() }
        runCatching { codecVideo?.stop() }
        runCatching { codecVideo?.release() }
        runCatching { superficie?.release() }
        superficie = null
        gravadorSom = null
        codecSom = null
        codecVideo = null
        cliente?.fechar()
        cliente = null
        bitmap = null
    }

    companion object {
        const val FPS = 30
        const val KBPS_VIDEO = 3000
        const val TAXA = 44100
    }
}
