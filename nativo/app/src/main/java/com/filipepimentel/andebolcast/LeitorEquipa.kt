package com.filipepimentel.andebolcast

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** O que se leu de uma imagem de equipa: o nome e onde está o logótipo (null se não se encontrou). */
class EquipaLida(val nome: String, val logo: Caixa?)

/**
 * Interpreta o texto de uma foto ou captura de ecrã de uma equipa (cabeçalho com logótipo e nome):
 * o nome é o texto mais alto da parte de cima; o logótipo é o quadrado ao lado (à esquerda) ou por cima.
 */
object LeitorEquipa {
    private val IGNORADAS = setOf(
        "jogadores", "jogadoras", "equipa", "equipas", "classificação", "classificacao", "resultados", "jogos",
        "calendário", "calendario", "plantel", "clubes", "clube", "início", "inicio", "menu", "voltar", "épocas",
        "epocas", "competições", "competicoes", "federação", "federacao", "andebol", "seguir", "informação",
    )

    private class Caixa4(val texto: String, val x0: Double, val x1: Double, val y0: Double, val y1: Double) {
        val h get() = y1 - y0
        val cy get() = (y0 + y1) / 2
    }

    private class Segmento(val palavras: MutableList<Caixa4>) {
        val x0 get() = palavras.minOf { it.x0 }
        val x1 get() = palavras.maxOf { it.x1 }
        val y0 get() = palavras.minOf { it.y0 }
        val y1 get() = palavras.maxOf { it.y1 }
        val h get() = palavras.map { it.h }.sorted()[palavras.size / 2]
        val cy get() = (y0 + y1) / 2
        val texto get() = palavras.joinToString(" ") { it.texto }
    }

    private fun letras(t: String) = t.count { it.isLetter() }

    fun ler(palavras: List<PalavraLida>, largura: Int, altura: Int): EquipaLida {
        val caixas = palavras.mapNotNull { p ->
            if (p.pontos.size < 8) return@mapNotNull null
            val xs = (0 until 4).map { p.pontos[it * 2].toDouble() }
            val ys = (0 until 4).map { p.pontos[it * 2 + 1].toDouble() }
            val c = Caixa4(p.texto.trim(), xs.min(), xs.max(), ys.min(), ys.max())
            // Fora a barra do telemóvel, lixo muito pequeno e o que não é texto
            if (c.texto.isEmpty() || c.cy < 0.04 * altura || c.h < 0.012 * altura || letras(c.texto) < 2) null else c
        }
        // Linhas e, em cada linha, trechos de texto seguido
        val segmentos = mutableListOf<Segmento>()
        val linhas = mutableListOf<MutableList<Caixa4>>()
        for (c in caixas.sortedBy { it.cy }) {
            val linha = linhas.firstOrNull { l -> abs(l.map { it.cy }.average() - c.cy) < 0.6 * min(c.h, l.first().h) }
            if (linha != null) linha += c else linhas += mutableListOf(c)
        }
        for (linha in linhas) {
            var atual: Segmento? = null
            for (c in linha.sortedBy { it.x0 }) {
                if (atual != null && c.x0 - atual.x1 <= 1.6 * atual.h) {
                    atual.palavras += c
                } else {
                    atual = Segmento(mutableListOf(c)).also { segmentos += it }
                }
            }
        }
        val candidatos = segmentos.filter { s ->
            s.cy < 0.55 * altura && letras(s.texto) >= 3 &&
                s.palavras.none { it.texto.lowercase().trim('.', ',', ':') in IGNORADAS && s.palavras.size == 1 }
        }
        val principal = candidatos.maxWithOrNull(compareBy<Segmento> { it.h }.thenByDescending { -it.cy })
            ?: return EquipaLida("", null)
        // Nome em duas linhas: junta as linhas seguintes com o mesmo tamanho e alinhamento
        val partes = mutableListOf(principal)
        var ultima = principal
        while (true) {
            val seguinte = segmentos.firstOrNull { s ->
                s.cy < 0.55 * altura && letras(s.texto) >= 3 &&
                s !== ultima && s !in partes && s.y0 > ultima.y0 && s.cy - ultima.cy < 1.9 * ultima.h &&
                    abs(s.h - principal.h) < 0.3 * principal.h &&
                    (abs(s.x0 - principal.x0) < 1.5 * principal.h ||
                        abs((s.x0 + s.x1) / 2 - (principal.x0 + principal.x1) / 2) < 1.5 * principal.h)
            } ?: break
            partes += seguinte
            ultima = seguinte
        }
        val nome = partes.joinToString(" ") { it.texto }.take(Equipas.MAXIMO_NOME_COMPLETO).trim()

        val x0 = partes.minOf { it.x0 }
        val x1 = partes.maxOf { it.x1 }
        val y0 = partes.minOf { it.y0 }
        val y1 = partes.maxOf { it.y1 }
        val h = principal.h
        val lado = min(max(3.0 * h, 0.05 * min(largura, altura)), 0.6 * min(largura, altura).toDouble())
        val centroY = (y0 + y1) / 2
        val folga = 0.45 * h
        val caixa = when {
            x0 - folga - lado >= 0 -> Caixa(x0 - folga - lado / 2, centroY, lado)
            y0 - folga - lado >= 0.04 * altura -> Caixa((x0 + x1) / 2, y0 - folga - lado / 2, lado)
            else -> null
        }
        return EquipaLida(nome, caixa)
    }
}
