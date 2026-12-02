package com.filipepimentel.andebolcast

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.net.Uri
import android.content.Context
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Prepara os logótipos redondos do marcador. */
object Logotipos {
    private const val LADO = 192
    private val redondos = HashMap<String, Bitmap?>()

    fun descodificar(logo: String): Bitmap? = runCatching {
        val dados = Base64.decode(logo.substringAfter("base64,"), Base64.DEFAULT)
        BitmapFactory.decodeByteArray(dados, 0, dados.size)
    }.getOrNull()

    private val fotos = HashMap<String, Bitmap?>()

    /** A fotografia de um jogador (já redonda), descodificada uma vez. */
    @Synchronized
    fun foto(foto: String): Bitmap? {
        if (foto.isEmpty()) return null
        return fotos.getOrPut(foto) { descodificar(foto) }
    }

    /** O logótipo de uma equipa já recortado em círculo (calculado uma vez). */
    @Synchronized
    fun redondo(logo: String): Bitmap? {
        if (logo.isEmpty()) return null
        return redondos.getOrPut(logo) { descodificar(logo)?.let(::recortar) }
    }

    /**
     * Encaixa a imagem num círculo: com fundo de cor enche o círculo; com fundo branco ou
     * transparente o desenho cabe inteiro.
     */
    fun recortar(imagem: Bitmap): Bitmap {
        val lw = imagem.width
        val lh = imagem.height
        var encher = false
        var cx = lw / 2f
        var cy = lh / 2f
        var raio = hypot(lw.toFloat(), lh.toFloat()) / 2

        val k = min(1f, 128f / max(lw, lh))
        val w = max(1, (lw * k).roundToInt())
        val h = max(1, (lh * k).roundToInt())
        val pequena = Bitmap.createScaledBitmap(imagem, w, h, true)
        val pontos = IntArray(w * h)
        pequena.getPixels(pontos, 0, w, 0, 0, w, h)
        fun opaco(c: Int) = Color.alpha(c) > 200
        fun branco(c: Int) = min(Color.red(c), min(Color.green(c), Color.blue(c))) > 235
        val cantos = listOf(pontos[0], pontos[w - 1], pontos[(h - 1) * w], pontos[h * w - 1])
        if (cantos.all { opaco(it) && !branco(it) }) {
            encher = true
        } else {
            val fundoBranco = cantos.all(::opaco)
            fun conta(c: Int) = Color.alpha(c) > 20 && !(fundoBranco && branco(c))
            var x0 = w
            var y0 = h
            var x1 = 0
            var y1 = 0
            for (y in 0 until h) for (x in 0 until w) {
                if (!conta(pontos[y * w + x])) continue
                x0 = min(x0, x)
                y0 = min(y0, y)
                x1 = max(x1, x + 1)
                y1 = max(y1, y + 1)
            }
            if (x1 > x0) {
                val mx = (x0 + x1) / 2f
                val my = (y0 + y1) / 2f
                var longe = 1f
                for (y in 0 until h) for (x in 0 until w) {
                    if (conta(pontos[y * w + x])) longe = max(longe, hypot(x + 0.5f - mx, y + 0.5f - my))
                }
                cx = mx / w * lw
                cy = my / h * lh
                raio = longe * lw / w
            }
        }

        val saida = Bitmap.createBitmap(LADO, LADO, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(saida)
        val r = LADO / 2f
        val tinta = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.WHITE }
        canvas.drawCircle(r, r, r, tinta)
        tinta.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        val escala = if (encher) LADO.toFloat() / min(lw, lh) else r * 0.94f / raio
        val destino = RectF(r - cx * escala, r - cy * escala, r + (lw - cx) * escala, r + (lh - cy) * escala)
        canvas.drawBitmap(imagem, null, destino, tinta)
        return saida
    }

    /** Lê uma imagem escolhida no telemóvel e reduz para no máximo 128 pontos, em PNG. */
    fun importar(contexto: Context, uri: Uri): String? = runCatching {
        val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contexto.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, medidas) }
        if (medidas.outWidth <= 0) return null
        var reduzir = 1
        while (max(medidas.outWidth, medidas.outHeight) / (reduzir * 2) >= 128) reduzir *= 2
        val opcoes = BitmapFactory.Options().apply { inSampleSize = reduzir }
        val grande = contexto.contentResolver.openInputStream(uri)!!
            .use { BitmapFactory.decodeStream(it, null, opcoes) } ?: return null
        val k = min(1f, 128f / max(grande.width, grande.height))
        val pequena = Bitmap.createScaledBitmap(
            grande, max(1, (grande.width * k).roundToInt()), max(1, (grande.height * k).roundToInt()), true,
        )
        val bytes = ByteArrayOutputStream()
        pequena.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()
}
