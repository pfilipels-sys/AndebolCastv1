package com.filipepimentel.andebolcast

import android.app.Activity
import android.app.AlertDialog
import android.os.SystemClock
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView

/** Janela "Opções". */
class EcraOpcoes(
    private val atividade: Activity,
    private val jogo: Jogo,
    private val definicoes: Definicoes,
    private val aGravar: Boolean,
    /** Texto sobre o zoom desta câmara, ou null se a câmara não estiver ligada. */
    private val zoom: String?,
    private val mostrarCamaras: () -> Unit,
    private val aoGuardar: (mudouCamara: Boolean) -> Unit,
    private val aoFechar: () -> Unit,
) {
    fun mostrar() {
        val contexto = atividade.temaDeJanela()
        val conteudo = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(contexto.dp(20), contexto.dp(8), contexto.dp(20), contexto.dp(8))
        }

        fun campos(rotulo: String, equipa: Equipa): Pair<EditText, EscolhaDeCor> {
            conteudo.addView(contexto.titulo(rotulo))
            val nome = contexto.campo(equipa.nome, "nome-$rotulo", Jogo.MAXIMO_NOME)
            val cor = EscolhaDeCor(contexto, equipa.cor)
            conteudo.addView(nome)
            conteudo.addView(cor.vista)
            return nome to cor
        }
        val casa = campos("Equipa da casa", jogo.casa)
        val fora = campos("Equipa de fora", jogo.fora)

        conteudo.addView(contexto.titulo("Tempo inicial (minutos : segundos)"))
        fun numero(valor: Int, marca: String) = EditText(contexto).apply {
            setText(valor.toString())
            tag = marca
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(InputFilter.LengthFilter(2))
            minWidth = contexto.dp(64)
        }
        val minutos = numero(jogo.segundos / 60, "minutos")
        val segundos = numero(jogo.segundos % 60, "segundos")
        val minutosAoAbrir = minutos.text.toString()
        val segundosAoAbrir = segundos.text.toString()
        conteudo.addView(contexto.linha(minutos, TextView(contexto).apply { text = ":" }, segundos))

        conteudo.addView(contexto.titulo("Posição do marcador"))
        val posicao = Spinner(contexto).apply {
            adapter = ArrayAdapter(
                contexto, android.R.layout.simple_spinner_dropdown_item, Posicao.entries.map { it.titulo },
            )
            setSelection(jogo.posicao.ordinal)
        }
        conteudo.addView(posicao)

        fun grupo(titulo: String, marca: String, valores: List<Pair<String, String>>, atual: String): () -> String {
            conteudo.addView(contexto.titulo(titulo))
            val grupo = RadioGroup(contexto)
            val botoes = valores.map { (valor, texto) ->
                RadioButton(contexto).apply {
                    id = View.generateViewId()
                    text = texto
                    tag = "$marca-$valor"
                    isEnabled = !aGravar
                    grupo.addView(this)
                    if (valor == atual) grupo.check(id)
                }
            }
            conteudo.addView(grupo)
            return { valores.getOrNull(botoes.indexOfFirst { it.isChecked })?.first ?: atual }
        }
        val proporcao = grupo(
            "Proporção da gravação", "proporcao",
            Proporcao.entries.map { it.name to it.titulo }, definicoes.proporcao.name,
        )
        val qualidade = grupo(
            "Qualidade do vídeo", "qualidade",
            listOf("720" to "720p (HD)", "1080" to (if (Licenca.pro) "1080p (Full HD)" else "1080p (Full HD) 🔒 Pro")),
            if (Licenca.pro) definicoes.qualidade else "720",
        )

        fun escolha(texto: String, marca: String, ligada: Boolean) = CheckBox(contexto).apply {
            text = texto
            tag = marca
            isChecked = ligada
            conteudo.addView(this)
        }
        conteudo.addView(contexto.titulo("Outras opções"))
        val emblema = escolha("Mostrar logótipo AndebolCast no marcador do vídeo", "emblema", jogo.mostrarEmblema)
        val destaques = escolha("Botão Destaque (10 s antes e 10 s depois)", "destaques-ligados", definicoes.destaques)
        conteudo.addView(android.widget.Button(contexto).apply {
            tag = "pro"
            text = if (Licenca.pro) "✅ Versão Pro ativa" else "🔒 Versão Pro: introduzir código"
            isEnabled = !Licenca.pro
            setOnClickListener {
                Licenca.pedir(atividade, "Destaques, jogadores e apresentação, comando remoto, 1080p e zoom") {
                    text = "✅ Versão Pro ativa"
                    isEnabled = false
                }
            }
        })
        val avisarVersoes = escolha("Avisar quando houver uma versão nova para descarregar", "avisar-versoes", definicoes.avisarVersoes)

        zoom?.let { texto ->
            conteudo.addView(TextView(contexto).apply {
                text = texto
                tag = "limites-zoom"
                setPadding(0, contexto.dp(12), 0, contexto.dp(4))
            })
            conteudo.addView(
                contexto.botao("Informação das câmaras", "info-camaras") { mostrarCamaras() },
                contexto.margens(),
            )
        }

        var janela: AlertDialog? = null
        val novo = contexto.botao("Novo jogo (zerar resultado e tempo)", "novo-jogo", VERMELHO) {
            atividade.confirmar(
                "Começar um novo jogo?", "O resultado, o tempo, a parte e as exclusões voltam a zero.",
                "Novo jogo", aoFechar,
            ) {
                jogo.novoJogo()
                aoGuardar(false)
                janela?.dismiss()
            }
        }
        conteudo.addView(novo, contexto.margens())

        janela = AlertDialog.Builder(contexto)
            .setTitle("Opções")
            .setView(ScrollView(contexto).apply { addView(conteudo) })
            .setPositiveButton("Guardar") { _, _ ->
                fun aplicar(equipa: Equipa, c: Pair<EditText, EscolhaDeCor>) {
                    val nome = c.first.text.toString().trim().uppercase()
                    if (nome.isNotEmpty()) {
                        // Outro nome é outra equipa: o logótipo deixa de servir
                        if (nome != equipa.nome) equipa.logo = ""
                        equipa.nome = nome
                    }
                    equipa.cor = c.second.cor
                }
                aplicar(jogo.casa, casa)
                aplicar(jogo.fora, fora)
                val m = minutos.text.toString()
                val s = segundos.text.toString()
                if (m != minutosAoAbrir || s != segundosAoAbrir) {
                    val total = (m.toIntOrNull() ?: 0) * 60 + (s.toIntOrNull() ?: 0).coerceAtMost(59)
                    jogo.definirTempo(total, SystemClock.elapsedRealtime())
                }
                jogo.posicao = Posicao.entries[posicao.selectedItemPosition]
                jogo.mostrarEmblema = emblema.isChecked
                definicoes.destaques = destaques.isChecked
                definicoes.avisarVersoes = avisarVersoes.isChecked
                var mudouCamara = false
                if (!aGravar) {
                    val novaQualidade = qualidade().let { if (it == "1080" && !Licenca.pro) "720" else it }
                    val novaProporcao = Proporcao.valueOf(proporcao())
                    mudouCamara = novaQualidade != definicoes.qualidade || novaProporcao != definicoes.proporcao
                    definicoes.qualidade = novaQualidade
                    definicoes.proporcao = novaProporcao
                }
                aoGuardar(mudouCamara)
            }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener { aoFechar() }
            .show()
    }
}
