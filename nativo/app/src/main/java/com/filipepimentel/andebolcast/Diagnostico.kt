package com.filipepimentel.andebolcast

import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Guarda o que se passou antes de a aplicação fechar, para se poder ver ao abrir outra vez
 * (erros da aplicação, motivo que o Android deu para a fechar e os últimos passos da emissão).
 */
object Diagnostico {
    private const val PASSOS = "diagnostico.txt"
    private const val ERRO = "erro-anterior.txt"
    private val hora get() = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())

    fun instalar(contexto: Context) {
        val app = contexto.applicationContext
        val anterior = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { fio, erro ->
            runCatching {
                File(app.filesDir, ERRO).writeText("Erro em '${fio.name}' às $hora:\n" + erro.stackTraceToString().take(3500))
            }
            anterior?.uncaughtException(fio, erro)
        }
    }

    /** Acrescenta um passo ao ficheiro (fica só o fim, para não crescer sem parar). */
    @Synchronized
    fun registar(contexto: Context, texto: String) {
        runCatching {
            val f = File(contexto.applicationContext.filesDir, PASSOS)
            if (f.length() > 12_000) f.writeText(f.readLines().takeLast(60).joinToString("\n") + "\n")
            f.appendText("$hora $texto\n")
        }
    }

    /** Texto sobre o que correu mal da última vez, ou null se tudo correu bem. */
    fun relatorioAnterior(contexto: Context): String? {
        val app = contexto.applicationContext
        val partes = mutableListOf<String>()
        val erro = File(app.filesDir, ERRO)
        if (erro.exists()) {
            partes += erro.readText()
            erro.delete()
        }
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching {
                val prefs = app.getSharedPreferences("diagnostico", Context.MODE_PRIVATE)
                val visto = prefs.getLong("visto", 0L)
                val saidas = app.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 5)
                val ultima = saidas.firstOrNull { it.processName == app.packageName }
                if (ultima != null && ultima.timestamp > visto) {
                    prefs.edit().putLong("visto", ultima.timestamp).apply()
                    val motivo = when (ultima.reason) {
                        android.app.ApplicationExitInfo.REASON_CRASH -> "erro da aplicação"
                        android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "erro grave (nativo)"
                        android.app.ApplicationExitInfo.REASON_ANR -> "aplicação bloqueada (ANR)"
                        android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "pouca memória"
                        android.app.ApplicationExitInfo.REASON_SIGNALED -> "terminada pelo sistema"
                        android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "uso excessivo de recursos"
                        android.app.ApplicationExitInfo.REASON_USER_REQUESTED, android.app.ApplicationExitInfo.REASON_USER_STOPPED,
                        android.app.ApplicationExitInfo.REASON_EXIT_SELF, android.app.ApplicationExitInfo.REASON_DEPENDENCY_DIED,
                        android.app.ApplicationExitInfo.REASON_PACKAGE_UPDATED, android.app.ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> null
                        else -> "outro (${ultima.reason})"
                    }
                    if (motivo != null) partes += "Android: $motivo. ${ultima.description.orEmpty()}"
                }
            }
        }
        if (partes.isEmpty()) return null
        val passos = runCatching { File(app.filesDir, PASSOS).readLines().takeLast(25).joinToString("\n") }.getOrDefault("")
        val modelo = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
        return (partes.joinToString("\n\n") + "\n\nÚltimos passos:\n" + passos + "\n\n" + modelo).take(6000)
    }

    fun mostrar(contexto: Context, relatorio: String) {
        val texto = TextView(contexto).apply {
            text = relatorio
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(48, 24, 48, 24)
            setTextIsSelectable(true)
        }
        AlertDialog.Builder(contexto)
            .setTitle("A aplicação fechou da última vez")
            .setView(ScrollView(contexto).apply { addView(texto) })
            .setPositiveButton("Partilhar") { _, _ ->
                val envio = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, relatorio)
                }
                contexto.startActivity(Intent.createChooser(envio, "Enviar relatório"))
            }
            .setNegativeButton("Fechar", null)
            .show()
    }
}
