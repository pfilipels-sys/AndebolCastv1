package com.filipepimentel.andebolcast

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

/**
 * Página de carregamento: vídeo de fundo, ícone redondo com o nome em cima e a assinatura em
 * baixo. Fecha quando o vídeo termina, com um toque ou, no máximo, ao fim de 8 segundos.
 */
@SuppressLint("ViewConstructor")
class Abertura(contexto: Context, deitado: Boolean) : FrameLayout(contexto) {
    private val relogio = Handler(Looper.getMainLooper())
    private val aoFim = Runnable { fechar() }
    private var leitor: MediaPlayer? = null
    private var fechada = false

    init {
        tag = "abertura"
        setBackgroundColor(0xFF090D16.toInt())
        isClickable = true
        setOnClickListener { fechar() }

        val video = TextureView(contexto)
        addView(video, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // Sombras em cima e em baixo para o texto se ler sobre o vídeo
        addView(object : View(contexto) {
            private val tinta = Paint()
            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                tinta.shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(0xCC090D16.toInt(), 0x00090D16, 0x00090D16, 0xD9090D16.toInt()),
                    floatArrayOf(0f, 0.26f, 0.72f, 1f), Shader.TileMode.CLAMP,
                )
            }
            override fun onDraw(canvas: Canvas) {
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), tinta)
            }
        }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        val medidas = resources.displayMetrics
        val menor = min(medidas.widthPixels, medidas.heightPixels) / medidas.density
        val ladoIcone = (menor * 0.17f).coerceIn(56f, 84f).toInt()
        val icone = ImageView(contexto).apply {
            setImageResource(R.drawable.icone_redondo)
            val folga = contexto.dp(3)
            setPadding(folga, folga, folga, folga)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(AZUL)
            }
        }
        // Nome da app desenhado (maiúsculas em duas linhas, com o E em três barras)
        val nome = ImageView(contexto).apply {
            setImageResource(R.drawable.nome_app)
            adjustViewBounds = true
            contentDescription = "AndebolCast"
        }
        val alturaNome = (menor * 0.11f).coerceIn(34f, 48f).toInt()
        val cabeca = LinearLayout(contexto).apply {
            gravity = Gravity.CENTER
            addView(icone, LinearLayout.LayoutParams(contexto.dp(ladoIcone), contexto.dp(ladoIcone)))
            addView(nome, LinearLayout.LayoutParams(WRAP_CONTENT, contexto.dp(alturaNome)).apply { leftMargin = contexto.dp(14) })
        }
        addView(cabeca, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP).apply { topMargin = contexto.dp(28) })

        fun assinatura(texto: String, letra: Int, tamanho: Float, cor: Int) = TextView(contexto).apply {
            text = texto
            typeface = resources.getFont(letra)
            textSize = tamanho
            setTextColor(cor)
            setShadowLayer(contexto.dp(8).toFloat(), 0f, contexto.dp(2).toFloat(), 0xE6000000.toInt())
        }
        val rodape = LinearLayout(contexto).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(assinatura("DESIGN BY", R.font.abertura_por, 8f, 0xFFE2E8F0.toInt()).apply { letterSpacing = 0.33f })
            addView(
                // Bebas Neue © 2010 Dharma Type, licença SIL OFL 1.1
                assinatura("Filipe Pimentel", R.font.abertura_autor, 17f, AMARELO).apply { letterSpacing = 0.09f },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = contexto.dp(8) },
            )
        }
        addView(rodape, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM).apply { bottomMargin = contexto.dp(26) })

        // Uma versão do vídeo para o telemóvel ao alto e outra para ao baixo
        val origem = if (deitado) R.raw.abertura_baixo else R.raw.abertura_alto
        video.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(textura: SurfaceTexture, w: Int, h: Int) {
                tocar(video, textura, Uri.parse("android.resource://${contexto.packageName}/$origem"))
            }
            override fun onSurfaceTextureSizeChanged(textura: SurfaceTexture, w: Int, h: Int) {
                leitor?.let { ajustar(video, it.videoWidth, it.videoHeight) }
            }
            override fun onSurfaceTextureDestroyed(textura: SurfaceTexture) = true
            override fun onSurfaceTextureUpdated(textura: SurfaceTexture) {}
        }
        relogio.postDelayed(aoFim, 8_000)
    }

    private fun tocar(vista: TextureView, textura: SurfaceTexture, uri: Uri) {
        if (fechada || leitor != null) return
        leitor = runCatching {
            MediaPlayer().apply {
                setDataSource(context, uri)
                setSurface(Surface(textura))
                setVolume(0f, 0f)
                setOnPreparedListener {
                    ajustar(vista, it.videoWidth, it.videoHeight)
                    it.start()
                }
                setOnCompletionListener { fechar() }
                setOnErrorListener { _, _, _ ->
                    relogio.postDelayed(aoFim, 2_000)
                    true
                }
                prepareAsync()
            }
        }.getOrNull()
        if (leitor == null) relogio.postDelayed(aoFim, 2_000)
    }

    /** O vídeo enche o ecrã, cortando o que sobra. */
    private fun ajustar(vista: TextureView, w: Int, h: Int) {
        if (w <= 0 || h <= 0 || vista.width == 0) return
        val escala = max(vista.width.toFloat() / w, vista.height.toFloat() / h)
        vista.setTransform(Matrix().apply {
            setScale(w * escala / vista.width, h * escala / vista.height, vista.width / 2f, vista.height / 2f)
        })
    }

    fun fechar() {
        if (fechada) return
        fechada = true
        relogio.removeCallbacks(aoFim)
        animate().alpha(0f).setDuration(350).withEndAction {
            leitor?.release()
            leitor = null
            (parent as? ViewGroup)?.removeView(this)
        }
    }
}
