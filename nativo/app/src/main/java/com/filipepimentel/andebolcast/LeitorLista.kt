package com.filipepimentel.andebolcast

import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Uma palavra lida numa foto, com os quatro cantos (x0,y0, x1,y1, x2,y2, x3,y3), a começar em cima à esquerda. */
class PalavraLida(val texto: String, val pontos: List<Int>)

/** Onde está a fotografia do jogador na imagem: centro e lado do quadrado, em pixels da imagem. */
data class Caixa(val cx: Double, val cy: Double, val lado: Double)

data class JogadorLido(
    val numero: String,
    val nome: String,
    val coluna: Int,
    val caixa: Caixa? = null,
    /** Fotografia já recortada ("data:image/jpeg;base64,…"), preenchida depois da leitura. */
    val foto: String = "",
)

data class ListaLida(val jogadores: List<JogadorLido>, val colunas: Int)

/**
 * Transforma as palavras lidas numa foto (ou captura de ecrã) de uma lista de participantes em jogadores,
 * com o número da camisola quando existe. É igual ao interpretador da versão web.
 */
object LeitorLista {
    private val OFICIAIS = setOf(
        "treinador", "treinadora", "delegado", "delegada", "médico", "medico", "fisioterapeuta", "massagista",
        "dirigente", "diretor", "director", "enfermeiro", "oficial", "oficiais", "árbitro", "arbitro", "árbitros",
        "arbitros", "secretário", "cronometrista",
    )
    private val IGNORADAS = setOf(
        "nome", "nomes", "número", "numero", "num", "nº", "n.º", "camisola", "atleta", "atletas", "jogador",
        "jogadores", "jogadora", "jogadoras", "participante", "participantes", "lista", "licença", "licenca", "cipa",
        "equipa", "equipas", "golo", "golos", "amarelo", "vermelho", "azul", "exclusão", "exclusões", "exclusao",
        "cartão", "cartões", "cartao", "suplente", "suplentes", "titular", "titulares", "capitão", "capitã",
        "capitao", "gr", "g.r", "g.r.", "guarda-redes", "guarda", "redes", "pivô", "pivot", "pivo", "ponta",
        "lateral", "central", "extremo", "universal", "esquerdo", "esquerda", "direito", "direita", "posição",
        "posicao", "visitado", "visitante", "min", "total", "(c)", "(gr)", "jogo", "ficha",
    )
    private val PARTICULAS = setOf("de", "da", "do", "das", "dos", "e", "del", "van", "von", "di")
    private val PT = Locale("pt", "PT")

    private enum class Tipo { NUMERO, ANO, OFICIAL, NOME, OUTRA }

    private class Palavra(
        var texto: String, var x0: Double, var x1: Double, val cy: Double, val h: Double,
    ) {
        var tipo = Tipo.OUTRA
        var numero = ""
        var usada = false
        fun copia(texto: String, x0: Double = this.x0, x1: Double = this.x1) = Palavra(texto, x0, x1, cy, h)
    }

    private class Linha(var cy: Double, var h: Double, val palavras: MutableList<Palavra>)

    private class Grupo(val palavras: MutableList<String>, val x0: Double, var x1: Double, val cy: Double, val h: Double) {
        var numero: String? = null
    }

    private fun mediana(lista: List<Double>): Double =
        if (lista.isEmpty()) 0.0 else lista.sorted()[lista.size / 2]

    /** Endireita a imagem: mede a inclinação das palavras compridas e roda tudo ao contrário. */
    private var inclinacao = 0.0

    private fun endireitar(palavras: List<PalavraLida>): List<Palavra> {
        val angulos = palavras.mapNotNull { w ->
            val p = w.pontos
            val dx = (p[2] - p[0]).toDouble()
            val dy = (p[3] - p[1]).toDouble()
            if (w.texto.length >= 3 && hypot(dx, dy) > hypot((p[6] - p[0]).toDouble(), (p[7] - p[1]).toDouble())) {
                atan2(dy, dx)
            } else {
                null
            }
        }
        val angulo = mediana(angulos)
        inclinacao = angulo
        val c = cos(-angulo)
        val s = sin(-angulo)
        return palavras.mapNotNull { w ->
            val xs = (0 until 8 step 2).map { w.pontos[it] * c - w.pontos[it + 1] * s }
            val ys = (0 until 8 step 2).map { w.pontos[it] * s + w.pontos[it + 1] * c }
            val texto = w.texto.trim()
            if (texto.isEmpty()) {
                null
            } else {
                Palavra(texto, xs.min(), xs.max(), (ys.min() + ys.max()) / 2, max(1.0, ys.max() - ys.min()))
            }
        }
    }

