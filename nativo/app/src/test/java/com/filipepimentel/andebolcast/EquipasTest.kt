package com.filipepimentel.andebolcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EquipasTest {
    private val logo = "data:image/png;base64,iVBORw0KGgo="

    /** Ficheiro no formato que a aplicação web exporta. */
    private val ficheiro = """{"app":"AndebolCast","teams":[
        {"code":"garrett","name":"Juvenis","color":"#16A34A","logo":"$logo"},
        {"code":"ABC","name":"","color":"#000000","logo":"http://exemplo/x.png"},
        {"code":"","name":"sem sigla","color":"#000000"},
        {"code":"MAU","color":"vermelho"}]}"""

    @Test
    fun importaOFicheiroDaAplicacaoWeb() {
        val r = Equipas.importar(ficheiro, emptyList())!!
        assertEquals(2, r.novas)
        assertEquals(listOf("ABC", "GARRETT"), r.lista.map { it.sigla })
        assertEquals(0xFF16A34A.toInt(), r.lista[1].cor)
        assertEquals(logo, r.lista[1].logo)
        assertEquals("", r.lista[0].logo)
    }

    @Test
    fun atualizaEquipasRepetidasSemPerderOLogotipo() {
        val antiga = EquipaGuardada("x", "GARRETT", "juvenis", -1, logo)
        val novo = """{"teams":[{"code":"GARRETT","name":"Juvenis","color":"#dc2626","logo":""}]}"""
        val r = Equipas.importar(novo, listOf(antiga))!!
        assertEquals(1, r.atualizadas)
        assertEquals(0, r.novas)
        assertEquals("x", r.lista.single().id)
        assertEquals(logo, r.lista.single().logo)
        assertEquals(0xFFDC2626.toInt(), r.lista.single().cor)
    }

    @Test
    fun recusaOutrosFicheiros() {
        assertNull(Equipas.importar("olá", emptyList()))
        assertNull(Equipas.importar("""{"teams":[]}""", emptyList()))
    }

    @Test
    fun guardaEVoltaALer() {
        val lista = listOf(EquipaGuardada("1", "CASFM", "Seniores", 0xFF1D4ED8.toInt(), logo))
        assertEquals(lista, Equipas.ler(Equipas.escrever(lista)))
        assertEquals(lista.map { it.sigla }, Equipas.importar(Equipas.exportar(lista), emptyList())!!.lista.map { it.sigla })
    }

    @Test
    fun nomeDoDestaque() {
        val j = Jogo()
        j.segundos = 754
        j.casa.golos = 12
        j.fora.golos = 10
        assertEquals("CASFM vs FORA 12-10 Contra ataque", j.nomeDestaque("Contra ataque"))
        assertEquals("CASFM vs FORA 12-10 Destaque", j.nomeDestaque())
        assertEquals(5, Jogo.TIPOS_DESTAQUE.size)
    }
}
