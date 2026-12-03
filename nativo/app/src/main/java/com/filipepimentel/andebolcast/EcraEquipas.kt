package com.filipepimentel.andebolcast

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/** A lista de equipas guardada no telemóvel. */
class ListaEquipas(contexto: Context) {
    private val ficheiro = File(contexto.filesDir, "equipas.json")

    var equipas: List<EquipaGuardada> =
        if (ficheiro.exists()) Equipas.ler(ficheiro.readText()) else emptyList()
        private set

    /** Devolve false se não for possível escrever no telemóvel. */
    fun substituir(novas: List<EquipaGuardada>): Boolean {
        equipas = Equipas.ordenar(novas)
        return runCatching {
            val provisorio = File(ficheiro.path + ".novo")
            provisorio.writeText(Equipas.escrever(equipas))
            check(provisorio.renameTo(ficheiro))
        }.isSuccess
    }
}

/** Janela "Equipas": escolher casa e fora, criar, editar, apagar, exportar e importar. */
class EcraEquipas(
    private val atividade: Activity,
    private val lista: ListaEquipas,
    private val jogo: Jogo,
    private val aMudarJogo: () -> Unit,
    private val pedirLogo: () -> Unit,
    private val pedirExportacao: () -> Unit,
    private val pedirImportacao: () -> Unit,
    private val pedirFoto: (Boolean) -> Unit,
    private val pedirFotoDoJogador: () -> Unit,
    private val pedirEquipaPorImagem: (Boolean) -> Unit = {},
    private val aoFechar: () -> Unit,
) {
    private val contexto = atividade.temaDeJanela()
    private val linhas = LinearLayout(contexto).apply { orientation = LinearLayout.VERTICAL }
    private val tituloFormulario = contexto.titulo("Nova equipa")
    private val sigla = contexto.campo("", "equipa-sigla", Jogo.MAXIMO_NOME, "Sigla (máx. 10)")
    private val nome = contexto.campo("", "equipa-nome", Equipas.MAXIMO_NOME_COMPLETO, "Nome completo ou escalão (opcional)")
    private val cor = EscolhaDeCor(contexto, AZUL, comCodigo = true)
    private val imagemLogo = ImageView(contexto)
    private val botaoRemoverLogo = contexto.botao("Remover logótipo", "equipa-sem-logo") { mostrarLogo("") }
    private val estadoFormulario = TextView(contexto).apply { setTextColor(0xFFFCA5A5.toInt()) }
    private val estadoFicheiro = TextView(contexto).apply { tag = "estado-ficheiro" }
    private val botaoGuardar = contexto.botao("Adicionar equipa", "equipa-guardar", AZUL) { guardarEquipa() }
    private val botaoCancelar = contexto.botao("Cancelar edição", "equipa-cancelar") { limparFormulario() }
    private var aEditar: String? = null
    private var logo = ""
    private var janela: Dialog? = null

    fun mostrar() {
        fun coluna() = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(contexto.dp(10), contexto.dp(4), contexto.dp(10), contexto.dp(10))
        }
        val formulario = coluna().apply {
            addView(tituloFormulario)
            addView(contexto.titulo("Importar nome e logótipo"))
            addView(contexto.linha(
                contexto.botao("📷 Foto", "equipa-foto") { pedirEquipaPorImagem(true) },
                contexto.botao("🖼 Imagem", "equipa-imagem") { pedirEquipaPorImagem(false) },
                contexto.botao("🔎 Web", "equipa-web") { EcraPesquisaEquipa(atividade, ::equipaEncontrada).mostrar() },
            ))
            addView(sigla)
            addView(nome)
            addView(contexto.titulo("Cor"))
            addView(cor.vista)
            addView(contexto.titulo("Logótipo (opcional)"))
            addView(contexto.linha(contexto.botao("Escolher logótipo", "equipa-logo") { pedirLogo() }, botaoRemoverLogo))
            addView(imagemLogo, LinearLayout.LayoutParams(contexto.dp(64), contexto.dp(64)))
            addView(estadoFormulario)
            addView(botaoGuardar, contexto.margens(MATCH_PARENT))
            addView(botaoCancelar, contexto.margens(MATCH_PARENT))
            addView(contexto.titulo("Passar a lista para outro telemóvel"))
            addView(contexto.linha(
                contexto.botao("⬆️ Exportar", "equipas-exportar") { pedirExportacao() },
                contexto.botao("⬇️ Importar", "equipas-importar") { pedirImportacao() },
            ))
            addView(estadoFicheiro)
        }
        val listagem = coluna().apply { addView(linhas) }

        val deitado = atividade.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val corpo: View = if (deitado) {
            LinearLayout(contexto).apply {
                for (parte in listOf(listagem, formulario)) {
                    addView(
                        ScrollView(contexto).apply { addView(parte) },
                        LinearLayout.LayoutParams(0, MATCH_PARENT, 1f),
                    )
                }
            }
        } else {
            ScrollView(contexto).apply {
                addView(coluna().apply {
                    addView(listagem)
                    addView(formulario)
                })
            }
        }
        val cabecalho = LinearLayout(contexto).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(contexto.dp(16), contexto.dp(8), contexto.dp(16), contexto.dp(4))
            addView(TextView(contexto).apply {
                text = "👥 Equipas"
                textSize = 20f
                setTextColor(Color.WHITE)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(contexto.botao("✕", "equipas-fechar") { janela?.dismiss() })
        }
        janela = Dialog(atividade, android.R.style.Theme_Material_NoActionBar).apply {
            setContentView(LinearLayout(contexto).apply {
                orientation = LinearLayout.VERTICAL
                fitsSystemWindows = true
                setBackgroundColor(0xFF090D16.toInt())
                addView(cabecalho)
                addView(corpo, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            })
            window?.setLayout(MATCH_PARENT, MATCH_PARENT)
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setOnDismissListener { aoFechar() }
            show()
        }
        limparFormulario()
        desenharLista()
    }

    // ---------- Resultados das escolhas de ficheiros ----------

    fun logoEscolhido(novo: String?) {
        if (novo == null) {
            estadoFormulario.text = "Não foi possível ler essa imagem. Experimente um PNG ou JPG."
        } else {
            estadoFormulario.text = ""
            mostrarLogo(novo)
        }
    }

    fun aLerEquipa() {
        estadoFormulario.setTextColor(0xFFFCD34D.toInt())
        estadoFormulario.text = "A ler o nome e o logótipo…"
    }

    /** Resultado da leitura de uma imagem de equipa: preenche o nome e o logótipo e deixa a sigla em branco. */
    fun equipaLida(lida: LeitorFoto.EquipaImagem?) {
        if (lida == null) {
            estadoFormulario.setTextColor(0xFFFCA5A5.toInt())
            estadoFormulario.text = "Não foi possível ler essa imagem. Experimente um PNG ou JPG."
            return
        }
        if (lida.nome.isEmpty() && lida.logo.isEmpty()) {
            estadoFormulario.setTextColor(0xFFFCA5A5.toInt())
            estadoFormulario.text = "Não encontrei nome nem logótipo. Preencha à mão ou use a pesquisa na web."
            return
        }
        equipaEncontrada(lida.nome, lida.logo)
        if (lida.nome.isEmpty()) estadoFormulario.text = "Logótipo lido, mas não encontrei o nome. Preencha a sigla e o nome."
    }

    /** Equipa escolhida na pesquisa: preenche o nome e o logótipo e deixa a sigla em branco. */
    private fun equipaEncontrada(nomeEncontrado: String, logoEncontrado: String) {
        limparFormulario()
        nome.setText(nomeEncontrado.take(Equipas.MAXIMO_NOME_COMPLETO))
        mostrarLogo(logoEncontrado)
        sigla.requestFocus()
        estadoFormulario.setTextColor(0xFF6EE7B7.toInt())
        estadoFormulario.text = "Nome e logótipo preenchidos. Escreva a sigla (a que aparece no marcador) e carregue em Adicionar."
    }

    fun importar(texto: String?) {
        val resultado = texto?.let { Equipas.importar(it, lista.equipas) }
        if (resultado == null) {
            estado("Esse ficheiro não tem equipas do AndebolCast.", false)
            return
        }
        // As equipas que estão no marcador acompanham a atualização
        for ((antes, depois) in resultado.mudancas) atualizarMarcador(antes, depois)
        val guardada = lista.substituir(resultado.lista)
        limparFormulario()
        desenharLista()
        if (guardada) {
            estado("Importação concluída: ${resultado.novas} nova(s), ${resultado.atualizadas} atualizada(s).", true)
        } else {
            estado("Não foi possível guardar no telemóvel.", false)
        }
    }

    // ---------- Jogadores ----------

    private var jogadoresAberta: EcraJogadores? = null

    private fun abrirJogadores(e: EquipaGuardada) {
        jogadoresAberta = EcraJogadores(
            atividade, e, pedirFoto, pedirFotoDoJogador,
            aGuardar = { jogadores ->
                val nova = e.copy(jogadores = jogadores)
                val guardada = lista.substituir(lista.equipas.map { if (it.id == e.id) nova else it })
                desenharLista()
                guardada
            },
            aoFechar = { jogadoresAberta = null },
        ).also { it.mostrar() }
    }

    fun fotoDoJogador(imagem: android.net.Uri?) {
        jogadoresAberta?.fotoDoJogador(imagem)
    }

    fun aLerFoto() {
        jogadoresAberta?.aLer()
    }

    /** Resultado da leitura de uma foto; null se não foi possível ler. */
    fun fotoLida(lida: ListaLida?) {
        jogadoresAberta?.fotoLida(lida)
    }

    fun estado(texto: String, bom: Boolean) {
        estadoFicheiro.text = texto
        estadoFicheiro.setTextColor(if (bom) 0xFF6EE7B7.toInt() else 0xFFFCA5A5.toInt())
    }

    // ---------- Lista e formulário ----------

    private fun noMarcador(e: EquipaGuardada, onde: Equipa) =
        onde.nome == e.sigla && onde.cor == e.cor && onde.logo == e.logo

    private fun usar(e: EquipaGuardada, onde: Equipa) {
        onde.nome = e.sigla
        onde.cor = e.cor
        onde.logo = e.logo
        aMudarJogo()
    }

    private fun atualizarMarcador(antes: EquipaGuardada, depois: EquipaGuardada) {
        val onde = listOf(jogo.casa, jogo.fora).filter { noMarcador(antes, it) }
        onde.forEach { usar(depois, it) }
    }

    private fun desenharLista() {
        linhas.removeAllViews()
        if (lista.equipas.isEmpty()) {
            linhas.addView(TextView(contexto).apply { text = "Ainda não há equipas. Crie a primeira no formulário." })
            return
        }
        for (e in lista.equipas) {
            val identificacao = LinearLayout(contexto).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(View(contexto).apply { pintar(e.cor, 4) }, contexto.margens(contexto.dp(10), contexto.dp(36)))
                Logotipos.redondo(e.logo)?.let { imagem ->
                    addView(
                        ImageView(contexto).apply { setImageBitmap(imagem) },
                        contexto.margens(contexto.dp(36), contexto.dp(36)),
                    )
                }
                addView(TextView(contexto).apply {
                    text = if (e.nome.isEmpty()) e.sigla else "${e.sigla}\n${e.nome}"
                    setTextColor(Color.WHITE)
                    textSize = 15f
                }, contexto.margens())
            }
            fun escolher(texto: String, marca: String, onde: Equipa) =
                contexto.botao(texto, "$marca-${e.sigla}", if (noMarcador(e, onde)) VERDE else ESCURO) {
                    usar(e, onde)
                    desenharLista()
                }
            val botoes = contexto.linha(
                escolher("Casa", "casa", jogo.casa),
                escolher("Fora", "fora", jogo.fora),
                contexto.botao(if (e.jogadores.isEmpty()) "👕" else "👕 ${e.jogadores.size}", "jogadores-${e.sigla}") { abrirJogadores(e) },
                contexto.botao("✎", "editar-${e.sigla}") { editar(e) },
                contexto.botao("🗑", "apagar-${e.sigla}") { apagar(e) },
            )
            linhas.addView(contexto.coluna(Gravity.START, identificacao, botoes).apply {
                background = GradientDrawable().apply {
                    setColor(0xFF111827.toInt())
                    cornerRadius = contexto.dp(12).toFloat()
                }
            }, contexto.margens(MATCH_PARENT))
        }
    }

    private fun mostrarLogo(novo: String) {
        logo = novo
        val imagem = Logotipos.redondo(novo)
        imagemLogo.setImageBitmap(imagem)
        imagemLogo.visibility = if (imagem != null) View.VISIBLE else View.GONE
        botaoRemoverLogo.visibility = if (imagem != null) View.VISIBLE else View.GONE
    }

    private fun limparFormulario() {
        aEditar = null
        sigla.setText("")
        nome.setText("")
        cor.escolher(AZUL)
        mostrarLogo("")
        estadoFormulario.text = ""
        tituloFormulario.text = "Nova equipa"
        botaoGuardar.text = "Adicionar equipa"
        botaoCancelar.visibility = View.GONE
    }

    private fun editar(e: EquipaGuardada) {
        limparFormulario()
        aEditar = e.id
        sigla.setText(e.sigla)
        nome.setText(e.nome)
        cor.escolher(e.cor)
        mostrarLogo(e.logo)
        tituloFormulario.text = "Editar ${e.sigla}"
        botaoGuardar.text = "Guardar alterações"
        botaoCancelar.visibility = View.VISIBLE
        sigla.requestFocus()
    }

    private fun guardarEquipa() {
        val s = sigla.text.toString().trim().uppercase()
        val n = nome.text.toString().trim()
        if (s.isEmpty()) {
            estadoFormulario.text = "Escreva a sigla da equipa."
            return
        }
        if (lista.equipas.any { it.id != aEditar && Equipas.mesma(it, s, n) }) {
            estadoFormulario.text = "Já existe uma equipa com esta sigla e este nome."
            return
        }
        val antiga = lista.equipas.firstOrNull { it.id == aEditar }
        val nova = EquipaGuardada(antiga?.id ?: Equipas.novoId(), s, n, cor.cor, logo, antiga?.jogadores.orEmpty())
        if (antiga != null) atualizarMarcador(antiga, nova)
        val guardada = lista.substituir(lista.equipas.filter { it.id != nova.id } + nova)
        limparFormulario()
        desenharLista()
        if (!guardada) estadoFormulario.text = "Não foi possível guardar no telemóvel."
    }

    private fun apagar(e: EquipaGuardada) {
        val quem = if (e.nome.isEmpty()) e.sigla else "${e.sigla} (${e.nome})"
        atividade.confirmar(
            "Apagar equipa?", "$quem sai da lista. O jogo atual não é alterado.", "Apagar", {},
        ) {
            lista.substituir(lista.equipas.filter { it.id != e.id })
            limparFormulario()
            desenharLista()
        }
    }
}
