package com.filipepimentel.andebolcast

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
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

        tocar("zoom-2")
        Log.i("AndebolCastTeste", "Zoom depois de 2×: ${texto("zoom-barra")}")
        tocar("zoom-barra")
        captura("zoom")
        tocar("olho")
        captura("sem-botoes")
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
