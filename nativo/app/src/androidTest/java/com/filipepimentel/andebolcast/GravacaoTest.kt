package com.filipepimentel.andebolcast

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.webkit.WebView
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.RootMatchers.withDecorView
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withSubstring
import androidx.test.espresso.matcher.ViewMatchers.withTagValue
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.hamcrest.Matchers.equalTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Grava vídeos verdadeiros num telemóvel simulado e confirma o que ficou guardado. */
@RunWith(AndroidJUnit4::class)
class GravacaoTest {
    @get:Rule
    val permissoes: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)

    private val instrumentos = InstrumentationRegistry.getInstrumentation()
    private val contexto = instrumentos.targetContext
    private lateinit var cenario: ActivityScenario<MainActivity>

    private val preferencias get() = contexto.getSharedPreferences("jogo", Context.MODE_PRIVATE)

    @Before
    fun limpar() {
        // O telemóvel simulado está ao alto: os testes começam ao baixo
        preferencias.edit().clear().putString("proporcao", "HORIZONTAL").commit()
        File(contexto.filesDir, "equipas.json").delete()
        // Os testes usam a versão Pro; a versão gratuita tem o seu próprio teste
        contexto.getSharedPreferences("licenca", Context.MODE_PRIVATE).edit().putBoolean("pro", true).commit()
    }

    /** Um teste que falhe não pode deixar a aplicação aberta a estragar o seguinte. */
    @After
    fun fechar() {
        if (::cenario.isInitialized) cenario.close()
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

    private fun existe(marca: String): Boolean {
        var existe = false
        cenario.onActivity { existe = it.window.decorView.findViewWithTag<View>(marca) != null }
        return existe
    }

    private fun abrir() {
        cenario = ActivityScenario.launch(MainActivity::class.java)
        // Um toque fecha a página de carregamento
        cenario.onActivity { it.window.decorView.findViewWithTag<View>("abertura")?.performClick() }
        esperar("câmara pronta", 90_000) { !existe("abertura") && naVista("gravar") { it.isEnabled } }
        SystemClock.sleep(3_000)
    }

    /** Escolhe o tipo na pergunta que aparece ao tocar no botão de destaque. */
    private fun escolherTipo(tipo: String) {
        esperar("a pergunta do tipo de destaque") {
            runCatching { onView(withText(tipo)).inRoot(isDialog()).check(matches(isDisplayed())) }.isSuccess
        }
        onView(withText(tipo)).inRoot(isDialog()).perform(click())
    }

    private fun noDialogo(marca: String) = onView(withTagValue(equalTo<Any>(marca))).inRoot(isDialog())

    private fun botaoDoDialogo(id: Int) = onView(withId(id)).inRoot(isDialog()).perform(click())

    /** Responde "sim" à pergunta com este título (pode haver outra janela por baixo). */
    private fun confirmar(titulo: String) = onView(withId(android.R.id.button1))
        .inRoot(withDecorView(hasDescendant(withText(titulo)))).perform(click())

    private fun aoBaixo(): Boolean {
        var resposta = false
        cenario.onActivity { resposta = it.window.decorView.width > it.window.decorView.height }
        return resposta
    }

    /** Corre código numa das páginas do comando e devolve o resultado em JSON. */
    private fun pagina(marca: String, codigo: String): String {
        val pronto = CountDownLatch(1)
        var resultado = ""
        cenario.onActivity { atividade ->
            atividade.window.decorView.findViewWithTag<WebView>(marca).evaluateJavascript(codigo) {
                resultado = it
                pronto.countDown()
            }
        }
        assertTrue("A página não respondeu a $codigo", pronto.await(15, TimeUnit.SECONDS))
        return resultado
    }

    private fun endereco(nome: String): Uri {
        val colunas = arrayOf(MediaStore.MediaColumns._ID)
        var id = -1L
        contexto.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, colunas,
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ?", arrayOf(nome), null,
        )?.use { if (it.moveToFirst()) id = it.getLong(0) }
        assertTrue("Falta o vídeo $nome", id >= 0)
        return ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
    }

    private fun duracao(nome: String): Long {
        val leitor = MediaMetadataRetriever()
        return try {
            leitor.setDataSource(contexto, endereco(nome))
            leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
        } finally {
            leitor.release()
        }
    }

    private fun tamanhoNoAviso(): Pair<Int, Int> {
        val (largura, altura) = Regex("\\((\\d+)×(\\d+)\\)").find(texto("aviso"))!!.destructured
        return largura.toInt() to altura.toInt()
    }

    private fun captura(nome: String, espera: Long = 2_500) {
        SystemClock.sleep(espera) // o telemóvel simulado demora a redesenhar o ecrã
        val imagem = instrumentos.uiAutomation.takeScreenshot() ?: return
        val pasta = contexto.getExternalFilesDir("capturas")!!
        File(pasta, "$nome.png").outputStream().use { imagem.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    /** Instantes (ms) em que um vídeo tem uma imagem completa, por onde se pode começar a cortar. */
    private fun imagensCompletas(nome: String): List<Long> {
        val extrator = MediaExtractor()
        return try {
            extrator.setDataSource(contexto, endereco(nome), null)
            val faixa = (0 until extrator.trackCount).first {
                extrator.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("video/")
            }
            extrator.selectTrack(faixa)
            buildList {
                while (extrator.sampleTime >= 0) {
                    if (extrator.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) add(extrator.sampleTime / 1000)
                    extrator.advance()
                }
            }
        } finally {
            extrator.release()
        }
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
        esperarGravacao(segundos)
    }

    private fun esperarGravacao(segundos: Int) {
        esperar("gravar $segundos segundos", 90_000) {
            val t = texto("gravar")
            t.startsWith("● REC") && t.substringAfter("\n") >= Jogo.formatar(segundos)
        }
    }

    private fun pararEEsperar() {
        tocar("gravar")
        esperar("guardar o vídeo") {
            texto("gravar") == "REC" && texto("aviso").contains("Vídeo guardado")
        }
    }

    @Test
    fun emAutomaticoAImagemEncheOEcra() {
        preferencias.edit()
            .putString("proporcao", "AUTOMATICA")
            .putString("casa.nome", "ECRA")
            .putString("fora.nome", "INTEIRO")
            .commit()
        abrir()
        verificarEcraInteiro("ao-alto")
        // Deita o telemóvel (em automático a aplicação segue o sensor, que no simulado não muda)
        comandoDoSistema("wm fixed-to-user-rotation enabled")
        comandoDoSistema("wm user-rotation lock 1")
        try {
            esperar("deitar o ecrã") { aoBaixo() && naVista("gravar") { it.isEnabled } }
            SystemClock.sleep(4_000)
            verificarEcraInteiro("deitado")
        } finally {
            comandoDoSistema("wm user-rotation free")
            comandoDoSistema("wm fixed-to-user-rotation default")
        }
        cenario.close()
    }

    /** Grava um pouco e confirma que o vídeo tem a forma do ecrã. */
    private fun verificarEcraInteiro(nome: String) {
        captura("ecra-inteiro-$nome")
        var forma = 0f
        cenario.onActivity {
            forma = it.window.decorView.width.toFloat() / it.window.decorView.height
        }
        gravar(2)
        captura("ecra-inteiro-$nome-a-gravar")
        pararEEsperar()
        val (largura, altura) = tamanhoNoAviso()
        val doVideo = largura.toFloat() / altura
        val relatorio = "ecrã $forma, vídeo $largura×$altura ($doVideo)"
        Log.i("AndebolCastTeste", relatorio)
        File(contexto.getExternalFilesDir("capturas"), "ecra-inteiro-$nome.txt").writeText(relatorio)
        // O codificador pode acertar as medidas em poucos pontos
        assertTrue(relatorio, kotlin.math.abs(doVideo / forma - 1f) < 0.04f)
    }

    private fun comandoDoSistema(comando: String) {
        val saida = instrumentos.uiAutomation.executeShellCommand(comando)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(saida).use { it.readBytes() }
    }

    @Test
    fun gravaComMarcadorEDaONomeDoJogo() {
        abrir()
        tocar("mais-casa")
        tocar("mais-casa")
        tocar("mais-fora")
        tocar("excluir-fora")
        assertEquals("▶", texto("tempo"))
        tocar("tempo")
        SystemClock.sleep(2_200)
        assertEquals("⏸", texto("tempo"))
        tocar("excluir-casa") // a exclusão para o cronómetro
        assertEquals("▶", texto("tempo"))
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
        // A câmara tem de dizer que está a entregar imagens (é assim que se confirma a lente)
        onView(withSubstring("Agora: imagens recebidas")).inRoot(isDialog())
            .check { vista, erro ->
                if (erro != null) throw erro
                val relatorio = (vista as TextView).text.toString()
                val imagens = Regex("imagens recebidas (\\d+)").find(relatorio)!!.groupValues[1].toInt()
                assertTrue(relatorio, imagens > 0)
            }
        captura("camaras")
        cenario.close()
    }

    @Test
    fun opcoesMudamAsEquipasEFicamGuardadas() {
        abrir()
        tocar("opcoes")
        captura("opcoes")
        noDialogo("nome-Equipa da casa").perform(scrollTo(), replaceText("BENFICA"))
        noDialogo("nome-Equipa de fora").perform(scrollTo(), replaceText("SPORTING"))
        noDialogo("minutos").perform(scrollTo(), replaceText("12"))
        noDialogo("segundos").perform(scrollTo(), replaceText("30"))
        noDialogo("qualidade-1080").perform(scrollTo(), click())
        noDialogo("emblema").perform(scrollTo(), click())
        noDialogo("novo-jogo").perform(scrollTo())
        captura("opcoes-fim")
        botaoDoDialogo(android.R.id.button1)
        esperar("aplicar as opções") {
            texto("mais-casa").contains("BENFICA") && texto("mais-fora").contains("SPORTING")
        }
        val guardado = contexto.getSharedPreferences("jogo", Context.MODE_PRIVATE)
        assertEquals("BENFICA", guardado.getString("casa.nome", null))
        assertEquals("1080", guardado.getString("qualidade", null))
        assertEquals(750, guardado.getInt("segundos", 0))
        assertEquals(false, guardado.getBoolean("emblema", true))
        assertEquals("▶", texto("tempo"))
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
        preferencias.edit()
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
        esperar("guardar ao sair") { texto("gravar") == "REC" && (videos()[nome] ?: 0) > 10_000 }
        // A câmara volta a funcionar depois de regressar
        SystemClock.sleep(3_000)
        tocar("mais-casa")
        gravar(2)
        pararEEsperar()
        assertTrue(videos().containsKey("ABC BRAGA 24 - GARRETT 20 2ª parte.mp4"))
        cenario.close()
    }

    @Test
    fun versaoGratuitaBloqueiaEAtivaComCodigo() {
        contexto.getSharedPreferences("licenca", Context.MODE_PRIVATE).edit().putBoolean("pro", false).commit()
        abrir()
        tocar("destaque")
        noDialogo("pro-codigo").check(matches(isDisplayed()))
        captura("pro-pedido", espera = 300)
        // Um código errado não ativa
        noDialogo("pro-codigo").perform(replaceText("ABCD-0000"))
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
        noDialogo("pro-codigo").check(matches(isDisplayed()))
        assertTrue(!Licenca.pro)
        // Um código certo ativa
        noDialogo("pro-codigo").perform(replaceText(Licenca.gerar("TEST")))
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
        esperar("ativar a versão Pro") { Licenca.pro }
        cenario.close()
    }

    @Test
    fun jogadoresApresentadosAteIniciarOJogo() {
        val lista = listOf(
            EquipaGuardada("1", "LUSOS", "", 0xFF1D4ED8.toInt(), "", listOf(Jogador("1", "Rui Costa"), Jogador("7", "Ana Silva"), Jogador("12", "Maria Santos Lima"))),
            EquipaGuardada("2", "BEIRA", "", 0xFFDC2626.toInt(), "", listOf(Jogador("5", "Pedro Lima"), Jogador("9", "Joana Reis"))),
        )
        File(contexto.filesDir, "equipas.json").writeText(Equipas.escrever(lista))
        preferencias.edit().putString("casa.nome", "LUSOS").putString("fora.nome", "BEIRA").commit()
        abrir()
        // Antes de gravar não há apresentação
        assertTrue(naVista("reiniciar") { it.visibility == View.VISIBLE })
        gravar(2)
        // Ao gravar a 1.ª parte, os jogadores aparecem e ficam só os botões de gravar e iniciar
        assertTrue(naVista("reiniciar") { it.visibility == View.INVISIBLE })
        captura("apresentacao")
        // Ao iniciar o jogo saem do ecrã
        tocar("tempo")
        esperar("os botões voltarem") { naVista("reiniciar") { it.visibility == View.VISIBLE } }
        captura("apresentacao-depois")
        tocar("gravar")
        cenario.close()
    }

    @Test
    fun jogadoresDeUmaEquipaGuardamSe() {
        abrir()
        tocar("equipas")
        noDialogo("equipa-sigla").perform(scrollTo(), replaceText("casfm"))
        noDialogo("equipa-guardar").perform(scrollTo(), click())
        noDialogo("jogadores-CASFM").perform(scrollTo(), click())
        for (i in 0..1) {
            noDialogo("jogadores-novo").perform(scrollTo(), click())
            noDialogo("jogador-numero-$i").perform(scrollTo(), replaceText("7"))
            noDialogo("jogador-nome-$i").perform(scrollTo(), replaceText("Jogador $i"))
        }
        // Dois jogadores com a mesma camisola não se guardam
        noDialogo("jogadores-guardar").perform(scrollTo(), click())
        noDialogo("jogadores-guardar").check(matches(isDisplayed()))
        noDialogo("jogador-numero-1").perform(scrollTo(), replaceText("12"))
        captura("jogadores")
        noDialogo("jogadores-guardar").perform(scrollTo(), click())
        SystemClock.sleep(500)
        val ficheiro = File(contexto.filesDir, "equipas.json")
        val guardados = Equipas.ler(ficheiro.readText()).single().jogadores
        assertEquals(listOf(Jogador("7", "Jogador 0"), Jogador("12", "Jogador 1")), guardados)
        noDialogo("equipas-fechar").perform(click())
        cenario.close()
    }

    @Test
    fun paginaDeCarregamentoFechaSozinha() {
        cenario = ActivityScenario.launch(MainActivity::class.java)
        assertTrue(existe("abertura"))
        SystemClock.sleep(1_500)
        captura("abertura-deitada", espera = 0)
        esperar("fechar a página de carregamento", 20_000) { !existe("abertura") }
        cenario.close()
    }

    @Test
    fun equipasGuardadasEscolhemSeComUmToque() {
        abrir()
        tocar("equipas")
        fun criar(sigla: String, nome: String, cor: String) {
            noDialogo("equipa-sigla").perform(scrollTo(), replaceText(sigla))
            noDialogo("equipa-nome").perform(scrollTo(), replaceText(nome))
            noDialogo("cor-$cor").perform(scrollTo(), click())
            noDialogo("equipa-guardar").perform(scrollTo(), click())
        }
        criar("benfica", "Juvenis", "#dc2626")
        criar("sporting", "Juvenis", "#16a34a")
        noDialogo("casa-BENFICA").perform(scrollTo(), click())
        noDialogo("fora-SPORTING").perform(scrollTo(), click())
        captura("equipas")
        noDialogo("editar-SPORTING").perform(scrollTo(), click())
        noDialogo("equipa-sigla").perform(scrollTo(), replaceText("SCP"))
        noDialogo("equipa-guardar").perform(scrollTo(), click())
        noDialogo("equipas-fechar").perform(click())
        // A equipa editada atualiza-se também no marcador
        esperar("escolher as equipas") { texto("mais-casa").contains("BENFICA") && texto("mais-fora").contains("SCP") }
        val ficheiro = File(contexto.filesDir, "equipas.json")
        assertEquals(listOf("BENFICA", "SCP"), Equipas.ler(ficheiro.readText()).map { it.sigla })
        tocar("equipas")
        noDialogo("apagar-SCP").perform(scrollTo(), click())
        confirmar("Apagar equipa?")
        SystemClock.sleep(500)
        noDialogo("equipas-fechar").perform(click())
        assertEquals(listOf("BENFICA"), Equipas.ler(ficheiro.readText()).map { it.sigla })
        assertTrue(texto("mais-fora").contains("SCP"))
        cenario.close()
    }

    @Test
    fun destaquesSaoVideosIndependentes() {
        preferencias.edit().putString("casa.nome", "PORTO").putString("fora.nome", "AGUAS").commit()
        abrir()
        tocar("destaque") // sem gravar não há de onde cortar
        assertTrue(texto("aviso").contains("comece primeiro a gravar"))
        // As contas são feitas pelo relógio, como na aplicação
        val inicio = SystemClock.elapsedRealtime()
        fun agora() = SystemClock.elapsedRealtime() - inicio
        gravar(2)
        val primeiro = agora()
        tocar("destaque")
        captura("destaque-tipos", espera = 300)
        escolherTipo("Contra ataque")
        esperar("o destaque a decorrer") { texto("destaque").contains("A gravar") }
        tocar("destaque") // um de cada vez
        captura("destaque-a-decorrer")
        esperar("acabar o primeiro destaque", 90_000) { texto("destaque") == "⭐ DESTAQUE" }
        SystemClock.sleep(5_000)
        val segundo = agora()
        tocar("destaque")
        escolherTipo("7 metros")
        SystemClock.sleep(4_000)
        val fim = agora()
        tocar("gravar")
        esperar("criar os destaques", 120_000) { texto("aviso").contains("2 destaque(s) guardado(s)") }
        captura("destaques-criados")
        val clips = videos().keys.filter { it.startsWith("PORTO vs AGUAS 0-0 ") }
        assertEquals("Vídeos: ${videos()}", 2, clips.size)
        assertEquals(setOf("PORTO vs AGUAS 0-0 Contra ataque.mp4", "PORTO vs AGUAS 0-0 7 metros.mp4"), clips.toSet())
        val duracoes = clips.map { duracao(it) }.sorted()
        val completo = duracao("PORTO 0 - AGUAS 0 1ª parte.mp4")
        // O primeiro começa no início do vídeo e acaba 10 s depois da marca
        val esperado = primeiro + 10_000
        // O segundo acaba quando a gravação parou, mas só pode começar numa imagem completa.
        // O telemóvel simulado filma muito devagar e essas imagens ficam afastadas vários
        // segundos (num telemóvel verdadeiro é cerca de 1 s)
        val doJogo = "PORTO 0 - AGUAS 0 1ª parte.mp4"
        val completas = imagensCompletas(doJogo)
        val antesDoPedido = completas.last { it <= maxOf(0L, segundo - 13_000) }
        val minimo = fim - (segundo - 10_000) - 5_000
        val maximo = completo - antesDoPedido + 3_000
        val relatorio = "vídeo $completo ms; imagens completas $completas; marcas $primeiro e $segundo, " +
            "fim $fim; destaques $duracoes; o primeiro perto de $esperado, o outro entre $minimo e $maximo"
        Log.i("AndebolCastTeste", relatorio)
        File(contexto.getExternalFilesDir("capturas"), "destaques.txt").writeText(relatorio)
        assertTrue(relatorio, duracoes.any { it in (esperado - 5_000)..(esperado + 3_000) })
        assertTrue(relatorio, duracoes.all { it <= maximo.coerceAtLeast(esperado + 3_000) })
        assertTrue(relatorio, duracoes.all { it >= minOf(minimo, esperado - 5_000) })
        esperar("contar os destaques") { texto("destaques") == "🎞 2" }
        tocar("destaques")
        captura("lista-destaques")
        noDialogo("apagar-destaque-0").perform(scrollTo(), click())
        confirmar("Apagar destaque?")
        SystemClock.sleep(800)
        botaoDoDialogo(android.R.id.button2)
        esperar("apagar um destaque") { texto("destaques") == "🎞 1" }
        cenario.close()
    }

    @Test
    fun gravaAoAltoEMudaParaAoBaixo() {
        preferencias.edit()
            .putString("proporcao", "VERTICAL")
            .putString("posicao", "BAIXO_CENTRO")
            .putString("casa.nome", "ALTO")
            .putString("fora.nome", "BAIXO")
            .putString("casa.exclusoes", "95")
            .commit()
        cenario = ActivityScenario.launch(MainActivity::class.java)
        SystemClock.sleep(600)
        captura("abertura-ao-alto", espera = 0)
        cenario.close()
        abrir()
        assertTrue(!aoBaixo())
        captura("ao-alto")
        gravar(3)
        tocar("som")
        captura("ao-alto-a-gravar")
        tocar("som")
        pararEEsperar()
        captura("ao-alto-depois")
        val (largura, altura) = tamanhoNoAviso()
        assertTrue("Devia ser ao alto: $largura×$altura", altura > largura)

        tocar("opcoes")
        noDialogo("proporcao-HORIZONTAL").perform(scrollTo(), click())
        botaoDoDialogo(android.R.id.button1)
        esperar("rodar o ecrã") { aoBaixo() && naVista("gravar") { it.isEnabled } }
        SystemClock.sleep(3_000)
        tocar("mais-casa")
        gravar(2)
        captura("depois-de-rodar")
        pararEEsperar()
        val deitado = tamanhoNoAviso()
        assertTrue("Devia ser ao baixo: $deitado", deitado.first > deitado.second)
        cenario.close()
    }

    @Test
    fun comandoRemotoRecebePedidos() {
        abrir()
        tocar("comando")
        captura("comando")
        noDialogo("codigo-camara").check(matches(isDisplayed()))
        botaoDoDialogo(android.R.id.button2)
        esperar("carregar a ligação", 30_000) {
            pagina("ponte-anfitriao", "typeof publicar + ' ' + typeof Peer") == "\"function function\""
        }
        fun pedir(pedido: String) = pagina("ponte-anfitriao", "Ponte.comando(JSON.stringify($pedido))")
        pedir("{action:'goal',payload:{team:'home',delta:1}}")
        pedir("{action:'penalty',payload:{team:'away'}}")
        pedir("{action:'toggleClock'}")
        esperar("aplicar os pedidos") {
            preferencias.getInt("casa.golos", 0) == 1 && texto("tempo") == "⏸" &&
                existe("exclusao-fora-0")
        }
        esperar("enviar o estado") {
            pagina("ponte-anfitriao", "estado.homeScore + ' ' + estado.clockRunning") == "\"1 true\""
        }
        ligacaoVerdadeira()

        // Passa a ser o comando de outro telemóvel e volta a filmar
        tocar("comando")
        noDialogo("codigo-ligar").perform(scrollTo(), replaceText("ZZZZZZ"))
        noDialogo("ligar-comando").perform(scrollTo(), click())
        esperar("abrir a consola", 30_000) {
            existe("consola-comando") && pagina("consola-comando", "typeof mostrar") == "\"function\""
        }
        pagina(
            "consola-comando",
            "mostrar({homeName:'CASFM',awayName:'FORA',homeColor:'#1d4ed8',awayColor:'#dc2626'," +
                "homeScore:7,awayScore:5,periodLabel:'2ª PARTE',elapsedSeconds:754,clockRunning:true," +
                "homePenalties:[80],awayPenalties:[],isRecording:true,highlightReady:true,highlightPending:false})",
        )
        captura("consola")
        pagina("consola-comando", "setTimeout(function () { Ponte.sair(); }, 200); 1")
        esperar("voltar à câmara") { !existe("consola-comando") && naVista("gravar") { it.isEnabled } }
        SystemClock.sleep(3_000)
        gravar(2)
        pararEEsperar()
        cenario.close()
    }

    /**
     * Experimenta a ligação pela Internet, ligando a página a si própria. Depende de um
     * serviço exterior, por isso o resultado é apenas registado.
     */
    private fun ligacaoVerdadeira() {
        val fim = SystemClock.elapsedRealtime() + 30_000
        fun ate(condicao: () -> Boolean): Boolean {
            while (!condicao()) {
                if (SystemClock.elapsedRealtime() > fim) return false
                SystemClock.sleep(500)
            }
            return true
        }
        var resultado = "sem ligação ao servidor"
        if (ate { pagina("ponte-anfitriao", "!!(peer && peer.open)") == "true" }) {
            pagina(
                "ponte-anfitriao",
                "var outro = new Peer(); outro.on('open', function () {" +
                    "var c = outro.connect('casfm-hc-' + codigo, {reliable:true});" +
                    "c.on('data', function (m) { window.recebido = m.payload.homeName; });" +
                    "c.on('open', function () { c.send({action:'goal',payload:{team:'away',delta:1}}); }); }); 1",
            )
            val chegou = ate {
                preferencias.getInt("fora.golos", 0) == 1 &&
                    pagina("ponte-anfitriao", "window.recebido || ''") == "\"CASFM\""
            }
            resultado = if (chegou) "pedido e estado passaram pela ligação" else "o servidor respondeu mas não ligou"
        }
        Log.i("AndebolCastTeste", "Ligação do comando: $resultado")
        File(contexto.getExternalFilesDir("capturas"), "ligacao-comando.txt").writeText(resultado)
    }
}
