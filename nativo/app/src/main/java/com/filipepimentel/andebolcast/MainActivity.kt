package com.filipepimentel.andebolcast

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.util.Log
import android.util.Rational
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

private const val ZOOM_INICIAL = 0.6f
private const val ESCURO = 0xCC0F172A.toInt()
private const val VERMELHO = 0xFFDC2626.toInt()
private const val VERDE = 0xFF16A34A.toInt()
private const val LARANJA = 0xFFD97706.toInt()
private const val AMARELO = 0xFFFACC15.toInt()

private val CORES = intArrayOf(
    0xFF1D4ED8.toInt(), 0xFFDC2626.toInt(), 0xFF16A34A.toInt(), 0xFFFACC15.toInt(),
    0xFFEA580C.toInt(), 0xFF7C3AED.toInt(), 0xFF38BDF8.toInt(), 0xFF000000.toInt(),
    0xFFFFFFFF.toInt(),
)

class MainActivity : ComponentActivity() {
    private val jogo = Jogo()
    private lateinit var sobreposicao: Sobreposicao
    private lateinit var gravador: Gravador

    private var fornecedor: ProcessCameraProvider? = null
    private var camara: Camera? = null
    private var previsao: Preview? = null
    private var video: VideoCapture<Recorder>? = null
    private var qualidade = "720"
    private var zoom = ZOOM_INICIAL
    private var camaras: Camaras? = null
    private var plano: PlanoZoom? = null
    private var naLarga = false
    private var grupo: UseCaseGroup? = null
    private var ultimaTroca = 0L
    private var avisouLente = false
    private var aBeliscar = false
    private var distanciaInicial = 0f
    private var zoomInicial = 1f

    private val relogio = Handler(Looper.getMainLooper())
    private val tique = object : Runnable {
        override fun run() {
            if (jogo.sincronizar(SystemClock.elapsedRealtime())) atualizar()
            relogio.postDelayed(this, 100)
        }
    }
    private val esconderAviso = Runnable { aviso.visibility = View.GONE }

    private lateinit var imagem: PreviewView
    private lateinit var comandos: FrameLayout
    private lateinit var botaoGravar: TextView
    private lateinit var botaoSom: TextView
    private lateinit var botaoParte: TextView
    private lateinit var botaoTempo: TextView
    private lateinit var textoZoom: TextView
    private lateinit var aviso: TextView
    private lateinit var golosCasa: TextView
    private lateinit var golosFora: TextView
    private lateinit var exclusoesCasa: LinearLayout
    private lateinit var exclusoesFora: LinearLayout
    private val escondiveis = mutableListOf<View>()
    private var comandosVisiveis = true

