package com.filipepimentel.andebolcast

import org.json.JSONArray
import org.json.JSONObject
import java.text.Collator
import java.util.Locale
import java.util.UUID

/** Uma equipa da lista, para escolher depressa a da casa e a de fora. */
data class EquipaGuardada(
    val id: String,
    val sigla: String,
    val nome: String,
    val cor: Int,
    /** Imagem PNG em texto ("data:image/png;base64,…") ou vazio. */
    val logo: String = "",
    val jogadores: List<Jogador> = emptyList(),
)

/** Um jogador da equipa: número da camisola (pode estar vazio) e nome. */
data class Jogador(
    val numero: String,
    val nome: String,
    /** Fotografia pequena e redonda ("data:image/jpeg;base64,…") ou vazio. */
    val foto: String = "",
)

/**
 * Regras da lista de equipas. O ficheiro exportado é igual ao da aplicação web,
 * para as listas passarem de uma para a outra.
 */
object Equipas {
    private val COR = Regex("#[0-9a-fA-F]{6}")
    private val LOGO = Regex("data:image/png;base64,[A-Za-z0-9+/=]+")
    private const val MAXIMO_LOGO = 200_000
    const val MAXIMO_NOME_COMPLETO = 40
    const val MAXIMO_JOGADORES = 60
    private val NUMERO = Regex("[1-9][0-9]?")
    private val FOTO = Regex("data:image/(jpeg|png);base64,[A-Za-z0-9+/=]+")
    private const val MAXIMO_FOTO = 30_000

    /** Só aceita número de 1 a 99 e nome com texto; ordena pelo número (sem número no fim). */
    fun limparJogadores(lista: List<Jogador>): List<Jogador> =
        lista.map {
            Jogador(
                it.numero.trim().takeIf(NUMERO::matches).orEmpty(),
                it.nome.trim().take(60),
                it.foto.takeIf { f -> f.length < MAXIMO_FOTO && FOTO.matches(f) }.orEmpty(),
            )
        }
            .filter { it.numero.isNotEmpty() || it.nome.isNotEmpty() }
            .take(MAXIMO_JOGADORES)
            .sortedBy { it.numero.toIntOrNull() ?: 100 }

    fun corParaTexto(cor: Int): String = String.format(Locale.ROOT, "#%06x", cor and 0xFFFFFF)

    fun corDeTexto(texto: String): Int? =
        if (COR.matches(texto)) (0xFF000000L or texto.substring(1).toLong(16)).toInt() else null

    fun novoId(): String = UUID.randomUUID().toString()

    fun mesma(equipa: EquipaGuardada, sigla: String, nome: String) =
        equipa.sigla == sigla && equipa.nome.equals(nome, ignoreCase = true)

    fun ordenar(lista: List<EquipaGuardada>): List<EquipaGuardada> {
        val ordem = Collator.getInstance(Locale("pt", "PT"))
        return lista.sortedWith { a, b ->
            val siglas = ordem.compare(a.sigla, b.sigla)
            if (siglas != 0) siglas else ordem.compare(a.nome, b.nome)
        }
    }

    /** Só aceita campos com o formato esperado. */
    private fun limpar(o: JSONObject, id: String): EquipaGuardada? {
        val sigla = (o.opt("code") as? String)?.trim()?.uppercase()?.take(Jogo.MAXIMO_NOME)?.trim()
        val cor = (o.opt("color") as? String)?.let(::corDeTexto)
        if (sigla.isNullOrEmpty() || cor == null) return null
        val nome = (o.opt("name") as? String)?.trim()?.take(MAXIMO_NOME_COMPLETO).orEmpty()
        val logo = (o.opt("logo") as? String)
            ?.takeIf { it.length < MAXIMO_LOGO && LOGO.matches(it) }.orEmpty()
        val jogadores = (o.opt("players") as? JSONArray)?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                a.optJSONObject(i)?.let { p ->
                    Jogador(
                        (p.opt("number") as? String).orEmpty(),
                        (p.opt("name") as? String).orEmpty(),
                        (p.opt("photo") as? String).orEmpty(),
                    )
                }
            }
        }.orEmpty()
        return EquipaGuardada(id, sigla, nome, cor, logo, limparJogadores(jogadores))
    }

    private fun paraJson(e: EquipaGuardada) = JSONObject()
        .put("code", e.sigla)
        .put("name", e.nome)
        .put("color", corParaTexto(e.cor))
        .put("logo", e.logo)
        .put("players", JSONArray(e.jogadores.map { JSONObject().put("number", it.numero).put("name", it.nome).put("photo", it.foto) }))

    /** Lê a lista guardada no telemóvel. */
    fun ler(texto: String): List<EquipaGuardada> = runCatching {
        val lista = JSONArray(texto)
        (0 until lista.length()).mapNotNull { i ->
            val o = lista.optJSONObject(i) ?: return@mapNotNull null
            limpar(o, o.optString("id").ifEmpty { novoId() })
        }
    }.getOrDefault(emptyList())

    fun escrever(lista: List<EquipaGuardada>): String =
        JSONArray(lista.map { paraJson(it).put("id", it.id) }).toString()

    fun exportar(lista: List<EquipaGuardada>): String =
        JSONObject().put("app", "AndebolCast").put("teams", JSONArray(lista.map(::paraJson))).toString()

    data class Importacao(
        val lista: List<EquipaGuardada>,
        val novas: Int,
        val atualizadas: Int,
        /** Pares (antes, depois) das equipas que já existiam. */
        val mudancas: List<Pair<EquipaGuardada, EquipaGuardada>>,
    )

    /** Junta as equipas de um ficheiro à lista atual. Devolve null se o ficheiro não servir. */
    fun importar(texto: String, atuais: List<EquipaGuardada>): Importacao? {
        val recebidas = runCatching {
            val lista = JSONObject(texto.removePrefix("﻿")).getJSONArray("teams")
            (0 until lista.length()).mapNotNull { i -> lista.optJSONObject(i)?.let { limpar(it, novoId()) } }
        }.getOrDefault(emptyList())
        if (recebidas.isEmpty()) return null
        val resultado = atuais.toMutableList()
        val mudancas = mutableListOf<Pair<EquipaGuardada, EquipaGuardada>>()
        var novas = 0
        var atualizadas = 0
        for (equipa in recebidas) {
            val i = resultado.indexOfFirst { mesma(it, equipa.sigla, equipa.nome) }
            if (i >= 0) {
                val antes = resultado[i]
                val depois = equipa.copy(
                    id = antes.id,
                    logo = equipa.logo.ifEmpty { antes.logo },
                    jogadores = equipa.jogadores.ifEmpty { antes.jogadores },
                )
                resultado[i] = depois
                mudancas += antes to depois
                atualizadas++
            } else {
                resultado += equipa
                novas++
            }
        }
        return Importacao(ordenar(resultado), novas, atualizadas, mudancas)
    }
}
