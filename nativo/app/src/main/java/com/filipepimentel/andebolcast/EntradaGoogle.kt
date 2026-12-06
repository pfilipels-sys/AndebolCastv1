package com.filipepimentel.andebolcast

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Janela que mostra o código para escrever em google.com/device e espera pela autorização. */
object EntradaGoogle {
    fun iniciar(atividade: Activity, conta: ContaYouTube, aoLigar: (ficha: String) -> Unit) {
        val cancelado = java.util.concurrent.atomic.AtomicBoolean(false)
        Thread({
            try {
                val c = conta.pedirCodigo()
                var janela: AlertDialog? = null
                atividade.runOnUiThread {
                    runCatching {
                        atividade.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("Código Google", c.codigo))
                    }
                    janela = AlertDialog.Builder(atividade, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle("Entrar com a conta Google")
                        .setMessage(
                            "1. Toque em «Abrir» (ou vá a google.com/device)\n" +
                                "2. Escreva este código (já está copiado):\n\n      ${c.codigo}\n\n" +
                                "3. Escolha a conta e aceite. Esta janela fecha sozinha.",
                        )
                        .setPositiveButton("Abrir", null)
                        .setNegativeButton("Cancelar") { _, _ -> cancelado.set(true) }
                        .setOnCancelListener { cancelado.set(true) }
                        .create()
                    janela!!.setCanceledOnTouchOutside(false)
                    janela!!.show()
                    janela!!.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        runCatching { atividade.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.endereco))) }
                    }
                }
                val ok = conta.esperarAutorizacao(c) { !cancelado.get() }
                atividade.runOnUiThread {
                    janela?.dismiss()
                    if (ok) {
                        aoLigar(conta.fichaDeRenovacao)
                        Toast.makeText(atividade, "Conta Google ligada", Toast.LENGTH_LONG).show()
                    } else if (!cancelado.get()) {
                        Toast.makeText(atividade, "O código expirou. Tente outra vez.", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Throwable) {
                atividade.runOnUiThread { Toast.makeText(atividade, e.message ?: "Não foi possível entrar", Toast.LENGTH_LONG).show() }
            }
        }, "entrada-google").apply { isDaemon = true }.start()
    }
}
