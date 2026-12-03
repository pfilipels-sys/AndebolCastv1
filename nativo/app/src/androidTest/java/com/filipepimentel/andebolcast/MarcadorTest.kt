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
    private fun desenhar(patrocinio: String): Bitmap {
        val b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        Marcador().desenhar(Canvas(b), 1280, 720, Jogo().quadro().copy(patrocinio = patrocinio))
        return b
    }

    @Test
    fun rodapeDoPatrocinadorPintaAFaixaDeBaixo() {
        val com = desenhar("Patrocinador Exemplo")
        assertTrue(Color.alpha(com.getPixel(10, 716)) > 100)
        assertEquals(0, Color.alpha(desenhar("").getPixel(10, 716)))
    }
}
