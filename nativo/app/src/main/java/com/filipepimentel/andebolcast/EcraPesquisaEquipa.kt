package com.filipepimentel.andebolcast

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Janela "Procurar equipa na web": escreve-se o nome, escolhe-se um resultado e a equipa fica preenchida. */
class EcraPesquisaEquipa(
    private val atividade: Activity,
    private val aEscolher: (nome: String, logo: String) -> Unit,
) {
    private val contexto = atividade.temaDeJanela()
    private val termo = contexto.campo("", "web-termo", 60, "Nome da equipa (ex.: ABC Braga)")
    private val estado = TextView(contexto).apply { tag = "web-estado"; setTextColor(0xFFFCD34D.toInt()) }
    private val resultados = LinearLayout(contexto).apply { orientation = LinearLayout.VERTICAL }
    private var janela: Dialog? = null
    private var pesquisa = 0

    fun mostrar() {
        val corpo = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(contexto.dp(14), contexto.dp(6), contexto.dp(14), contexto.dp(10))
            addView(termo)
            addView(contexto.botao("🔎 Procurar", "web-procurar", AZUL) { procurar() }, contexto.margens(MATCH_PARENT))
            addView(estado)
            addView(resultados)
        }
        val cabecalho = LinearLayout(contexto).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(contexto.dp(16), contexto.dp(8), contexto.dp(16), contexto.dp(4))
            addView(TextView(contexto).apply {
                text = "🔎 Procurar equipa na web"
                textSize = 18f
                setTextColor(Color.WHITE)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(contexto.botao("✕", "web-fechar") { janela?.dismiss() })
        }
        janela = Dialog(atividade, android.R.style.Theme_Material_NoActionBar).apply {
            setContentView(LinearLayout(contexto).apply {
                orientation = LinearLayout.VERTICAL
                fitsSystemWindows = true
                setBackgroundColor(0xFF090D16.toInt())
                addView(cabecalho)
                addView(ScrollView(contexto).apply { addView(corpo) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            })
            window?.setLayout(MATCH_PARENT, MATCH_PARENT)
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            show()
        }
    }

    private fun procurar() {
        val pedido = termo.text.toString().trim()
        if (pedido.isEmpty()) {
            estado.text = "Escreva o nome da equipa."
            return
        }
        val minha = ++pesquisa
        resultados.removeAllViews()
        estado.setTextColor(0xFFFCD34D.toInt())
        estado.text = "A procurar…"
        Thread {
            val lista = PesquisaEquipas.procurar(pedido)
            atividade.runOnUiThread {
                if (minha != pesquisa || janela?.isShowing != true) return@runOnUiThread
                if (lista.isEmpty()) {
                    estado.text = "Não encontrei nada. Verifique a ligação à internet ou experimente outro nome (por exemplo só o nome do clube)."
                    return@runOnUiThread
                }
                estado.text = "Toque na equipa certa:"
                lista.forEach { desenhar(it) }
            }
        }.start()
    }

    private fun desenhar(r: ResultadoEquipa) {
        val imagem = ImageView(contexto).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(Color.WHITE) }
        val linha = LinearLayout(contexto).apply {
            gravity = Gravity.CENTER_VERTICAL
            tag = "web-resultado"
            setPadding(contexto.dp(8), contexto.dp(8), contexto.dp(8), contexto.dp(8))
            pintar(0xFF1F2937.toInt(), 10)
            addView(imagem, contexto.margens(contexto.dp(56), contexto.dp(56)))
            addView(TextView(contexto).apply {
                text = r.titulo
                textSize = 16f
                setTextColor(Color.WHITE)
                setPadding(contexto.dp(12), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            setOnClickListener { escolher(r) }
        }
        resultados.addView(linha, contexto.margens(MATCH_PARENT).apply { topMargin = contexto.dp(6) })
        val minha = pesquisa
        Thread {
            val miniatura = PesquisaEquipas.miniatura(r.imagem)
            atividade.runOnUiThread { if (minha == pesquisa && miniatura != null) imagem.setImageBitmap(miniatura) }
        }.start()
    }

    private fun escolher(r: ResultadoEquipa) {
        estado.text = "A obter o logótipo…"
        Thread {
            val logo = PesquisaEquipas.descarregar(r.imagem)
            atividade.runOnUiThread {
                if (janela?.isShowing != true) return@runOnUiThread
                if (logo == null) {
                    estado.text = "Não foi possível obter o logótipo. Tente outro resultado."
                } else {
                    janela?.dismiss()
                    aEscolher(r.titulo, logo)
                }
            }
        }.start()
    }
}
