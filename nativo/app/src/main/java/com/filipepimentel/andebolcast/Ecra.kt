package com.filipepimentel.andebolcast

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.camera.view.PreviewView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** 70% da opacidade normal (de 0 a 255). */
/** Transparência por defeito do fundo dos botões, em %. */
const val TRANSPARENCIA_DOS_BOTOES = 70

/** O que os botões do ecrã principal pedem à aplicação. */
interface Acoes {
    fun gravar()
    fun som()
    fun parte()
    fun opcoes()
    fun equipas()
    fun comando()
    fun destaque()
    fun verDestaques()
    fun zoom()
    fun golo(lado: Lado, diferenca: Int)
    fun excluir(lado: Lado)
    fun anularExclusao(lado: Lado, indice: Int)
    fun tempo()
    fun reiniciarTempo()
    fun mostrarOuEsconder()
}

/** O ecrã principal, ao baixo ([deitado]) ou ao alto. */
class Ecra(private val contexto: Context, val deitado: Boolean, private val acoes: Acoes) {
    val raiz = FrameLayout(contexto).apply { setBackgroundColor(Color.BLACK) }
    val imagem = PreviewView(contexto).apply { scaleType = PreviewView.ScaleType.FIT_CENTER }
    private val comandos = FrameLayout(contexto)
    private val escondiveis = mutableListOf<View>()

    val botaoGravar = contexto.botaoRedondo("REC", "gravar", VERMELHO) { acoes.gravar() }.apply { textSize = 13f }
    val botaoSom = contexto.botao("🎤", "som") { acoes.som() }
    val botaoComando = contexto.botao("📱", "comando") { acoes.comando() }
    private val botaoEquipas = contexto.botao("👥", "equipas") { acoes.equipas() }
    private val botaoOpcoes = contexto.botao("⚙", "opcoes") { acoes.opcoes() }
    val textoZoom = contexto.botao("", "zoom") { acoes.zoom() }.apply { setTextColor(AMARELO) }
    val botaoParte = contexto.botao("", "parte") { acoes.parte() }
    val botaoDestaque = contexto.botao("⭐ DESTAQUE", "destaque", AMARELO) { acoes.destaque() }
    val botaoDestaques = contexto.botao("", "destaques") { acoes.verDestaques() }
    val botaoTempo = contexto.botaoRedondo("▶", "tempo", VERDE) { acoes.tempo() }.apply { textSize = 24f }

    lateinit var golosCasa: TextView
        private set
    lateinit var golosFora: TextView
        private set
    private lateinit var exclusoesCasa: LinearLayout
    private lateinit var exclusoesFora: LinearLayout

    val textoAviso = TextView(contexto).apply {
        tag = "aviso"
        setTextColor(Color.WHITE)
        textSize = 15f
        gravity = Gravity.CENTER
    }
    /** "● DIRETO" enquanto emite para o YouTube. */
    val indicadorDireto = TextView(contexto).apply {
        tag = "direto"
        setTextColor(Color.WHITE)
        textSize = 12f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        setPadding(contexto.dp(10), contexto.dp(4), contexto.dp(10), contexto.dp(4))
        pintar(0xFFDC2626.toInt(), 12)
        visibility = View.GONE
    }
    val botaoVer = contexto.botao("▶ Ver", "ver-video", AZUL) {}
    val botaoPartilhar = contexto.botao("📤 Partilhar", "partilhar-video", AZUL) {}
    val accoesDoAviso: LinearLayout = contexto.linha(
        botaoVer, botaoPartilhar, contexto.botao("Fechar", "fechar-aviso") { aviso.visibility = View.GONE },
    )
    val aviso: LinearLayout = contexto.coluna(Gravity.CENTER_HORIZONTAL, textoAviso, accoesDoAviso).apply {
        setPadding(contexto.dp(18), contexto.dp(12), contexto.dp(18), contexto.dp(12))
        pintar(0xF20F172A.toInt())
        visibility = View.GONE
    }