    private val COLADA = Regex("^#?(\\d{1,2})[.\\-)|:]?(\\p{L}{2,}.*)$")
    private val ORDINAL = Regex("^(º|o\\b)", RegexOption.IGNORE_CASE)

    /** "7.João" ou "12-Rui" vêm por vezes numa só palavra. */
    private fun separar(w: Palavra): List<Palavra> {
        val m = COLADA.find(w.texto) ?: return listOf(w)
        val resto = m.groupValues[2]
        if (ORDINAL.containsMatchIn(resto)) return listOf(w)
        val corte = w.x0 + (w.x1 - w.x0) * (w.texto.length - resto.length) / w.texto.length
        return listOf(w.copia(m.groupValues[1], x1 = corte), w.copia(resto, x0 = corte))
    }

    private val PREFIXO = Regex("^(n\\.?[ºo°]\\.?|#)", RegexOption.IGNORE_CASE)
    private val ABRE = Regex("^[(\\[|]+")
    private val FECHA = Regex("[.\\-)\\]|:,]+$")
    private val PARECE_NUMERO = Regex("^[0-9OoIl]{1,2}$")

    private fun numeroDeCamisola(texto: String): String? {
        var t = texto.replace(PREFIXO, "").replace(ABRE, "").replace(FECHA, "")
        // A leitura troca por vezes 0 por O e 1 por I ou l
        if (PARECE_NUMERO.matches(t) && t.any { it.isDigit() }) t = t.replace('O', '0').replace('o', '0').replace('I', '1').replace('l', '1')
        if (!Regex("^\\d{1,2}$").matches(t)) return null
        val n = t.toInt()
        return if (n in 1..99) n.toString() else null
    }

    private val ANO = Regex("^(19|20)\\d{2}$")
    private val ENVOLTURA = Regex("^[|(\\[]+|[|)\\]*]+$")
    private val NOME = Regex("^\\p{L}[\\p{L}'’.\\-]*,?$")

    private fun classificar(w: Palavra) {
        // O leitor troca por vezes 0 por O e 1 por l/I nos anos (2O10, 2OO9)
        val digitos = w.texto.replace('O', '0').replace('o', '0').replace('l', '1').replace('I', '1').replace('|', '1')
        if (ANO.matches(digitos) && w.texto.count { it.isDigit() } >= 2) {
            w.tipo = Tipo.ANO
            return
        }
        numeroDeCamisola(w.texto)?.let {
            w.tipo = Tipo.NUMERO
            w.numero = it
            return
        }
        val minuscula = w.texto.lowercase(PT).trimEnd(',', ';', ':')
        if (minuscula in OFICIAIS) {
            w.tipo = Tipo.OFICIAL
            return
        }
        if (minuscula in IGNORADAS || minuscula.removeSuffix(".") in IGNORADAS) {
            w.tipo = Tipo.OUTRA
            return
        }
        val limpa = w.texto.replace(ENVOLTURA, "")
        if (NOME.matches(limpa)) {
            w.tipo = Tipo.NOME
            w.texto = limpa
        } else {
            w.tipo = Tipo.OUTRA
        }
    }

    private fun emLinhas(palavras: List<Palavra>): List<Linha> {
        val linhas = mutableListOf<Linha>()
        for (w in palavras.sortedBy { it.cy }) {
            var melhor: Linha? = null
            for (l in linhas) {
                val distancia = abs(l.cy - w.cy)
                if (distancia < 0.6 * min(l.h, w.h) && (melhor == null || distancia < abs(melhor.cy - w.cy))) melhor = l
            }
            if (melhor == null) {
                linhas += Linha(w.cy, w.h, mutableListOf(w))
            } else {
                melhor.palavras += w
                melhor.cy += (w.cy - melhor.cy) / melhor.palavras.size
                melhor.h += (w.h - melhor.h) / melhor.palavras.size
            }
        }
        linhas.forEach { l -> l.palavras.sortBy { it.x0 } }
        return linhas
    }

    private class Lida(val nomes: List<Grupo>, val soltos: List<Palavra>)

