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
    private val pedirLogoPatrocinio: () -> Unit,
    private val aoGuardar: (mudouCamara: Boolean) -> Unit,
    private val aoFechar: () -> Unit,
) {
    private var logoDoPatrocinio = definicoes.patrocinioLogo
    private var imagemPatrocinio: android.widget.ImageView? = null
    private var estadoPatrocinio: TextView? = null

    private fun desenharLogoPatrocinio() {
        val imagem = Logotipos.foto(logoDoPatrocinio)
        imagemPatrocinio?.setImageBitmap(imagem)
        imagemPatrocinio?.visibility = if (imagem != null) View.VISIBLE else View.GONE
    }

    /** Resultado da escolha do logótipo do patrocinador; null se não foi possível ler a imagem. */
    fun logoPatrocinio(novo: String?) {
        if (novo == null) {
            estadoPatrocinio?.text = "Não foi possível ler essa imagem. Experimente um PNG ou JPG."
        } else {
            estadoPatrocinio?.text = ""
            logoDoPatrocinio = novo
            desenharLogoPatrocinio()
        }
    }

    fun mostrar() {
        val contexto = atividade.temaDeJanela()
        val pagina = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(contexto.dp(14), contexto.dp(8), contexto.dp(14), contexto.dp(8))
        }
        var conteudo = pagina

        /** Abre uma caixa de cantos arredondados; o que se acrescentar a seguir fica lá dentro. */
        fun caixa() {
            val c = LinearLayout(contexto).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(contexto.dp(14), contexto.dp(4), contexto.dp(14), contexto.dp(12))
                pintar(0xFF111827.toInt(), 16)
            }
            pagina.addView(c, LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, contexto.dp(6), 0, contexto.dp(6)) })
            conteudo = c
        }

        fun campos(rotulo: String, equipa: Equipa): Pair<EditText, EscolhaDeCor> {
            caixa()
            conteudo.addView(contexto.titulo(rotulo))
            val nome = contexto.campo(equipa.nome, "nome-$rotulo", Jogo.MAXIMO_NOME)
            val cor = EscolhaDeCor(contexto, equipa.cor)
            conteudo.addView(nome)
            conteudo.addView(cor.vista)
            return nome to cor
        }
        val casa = campos("Equipa da casa", jogo.casa)
        val fora = campos("Equipa de fora", jogo.fora)

        caixa()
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

        fun grupo(titulo: String, marca: String, valores: List<Pair<String, String>>, atual: String, nova: Boolean = false): () -> String {
            if (nova) caixa()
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
            Proporcao.entries.map { it.name to it.titulo }, definicoes.proporcao.name, nova = true,
        )
        val qualidade = grupo(
            "Qualidade do vídeo", "qualidade",
            listOf("720" to "720p (HD)", "1080" to "1080p (Full HD)"), definicoes.qualidade,
        )

        fun escolha(texto: String, marca: String, ligada: Boolean) = CheckBox(contexto).apply {
            text = texto
            tag = marca
            isChecked = ligada
            conteudo.addView(this)
        }
        caixa()
        conteudo.addView(contexto.titulo("Rodapé do patrocinador"))
        val patrocinioTexto = contexto.campo(definicoes.patrocinioTexto, "patrocinio-texto", 200, "Texto a rolar (vazio = só o logótipo)")
            .apply { inputType = android.text.InputType.TYPE_CLASS_TEXT }
        conteudo.addView(patrocinioTexto)
        imagemPatrocinio = android.widget.ImageView(contexto).apply { tag = "patrocinio-logo-imagem" }
        conteudo.addView(imagemPatrocinio, LinearLayout.LayoutParams(contexto.dp(120), contexto.dp(48)))
        estadoPatrocinio = TextView(contexto).apply { setTextColor(0xFFFCA5A5.toInt()) }
        conteudo.addView(contexto.linha(
            contexto.botao("Logótipo do patrocinador", "patrocinio-logo") { if (!aGravar) pedirLogoPatrocinio() }.apply { isEnabled = !aGravar },
            contexto.botao("Remover logótipo", "patrocinio-sem-logo") { logoDoPatrocinio = ""; desenharLogoPatrocinio() },
        ))
        conteudo.addView(estadoPatrocinio)
        desenharLogoPatrocinio()
        caixa()
        conteudo.addView(contexto.titulo("Emitir em direto (YouTube)"))
        val direto = escolha("Emitir também em direto quando começo a gravar", "direto", definicoes.direto)
        conteudo.addView(contexto.titulo("Conta Google (recomendado)"))
        val ytCliente = contexto.campo(definicoes.youtubeCliente, "youtube-cliente", 120, "ID de cliente do Google")
            .apply { inputType = android.text.InputType.TYPE_CLASS_TEXT }
        val ytSegredo = contexto.campo(definicoes.youtubeSegredo, "youtube-segredo", 80, "Segredo do cliente")
            .apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD }
        conteudo.addView(ytCliente)
        conteudo.addView(ytSegredo)
        val ytEstado = TextView(contexto).apply { tag = "youtube-estado" }
        fun estadoDaConta() {
            val ligada = definicoes.youtubeFicha.isNotBlank()
            ytEstado.text = if (ligada) "✓ Conta ligada: o direto é criado e iniciado sozinho." else "Sem conta ligada."
            ytEstado.setTextColor(if (ligada) 0xFF86EFAC.toInt() else 0xFFCBD5E1.toInt())
        }
        estadoDaConta()
        conteudo.addView(ytEstado)
        conteudo.addView(contexto.linha(
            contexto.botao("Entrar com a conta Google", "youtube-entrar") {
                val cid = ytCliente.text.toString().trim()
                val seg = ytSegredo.text.toString().trim()
                if (cid.isEmpty() || seg.isEmpty()) {
                    android.widget.Toast.makeText(contexto, "Preencha o ID de cliente e o segredo.", android.widget.Toast.LENGTH_LONG).show()
                } else {
                    EntradaGoogle.iniciar(atividade, ContaYouTube(cid, seg)) { ficha ->
                        definicoes.youtubeCliente = cid
                        definicoes.youtubeSegredo = seg
                        definicoes.youtubeFicha = ficha
                        estadoDaConta()
                        aoGuardar(false)
                    }
                }
            },
            contexto.botao("Sair", "youtube-sair") {
                definicoes.youtubeFicha = ""
                estadoDaConta()
                aoGuardar(false)
            },
        ))
        val ytPrivacidade = grupo(
            "Quem vê o direto", "youtube-privacidade",
            listOf("public" to "Pública", "unlisted" to "Não listada (só com a ligação)", "private" to "Privada"), definicoes.youtubePrivacidade,
        )
        conteudo.addView(contexto.titulo("Ou, sem conta: chave de transmissão"))
        val diretoUrl = contexto.campo(definicoes.diretoUrl, "direto-url", 200, "Endereço do servidor")
            .apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI }
        conteudo.addView(diretoUrl)
        val diretoChave = contexto.campo(definicoes.diretoChave, "direto-chave", 80, "Chave de transmissão")
            .apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD }
        conteudo.addView(diretoChave)
        conteudo.addView(TextView(contexto).apply {
            text = "No YouTube Studio, em Criar → Transmitir em direto, copie a \"Chave de transmissão\". " +
                "Precisa de boa rede (cerca de 3 Mbps de envio). A gravação no telemóvel continua igual."
            setTextColor(0xFFCBD5E1.toInt())
            textSize = 12f
        })
        caixa()
        conteudo.addView(contexto.titulo("Outras opções"))
        val emblema = escolha("Mostrar logótipo AndebolCast no marcador do vídeo", "emblema", jogo.mostrarEmblema)
        val destaques = escolha("Botão Destaque (10 s antes e 10 s depois)", "destaques-ligados", definicoes.destaques)
        val marcaGolo = escolha("Marca de água no vídeo durante 2 s quando há golo", "marca-golo", definicoes.marcaGolo)
        val avisarVersoes = escolha("Avisar quando houver uma versão nova para descarregar", "avisar-versoes", definicoes.avisarVersoes)

        caixa()
        val textoTransparencia = TextView(contexto).apply { setPadding(0, contexto.dp(12), 0, 0) }
        val transparencia = android.widget.SeekBar(contexto).apply {
            tag = "transparencia-botoes"
            max = 100
            progress = definicoes.transparenciaBotoes
            fun mostrar() { textoTransparencia.text = "Transparência dos botões: $progress%" }
            mostrar()
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: android.widget.SeekBar?, p: Int, deUtilizador: Boolean) = mostrar()
                override fun onStartTrackingTouch(s: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(s: android.widget.SeekBar?) {}
            })
        }
        conteudo.addView(textoTransparencia)
        conteudo.addView(transparencia)

        zoom?.let { texto ->
            caixa()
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
        pagina.addView(novo, contexto.margens())

        janela = AlertDialog.Builder(contexto)
            .setTitle("Opções")
            .setView(ScrollView(contexto).apply { addView(pagina) })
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
                definicoes.marcaGolo = marcaGolo.isChecked
                definicoes.transparenciaBotoes = transparencia.progress
                definicoes.patrocinioTexto = patrocinioTexto.text.toString().trim()
                definicoes.patrocinioLogo = logoDoPatrocinio
                val diretoAntes = Triple(definicoes.direto, definicoes.diretoUrl, definicoes.diretoChave)
                if (!aGravar) {
                    definicoes.direto = direto.isChecked
                    definicoes.diretoUrl = diretoUrl.text.toString().trim().ifBlank { EnderecoDireto.YOUTUBE }
                    definicoes.diretoChave = diretoChave.text.toString().trim()
                    definicoes.youtubeCliente = ytCliente.text.toString().trim()
                    definicoes.youtubeSegredo = ytSegredo.text.toString().trim()
                    definicoes.youtubePrivacidade = ytPrivacidade()
                }
                var mudouCamara = false
                if (!aGravar) {
                    val novaQualidade = qualidade()
                    val novaProporcao = Proporcao.valueOf(proporcao())
                    mudouCamara = novaQualidade != definicoes.qualidade || novaProporcao != definicoes.proporcao
                    definicoes.qualidade = novaQualidade
                    definicoes.proporcao = novaProporcao
                    if (definicoes.direto != diretoAntes.first) mudouCamara = true
                }
                aoGuardar(mudouCamara)
            }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener { aoFechar() }
            .show()
    }
}
