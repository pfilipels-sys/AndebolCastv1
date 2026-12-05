package com.filipepimentel.andebolcast

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/** Janela "Controlo por outro telemóvel". */
class EcraComando(
    private val atividade: Activity,
    private val comando: ComandoRemoto,
    private val aoLigar: (String) -> Unit,
    private val aoFechar: () -> Unit,
) {
    private var estado: TextView? = null

    fun atualizar() {
        estado?.text = comando.descricao()
    }

    private fun qr(texto: String): Bitmap {
        val lado = 320
        val pontos = QRCodeWriter().encode(texto, BarcodeFormat.QR_CODE, lado, lado, mapOf(EncodeHintType.MARGIN to 2))
        val cores = IntArray(lado * lado) { i -> if (pontos.get(i % lado, i / lado)) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(cores, lado, lado, Bitmap.Config.ARGB_8888)
    }

    fun mostrar() {
        val contexto = atividade.temaDeJanela()
        val conteudo = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(contexto.dp(14), contexto.dp(8), contexto.dp(14), contexto.dp(8))
        }
        val camara = contexto.caixaDeJanela()
        camara.addView(contexto.titulo("Este telemóvel é a CÂMARA"))
        val codigo = comando.codigo.orEmpty()
        camara.addView(TextView(contexto).apply {
            text = codigo
            tag = "codigo-camara"
            textSize = 34f
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.2f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        })
        camara.addView(TextView(contexto).apply {
            text = "No outro telemóvel, abra a AndebolCast, toque em 📱 e escreva este código. " +
                "Sem a aplicação, leia o QR Code para abrir o comando na Internet."
        })
        camara.addView(
            ImageView(contexto).apply {
                setImageBitmap(qr("https://andebolcast.netlify.app/?remote=$codigo"))
            },
            LinearLayout.LayoutParams(contexto.dp(160), contexto.dp(160)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = contexto.dp(8)
            },
        )
        estado = TextView(contexto).apply {
            tag = "estado-comando"
            gravity = Gravity.CENTER
            setTextColor(0xFF6EE7B7.toInt())
            camara.addView(this)
        }
        atualizar()
        conteudo.acrescentarCaixa(camara)
        val outroTelemovel = contexto.caixaDeJanela()

        outroTelemovel.addView(contexto.titulo("Este telemóvel vai ser o COMANDO"))
        val outro = contexto.campo("", "codigo-ligar", 6, "Código de 6 letras")
        outroTelemovel.addView(outro)
        var janela: AlertDialog? = null
        outroTelemovel.addView(
            contexto.botao("Ligar", "ligar-comando", AZUL) {
                val escrito = outro.text.toString().trim()
                if (escrito.length >= 4) {
                    janela?.dismiss()
                    aoLigar(escrito)
                }
            },
            contexto.margens(),
        )
        conteudo.acrescentarCaixa(outroTelemovel)
        janela = AlertDialog.Builder(contexto)
            .setTitle("📱 Controlo por outro telemóvel")
            .setView(ScrollView(contexto).apply { addView(conteudo) })
            .setNegativeButton("Fechar", null)
            .setOnDismissListener {
                estado = null
                aoFechar()
            }
            .show()
    }
}
