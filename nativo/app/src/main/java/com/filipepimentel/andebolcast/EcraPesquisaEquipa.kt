package com.filipepimentel.andebolcast

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Janela "Procurar equipa na web": mostra o Google Imagens para o nome escrito.
 * Mantém-se o dedo sobre o emblema certo para o escolher; o nome escrito passa a ser o nome da equipa.
 */
class EcraPesquisaEquipa(
    private val atividade: Activity,
    private val aEscolher: (nome: String, logo: String) -> Unit,
) {
    private val contexto = atividade.temaDeJanela()
    private val termo = contexto.campo("", "web-termo", Equipas.MAXIMO_NOME_COMPLETO, "Nome da equipa (ex.: ABC Braga)")
    private val estado = TextView(contexto).apply {
        tag = "web-estado"
        setTextColor(0xFFFCD34D.toInt())
        setPadding(contexto.dp(14), contexto.dp(2), contexto.dp(14), contexto.dp(2))
    }
    private var vista: WebView? = null
    private var janela: Dialog? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun mostrar() {
        val web = WebView(contexto).apply {
            tag = "web-vista"
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webViewClient = WebViewClient()
            setOnLongClickListener {
                val alvo = hitTestResult
                val imagem = alvo.extra
                if ((alvo.type == WebView.HitTestResult.IMAGE_TYPE || alvo.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) &&
                    !imagem.isNullOrEmpty()
                ) {
                    escolher(imagem)
                    true
                } else {
                    false
                }
            }
        }
        vista = web
        val barra = LinearLayout(contexto).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(termo, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(contexto.botao("🔎", "web-procurar", AZUL) { procurar() })
        }
        estado.setPadding(0, contexto.dp(2), 0, contexto.dp(2))
        estado.text = "Escreva o nome da equipa e procure. Depois mantenha o dedo carregado sobre o emblema certo."
        // Mesmas medidas e cores do menu de opções: 14 dp dos lados, caixas de cantos arredondados com 6 dp de margem
        fun caixa(vararg partes: android.view.View) = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(contexto.dp(14), contexto.dp(4), contexto.dp(14), contexto.dp(12))
            pintar(0xFF111827.toInt(), 16)
            partes.forEach { addView(it) }
        }
        val altura = (atividade.resources.displayMetrics.heightPixels * 0.6f).toInt()
        val caixaWeb = LinearLayout(contexto).apply {
            pintar(0xFF111827.toInt(), 16)
            clipToOutline = true
            setPadding(contexto.dp(2), contexto.dp(2), contexto.dp(2), contexto.dp(2))
            addView(web, LinearLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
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
        val margem = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(0, contexto.dp(6), 0, contexto.dp(6)) }
        val pagina = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(contexto.dp(14), contexto.dp(8), contexto.dp(14), contexto.dp(8))
            addView(caixa(barra, estado), margem)
            addView(caixaWeb, LinearLayout.LayoutParams(MATCH_PARENT, altura).apply { setMargins(0, contexto.dp(6), 0, contexto.dp(6)) })
        }
        janela = android.app.AlertDialog.Builder(contexto)
            .setView(LinearLayout(contexto).apply {
                orientation = LinearLayout.VERTICAL
                addView(cabecalho)
                addView(pagina)
            })
            .setOnDismissListener {
                web.stopLoading()
                web.destroy()
                vista = null
            }
            .create().apply {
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
        estado.setTextColor(0xFFFCD34D.toInt())
        estado.text = "Mantenha o dedo carregado sobre o emblema certo para o escolher."
        vista?.loadUrl("https://www.google.com/search?tbm=isch&q=" + Uri.encode("$pedido logo"))
    }

    private fun escolher(imagem: String) {
        val nome = termo.text.toString().trim()
        estado.setTextColor(0xFFFCD34D.toInt())
        estado.text = "A obter o logótipo…"
        Thread {
            val logo = PesquisaEquipas.descarregar(imagem)
            atividade.runOnUiThread {
                if (janela?.isShowing != true) return@runOnUiThread
                if (logo == null) {
                    estado.setTextColor(0xFFFCA5A5.toInt())
                    estado.text = "Não foi possível obter essa imagem. Tente outro emblema."
                } else {
                    janela?.dismiss()
                    aEscolher(nome, logo)
                }
            }
        }.start()
    }
}
