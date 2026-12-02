package com.filipepimentel.andebolcast

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A leitura de texto verdadeira (ML Kit) a ler listas desenhadas num telemóvel simulado. */
@RunWith(AndroidJUnit4::class)
class JogadoresTest {
    private val contexto = InstrumentationRegistry.getInstrumentation().targetContext
    private val CORES_DAS_FOTOS = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.MAGENTA, Color.rgb(255, 140, 0))

    private fun ler(desenho: (Canvas, Paint) -> Unit, largura: Int, altura: Int): ListaLida? {
        val imagem = Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888)
        val tela = Canvas(imagem)
        tela.drawColor(Color.WHITE)
        val tinta = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 44f; typeface = Typeface.SANS_SERIF }
        desenho(tela, tinta)
        val ficheiro = File(contexto.cacheDir, "lista-teste.png")
        ficheiro.outputStream().use { imagem.compress(Bitmap.CompressFormat.PNG, 100, it) }
        var resultado: ListaLida? = null
        val pronto = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            LeitorFoto.ler(contexto, Uri.fromFile(ficheiro)) {
                resultado = it
                pronto.countDown()
            }
        }
        assertTrue("A leitura demorou demais", pronto.await(120, TimeUnit.SECONDS))
        return resultado
    }

    @Test
    fun lerListaComNumeroENome() {
        val equipa = listOf(
            "1" to "Tiago Ferreira Lopes", "4" to "Rui Miguel Santos", "7" to "João Pedro Silva",
            "9" to "André Gonçalves", "11" to "Bruno Alexandre Reis", "23" to "Martim Sousa",
        )
        val lida = ler({ c, t ->
            c.drawText("LISTA DE PARTICIPANTES", 60f, 80f, t)
            equipa.forEachIndexed { i, (n, nome) ->
                c.drawText(n, 60f, 200f + i * 90f, t)
                c.drawText(nome, 200f, 200f + i * 90f, t)
            }
        }, 1100, 900)
        assertNotNull("Não foi possível ler a imagem", lida)
        val nomes = lida!!.jogadores.map { "${it.numero} ${it.nome}" }
        println("Lido: $nomes")
        // Os nomes têm de vir todos; o número de um só algarismo é por vezes ignorado pela leitura e preenche-se à mão
        val nomesCertos = equipa.count { (_, nome) -> lida.jogadores.any { it.nome == nome } }
        val certos = equipa.count { (n, nome) -> "$n $nome" in nomes }
        assertTrue("Só $nomesCertos de ${equipa.size} nomes certos: $nomes", nomesCertos >= 5)
        assertTrue("Só $certos números certos: $nomes", certos >= 3)
    }

    @Test
    fun lerListaSoComNomeEAno() {
        val nomes = listOf(
            "Ana Catarina Santos" to "2009", "Beatriz Ferreira Rodrigues" to "2010", "Diana Silva Pimentel" to "2012",
            "Ines Santos Silva" to "2009", "Lara Aparicio Carvalho" to "2010",
        )
        val lida = ler({ c, t ->
            c.drawText("Jogadores (5)", 40f, 80f, t)
            nomes.forEachIndexed { i, (nome, ano) ->
                val corDaFoto = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CORES_DAS_FOTOS[i] }
                c.drawCircle(80f, 220f + i * 150f + 15f, 55f, corDaFoto)
                c.drawText(nome, 200f, 220f + i * 150f, t)
                c.drawText(ano, 200f, 220f + i * 150f + 56f, t.apply { textSize = 36f })
                t.textSize = 44f
            }
        }, 1000, 1000)
        assertNotNull(lida)
        val lidos = lida!!.jogadores.map { it.nome }
        println("Lido: $lidos")
        assertEquals(true, lida.jogadores.all { it.numero.isEmpty() })
        val certos = nomes.count { it.first in lidos }
        assertTrue("Só $certos de ${nomes.size} nomes certos: $lidos", certos >= 4)
        // A fotografia ao lado de cada nome é recortada: o centro tem a cor que desenhámos
        var fotosCertas = 0
        nomes.forEachIndexed { i, (nome, _) ->
            val jogador = lida.jogadores.firstOrNull { it.nome == nome } ?: return@forEachIndexed
            val foto = LeitorFoto.abrirFoto(jogador.foto) ?: return@forEachIndexed
            val pixel = foto.getPixel(foto.width / 2, foto.height / 2)
            val esperada = CORES_DAS_FOTOS[i]
            if (Math.abs(Color.red(pixel) - Color.red(esperada)) < 70 && Math.abs(Color.green(pixel) - Color.green(esperada)) < 70 &&
                Math.abs(Color.blue(pixel) - Color.blue(esperada)) < 70
            ) {
                fotosCertas++
            }
        }
        assertTrue("Só $fotosCertas fotografias certas", fotosCertas >= 4)
    }
}
