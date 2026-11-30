package com.filipepimentel.andebolcast

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.webkit.WebViewAssetLoader

private const val ORIGEM = "https://appassets.androidplatform.net/assets/comando/"

/**
 * Comando por outro telemóvel. A ligação é a mesma da aplicação web (PeerJS): corre numa
 * página guardada dentro da aplicação, que troca mensagens com o resto do código.
 */
class ComandoRemoto(
    private val atividade: Activity,
    private val raiz: FrameLayout,
    private val aoPedido: (Pedido) -> Unit,
    private val aoMudar: () -> Unit,
    private val aoSair: () -> Unit,
) {
    private val principal = Handler(Looper.getMainLooper())
    private var anfitriao: WebView? = null
    private var consola: WebView? = null
    private var ultimo = ""

    /** Código que o outro telemóvel tem de escrever. */
    var codigo: String? = null
        private set
    var pronto = false
        private set
    var erro: String? = null
        private set
    var ligados = 0
        private set
    val emModoComando get() = consola != null

    fun descricao(): String = when {
        ligados > 0 -> "✅ $ligados telemóvel(eis) ligado(s) como comando"
        erro != null -> "Sem ligação ($erro). Verifique a Internet e volte a abrir esta janela."
        pronto -> "A aguardar ligação de outro telemóvel…"
        else -> "A ligar à Internet…"
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun novaPagina(): WebView {
        val carregador = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(atividade))
            .build()
        return WebView(atividade).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            setBackgroundColor(0xFF090D16.toInt())
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                    carregador.shouldInterceptRequest(request.url)

                // Só abre as páginas da própria aplicação
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            }
        }
    }

    /** Prepara este telemóvel para receber comandos. */
    @SuppressLint("JavascriptInterface")
    fun receber() {
        if (anfitriao != null && erro == null) return
        anfitriao?.let(::destruir)
        val novo = codigo ?: Protocolo.novoCodigo()
        codigo = novo
        pronto = false
        erro = null
        ligados = 0
        anfitriao = novaPagina().apply {
            tag = "ponte-anfitriao"
            addJavascriptInterface(PonteAnfitriao(), "Ponte")
            // Invisível, mas presente no ecrã para continuar a trabalhar
            raiz.addView(this, 0, FrameLayout.LayoutParams(1, 1))
            loadUrl("${ORIGEM}anfitriao.html?codigo=$novo")
        }
    }

    /** Envia o estado do jogo aos comandos ligados. */
    fun publicar(estado: String) {
        if (estado == ultimo) return
        ultimo = estado
        anfitriao?.evaluateJavascript("window.publicar && publicar($estado)", null)
    }

    /** Transforma este telemóvel no comando de outro. */
    @SuppressLint("JavascriptInterface")
    fun comandar(codigoDaCamara: String) {
        fechar()
        val limpo = codigoDaCamara.uppercase().filter { it.isLetterOrDigit() }
        consola = novaPagina().apply {
            tag = "consola-comando"
            addJavascriptInterface(PonteConsola(), "Ponte")
            fitsSystemWindows = true
            raiz.addView(this, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            loadUrl("${ORIGEM}comando.html?codigo=$limpo")
        }
    }

    fun fechar() {
        consola?.let(::destruir)
        consola = null
    }

    private fun destruir(pagina: WebView) {
        raiz.removeView(pagina)
        pagina.destroy()
    }

    fun terminar() {
        fechar()
        anfitriao?.let(::destruir)
        anfitriao = null
        pronto = false
        erro = null
        ligados = 0
        ultimo = ""
    }

    private inner class PonteAnfitriao {
        @JavascriptInterface
        fun estado(valor: String) {
            principal.post {
                if (valor == "pronto") {
                    pronto = true
                    erro = null
                    ultimo = "" // o estado volta a ser enviado já a seguir
                } else {
                    erro = valor
                }
                aoMudar()
            }
        }

        @JavascriptInterface
        fun ligacoes(numero: Int) {
            principal.post {
                ligados = numero
                aoMudar()
            }
        }

        @JavascriptInterface
        fun comando(texto: String) {
            principal.post { Protocolo.ler(texto)?.let(aoPedido) }
        }
    }

    private inner class PonteConsola {
        @JavascriptInterface
        fun sair() {
            principal.post { aoSair() }
        }
    }
}
