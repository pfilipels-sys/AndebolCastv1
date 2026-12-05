package com.filipepimentel.andebolcast

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.camera.core.CameraEffect
import androidx.camera.effects.Frame
import androidx.camera.effects.OverlayEffect

/** Junta o marcador a cada imagem da câmara, tanto no ecrã como no vídeo gravado. */
class Sobreposicao(@Volatile var quadro: Quadro, private val emblema: Bitmap? = null, private val marca: Bitmap? = null) {
    /** Marcador à parte para a emissão em direto (cada linha tem o seu, porque guardam tinta própria). */
    fun novoMarcador() = Marcador(emblema, marca)

    private val linha = HandlerThread("marcador").apply { start() }
    private val marcador = Marcador(emblema, marca)
    private val matriz = Matrix()

    private var efeito: OverlayEffect? = null

    /**
     * Um efeito novo para cada ligação da câmara: um já usado pode ficar preso à ligação
     * anterior e a gravação não avança. Chamar só depois de desligar a câmara.
     */
    fun novoEfeito(): OverlayEffect {
        efeito?.close()
        val novo = OverlayEffect(
            CameraEffect.PREVIEW or CameraEffect.VIDEO_CAPTURE,
            0,
            Handler(linha.looper),
        ) { erro -> Log.e("AndebolCast", "Erro no marcador", erro) }
        novo.setOnDrawListener { imagem ->
            desenhar(imagem)
            true
        }
        efeito = novo
        return novo
    }

    private fun desenhar(imagem: Frame) {
        val canvas = imagem.overlayCanvas
        canvas.setMatrix(null)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        // A imagem chega na orientação do sensor. A matriz permite desenhar como se
        // estivesse direita: "largura" e "altura" são as do vídeo que se vai ver.
        val corte = imagem.cropRect
        val w = corte.width().toFloat()
        val h = corte.height().toFloat()
        val rotacao = ((imagem.rotationDegrees % 360) + 360) % 360
        matriz.reset()
        when (rotacao) {
            90 -> { matriz.setRotate(-90f); matriz.postTranslate(0f, h) }
            180 -> { matriz.setRotate(180f); matriz.postTranslate(w, h) }
            270 -> { matriz.setRotate(90f); matriz.postTranslate(w, 0f) }
        }
        matriz.postTranslate(corte.left.toFloat(), corte.top.toFloat())
        canvas.setMatrix(matriz)

        val deitada = rotacao == 90 || rotacao == 270
        marcador.desenhar(
            canvas,
            if (deitada) corte.height() else corte.width(),
            if (deitada) corte.width() else corte.height(),
            quadro,
        )
    }

    fun fechar() {
        efeito?.close()
        linha.quitSafely()
    }
}
