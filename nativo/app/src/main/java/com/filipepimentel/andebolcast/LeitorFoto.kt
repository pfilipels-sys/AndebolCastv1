package com.filipepimentel.andebolcast

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** Lê o texto de uma foto no próprio telemóvel (ML Kit, sem internet) e interpreta a lista de jogadores. */
object LeitorFoto {
    /** [aoTerminar] recebe null se não foi possível ler a imagem. É chamado na thread principal. */
    fun ler(contexto: Context, imagem: Uri, aoTerminar: (ListaLida?) -> Unit) {
        val entrada = runCatching { InputImage.fromFilePath(contexto, imagem) }.getOrNull()
        if (entrada == null) {
            aoTerminar(null)
            return
        }
        val reconhecedor = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        reconhecedor.process(entrada)
            .addOnSuccessListener { texto ->
                val palavras = texto.textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull { e ->
                    val cantos = e.cornerPoints
                    if (cantos == null || cantos.size < 4) null
                    else PalavraLida(e.text, cantos.flatMap { listOf(it.x, it.y) })
                }
                aoTerminar(LeitorLista.ler(palavras))
            }
            .addOnFailureListener { aoTerminar(null) }
            .addOnCompleteListener { reconhecedor.close() }
    }
}
