package com.filipepimentel.andebolcast

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.text.InputFilter
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import java.security.MessageDigest

/**
 * Funções gratuitas e funções Pro (destaques, jogadores e apresentação, comando remoto, 1080p e zoom).
 *
 * ATENÇÃO: por agora a Pro desbloqueia-se com um código de ativação verificado no próprio telemóvel.
 * Como o código-fonte é público, isto só afasta a utilização casual: não impede quem compile a sua
 * própria versão. A proteção a sério vem com o pagamento (Google Play), que substitui [ativar].
 */
object Licenca {
    private var dados: SharedPreferences? = null

    fun iniciar(contexto: Context) {
        dados = contexto.getSharedPreferences("licenca", Context.MODE_PRIVATE)
    }

    val pro: Boolean get() = dados?.getBoolean("pro", false) == true

    private fun resumo(base: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest("andebolcast-pro:$base".toByteArray())
        return bytes.take(2).joinToString("") { "%02X".format(it) }
    }

    /** Um código tem a forma XXXX-YYYY, em que YYYY é calculado a partir de XXXX. */
    fun gerar(base: String): String = base.uppercase().let { "$it-${resumo(it)}" }

    fun valido(codigo: String): Boolean {
        val c = codigo.trim().uppercase()
        if (!Regex("^[A-Z0-9]{4}-[0-9A-F]{4}$").matches(c)) return false
        return c.substring(5) == resumo(c.substring(0, 4))
    }

    fun ativar(codigo: String): Boolean {
        if (!valido(codigo)) return false
        dados?.edit()?.putBoolean("pro", true)?.apply()
        return true
    }

    fun desativar() {
        dados?.edit()?.putBoolean("pro", false)?.apply()
    }

    /** Janela "Função Pro": explica o que falta e deixa introduzir o código. */
    fun pedir(atividade: Activity, funcao: String, aoFechar: () -> Unit = {}, aoAtivar: () -> Unit = {}) {
        val campo = EditText(atividade).apply {
            hint = "Código de ativação"
            tag = "pro-codigo"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            filters = arrayOf(InputFilter.LengthFilter(9))
            setSingleLine()
        }
        val dialogo = AlertDialog.Builder(atividade, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("🔒 Função Pro")
            .setMessage("$funcao faz parte da versão Pro. Introduza o código de ativação.")
            .setView(campo)
            .setPositiveButton("Ativar", null)
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener { aoFechar() }
            .create()
        dialogo.show()
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (ativar(campo.text.toString())) {
                Toast.makeText(atividade, "Versão Pro ativada", Toast.LENGTH_LONG).show()
                dialogo.dismiss()
                aoAtivar()
            } else {
                campo.error = "Código inválido"
            }
        }
    }
}