    /** Junta as palavras seguidas de uma linha em nomes e dá a cada nome o número mais próximo. */
    private fun lerLinha(linha: Linha): Lida {
        val grupos = mutableListOf<Grupo>()
        val numeros = mutableListOf<Palavra>()
        var atual: Grupo? = null
        for (w in linha.palavras) {
            if (w.tipo == Tipo.NUMERO) {
                numeros += w
                atual = null
            } else if (w.tipo == Tipo.NOME) {
                if (atual != null && w.x0 - atual.x1 > 3 * linha.h) atual = null
                if (atual == null) {
                    atual = Grupo(mutableListOf(), w.x0, w.x1, linha.cy, linha.h)
                    grupos += atual
                }
                atual.palavras += w.texto
                atual.x1 = w.x1
            }
        }
        // Letras soltas não são nomes
        val nomes = grupos.filter { g -> g.palavras.any { t -> t.count { it.isLetter() } >= 2 } }
        // Primeiro o número antes de cada nome; só depois, para quem ficou sem ele, o número a seguir
        fun reclamar(antes: Boolean) = nomes.forEachIndexed { i, g ->
            if (g.numero != null) return@forEachIndexed
            val de = if (i > 0) nomes[i - 1].x1 else Double.NEGATIVE_INFINITY
            val ate = if (i + 1 < nomes.size) nomes[i + 1].x0 else Double.POSITIVE_INFINITY
            val perto = numeros.filter { n ->
                !n.usada && if (antes) n.x0 >= de - 1 && n.x1 <= g.x0 + 1 else n.x0 >= g.x1 - 1 && n.x1 <= ate + 1
            }
            val escolhido = if (antes) perto.lastOrNull() else perto.firstOrNull()
            if (escolhido != null) {
                escolhido.usada = true
                g.numero = escolhido.numero
            }
        }
        reclamar(true)
        reclamar(false)
        return Lida(nomes, numeros.filter { !it.usada })
    }

    private val VIRGULA = Regex("^([^,]+),\\s*(.+)$")
    private val INICIO_DE_PARTE = Regex("(^|[-'’])(\\p{L})")

    private fun formatarNome(palavras: List<String>): String {
        var texto = palavras.joinToString(" ").replace(Regex("\\s+"), " ").trim()
        VIRGULA.find(texto)?.let { texto = it.groupValues[2] + " " + it.groupValues[1] } // "Silva, João"
        texto = texto.replace(Regex("[,;:\\-]+$"), "").replace(",", "").trim()
        if (texto == texto.uppercase(PT) || texto == texto.lowercase(PT)) {
            texto = texto.lowercase(PT).split(" ").mapIndexed { i, parte ->
                if (i > 0 && parte in PARTICULAS) {
                    parte
                } else {
                    INICIO_DE_PARTE.replace(parte) { it.groupValues[1] + it.groupValues[2].uppercase(PT) }
                }
            }.joinToString(" ")
        }
        return texto.take(60)
    }

    /** Listas sem número de camisola (nome e ano de nascimento por baixo, até em duas linhas). */
    private fun nomesComAno(linhas: List<Linha>): List<JogadorLido> {
        fun temAno(l: Linha) = l.palavras.any { it.tipo == Tipo.ANO }
        val anos = linhas.filter { l -> temAno(l) && l.palavras.none { it.tipo == Tipo.NOME && it.texto.length >= 3 } }
        if (anos.size < 2) return emptyList()
        val referencia = mediana(anos.map { it.palavras[0].x0 })
        val ordenadas = linhas.sortedBy { it.cy }
        val jogadores = mutableListOf<JogadorLido>()
        val desvios = mutableListOf<Double>()
        ordenadas.forEachIndexed { i, linha ->
            if (linha !in anos) return@forEachIndexed
            val partes = ArrayDeque<String>()
            var primeira: Linha? = null
            var abaixo = linha
            for (j in i - 1 downTo 0) {
                val l = ordenadas[j]
                val nomes = l.palavras.filter { it.tipo == Tipo.NOME }
                if (temAno(l) || nomes.isEmpty() || abaixo.cy - l.cy > 2.2 * l.h ||
                    abs(nomes[0].x0 - referencia) > 1.5 * l.h
                ) {
                    break
                }
                partes.addFirst(nomes.joinToString(" ") { it.texto })
                primeira = l
                abaixo = l
            }
            if (partes.isNotEmpty()) {
                // A fotografia redonda fica à esquerda do nome, a meio da altura do nome e do ano
                val h = primeira!!.h
                desvios += (linha.cy - primeira.cy)
                // Só se a imagem estiver direita: com a folha inclinada o recorte falharia
                val caixa = if (abs(inclinacao) < 0.05) Caixa(referencia - 2.9 * h, (primeira.cy + linha.cy) / 2, 3.2 * h) else null
                jogadores += JogadorLido("", formatarNome(partes.joinToString(" ").split(" ")), 0, caixa)
            }
        }
        // Última jogadora da imagem com o ano cortado: nomes alinhados por baixo do último ano
        val ultimo = ordenadas.indexOf(anos.maxByOrNull { it.cy })
        val cauda = mutableListOf<Linha>()
        var acima = ordenadas[ultimo]
        for (j in ultimo + 1 until ordenadas.size) {
            val l = ordenadas[j]
            val nomes = l.palavras.filter { it.tipo == Tipo.NOME }
            if (temAno(l) || nomes.isEmpty() || l.cy - acima.cy > 3.6 * l.h || abs(nomes[0].x0 - referencia) > 1.5 * l.h) break
            cauda += l
            acima = l
        }
        val nomesCauda = cauda.flatMap { l -> l.palavras.filter { it.tipo == Tipo.NOME }.map { it.texto } }
        if (nomesCauda.size >= 2) {
            val h = cauda.first().h
            val desvio = if (desvios.isEmpty()) 1.5 * h else mediana(desvios)
            val caixa = if (abs(inclinacao) < 0.05) Caixa(referencia - 2.9 * h, cauda.first().cy + desvio / 2, 3.2 * h) else null
            jogadores += JogadorLido("", formatarNome(nomesCauda), 0, caixa)
        }
        return jogadores
    }

