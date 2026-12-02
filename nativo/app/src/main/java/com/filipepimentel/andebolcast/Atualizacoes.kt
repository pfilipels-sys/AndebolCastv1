package com.filipepimentel.andebolcast

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/** Vai ver ao GitHub se há uma versão nativa mais recente do que a instalada. */
object Atualizacoes {
    private const val REPOSITORIO = "pfilipels-sys/AndebolCastv1"
    private const val PREFIXO = "nativo-"

    class Nova(val numero: Int, val link: String)

    /** Devolve a versão mais recente se for maior que [instalada]; null se não houver ou sem internet. */
    fun procurar(instalada: Long): Nova? = runCatching {
        val ligacao = URL("https://api.github.com/repos/$REPOSITORIO/releases?per_page=30").openConnection() as HttpURLConnection
        ligacao.connectTimeout = 6_000
        ligacao.readTimeout = 6_000
        ligacao.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (ligacao.responseCode != 200) return@runCatching null
            val lista = JSONArray(ligacao.inputStream.bufferedReader().use { it.readText() })
            var melhor = 0
            for (i in 0 until lista.length()) {
                val o = lista.getJSONObject(i)
                if (o.optBoolean("draft") || o.optBoolean("prerelease")) continue
                val n = o.optString("tag_name").removePrefix(PREFIXO).toIntOrNull() ?: continue
                if (o.optString("tag_name").startsWith(PREFIXO) && n > melhor) melhor = n
            }
            if (melhor > instalada) Nova(melhor, "https://github.com/$REPOSITORIO/releases/download/$PREFIXO$melhor/AndebolCast-Nativo.apk") else null
        } finally {
            ligacao.disconnect()
        }
    }.getOrNull()

    fun versaoInstalada(contexto: Context): Long = runCatching {
        contexto.packageManager.getPackageInfo(contexto.packageName, 0).longVersionCode
    }.getOrDefault(0L)

    /** Em segundo plano: se houver versão nova (e ainda não tiver sido dispensada), pergunta se quer descarregar. */
    fun avisar(atividade: Activity, executar: (Runnable) -> Unit) {
        val preferencias = atividade.getSharedPreferences("atualizacoes", Context.MODE_PRIVATE)
        executar(Runnable {
            val nova = procurar(versaoInstalada(atividade)) ?: return@Runnable
            if (preferencias.getInt("dispensada", 0) >= nova.numero) return@Runnable
            atividade.runOnUiThread {
                if (atividade.isFinishing || atividade.isDestroyed) return@runOnUiThread
                AlertDialog.Builder(atividade, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Há uma versão nova")
                    .setMessage("Está disponível a versão ${nova.numero} do AndebolCast. Quer descarregá-la?")
                    .setPositiveButton("Descarregar") { _, _ ->
                        runCatching { atividade.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(nova.link))) }
                    }
                    .setNegativeButton("Agora não", null)
                    .setNeutralButton("Ignorar esta") { _, _ -> preferencias.edit().putInt("dispensada", nova.numero).apply() }
                    .show()
            }
        })
    }
}
