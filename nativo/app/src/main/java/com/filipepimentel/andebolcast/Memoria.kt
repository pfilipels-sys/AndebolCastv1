package com.filipepimentel.andebolcast

import android.content.Context

enum class Proporcao(val titulo: String) {
    AUTOMATICA("Automática (ecrã inteiro)"),
    HORIZONTAL("16:9 ao baixo"),
    VERTICAL("9:16 ao alto"),
}

data class Definicoes(
    var qualidade: String = "720",
    var proporcao: Proporcao = Proporcao.AUTOMATICA,
    var destaques: Boolean = true,
    var avisarVersoes: Boolean = true,
    var marcaGolo: Boolean = true,
    var transparenciaBotoes: Int = TRANSPARENCIA_DOS_BOTOES,
    var patrocinioTexto: String = "",
    var patrocinioLogo: String = "",
    var direto: Boolean = false,
    var diretoUrl: String = EnderecoDireto.YOUTUBE,
    var diretoChave: String = "",
    var youtubeCliente: String = "",
    var youtubeSegredo: String = "",
    var youtubeFicha: String = "",
    var youtubePrivacidade: String = "unlisted",
)

object EnderecoDireto {
    const val YOUTUBE = "rtmp://a.rtmp.youtube.com/live2"
}

/** Guarda o jogo e as opções no telemóvel. */
class Memoria(contexto: Context) {
    private val dados = contexto.getSharedPreferences("jogo", Context.MODE_PRIVATE)

    fun guardar(jogo: Jogo, definicoes: Definicoes) {
        val e = dados.edit()
        for ((chave, equipa) in listOf("casa" to jogo.casa, "fora" to jogo.fora)) {
            e.putString("$chave.nome", equipa.nome)
            e.putInt("$chave.cor", equipa.cor)
            e.putInt("$chave.golos", equipa.golos)
            e.putString("$chave.logo", equipa.logo)
            e.putString("$chave.exclusoes", equipa.exclusoes.joinToString(","))
        }
        e.putInt("parte", jogo.parte)
        e.putInt("segundos", jogo.segundos)
        e.putString("posicao", jogo.posicao.name)
        e.putBoolean("emblema", jogo.mostrarEmblema)
        e.putString("qualidade", definicoes.qualidade)
        e.putString("proporcao", definicoes.proporcao.name)
        e.putBoolean("destaques", definicoes.destaques)
        e.putBoolean("avisar-versoes", definicoes.avisarVersoes)
        e.putBoolean("marca-golo", definicoes.marcaGolo)
        e.putInt("transparencia-botoes", definicoes.transparenciaBotoes)
        e.putString("patrocinio-texto", definicoes.patrocinioTexto)
        e.putString("patrocinio-logo", definicoes.patrocinioLogo)
        e.putBoolean("direto", definicoes.direto)
        e.putString("direto-url", definicoes.diretoUrl)
        e.putString("direto-chave", definicoes.diretoChave)
        e.putString("youtube-cliente", definicoes.youtubeCliente)
        e.putString("youtube-segredo", definicoes.youtubeSegredo)
        e.putString("youtube-ficha", definicoes.youtubeFicha)
        e.putString("youtube-privacidade", definicoes.youtubePrivacidade)
        e.apply()
    }

    /** O cronómetro recomeça sempre em pausa. */
    fun carregar(jogo: Jogo): Definicoes {
        for ((chave, equipa) in listOf("casa" to jogo.casa, "fora" to jogo.fora)) {
            equipa.nome = dados.getString("$chave.nome", null) ?: equipa.nome
            equipa.cor = dados.getInt("$chave.cor", equipa.cor)
            equipa.golos = dados.getInt("$chave.golos", 0)
            equipa.logo = dados.getString("$chave.logo", "").orEmpty()
            equipa.exclusoes = dados.getString("$chave.exclusoes", "").orEmpty()
                .split(",").mapNotNull { it.toIntOrNull() }
        }
        jogo.parte = dados.getInt("parte", 0).coerceIn(0, Jogo.PARTES.lastIndex)
        jogo.segundos = dados.getInt("segundos", 0)
        jogo.posicao = Posicao.entries.firstOrNull { it.name == dados.getString("posicao", null) }
            ?: Posicao.CIMA_ESQUERDA
        jogo.mostrarEmblema = dados.getBoolean("emblema", true)
        return Definicoes(
            qualidade = dados.getString("qualidade", null) ?: "720",
            proporcao = Proporcao.entries.firstOrNull { it.name == dados.getString("proporcao", null) }
                ?: Proporcao.AUTOMATICA,
            destaques = dados.getBoolean("destaques", true),
            avisarVersoes = dados.getBoolean("avisar-versoes", true),
            marcaGolo = dados.getBoolean("marca-golo", true),
            transparenciaBotoes = dados.getInt("transparencia-botoes", TRANSPARENCIA_DOS_BOTOES).coerceIn(0, 100),
            patrocinioTexto = dados.getString("patrocinio-texto", "").orEmpty(),
            patrocinioLogo = dados.getString("patrocinio-logo", "").orEmpty(),
            direto = dados.getBoolean("direto", false),
            diretoUrl = dados.getString("direto-url", null)?.ifBlank { null } ?: EnderecoDireto.YOUTUBE,
            diretoChave = dados.getString("direto-chave", "").orEmpty(),
            youtubeCliente = dados.getString("youtube-cliente", "").orEmpty(),
            youtubeSegredo = dados.getString("youtube-segredo", "").orEmpty(),
            youtubeFicha = dados.getString("youtube-ficha", "").orEmpty(),
            youtubePrivacidade = dados.getString("youtube-privacidade", null) ?: "unlisted",
        )
    }
}
