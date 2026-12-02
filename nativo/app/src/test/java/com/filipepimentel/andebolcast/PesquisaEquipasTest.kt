package com.filipepimentel.andebolcast

import org.junit.Assert.assertEquals
import org.junit.Test

class PesquisaEquipasTest {
    @Test
    fun wikipediaOrdenaPelaPesquisaEIgnoraSemImagem() {
        val json = """{"query":{"pages":{
            "20":{"pageid":20,"title":"Associação Académica (andebol)","index":2,"thumbnail":{"source":"https://x/b.png","width":300,"height":300}},
            "10":{"pageid":10,"title":"ABC de Braga","index":1,"thumbnail":{"source":"https://x/a.png","width":300,"height":300}},
            "30":{"pageid":30,"title":"Sem imagem","index":3}}}}"""
        assertEquals(
            listOf(ResultadoEquipa("ABC de Braga", "https://x/a.png"), ResultadoEquipa("Associação Académica", "https://x/b.png")),
            PesquisaEquipas.lerWikipedia(json),
        )
    }

    @Test
    fun commonsLimpaONomeDoFicheiro() {
        val json = """{"query":{"pages":{"1":{"title":"File:Logo_ABC_Braga.svg","index":1,
            "imageinfo":[{"thumburl":"https://x/logo.svg.png"}]}}}}"""
        assertEquals(listOf(ResultadoEquipa("Logo ABC Braga", "https://x/logo.svg.png")), PesquisaEquipas.lerCommons(json))
    }

    @Test
    fun respostaInvalidaDaListaVazia() {
        assertEquals(emptyList<ResultadoEquipa>(), PesquisaEquipas.lerWikipedia("não é json"))
        assertEquals(emptyList<ResultadoEquipa>(), PesquisaEquipas.lerCommons("{}"))
    }
}
