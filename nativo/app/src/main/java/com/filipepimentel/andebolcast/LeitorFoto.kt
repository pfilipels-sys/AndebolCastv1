package com.filipepimentel.andebolcast

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.util.Base64
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.ByteArrayOutputStream

/** Lê o texto de uma foto no próprio telemóvel (ML Kit, sem internet) e interpreta a lista de jogadores. */
object LeitorFoto {
    private const val LADO_DA_FOTO = 96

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
                val lista = LeitorLista.ler(palavras)
                aoTerminar(if (lista.jogadores.any { it.caixa != null }) comFotos(contexto, imagem, entrada, lista) else lista)
            }
            .addOnFailureListener { aoTerminar(null) }
            .addOnCompleteListener { reconhecedor.close() }
    }

    /** O nome e o logótipo lidos de uma imagem de equipa. */
    class EquipaImagem(val nome: String, val logo: String)

    /** [aoTerminar] recebe null se não foi possível abrir a imagem. É chamado na thread principal. */
    fun lerEquipa(contexto: Context, imagem: Uri, aoTerminar: (EquipaImagem?) -> Unit) {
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
                val lida = LeitorEquipa.ler(palavras, entrada.width, entrada.height)
                val recorte = lida.logo?.let { c ->
                    abrir(contexto, imagem, entrada.width, entrada.height)?.let { b -> logoRecortado(b, c).also { b.recycle() } }
                }
                // Sem sítio para o logótipo (por exemplo uma imagem que é só o emblema): usa a imagem inteira
                aoTerminar(EquipaImagem(lida.nome, recorte ?: Logotipos.importar(contexto, imagem).orEmpty()))
            }
            .addOnFailureListener { aoTerminar(null) }
            .addOnCompleteListener { reconhecedor.close() }
    }

    private fun logoRecortado(origem: Bitmap, c: Caixa): String? {
        val metade = c.lado / 2
        val zona = Rect(
            (c.cx - metade).toInt().coerceAtLeast(0), (c.cy - metade).toInt().coerceAtLeast(0),
            (c.cx + metade).toInt().coerceAtMost(origem.width), (c.cy + metade).toInt().coerceAtMost(origem.height),
        )
        if (zona.width() < 12 || zona.height() < 12) return null
        val lado = minOf(128, maxOf(zona.width(), zona.height()))
        val saida = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
        val tela = Canvas(saida)
        tela.drawColor(Color.WHITE)
        val k = minOf(lado.toFloat() / zona.width(), lado.toFloat() / zona.height())
        val w = (zona.width() * k).toInt()
        val h = (zona.height() * k).toInt()
        tela.drawBitmap(origem, zona, Rect((lado - w) / 2, (lado - h) / 2, (lado + w) / 2, (lado + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        val bytes = ByteArrayOutputStream()
        saida.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        saida.recycle()
        return "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    }

    /** Recorta a fotografia de cada jogador da própria imagem (capturas de ecrã com fotos ao lado dos nomes). */
    private fun comFotos(contexto: Context, imagem: Uri, entrada: InputImage, lista: ListaLida): ListaLida {
        val bitmap = abrir(contexto, imagem, entrada.width, entrada.height) ?: return lista
        try {
            return lista.copy(jogadores = lista.jogadores.map { j ->
                j.caixa?.let { j.copy(foto = recortar(bitmap, it)) } ?: j
            })
        } finally {
            bitmap.recycle()
        }
    }

    /** Só abre imagens do tamanho que a leitura viu, para as posições coincidirem. */
    private fun abrir(contexto: Context, imagem: Uri, largura: Int, altura: Int): Bitmap? = runCatching {
        if (largura.toLong() * altura > 20_000_000L) return null
        val bitmap = contexto.contentResolver.openInputStream(imagem)?.use { BitmapFactory.decodeStream(it) }
        bitmap?.takeIf { it.width == largura && it.height == altura }
    }.getOrNull()

    private fun recortar(origem: Bitmap, c: Caixa): String {
        val metade = c.lado / 2
        val zona = Rect(
            (c.cx - metade).toInt().coerceAtLeast(0), (c.cy - metade).toInt().coerceAtLeast(0),
            (c.cx + metade).toInt().coerceAtMost(origem.width), (c.cy + metade).toInt().coerceAtMost(origem.height),
        )
        if (zona.width() < 12 || zona.height() < 12) return ""
        return redonda(origem, zona)
    }

    /** Foto escolhida na galeria: recorta o quadrado central. Devolve null se a imagem não abrir. */
    fun miniatura(contexto: Context, imagem: Uri): String? = runCatching {
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contexto.contentResolver.openInputStream(imagem)?.use { BitmapFactory.decodeStream(it, null, limites) }
        val opcoes = BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(limites.outWidth, limites.outHeight) / 1000) }
        val bitmap = contexto.contentResolver.openInputStream(imagem)?.use { BitmapFactory.decodeStream(it, null, opcoes) }
            ?: return null
        val lado = minOf(bitmap.width, bitmap.height)
        val zona = Rect((bitmap.width - lado) / 2, (bitmap.height - lado) / 2, (bitmap.width + lado) / 2, (bitmap.height + lado) / 2)
        redonda(bitmap, zona).also { bitmap.recycle() }
    }.getOrNull()

    /** Quadrado pequeno com a zona dentro de um círculo, em JPEG (fora do círculo fica branco). */
    private fun redonda(origem: Bitmap, zona: Rect): String {
        val saida = Bitmap.createBitmap(LADO_DA_FOTO, LADO_DA_FOTO, Bitmap.Config.ARGB_8888)
        val tela = Canvas(saida)
        tela.drawColor(Color.WHITE)
        tela.clipPath(Path().apply { addCircle(LADO_DA_FOTO / 2f, LADO_DA_FOTO / 2f, LADO_DA_FOTO / 2f, Path.Direction.CW) })
        tela.drawBitmap(origem, zona, Rect(0, 0, LADO_DA_FOTO, LADO_DA_FOTO), Paint(Paint.FILTER_BITMAP_FLAG))
        val bytes = ByteArrayOutputStream()
        saida.compress(Bitmap.CompressFormat.JPEG, 82, bytes)
        saida.recycle()
        return "data:image/jpeg;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    }

    /** Converte "data:image/…;base64,…" numa imagem, ou null. */
    fun abrirFoto(foto: String): Bitmap? = runCatching {
        val bytes = Base64.decode(foto.substringAfter(","), Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}
