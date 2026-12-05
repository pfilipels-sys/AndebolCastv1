package com.filipepimentel.andebolcast

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** Cores e peças de ecrã usadas em toda a aplicação. */

const val ESCURO = 0xCC0F172A.toInt()
const val VERMELHO = 0xFFDC2626.toInt()
const val VERDE = 0xFF16A34A.toInt()
const val LARANJA = 0xFFD97706.toInt()
const val AMARELO = 0xFFFACC15.toInt()
const val AZUL = 0xFF1D4ED8.toInt()

val CORES = listOf(
    0xFF1D4ED8.toInt(), 0xFFDC2626.toInt(), 0xFF16A34A.toInt(), 0xFFFACC15.toInt(),
    0xFFEA580C.toInt(), 0xFF7C3AED.toInt(), 0xFF38BDF8.toInt(), 0xFF000000.toInt(),
    0xFFFFFFFF.toInt(),
)

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

fun View.pintar(cor: Int, raio: Int = 10) {
    background = GradientDrawable().apply {
        setColor(cor)
        cornerRadius = context.dp(raio).toFloat()
        setStroke(context.dp(1), 0x40FFFFFF)
    }
}

/** Fundo redondo (círculo), para os botões de gravar e iniciar. */
fun View.pintarRedondo(cor: Int) {
    background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(cor)
        setStroke(context.dp(1), 0x40FFFFFF)
    }
}

/** Botão redondo de 56 dp, com o texto (ou símbolo) ao centro. */
fun Context.botaoRedondo(texto: String, marca: String, cor: Int, acao: () -> Unit) =
    botao(texto, marca, cor, acao).apply {
        minWidth = dp(56)
        minHeight = dp(56)
        width = dp(56)
        height = dp(56)
        setPadding(0, 0, 0, 0)
        includeFontPadding = false
        pintarRedondo(cor)
    }

fun corDoTexto(fundo: Int): Int {
    val luz = 0.299 * Color.red(fundo) + 0.587 * Color.green(fundo) + 0.114 * Color.blue(fundo)
    return if (luz > 160) Color.BLACK else Color.WHITE
}

fun Context.botao(texto: String, marca: String, cor: Int = ESCURO, acao: () -> Unit) =
    TextView(this).apply {
        text = texto
        tag = marca
        setTextColor(corDoTexto(cor or 0xFF000000.toInt()))
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        minWidth = dp(44)
        minHeight = dp(44)
        setPadding(dp(12), dp(4), dp(12), dp(4))
        pintar(cor)
        isClickable = true
        isFocusable = true
        setOnClickListener { acao() }
    }

fun Context.margens(w: Int = WRAP_CONTENT, h: Int = WRAP_CONTENT) =
    LinearLayout.LayoutParams(w, h).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }

fun Context.linha(vararg filhos: View) = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    for (f in filhos) addView(f, margens())
}

fun Context.coluna(alinhamento: Int, vararg filhos: View) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    gravity = alinhamento
    for (f in filhos) addView(f, margens())
}

/** Aspeto das janelas de opções. */
fun Context.temaDeJanela() = ContextThemeWrapper(this, android.R.style.Theme_Material_Dialog_Alert)

/** Cor de fundo das janelas de opções (a do tema), para outras janelas ficarem iguais. */
fun Context.fundoDeJanela(): Int {
    val v = android.util.TypedValue()
    return if (theme.resolveAttribute(android.R.attr.colorBackgroundFloating, v, true) && v.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT && v.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) v.data else 0xFF303030.toInt()
}

fun Context.titulo(texto: String) = TextView(this).apply {
    text = texto
    setTextColor(AMARELO)
    setPadding(0, dp(12), 0, dp(4))
}

fun Context.campo(valor: String, marca: String, maximo: Int, dica: String = "") = EditText(this).apply {
    setText(valor)
    hint = dica
    tag = marca
    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
    imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
    filters = arrayOf(android.text.InputFilter.LengthFilter(maximo))
    setSingleLine()
}

fun Activity.confirmar(titulo: String, texto: String, sim: String, aoFechar: () -> Unit, acao: () -> Unit) {
    AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
        .setTitle(titulo)
        .setMessage(texto)
        .setPositiveButton(sim) { _, _ -> acao() }
        .setNegativeButton("Cancelar", null)
        .setOnDismissListener { aoFechar() }
        .show()
}

/** Escolha de cor: amostras redondas e, se [comCodigo], um campo "#RRGGBB". */
class EscolhaDeCor(contexto: Context, inicial: Int, comCodigo: Boolean = false) {
    var cor = inicial
        private set
    val vista = LinearLayout(contexto).apply { orientation = LinearLayout.VERTICAL }
    private val amostras = LinearLayout(contexto)
    private val codigo: EditText? = if (comCodigo) {
        contexto.campo("", "cor-codigo", 7, "Outra cor: #RRGGBB")
    } else {
        null
    }
    private var cores = if (inicial in CORES) CORES else listOf(inicial) + CORES

    init {
        vista.addView(HorizontalScrollView(contexto).apply { addView(amostras) })
        desenhar()
        codigo?.let { c ->
            vista.addView(c)
            c.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    Equipas.corDeTexto(s.toString().trim())?.let { escolher(it) }
                }
            })
        }
    }

    fun escolher(nova: Int) {
        cor = nova
        if (nova !in cores) cores = listOf(nova) + CORES
        desenhar()
    }

    private fun desenhar() {
        val contexto = vista.context
        amostras.removeAllViews()
        for (c in cores) {
            val amostra = View(contexto).apply {
                tag = "cor-" + Equipas.corParaTexto(c)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                    setStroke(contexto.dp(if (c == cor) 4 else 1), if (c == cor) AMARELO else Color.GRAY)
                }
                setOnClickListener { escolher(c) }
            }
            amostras.addView(amostra, contexto.margens(contexto.dp(32), contexto.dp(32)))
        }
    }
}

/** Caixa de cantos arredondados, igual às do menu de opções. */
fun Context.caixaDeJanela(vararg filhos: android.view.View) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(14), dp(4), dp(14), dp(12))
    pintar(0xFF111827.toInt(), 16)
    for (f in filhos) addView(f)
}

/** Acrescenta uma caixa (ver [caixaDeJanela]) à página de uma janela, com a mesma margem das opções. */
fun LinearLayout.acrescentarCaixa(caixa: android.view.View) {
    addView(
        caixa,
        LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(0, context.dp(6), 0, context.dp(6)) },
    )
}