    private val pedirPermissoes =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (temPermissao(Manifest.permission.CAMERA)) ligarCamara() else semCamara()
            atualizar()
        }

    private val rodar = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {}
        override fun onDisplayRemoved(id: Int) {}
        override fun onDisplayChanged(id: Int) {
            val rotacao = rotacaoDoEcra()
            previsao?.targetRotation = rotacao
            video?.targetRotation = rotacao
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)

        carregar()
        gravador = Gravador(applicationContext)
        val emblema = BitmapFactory.decodeResource(resources, R.drawable.emblema)
        sobreposicao = Sobreposicao(jogo.quadro(), Logotipos.recortar(emblema))
        setContentView(construirEcra())
        ecraInteiro()
        atualizar()

        getSystemService(DisplayManager::class.java).registerDisplayListener(rodar, relogio)

        val pedidas = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (pedidas.all(::temPermissao)) ligarCamara() else pedirPermissoes.launch(pedidas)
    }

    override fun onStart() {
        super.onStart()
        relogio.post(tique)
    }

    override fun onResume() {
        super.onResume()
        // A permissão pode ter sido dada nas definições do telemóvel
        if (camara == null && temPermissao(Manifest.permission.CAMERA)) ligarCamara()
    }

    override fun onStop() {
        // Ao sair da aplicação a câmara fecha: termina o vídeo já com o nome certo
        if (gravador.aGravar) gravador.parar(jogo.nomeFicheiro())
        relogio.removeCallbacks(tique)
        guardar()
        super.onStop()
    }

    override fun onDestroy() {
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(rodar)
        fornecedor?.unbindAll()
        sobreposicao.fechar()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) ecraInteiro()
    }

    private fun ecraInteiro() {
        val barras = WindowCompat.getInsetsController(window, window.decorView)
        barras.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        barras.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun temPermissao(nome: String) =
        ContextCompat.checkSelfPermission(this, nome) == PackageManager.PERMISSION_GRANTED

    private fun rotacaoDoEcra(): Int =
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.rotation
            ?: Surface.ROTATION_90

    // ---------- Câmara ----------

    private fun ligarCamara() {
        val futuro = ProcessCameraProvider.getInstance(this)
        futuro.addListener({
            if (isDestroyed) return@addListener
            try {
                val p = futuro.get()
                fornecedor = p
                val c = Camaras(applicationContext, p)
                camaras = c
                plano = c.planear()
                naLarga = plano?.usaLarga(zoom, false) == true
                associar(p)
            } catch (e: Exception) {
                Log.e("AndebolCast", "Não foi possível abrir a câmara", e)
                mostrarAviso("Não foi possível abrir a câmara: ${e.message}", fixo = true)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun associar(p: ProcessCameraProvider) {
        val rotacao = rotacaoDoEcra()
        val formato = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .build()
        val nova = Preview.Builder()
            .setResolutionSelector(formato)
            .setTargetRotation(rotacao)
            .build()
        nova.setSurfaceProvider(imagem.surfaceProvider)

        val pretendida = if (qualidade == "1080") Quality.FHD else Quality.HD
        val gravacao = Recorder.Builder()
            .setQualitySelector(
                QualitySelector.from(pretendida, FallbackStrategy.lowerQualityOrHigherThan(pretendida))
            )
            .setAspectRatio(AspectRatio.RATIO_16_9)
            .setTargetVideoEncodingBitRate(if (qualidade == "1080") 8_000_000 else 4_500_000)
            .build()
        val saida = VideoCapture.withOutput(gravacao)
        saida.targetRotation = rotacao

        val novoGrupo = UseCaseGroup.Builder()
            .setViewPort(ViewPort.Builder(Rational(16, 9), rotacao).build())
            .addUseCase(nova)
            .addUseCase(saida)
            .addEffect(sobreposicao.efeito)
            .build()

        grupo = novoGrupo
        previsao = nova
        video = saida
        abrirLente(p)
        aviso.visibility = View.GONE
        atualizar()
    }

    /** Liga a câmara que corresponde ao zoom atual: a principal ou a grande angular. */
    private fun abrirLente(p: ProcessCameraProvider) {
        val usos = grupo ?: return
        val atual = plano
        p.unbindAll()
        val larga = atual?.larga
        camara = if (atual != null && naLarga && larga != null) {
            try {
                p.bindToLifecycle(this, camaras!!.seletor(larga), usos)
            } catch (e: Exception) {
                // Há telemóveis que anunciam a lente mas não a deixam usar
                Log.e("AndebolCast", "A grande angular não abriu", e)
                p.unbindAll()
                plano = PlanoZoom(atual.principal)
                naLarga = false
                mostrarAviso("Este telemóvel não deixou abrir a grande angular.")
                p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, usos)
            }
        } else {
            p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, usos)
        }
        aplicarZoom()
    }

    /** Muda o zoom; troca de lente quando se atravessa o 1× (nunca durante a gravação). */
    private fun definirZoom(valor: Float) {
        val atual = plano ?: return
        val desejado = valor.coerceIn(atual.min, atual.max)
        val querLarga = atual.usaLarga(desejado, naLarga)
        if (querLarga != naLarga) {
            if (gravador.aGravar) {
                if (querLarga && !avisouLente) {
                    avisouLente = true
                    mostrarAviso(
                        "Durante a gravação não se muda de lente.\n" +
                            "Para usar a grande angular, comece a gravar em ${textoDeZoom(atual.min)}.",
                    )
                }
            } else if (SystemClock.elapsedRealtime() - ultimaTroca > 700) {
                ultimaTroca = SystemClock.elapsedRealtime()
                naLarga = querLarga
                zoom = desejado
                fornecedor?.let { p ->
                    runCatching { abrirLente(p) }
                        .onFailure { mostrarAviso("Não foi possível mudar de lente: ${it.message}") }
                }
                return
            }
        }
        val faixa = atual.faixa(naLarga)
        zoom = desejado.coerceIn(faixa.start, faixa.endInclusive)
        aplicarZoom()
    }

    private fun aplicarZoom() {
        val c = camara ?: return
        val atual = plano ?: return
        val faixa = atual.faixa(naLarga)
        zoom = zoom.coerceIn(faixa.start, faixa.endInclusive)
        c.cameraControl.setZoomRatio(atual.razao(zoom, naLarga))
        textoZoom.text = textoDeZoom(zoom)
    }

    private fun textoDeZoom(v: Float) = String.format(Locale.US, "%.1f×", v)

    /** Toque no valor do zoom: alterna entre o mais aberto e o 1×. */
    private fun alternarAberto() {
        val atual = plano ?: return
        val aberto = max(ZOOM_INICIAL, atual.min)
        ultimaTroca = 0
        definirZoom(if (zoom > aberto + 0.05f) aberto else 1f)
    }

    /**
     * Zoom com dois dedos, em qualquer ponto do ecrã (mesmo sobre os botões): acompanha a
     * distância entre os dedos desde o primeiro milímetro.
     */
    override fun dispatchTouchEvent(evento: MotionEvent): Boolean {
        val acao = evento.actionMasked
        if (evento.pointerCount >= 2 && !aBeliscar) {
            aBeliscar = true
            distanciaInicial = 0f
            // O botão por baixo do primeiro dedo deixa de contar como toque
            val cancelar = MotionEvent.obtain(evento)
            cancelar.action = MotionEvent.ACTION_CANCEL
            super.dispatchTouchEvent(cancelar)
            cancelar.recycle()
        }
        if (!aBeliscar) return super.dispatchTouchEvent(evento)

        if (evento.pointerCount >= 2 && acao == MotionEvent.ACTION_MOVE) {
            val distancia = hypot(evento.getX(0) - evento.getX(1), evento.getY(0) - evento.getY(1))
            if (distanciaInicial <= 0f) {
                distanciaInicial = maxOf(distancia, dp(24).toFloat())
                zoomInicial = zoom
            } else {
                definirZoom(zoomInicial * distancia / distanciaInicial)
            }
        } else if (acao == MotionEvent.ACTION_POINTER_DOWN || acao == MotionEvent.ACTION_POINTER_UP) {
            distanciaInicial = 0f // mudaram os dedos: recomeça a partir do zoom atual
        } else if (acao == MotionEvent.ACTION_UP || acao == MotionEvent.ACTION_CANCEL) {
            aBeliscar = false
        }
        return true
    }

    private fun mostrarCamaras() {
        val relatorio = camaras?.relatorio(plano) ?: return
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Câmaras deste telemóvel")
            .setMessage(relatorio)
            .setPositiveButton("Partilhar") { _, _ ->
                val envio = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, relatorio)
                startActivity(Intent.createChooser(envio, "Partilhar"))
            }
            .setNegativeButton("Fechar", null)
            .setOnDismissListener { ecraInteiro() }
            .show()
    }

    private fun semCamara() {
        mostrarAviso(
            "A aplicação precisa da câmara para filmar o jogo.\nToque aqui para dar a permissão.",
            fixo = true,
        )
        aviso.setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }
    }

    // ---------- Gravação ----------

    private fun alternarGravacao() {
        if (gravador.aGravar) {
            gravador.parar(jogo.nomeFicheiro())
            return
        }
        val saida = video ?: return
        try {
            gravador.iniciar(saida, nome = { jogo.nomeFicheiro() }, aoMudar = ::atualizar) { r ->
                val mensagem = if (r.nome == null) {
                    r.aviso.orEmpty()
                } else {
                    val pasta = if (Build.VERSION.SDK_INT >= 29) "Filmes/AndebolCast" else "pasta da aplicação"
                    val tamanho = r.resolucao?.let { " ($it)" }.orEmpty()
                    listOfNotNull(r.aviso, "Vídeo guardado em $pasta$tamanho:", r.nome).joinToString("\n")
                }
                mostrarAviso(mensagem)
            }
        } catch (e: Exception) {
            Log.e("AndebolCast", "Não foi possível gravar", e)
            mostrarAviso("Não foi possível gravar: ${e.message}")
        }
    }

    private fun mostrarAviso(mensagem: String, fixo: Boolean = false) {
        relogio.removeCallbacks(esconderAviso)
        aviso.setOnClickListener { aviso.visibility = View.GONE }
        aviso.text = mensagem
        aviso.visibility = View.VISIBLE
        if (!fixo) relogio.postDelayed(esconderAviso, 6000)
    }

    // ---------- Estado ----------

    private fun atualizar() {
        sobreposicao.quadro = jogo.quadro()
        botaoTempo.text = when {
            jogo.aContar -> "⏸ PAUSAR"
            jogo.segundos > 0 -> "▶ RETOMAR"
            else -> "▶ INICIAR"
        }
        pintar(botaoTempo, if (jogo.aContar) LARANJA else VERDE)
        botaoParte.text = Jogo.PARTES[jogo.parte]
        botaoGravar.text = if (gravador.aGravar) "■ REC ${Jogo.formatar(gravador.segundos.toInt())}" else "● GRAVAR"
        pintar(botaoGravar, if (gravador.aGravar) VERMELHO else ESCURO)
        botaoGravar.isEnabled = video != null
        botaoGravar.alpha = if (video != null) 1f else 0.5f
        botaoSom.visibility =
            if (temPermissao(Manifest.permission.RECORD_AUDIO) && comandosVisiveis) View.VISIBLE else View.GONE
        botaoSom.text = if (gravador.semSom) "🔇 SEM SOM" else "🎤"
        pintar(botaoSom, if (gravador.semSom) VERMELHO else ESCURO)
        golosCasa.text = "+1\n${jogo.casa.nome}"
        golosFora.text = "+1\n${jogo.fora.nome}"
        pintar(golosCasa, jogo.casa.cor)
        pintar(golosFora, jogo.fora.cor)
        golosCasa.setTextColor(corDoTexto(jogo.casa.cor))
        golosFora.setTextColor(corDoTexto(jogo.fora.cor))
        mostrarExclusoes(exclusoesCasa, Lado.CASA)
        mostrarExclusoes(exclusoesFora, Lado.FORA)
    }

    private fun mostrarExclusoes(caixa: LinearLayout, lado: Lado) {
        val lista = jogo.equipa(lado).exclusoes
        while (caixa.childCount > lista.size) caixa.removeViewAt(caixa.childCount - 1)
        while (caixa.childCount < lista.size) {
            val indice = caixa.childCount
            val ficha = botao("", "exclusao-${lado.name.lowercase()}-$indice", AMARELO) {
                jogo.anularExclusao(lado, indice)
                mudou()
            }
            ficha.setTextColor(Color.BLACK)
            ficha.minHeight = dp(30)
            ficha.textSize = 12f
            caixa.addView(ficha, margens(WRAP_CONTENT, WRAP_CONTENT))
        }
        lista.forEachIndexed { i, s ->
            (caixa.getChildAt(i) as TextView).text = "2' ${Jogo.formatar(s)}  ✕"
        }
    }

    private fun mudou() {
        atualizar()
        guardar()
    }

    private fun guardar() {
        val e = getSharedPreferences("jogo", Context.MODE_PRIVATE).edit()
        for ((chave, equipa) in listOf("casa" to jogo.casa, "fora" to jogo.fora)) {
            e.putString("$chave.nome", equipa.nome)
            e.putInt("$chave.cor", equipa.cor)
            e.putInt("$chave.golos", equipa.golos)
            e.putString("$chave.logo", equipa.logo)
            e.putString("$chave.exclusoes", equipa.exclusoes.joinToString(","))
        }
        e.putInt("parte", jogo.parte)
        e.putInt("segundos", jogo.segundos)
        e.putString("posicao", jogo.posicao.name)
        e.putString("qualidade", qualidade)
        e.apply()
    }

    /** O cronómetro recomeça sempre em pausa. */
    private fun carregar() {
        val d = getSharedPreferences("jogo", Context.MODE_PRIVATE)
        for ((chave, equipa) in listOf("casa" to jogo.casa, "fora" to jogo.fora)) {
            equipa.nome = d.getString("$chave.nome", null) ?: equipa.nome
            equipa.cor = d.getInt("$chave.cor", equipa.cor)
            equipa.golos = d.getInt("$chave.golos", 0)
            equipa.logo = d.getString("$chave.logo", "").orEmpty()
            equipa.exclusoes = d.getString("$chave.exclusoes", "").orEmpty()
                .split(",").mapNotNull { it.toIntOrNull() }
        }
        jogo.parte = d.getInt("parte", 0).coerceIn(0, Jogo.PARTES.lastIndex)
        jogo.segundos = d.getInt("segundos", 0)
        jogo.posicao = Posicao.entries.firstOrNull { it.name == d.getString("posicao", null) }
            ?: Posicao.CIMA_ESQUERDA
        qualidade = d.getString("qualidade", null) ?: "720"
    }

    // ---------- Ecrã ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    private fun pintar(v: View, cor: Int) {
        v.background = GradientDrawable().apply {
            setColor(cor)
            cornerRadius = dp(10).toFloat()
            setStroke(dp(1), 0x40FFFFFF)
        }
    }

    private fun corDoTexto(fundo: Int): Int {
        val luz = 0.299 * Color.red(fundo) + 0.587 * Color.green(fundo) + 0.114 * Color.blue(fundo)
        return if (luz > 160) Color.BLACK else Color.WHITE
    }

    private fun botao(texto: String, marca: String, cor: Int = ESCURO, acao: () -> Unit) =
        TextView(this).apply {
            text = texto
            tag = marca
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = dp(44)
            minHeight = dp(44)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            pintar(this, cor)
            isClickable = true
            isFocusable = true
            setOnClickListener { acao() }
        }

    private fun margens(w: Int, h: Int) =
        LinearLayout.LayoutParams(w, h).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }

    private fun linha(vararg filhos: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        for (f in filhos) addView(f, f.layoutParams ?: margens(WRAP_CONTENT, WRAP_CONTENT))
    }

    private fun coluna(alinhamento: Int, vararg filhos: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = alinhamento
        for (f in filhos) addView(f, margens(WRAP_CONTENT, WRAP_CONTENT))
    }

    private fun no(local: Int) =
        FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, local).apply {
            setMargins(dp(8), dp(8), dp(8), dp(8))
        }

    private fun construirEcra(): View {
        val raiz = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        imagem = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FIT_CENTER }
        raiz.addView(imagem, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        comandos = FrameLayout(this)
        raiz.addView(comandos, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // Afasta os botões do recorte da câmara frontal
        ViewCompat.setOnApplyWindowInsetsListener(comandos) { v, insets ->
            val m = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.setPadding(m.left, m.top, m.right, m.bottom)
            insets
        }

        // Em cima, à direita: zoom, parte, opções, microfone e gravação
        textoZoom = botao(textoDeZoom(ZOOM_INICIAL), "zoom") { alternarAberto() }
        textoZoom.setTextColor(AMARELO)
        botaoParte = botao("", "parte") {
            jogo.proximaParte()
            mudou()
        }
        val opcoes = botao("⚙", "opcoes") { abrirOpcoes() }
        botaoSom = botao("🎤", "som") {
            gravador.semSom = !gravador.semSom
            atualizar()
        }
        botaoGravar = botao("● GRAVAR", "gravar") { alternarGravacao() }

        val topo = coluna(Gravity.END, linha(textoZoom, botaoParte, opcoes, botaoSom, botaoGravar))
        comandos.addView(topo, no(Gravity.TOP or Gravity.END))

        // Em baixo, aos lados: golos e exclusões de cada equipa
        fun equipa(lado: Lado): Pair<View, Pair<TextView, LinearLayout>> {
            val nome = lado.name.lowercase()
            val lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val excluir = botao("⏱ +2 MIN", "excluir-$nome", AMARELO) {
                if (jogo.excluir(lado, SystemClock.elapsedRealtime())) mudou()
            }
            excluir.setTextColor(Color.BLACK)
            val mais = botao("+1", "mais-$nome") {
                jogo.golo(lado, 1)
                mudou()
            }
            mais.minWidth = dp(110)
            mais.minHeight = dp(64)
            val menos = botao("-1", "menos-$nome") {
                jogo.golo(lado, -1)
                mudou()
            }
            menos.minHeight = dp(64)
            val casa = lado == Lado.CASA
            val teclas = if (casa) linha(mais, menos) else linha(menos, mais)
            val bloco = coluna(if (casa) Gravity.START else Gravity.END, lista, excluir, teclas)
            return bloco to (mais to lista)
        }
        val (blocoCasa, casa) = equipa(Lado.CASA)
        val (blocoFora, fora) = equipa(Lado.FORA)
        golosCasa = casa.first
        exclusoesCasa = casa.second
        golosFora = fora.first
        exclusoesFora = fora.second
        comandos.addView(blocoCasa, no(Gravity.BOTTOM or Gravity.START))
        comandos.addView(blocoFora, no(Gravity.BOTTOM or Gravity.END))

        // Em baixo, ao centro: cronómetro
        botaoTempo = botao("▶ INICIAR", "tempo", VERDE) {
            jogo.alternar(SystemClock.elapsedRealtime())
            mudou()
        }
        botaoTempo.minWidth = dp(150)
        botaoTempo.minHeight = dp(52)
        val reiniciar = botao("↺", "reiniciar") {
            confirmar("Reiniciar o tempo?", "O cronómetro volta a 00:00. O resultado mantém-se.", "Reiniciar tempo") {
                jogo.reiniciarTempo()
                mudou()
            }
        }
        val olho = botao("👁", "olho") { alternarComandos() }
        // Numa só linha, para não tapar o marcador quando está em baixo
        val centro = linha(reiniciar, botaoTempo, olho)
        comandos.addView(centro, no(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))

        escondiveis.addAll(listOf(topo, blocoCasa, blocoFora, botaoTempo, reiniciar))

        aviso = TextView(this).apply {
            tag = "aviso"
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(12), dp(18), dp(12))
            pintar(this, 0xF20F172A.toInt())
            visibility = View.GONE
        }
        comandos.addView(aviso, no(Gravity.CENTER))
        return raiz
    }

    /** Esconde os botões para se ver a imagem toda; o 👁 volta a mostrá-los. */
    private fun alternarComandos() {
        comandosVisiveis = !comandosVisiveis
        for (v in escondiveis) v.visibility = if (comandosVisiveis) View.VISIBLE else View.INVISIBLE
        atualizar()
    }

    private fun confirmar(titulo: String, texto: String, sim: String, acao: () -> Unit) {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(titulo)
            .setMessage(texto)
            .setPositiveButton(sim) { _, _ -> acao() }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener { ecraInteiro() }
            .show()
    }

    private fun abrirOpcoes() {
        val contexto = android.view.ContextThemeWrapper(this, android.R.style.Theme_Material_Dialog_Alert)
        val conteudo = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        fun titulo(t: String) = TextView(contexto).apply {
            text = t
            setTextColor(AMARELO)
            setPadding(0, dp(12), 0, dp(4))
        }

        fun campos(rotulo: String, equipa: Equipa): Pair<EditText, () -> Int> {
            conteudo.addView(titulo(rotulo))
            val nome = EditText(contexto).apply {
                setText(equipa.nome)
                tag = "nome-$rotulo"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                filters = arrayOf(InputFilter.LengthFilter(Jogo.MAXIMO_NOME))
                setSingleLine()
            }
            conteudo.addView(nome)
            var cor = equipa.cor
            val amostras = LinearLayout(contexto)
            fun marcar() {
                for (i in CORES.indices) {
                    amostras.getChildAt(i).background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(CORES[i])
                        setStroke(dp(if (CORES[i] == cor) 4 else 1), if (CORES[i] == cor) AMARELO else Color.GRAY)
                    }
                }
            }
            for (c in CORES) {
                val amostra = View(contexto).apply {
                    setOnClickListener {
                        cor = c
                        marcar()
                    }
                }
                amostras.addView(amostra, margens(dp(32), dp(32)))
            }
            marcar()
            conteudo.addView(amostras)
            return nome to { cor }
        }
        val casa = campos("Equipa da casa", jogo.casa)
        val fora = campos("Equipa de fora", jogo.fora)

        conteudo.addView(titulo("Qualidade do vídeo"))
        val escolhas = RadioGroup(contexto).apply { orientation = RadioGroup.HORIZONTAL }
        val opcoesQualidade = listOf("720", "1080").map { q ->
            RadioButton(contexto).apply {
                id = View.generateViewId()
                text = "${q}p"
                tag = "qualidade-$q"
                isEnabled = !gravador.aGravar
                escolhas.addView(this)
                if (q == qualidade) escolhas.check(id)
            }
        }
        conteudo.addView(escolhas)
        plano?.let { atual ->
            conteudo.addView(TextView(contexto).apply {
                text = "Zoom: ${textoDeZoom(atual.min)} a ${textoDeZoom(atual.max)} (com dois dedos)"
                tag = "limites-zoom"
                setPadding(0, dp(6), 0, dp(4))
            })
            conteudo.addView(
                botao("Informação das câmaras", "info-camaras") { mostrarCamaras() },
                margens(WRAP_CONTENT, WRAP_CONTENT),
            )
        }

        conteudo.addView(titulo("Posição do marcador"))
        val posicao = Spinner(contexto).apply {
            adapter = ArrayAdapter(
                contexto,
                android.R.layout.simple_spinner_dropdown_item,
                Posicao.entries.map { it.titulo },
            )
            setSelection(jogo.posicao.ordinal)
        }
        conteudo.addView(posicao)

        var dialogo: AlertDialog? = null
        val novo = botao("Novo jogo (zerar resultado e tempo)", "novo-jogo", VERMELHO) {
            confirmar("Começar um novo jogo?", "O resultado, o tempo e as exclusões voltam a zero.", "Novo jogo") {
                jogo.novoJogo()
                mudou()
                dialogo?.dismiss()
            }
        }
        conteudo.addView(novo, margens(WRAP_CONTENT, WRAP_CONTENT))

        dialogo = AlertDialog.Builder(contexto)
            .setTitle("Opções")
            .setView(ScrollView(contexto).apply { addView(conteudo) })
            .setPositiveButton("Guardar") { _, _ ->
                fun aplicar(equipa: Equipa, c: Pair<EditText, () -> Int>) {
                    val nome = c.first.text.toString().trim()
                    if (nome.isNotEmpty()) {
                        if (nome != equipa.nome) equipa.logo = ""
                        equipa.nome = nome
                    }
                    equipa.cor = c.second()
                }
                aplicar(jogo.casa, casa)
                aplicar(jogo.fora, fora)
                jogo.posicao = Posicao.entries[posicao.selectedItemPosition]
                val nova = if (opcoesQualidade[1].isChecked) "1080" else "720"
                val mudouQualidade = nova != qualidade && !gravador.aGravar
                if (mudouQualidade) qualidade = nova
                mudou()
                if (mudouQualidade) fornecedor?.let { p ->
                    runCatching { associar(p) }
                        .onFailure { mostrarAviso("Não foi possível mudar a qualidade: ${it.message}") }
                }
            }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener { ecraInteiro() }
            .show()
    }
}
