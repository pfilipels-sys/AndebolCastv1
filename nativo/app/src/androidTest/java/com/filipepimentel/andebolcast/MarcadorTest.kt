package com.filipepimentel.andebolcast

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarcadorTest {
    private fun desenhar(texto: String, logo: String = ""): Bitmap {
        val b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        Marcador().desenhar(Canvas(b), 1280, 720, Jogo().quadro().copy(patrocinioTexto = texto, patrocinioLogo = logo))
        return b
    }

    private fun pintadoNaFaixa(b: Bitmap) =
        (0 until b.width).any { x -> (692 until 716).any { y -> Color.alpha(b.getPixel(x, y)) > 150 } }

    @Test
    fun rodapeDoPatrocinadorEscreveTextoBrancoSemFundo() {
        val b = desenhar("Patrocinador Exemplo")
        assertTrue(pintadoNaFaixa(b))
        // Sem fundo escuro: o canto da faixa continua transparente
        assertEquals(0, Color.alpha(b.getPixel(1275, 718)))
        assertTrue(!pintadoNaFaixa(desenhar("")))
    }

    @Test
    fun rodapeComLogotipoMostraOLogotipoNaFaixa() {
        val quadrado = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val bytes = java.io.ByteArrayOutputStream().also { quadrado.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val logo = "data:image/png;base64," + android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP)
        val b = desenhar("", logo)
        // Sem texto, o logótipo fica ao centro da faixa
        val p = b.getPixel(640, 700)
        assertTrue(Color.red(p) > 200 && Color.green(p) < 60)
    }

    private fun comMarca(lado: Lado, haMs: Long): Bitmap {
        val marca = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val inicio = android.os.SystemClock.elapsedRealtime() - haMs
        Marcador(null, marca).desenhar(Canvas(b), 1280, 720, Jogo().quadro().copy(marcaGolo = MarcaGolo(lado, inicio)))
        return b
    }

    @Test
    fun marcaDeAguaDoGoloFicaDoLadoDaEquipaEDesapareceAosDoisSegundos() {
        val casa = comMarca(Lado.CASA, 1000)
        assertTrue(Color.alpha(casa.getPixel(100, 600)) > 100)
        assertEquals(0, Color.alpha(casa.getPixel(1180, 600)))
        val fora = comMarca(Lado.FORA, 1000)
        assertTrue(Color.alpha(fora.getPixel(1180, 600)) > 100)
        assertEquals(0, Color.alpha(fora.getPixel(100, 600)))
        assertEquals(0, Color.alpha(comMarca(Lado.CASA, 2500).getPixel(100, 600)))
    }
}
