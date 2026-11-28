package com.filipepimentel.andebolcast

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withTagValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.hamcrest.Matchers.equalTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

/** Grava vídeos verdadeiros num telemóvel simulado e confirma o que ficou guardado. */
@RunWith(AndroidJUnit4::class)
class GravacaoTest {
    @get:Rule
    val permissoes: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)

    private val instrumentos = InstrumentationRegistry.getInstrumentation()
    private val contexto = instrumentos.targetContext
    private lateinit var cenario: ActivityScenario<MainActivity>

    @Before
    fun limpar() {
        contexto.getSharedPreferences("jogo", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** Um logótipo desenhado para os testes, no formato guardado pela aplicação. */
    private fun logoDeTeste(letra: String, fundo: Int): String {
        val imagem = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        imagem.eraseColor(fundo)
        val tinta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (fundo == Color.TRANSPARENT) Color.rgb(124, 58, 237) else Color.WHITE
            textSize = 100f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        Canvas(imagem).drawText(letra, 64f, 100f, tinta)
        val bytes = ByteArrayOutputStream()
        imagem.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        return "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    }

    private fun <T> naVista(marca: String, f: (View) -> T): T {
        var resultado: T? = null
        cenario.onActivity { resultado = f(it.window.decorView.findViewWithTag(marca)) }
        @Suppress("UNCHECKED_CAST")
        return resultado as T
    }

    private fun tocar(marca: String) {
        naVista(marca) { it.performClick() }
        SystemClock.sleep(150)
    }

    private fun texto(marca: String): String = naVista(marca) { (it as TextView).text.toString() }

    private fun esperar(oque: String, ms: Long = 40_000, condicao: () -> Boolean) {
        val fim = SystemClock.elapsedRealtime() + ms
        while (!condicao()) {
            if (SystemClock.elapsedRealtime() > fim) {
                captura("falhou")
                val aviso = texto("aviso")
                throw AssertionError("Demorou demais: $oque (aviso: $aviso, botão: ${texto("gravar")})")
            }
            SystemClock.sleep(200)
        }
    }

    private fun abrir() {
        cenario = ActivityScenario.launch(MainActivity::class.java)
        esperar("câmara pronta", 90_000) { naVista("gravar") { it.isEnabled } }
        SystemClock.sleep(3_000)
    }

    private fun captura(nome: String) {
        SystemClock.sleep(2_500) // o telemóvel simulado demora a redesenhar o ecrã
        val imagem = instrumentos.uiAutomation.takeScreenshot() ?: return
        val pasta = contexto.getExternalFilesDir("capturas")!!
        File(pasta, "$nome.png").outputStream().use { imagem.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    private fun videos(): Map<String, Long> {
        val lista = mutableMapOf<String, Long>()
        contexto.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE),
            null, null, null,
        )?.use { while (it.moveToNext()) lista[it.getString(0)] = it.getLong(1) }
        Log.i("AndebolCastTeste", "Vídeos: $lista")
        return lista
    }

    private fun gravar(segundos: Int) {
        tocar("gravar")
        esperar("começar a gravar") {
            val t = texto("gravar")
            t.startsWith("■ REC ") && t.removePrefix("■ REC ") >= "00:0$segundos"
        }
    }

    private fun pararEEsperar() {
        tocar("gravar")
        esperar("guardar o vídeo") {
            texto("gravar") == "● GRAVAR" && texto("aviso").contains("Vídeo guardado")
        }
    }

    @Test
    fun gravaComMarcadorEDaONomeDoJogo() {
        abrir()
        tocar("mais-casa")
        tocar("mais-casa")
        tocar("mais-fora")
        tocar("excluir-fora")
        assertEquals("▶ INICIAR", texto("tempo"))
        tocar("tempo")
        SystemClock.sleep(2_200)
        assertEquals("⏸ PAUSAR", texto("tempo"))
        tocar("excluir-casa") // a exclusão para o cronómetro
        assertEquals("▶ RETOMAR", texto("tempo"))
        tocar("tempo")
        captura("antes-de-gravar")

        gravar(3)
        captura("a-gravar")
        tocar("som")
        assertTrue(texto("som").contains("SEM SOM"))
        SystemClock.sleep(2_000)
        tocar("som")
        pararEEsperar()
        captura("depois-de-gravar")
        assertTrue(texto("aviso"), texto("aviso").contains(Regex("\\(\\d+×\\d+\\)")))
        val primeiro = "CASFM 2 - FORA 1 1ª parte.mp4"
        assertTrue("Falta $primeiro em ${videos()}", (videos()[primeiro] ?: 0) > 10_000)

        // Segunda gravação com o mesmo resultado: não pode apagar a primeira
        tocar("aviso")
        gravar(2)
        pararEEsperar()
        val todos = videos().keys.filter { it.startsWith("CASFM 2 - FORA 1 1ª parte") }
        assertEquals("Vídeos: $todos", 2, todos.size)

        tocar("olho")
        captura("sem-botoes")
        cenario.close()
    }

    /** Move dois dedos sobre o ecrã, afastando-os ou aproximando-os. */
    private fun beliscar(distanciaInicial: Float, distanciaFinal: Float) {
        var largura = 0
        var altura = 0
        cenario.onActivity {
            largura = it.window.decorView.width
            altura = it.window.decorView.height
        }
        val cx = largura / 2f
        val cy = altura / 2f
        val inicio = SystemClock.uptimeMillis()
        fun enviar(acao: Int, dedos: Int, distancia: Float) {
            val propriedades = Array(dedos) { i ->
                MotionEvent.PointerProperties().apply {
                    id = i
                    toolType = MotionEvent.TOOL_TYPE_FINGER
                }
            }
            val coordenadas = Array(dedos) { i ->
                MotionEvent.PointerCoords().apply {
                    x = cx + (if (i == 0) -distancia else distancia) / 2
                    y = cy
                    pressure = 1f
                    size = 1f
                }
            }
            val evento = MotionEvent.obtain(
                inicio, SystemClock.uptimeMillis(), acao, dedos, propriedades, coordenadas,
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            assertTrue(instrumentos.uiAutomation.injectInputEvent(evento, true))
            evento.recycle()
            SystemClock.sleep(30)
        }
        val segundo = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        enviar(MotionEvent.ACTION_DOWN, 1, distanciaInicial)
        enviar(MotionEvent.ACTION_POINTER_DOWN or segundo, 2, distanciaInicial)
        for (passo in 1..20) {
            enviar(MotionEvent.ACTION_MOVE, 2, distanciaInicial + (distanciaFinal - distanciaInicial) * passo / 20)
        }
        enviar(MotionEvent.ACTION_POINTER_UP or segundo, 2, distanciaFinal)
        enviar(MotionEvent.ACTION_UP, 1, distanciaFinal)
        SystemClock.sleep(800)
    }

    private fun zoomNoEcra() = texto("zoom").removeSuffix("×").toFloat()

    @Test
    fun zoomComDoisDedos() {
        abrir()
        val antes = zoomNoEcra()
        beliscar(200f, 700f)
        val aproximado = zoomNoEcra()
        captura("zoom-dedos")
        Log.i("AndebolCastTeste", "Zoom: $antes -> $aproximado")
        // 3,5 vezes mais afastados: o zoom acompanha quase por inteiro
        assertTrue("Afastar os dedos devia aproximar: $antes -> $aproximado", aproximado > antes * 2.5f)
        beliscar(700f, 200f)
        assertTrue("Juntar os dedos devia afastar: $aproximado -> ${zoomNoEcra()}", zoomNoEcra() < aproximado)
        // Dois dedos em cima dos botões não podem marcar golos
        assertEquals("+1\nCASFM", texto("mais-casa"))
        tocar("zoom")
        tocar("opcoes")
        onView(withTagValue(equalTo<Any>("info-camaras"))).inRoot(isDialog()).perform(scrollTo(), click())
        captura("camaras")
        cenario.close()
    }

    @Test
    fun opcoesMudamAsEquipasEFicamGuardadas() {
        abrir()
        tocar("opcoes")
        captura("opcoes")
        fun noDialogo(marca: String) = onView(withTagValue(equalTo<Any>(marca))).inRoot(isDialog())
        noDialogo("nome-Equipa da casa").perform(scrollTo(), replaceText("BENFICA"))
        noDialogo("nome-Equipa de fora").perform(scrollTo(), replaceText("SPORTING"))
        noDialogo("qualidade-1080").perform(scrollTo(), click())
        noDialogo("novo-jogo").perform(scrollTo())
        captura("opcoes-fim")
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
        esperar("aplicar as opções") {
            texto("mais-casa").contains("BENFICA") && texto("mais-fora").contains("SPORTING")
        }
        val guardado = contexto.getSharedPreferences("jogo", Context.MODE_PRIVATE)
        assertEquals("BENFICA", guardado.getString("casa.nome", null))
        assertEquals("1080", guardado.getString("qualidade", null))
        // Mudar a qualidade volta a ligar a câmara: tem de continuar a gravar
        SystemClock.sleep(3_000)
        gravar(2)
        captura("equipas-novas")
        pararEEsperar()
        assertTrue(videos().containsKey("BENFICA 0 - SPORTING 0 1ª parte.mp4"))
        cenario.close()
    }

    @Test
    fun aoSairDaAplicacaoGuardaOVideoEm1080() {
        contexto.getSharedPreferences("jogo", Context.MODE_PRIVATE).edit()
            .putString("qualidade", "1080")
            .putString("posicao", "BAIXO_CENTRO")
            .putString("casa.nome", "ABC BRAGA")
            .putString("fora.nome", "GARRETT")
            .putString("casa.logo", logoDeTeste("A", 0xFF16A34A.toInt()))
            .putString("fora.logo", logoDeTeste("G", Color.TRANSPARENT))
            .putInt("casa.golos", 23)
            .putInt("fora.golos", 20)
            .putString("casa.exclusoes", "95")
            .putString("fora.exclusoes", "110,40")
            .putInt("parte", 1)
            .putInt("segundos", 1865)
            .commit()
        abrir()
        gravar(4)
        captura("em-baixo-1080")
        cenario.moveToState(Lifecycle.State.CREATED)
        SystemClock.sleep(3_000)
        cenario.moveToState(Lifecycle.State.RESUMED)
        val nome = "ABC BRAGA 23 - GARRETT 20 2ª parte.mp4"
        esperar("guardar ao sair") { texto("gravar") == "● GRAVAR" && (videos()[nome] ?: 0) > 10_000 }
        // A câmara volta a funcionar depois de regressar
        SystemClock.sleep(3_000)
        tocar("mais-casa")
        gravar(2)
        pararEEsperar()
        assertTrue(videos().containsKey("ABC BRAGA 24 - GARRETT 20 2ª parte.mp4"))
        cenario.close()
    }
}
