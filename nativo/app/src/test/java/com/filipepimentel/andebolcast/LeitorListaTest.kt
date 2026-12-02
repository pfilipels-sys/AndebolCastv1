package com.filipepimentel.andebolcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class LeitorListaTest {
    /** Cria as palavras de cada linha como as devolve a leitura de texto, numa folha opcionalmente inclinada. */
    private fun palavras(linhas: List<Triple<Int, Int, String>>, graus: Double = 0.0, h: Int = 30): List<PalavraLida> {
        val a = Math.toRadians(graus)
        fun rodar(x: Double, y: Double) = listOf((x * cos(a) - y * sin(a)).roundToInt(), (x * sin(a) + y * cos(a)).roundToInt())
        return linhas.flatMap { (x, y, texto) ->
            var em = x.toDouble()
            texto.split(" ").map { palavra ->
                val w = palavra.length * h * 0.55
                val p = rodar(em, y.toDouble()) + rodar(em + w, y.toDouble()) + rodar(em + w, y + h.toDouble()) + rodar(em, y + h.toDouble())
                em += w + h * 0.4
                PalavraLida(palavra, p)
            }
        }
    }

    private fun lista(r: ListaLida, coluna: Int? = null) =
        r.jogadores.filter { coluna == null || it.coluna == coluna }.map { "${it.numero} ${it.nome}".trim() }

    private val equipa = listOf(
        "1" to "TIAGO FERREIRA LOPES", "4" to "RUI MIGUEL SANTOS", "7" to "JOÃO PEDRO DA SILVA",
        "9" to "ANDRÉ GONÇALVES", "11" to "BRUNO ALEXANDRE REIS", "88" to "LUÍS CARLOS PINTO",
    )
    private val esperado = listOf(
        "1 Tiago Ferreira Lopes", "4 Rui Miguel Santos", "7 João Pedro da Silva",
        "9 André Gonçalves", "11 Bruno Alexandre Reis", "88 Luís Carlos Pinto",
    )

    @Test
    fun fichaComLicencaGolosEOficiais() {
        for (graus in listOf(0.0, -4.0, 7.0)) {
            val linhas = mutableListOf(
                Triple(60, 20, "FICHA DE JOGO - LISTA DE PARTICIPANTES"), Triple(60, 90, "Nº"), Triple(170, 90, "Licença"),
                Triple(380, 90, "Nome"), Triple(1150, 90, "Golos"),
            )
            equipa.forEachIndexed { i, (n, nome) ->
                val y = 160 + i * 60
                linhas += listOf(Triple(60, y, n), Triple(170, y, (100000 + i).toString()), Triple(380, y, nome), Triple(1150, y, (i + 2).toString()))
            }
            linhas += listOf(
                Triple(60, 600, "Treinador"), Triple(380, 600, "Manuel Oliveira Dias"), Triple(60, 660, "Delegado"),
                Triple(380, 660, "Sérgio Prata"), Triple(60, 720, "01/12/2026 Pavilhão Municipal 15:00"),
            )
            assertEquals("inclinação $graus", esperado, lista(LeitorLista.ler(palavras(linhas, graus))))
        }
    }

    @Test
    fun duasEquipasLadoALado() {
        val fora = listOf("2" to "Pedro Costa", "5" to "Miguel Rocha", "8" to "Ricardo Almeida", "10" to "Fábio Teixeira")
        val linhas = mutableListOf<Triple<Int, Int, String>>()
        fora.forEachIndexed { i, (n, nome) ->
            linhas += Triple(60, 100 + i * 60, equipa[i].first)
            linhas += Triple(150, 100 + i * 60, equipa[i].second)
            linhas += Triple(950, 100 + i * 60, n)
            linhas += Triple(1050, 100 + i * 60, nome)
        }
        val r = LeitorLista.ler(palavras(linhas))
        assertEquals(2, r.colunas)
        assertEquals(esperado.take(4), lista(r, 0))
        assertEquals(fora.map { "${it.first} ${it.second}" }, lista(r, 1))
    }

    @Test
    fun nomeAntesDoNumeroENumeroColado() {
        val antes = equipa.mapIndexed { i, (n, nome) -> listOf(Triple(60, 40 + i * 60, nome), Triple(900, 40 + i * 60, n)) }.flatten()
        assertEquals(esperado, lista(LeitorLista.ler(palavras(antes))))
        val colado = LeitorLista.ler(palavras(listOf(Triple(60, 40, "7.João Silva (C)"), Triple(60, 100, "12 SOUSA, MARTIM GR"), Triple(60, 160, "#l8 Rui Reis"))))
        assertEquals(listOf("7 João Silva", "12 Martim Sousa", "18 Rui Reis"), lista(colado))
    }

    @Test
    fun appDaFederacaoNomeEAno() {
        val entradas = listOf(
            Triple("Ana Catarina Rodrigues Santos", null, "2009"),
            Triple("Beatriz Oliveira Ferreira Rodrigues", "Goncalves", "2010"),
            Triple("Diana Silva Pimentel", null, "2012"),
        )
        val linhas = mutableListOf(Triple(208, 160, "Clube Andebol S. Felix Ma…"), Triple(47, 780, "Jogadores Jogos"), Triple(47, 910, "Jogadores (11)"))
        var y = 1010
        for ((primeiro, segundo, ano) in entradas) {
            linhas += Triple(208, y, primeiro)
            if (segundo != null) {
                y += 69
                linhas += Triple(208, y, segundo)
            }
            y += 62
            linhas += Triple(208, y, ano)
            y += 130
        }
        val r = LeitorLista.ler(palavras(linhas, h = 44))
        assertEquals(
            listOf("Ana Catarina Rodrigues Santos", "Beatriz Oliveira Ferreira Rodrigues Goncalves", "Diana Silva Pimentel"),
            lista(r),
        )
        // A fotografia fica à esquerda do nome, à altura do nome e do ano
        r.jogadores.forEach { assertTrue("sem caixa: ${it.nome}", it.caixa != null && it.caixa!!.cx < 208) }
    }

    @Test
    fun appDaFederacaoAnoMalLidoEUltimaComAnoCortado() {
        val linhas = listOf(
            Triple(208, 160, "Clube Andebol"), Triple(47, 910, "Jogadores (3)"),
            Triple(208, 1010, "Ana Santos Silva"), Triple(208, 1072, "2O09"),
            Triple(208, 1202, "Rita Costa Lopes"), Triple(208, 1264, "2010"),
            Triple(208, 1394, "Marta Reis Pinto"),
        )
        val r = LeitorLista.ler(palavras(linhas, h = 44))
        assertEquals(listOf("Ana Santos Silva", "Rita Costa Lopes", "Marta Reis Pinto"), lista(r))
        assertTrue(r.jogadores.all { it.caixa != null })
    }

    @Test
    fun imagemSemJogadores() {
        assertTrue(LeitorLista.ler(palavras(listOf(Triple(60, 40, "Pavilhão Municipal"), Triple(60, 100, "Entrada livre")))).jogadores.isEmpty())
        assertTrue(LeitorLista.ler(emptyList()).jogadores.isEmpty())
    }
}