    private fun semRepetidos(lista: List<JogadorLido>): List<JogadorLido> {
        val vistos = mutableSetOf<String>()
        return lista.filter { it.nome.isNotEmpty() && vistos.add(it.nome.lowercase(PT)) }
    }

    fun ler(lidas: List<PalavraLida>): ListaLida {
        val validas = lidas.filter { it.pontos.size >= 8 && it.texto.isNotBlank() }
        val palavras = endireitar(validas).flatMap(::separar).toMutableList()
        palavras.forEach(::classificar)
        if (palavras.isEmpty()) return ListaLida(emptyList(), 1)
        // Fotografias e símbolos lidos como "números" têm uma altura fora do normal
        val tipica = mediana(palavras.map { it.h })
        palavras.removeAll { it.h > 1.8 * tipica }
        if (palavras.isEmpty()) return ListaLida(emptyList(), 1)

        val grupos = mutableListOf<Grupo>()
        val soltos = mutableListOf<Palavra>()
        val todas = emLinhas(palavras)
        for (linha in todas) {
            if (linha.palavras.any { it.tipo == Tipo.OFICIAL }) continue
            val lida = lerLinha(linha)
            grupos += lida.nomes
            soltos += lida.soltos
        }

        // Número um pouco acima ou abaixo do nome (por exemplo, ao lado do nome e da posição)
        for (n in soltos) {
            var melhor: Grupo? = null
            for (g in grupos) {
                val dy = abs(g.cy - n.cy)
                val folga = g.x0 - n.x1
                if (g.numero == null && dy < 1.7 * g.h && folga > -g.h && folga < 7 * g.h &&
                    (melhor == null || dy < abs(melhor.cy - n.cy))
                ) {
                    melhor = g
                }
            }
            melhor?.numero = n.numero
        }

        val comNumero = grupos.filter { it.numero != null }
        // Poucos números (por exemplo, a percentagem da bateria) e vários nomes com ano: lista sem camisolas
        val porAno = if (comNumero.size < 3) nomesComAno(todas) else emptyList()
        if (comNumero.isEmpty() || porAno.size >= 3) {
            return ListaLida(semRepetidos(porAno.ifEmpty { nomesComAno(todas) }), 1)
        }

        // Nomes completos no meio da lista cujo número não foi lido: entram sem número, para completar à mão
        val topo = comNumero.minOf { it.cy }
        val fundo = comNumero.maxOf { it.cy }
        val semNumero = grupos.filter { g ->
            g.numero == null && g.cy > topo && g.cy < fundo && g.palavras.size >= 2 &&
                g.palavras.all { it.lowercase(PT) in PARTICULAS || it.first().isUpperCase() } &&
                comNumero.any { abs(it.x0 - g.x0) < 2 * g.h }
        }
        val encontrados = comNumero + semNumero

        // Duas listas lado a lado (uma por equipa)
        val largura = palavras.maxOf { it.x1 } - palavras.minOf { it.x0 }
        fun centro(g: Grupo) = (g.x0 + g.x1) / 2
        val centros = comNumero.map(::centro).sorted()
        var divisao: Double? = null
        var maior = 0.25 * largura
        for (i in 3..centros.size - 3) {
            val intervalo = centros[i] - centros[i - 1]
            if (intervalo > maior) {
                maior = intervalo
                divisao = (centros[i] + centros[i - 1]) / 2
            }
        }

        class Candidato(val numero: String, val nome: String, val coluna: Int, val y: Double)

        val vistos = mutableSetOf<String>()
        val jogadores = encontrados
            .map { Candidato(it.numero.orEmpty(), formatarNome(it.palavras), if (divisao != null && centro(it) > divisao) 1 else 0, it.cy) }
            .sortedWith(compareBy<Candidato> { it.coluna }.thenBy { it.y })
            .filter { it.nome.isNotEmpty() && vistos.add("${it.coluna}|${it.numero}|${it.nome.lowercase(PT)}") }
            .map { JogadorLido(it.numero, it.nome, it.coluna) }
        return ListaLida(jogadores, if (divisao == null) 1 else 2)
    }
}