    init {
        raiz.addView(imagem, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        raiz.addView(comandos, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // Afasta os botões do recorte da câmara frontal
        ViewCompat.setOnApplyWindowInsetsListener(comandos) { v, insets ->
            val m = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.setPadding(m.left, m.top, m.right, m.bottom)
            insets
        }

        val blocoCasa = equipa(Lado.CASA)
        val blocoFora = equipa(Lado.FORA)
        val reiniciar = contexto.botao("↺", "reiniciar") { acoes.reiniciarTempo() }
        val olho = contexto.botao("👁", "olho") { acoes.mostrarOuEsconder() }
        // Em baixo, ao centro, só gravar e tempo
        val centro = contexto.linha(botaoGravar, botaoTempo)

        // Em cima: ferramentas à esquerda, jogo à direita (o 👁 fica sempre visível para voltar a mostrar tudo)
        val ferramentas = contexto.linha(botaoComando, botaoEquipas, botaoOpcoes, botaoSom, textoZoom)
        val jogoCima = contexto.linha(botaoParte, botaoDestaques, botaoDestaque, reiniciar, olho)
        if (deitado) {
            comandos.addView(ferramentas, no(Gravity.TOP or Gravity.START))
            comandos.addView(jogoCima, no(Gravity.TOP or Gravity.END))
        } else {
            // Ao alto não cabem lado a lado: duas filas, alinhadas à direita
            comandos.addView(contexto.coluna(Gravity.END, ferramentas, jogoCima), no(Gravity.TOP or Gravity.END))
        }

        if (deitado) {
            comandos.addView(blocoCasa, no(Gravity.BOTTOM or Gravity.START))
            comandos.addView(blocoFora, no(Gravity.BOTTOM or Gravity.END))
            comandos.addView(centro, no(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        } else {
            val lados = FrameLayout(contexto)
            lados.addView(blocoCasa, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.START))
            lados.addView(blocoFora, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.END))
            val baixo = LinearLayout(contexto).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(centro, contexto.margens())
                addView(lados, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            }
            comandos.addView(
                baixo,
                FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM).apply {
                    setMargins(contexto.dp(8), 0, contexto.dp(8), contexto.dp(8))
                },
            )
        }
        escondiveis.addAll(listOf(ferramentas, botaoParte, botaoDestaques, botaoDestaque, reiniciar, blocoCasa, blocoFora, botaoGravar, botaoTempo))
        raiz.addView(
            indicadorDireto,
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                setMargins(0, 0, 0, contexto.dp(84))
            },
        )
        raiz.addView(
            aviso,
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER).apply {
                setMargins(contexto.dp(16), contexto.dp(16), contexto.dp(16), contexto.dp(16))
            },
        )
    }

    private fun no(local: Int) = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, local).apply {
        val m = contexto.dp(8)
        setMargins(m, m, m, m)
    }

    /** Golos e exclusões de uma equipa. */
    private fun equipa(lado: Lado): View {
        val nome = lado.name.lowercase()
        val casa = lado == Lado.CASA
        val lista = LinearLayout(contexto).apply { orientation = LinearLayout.VERTICAL }
        val excluir = contexto.botao("⏱ +2 MIN", "excluir-$nome", AMARELO) { acoes.excluir(lado) }
        val mais = contexto.botao("+1", "mais-$nome") { acoes.golo(lado, 1) }.apply {
            minWidth = contexto.dp(110)
            minHeight = contexto.dp(64)
        }
        val menos = contexto.botao("-1", "menos-$nome") { acoes.golo(lado, -1) }.apply {
            minHeight = contexto.dp(64)
        }
        val teclas = if (casa) contexto.linha(mais, menos) else contexto.linha(menos, mais)
        if (casa) {
            golosCasa = mais
            exclusoesCasa = lista
        } else {
            golosFora = mais
            exclusoesFora = lista
        }
        return contexto.coluna(if (casa) Gravity.START else Gravity.END, lista, excluir, teclas)
    }

    fun mostrarExclusoes(lado: Lado, segundos: List<Int>) {
        val caixa = if (lado == Lado.CASA) exclusoesCasa else exclusoesFora
        while (caixa.childCount > segundos.size) caixa.removeViewAt(caixa.childCount - 1)
        while (caixa.childCount < segundos.size) {
            val indice = caixa.childCount
            val ficha = contexto.botao("", "exclusao-${lado.name.lowercase()}-$indice", AMARELO) {
                acoes.anularExclusao(lado, indice)
            }
            ficha.minHeight = contexto.dp(30)
            ficha.textSize = 12f
            caixa.addView(ficha, contexto.margens())
        }
        segundos.forEachIndexed { i, s ->
            (caixa.getChildAt(i) as TextView).text = "2' ${Jogo.formatar(s)}  ✕"
        }
    }

    /**
     * Deixa o fundo dos botões com 70% de transparência, para se ver o jogo por trás; o texto
     * fica como está. Chama-se depois de os pintar, porque pintar cria um fundo novo.
     */
    fun suavizar(transparencia: Int, vista: View = comandos) {
        vista.background?.alpha = ((100 - transparencia.coerceIn(0, 100)) * 255 / 100.0).toInt()
        if (vista is ViewGroup) for (i in 0 until vista.childCount) suavizar(transparencia, vista.getChildAt(i))
    }

    private var comandosVisiveis = true
    private var apresentando = false

    /** Esconde os botões para se ver a imagem toda; o 👁 volta a mostrá-los. */
    fun mostrarComandos(visiveis: Boolean) {
        comandosVisiveis = visiveis
        aplicarVisibilidade()
    }

    /** Enquanto os jogadores são apresentados ficam só os botões de gravar e iniciar. */
    fun apresentar(sim: Boolean) {
        if (apresentando == sim) return
        apresentando = sim
        aplicarVisibilidade()
    }

    private fun aplicarVisibilidade() {
        for (v in escondiveis) {
            val essencial = v === botaoGravar || v === botaoTempo
            v.visibility = if (comandosVisiveis && (essencial || !apresentando)) View.VISIBLE else View.INVISIBLE
        }
    }
}
