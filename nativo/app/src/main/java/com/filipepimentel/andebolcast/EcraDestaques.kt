package com.filipepimentel.andebolcast

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/** Janela com os destaques guardados. */
class EcraDestaques(
    private val atividade: Activity,
    private val destaques: Destaques,
    private val porCriar: Int,
    private val ver: (Destaque) -> Unit,
    private val partilhar: (Destaque) -> Unit,
    private val aoApagar: () -> Unit,
    private val aoFechar: () -> Unit,
) {
    private val contexto = atividade.temaDeJanela()
    private val conteudo = LinearLayout(contexto).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(contexto.dp(14), contexto.dp(8), contexto.dp(14), contexto.dp(8))
    }

    fun mostrar() {
        desenhar()
        AlertDialog.Builder(contexto)
            .setTitle("⭐ Destaques")
            .setView(ScrollView(contexto).apply { addView(conteudo) })
            .setNegativeButton("Fechar", null)
            .setOnDismissListener { aoFechar() }
            .show()
    }

    private fun desenhar() {
        conteudo.removeAllViews()
        if (porCriar > 0) {
            conteudo.acrescentarCaixa(contexto.caixaDeJanela(contexto.titulo("$porCriar destaque(s) ficam prontos quando parar a gravação.")))
        }
        val lista = destaques.listar()
        if (lista.isEmpty() && porCriar == 0) {
            conteudo.acrescentarCaixa(contexto.caixaDeJanela(TextView(contexto).apply { text = "Ainda não há destaques."; setPadding(0, contexto.dp(12), 0, contexto.dp(4)) }))
        }
        lista.forEachIndexed { i, d ->
            val nome = TextView(contexto).apply {
                text = "${d.nome}\n${String.format(Locale.US, "%.1f", d.bytes / 1048576.0)} MB"
                setTextColor(Color.WHITE)
            }
            val botoes = contexto.linha(
                contexto.botao("▶ Ver", "ver-destaque-$i") { ver(d) },
                contexto.botao("📤 Partilhar", "partilhar-destaque-$i") { partilhar(d) },
                contexto.botao("🗑", "apagar-destaque-$i") {
                    atividade.confirmar("Apagar destaque?", d.nome, "Apagar", {}) {
                        destaques.apagar(d)
                        desenhar()
                        aoApagar()
                    }
                },
            )
            conteudo.acrescentarCaixa(contexto.caixaDeJanela(nome.apply { setPadding(0, contexto.dp(10), 0, contexto.dp(4)) }, botoes))
        }
    }
}
