package com.filipepimentel.andebolcast

/** As regras do jogo. Não depende do Android, para poder ser testada à parte. */

enum class Lado { CASA, FORA }

class Equipa(var nome: String, var cor: Int) {
    var golos = 0
    /** Logótipo em texto ("data:image/png;base64,…") ou vazio. */
    var logo = ""
    /** Segundos que faltam a cada exclusão ativa. */
    var exclusoes: List<Int> = emptyList()
}

/** Cópia imutável do jogo, lida pela linha de execução que desenha o vídeo. */
data class Quadro(
    val nomeCasa: String,
    val nomeFora: String,
    val corCasa: Int,
    val corFora: Int,
    val golosCasa: Int,
    val golosFora: Int,
    val parte: String,
    val tempo: String,
    val exclusoesCasa: List<Int>,
    val exclusoesFora: List<Int>,
    val posicao: Posicao,
    val logoCasa: String = "",
    val logoFora: String = "",
    val mostrarEmblema: Boolean = true,
    /** Jogadores a anunciar ao lado do vídeo, até o jogo começar. */
    val apresentacao: Apresentacao? = null,
    /** Rodapé do patrocinador: texto a rolar e logótipo ao lado (vazios = sem rodapé). */
    val patrocinioTexto: String = "",
    val patrocinioLogo: String = "",
    /** Último golo marcado, para a marca de água de 2 s (null = sem marca). */
    val marcaGolo: MarcaGolo? = null,
)

/** Lado do golo e instante (SystemClock.elapsedRealtime, em ms) em que foi marcado. */
data class MarcaGolo(val lado: Lado, val inicioMs: Long)

/** Os jogadores de cada equipa, mostrados ao lado quando começa a gravação da 1.ª parte. */
data class Apresentacao(val casa: List<Jogador>, val fora: List<Jogador>)

enum class Posicao(val titulo: String) {
    CIMA_ESQUERDA("Em cima, à esquerda"),
    CIMA_CENTRO("Em cima, ao centro"),
    CIMA_DIREITA("Em cima, à direita"),
    BAIXO_ESQUERDA("Em baixo, à esquerda"),
    BAIXO_CENTRO("Em baixo, ao centro");

    val emBaixo get() = this == BAIXO_ESQUERDA || this == BAIXO_CENTRO
}

class Jogo {
    companion object {
        /** Tipos de destaque, mostrados quando se toca no botão de destaque. */
        val TIPOS_DESTAQUE = listOf("Contra ataque", "Falha técnica", "Jogada bonita", "7 metros", "Falta perigosa")
        val PARTES = listOf("1ª PARTE", "2ª PARTE", "PROL. 1", "PROL. 2")
        private val PARTES_FICHEIRO =
            listOf("1ª parte", "2ª parte", "prolongamento 1", "prolongamento 2")
        const val DURACAO_EXCLUSAO = 120
        const val MAXIMO_EXCLUSOES = 3
        const val MAXIMO_NOME = 10
        private val PROIBIDOS = Regex("[\\\\/:*?\"<>|\\x00-\\x1f]")

        fun formatar(total: Int): String =
            "${(total / 60).toString().padStart(2, '0')}:${(total % 60).toString().padStart(2, '0')}"
    }

    val casa = Equipa("CASFM", 0xFF1D4ED8.toInt())
    val fora = Equipa("FORA", 0xFFDC2626.toInt())
    var parte = 0
    var segundos = 0
    var posicao = Posicao.CIMA_ESQUERDA
    var mostrarEmblema = true
    var aContar = false
        private set
    private var ultimoMs = 0L
    private var restoMs = 0L

    fun equipa(lado: Lado) = if (lado == Lado.CASA) casa else fora

    /** Acerta o cronómetro pelo relógio. Devolve true se passou pelo menos um segundo. */
    fun sincronizar(agora: Long): Boolean {
        if (!aContar) return false
        restoMs += maxOf(0L, agora - ultimoMs)
        ultimoMs = agora
        val passados = (restoMs / 1000).toInt()
        if (passados == 0) return false
        restoMs -= passados * 1000L
        segundos += passados
        for (e in listOf(casa, fora)) {
            e.exclusoes = e.exclusoes.map { it - passados }.filter { it > 0 }
        }
        return true
    }

    fun iniciar(agora: Long) {
        if (aContar) return
        ultimoMs = agora
        aContar = true
    }

    fun pausar(agora: Long) {
        sincronizar(agora)
        aContar = false
    }

    fun alternar(agora: Long) = if (aContar) pausar(agora) else iniciar(agora)

    fun reiniciarTempo() {
        aContar = false
        segundos = 0
        restoMs = 0
    }

    /** Acerta o cronómetro à mão (tempo inicial). */
    fun definirTempo(total: Int, agora: Long) {
        segundos = maxOf(0, total)
        restoMs = 0
        ultimoMs = agora
    }

    fun golo(lado: Lado, diferenca: Int) {
        val e = equipa(lado)
        e.golos = maxOf(0, e.golos + diferenca)
    }

    /** Marca uma exclusão e para o cronómetro: só volta a contar com "Retomar". */
    fun excluir(lado: Lado, agora: Long): Boolean {
        sincronizar(agora) // o tempo já decorrido não conta para a nova exclusão
        val e = equipa(lado)
        if (e.exclusoes.size >= MAXIMO_EXCLUSOES) return false
        e.exclusoes = e.exclusoes + DURACAO_EXCLUSAO
        pausar(agora)
        return true
    }

    fun anularExclusao(lado: Lado, indice: Int) {
        val e = equipa(lado)
        e.exclusoes = e.exclusoes.filterIndexed { i, _ -> i != indice }
    }

    fun proximaParte() {
        parte = (parte + 1) % PARTES.size
    }

    fun novoJogo() {
        reiniciarTempo()
        parte = 0
        for (e in listOf(casa, fora)) {
            e.golos = 0
            e.exclusoes = emptyList()
        }
    }

    /** Nome do vídeo, por exemplo "CASFM 23 - GARRETT 20 1ª parte". */
    private fun limpar(nome: String) = nome.replace(PROIBIDOS, "").trimStart('.').trim()

    fun nomeFicheiro(): String {
        return "${limpar(casa.nome)} ${casa.golos} - ${limpar(fora.nome)} ${fora.golos} ${PARTES_FICHEIRO[parte]}".trim()
    }

    fun quadro() = Quadro(
        casa.nome, fora.nome, casa.cor, fora.cor, casa.golos, fora.golos,
        PARTES[parte], formatar(segundos), casa.exclusoes, fora.exclusoes, posicao,
        casa.logo, fora.logo, mostrarEmblema,
    )

    /** Nome do vídeo de um destaque, por exemplo "Lusitanos vs CASFM 12-10 Contra ataque". */
    fun nomeDestaque(tipo: String? = null): String =
        "${limpar(casa.nome)} vs ${limpar(fora.nome)} ${casa.golos}-${fora.golos} ${tipo ?: "Destaque"}".trim()
}
