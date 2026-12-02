package com.filipepimentel.andebolcast

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Janela "Jogadores" de uma equipa: lista editável, que também se enche a partir de uma foto da lista de participantes. */
class EcraJogadores(
    private val atividade: Activity,
    private val equipa: EquipaGuardada,
    /** Pede a foto: true para tirar uma foto, false para escolher uma imagem. */
    private val pedirFoto: (Boolean) -> Unit,
    private val pedirFotoDoJogador: () -> Unit,
    private val aGuardar: (List<Jogador>) -> Boolean,
    private val aoFechar: () -> Unit,
) {
    private val contexto = atividade.temaDeJanela()
    private val rascunho = Equipas.limparJogadores(equipa.jogadores).map { Linha(it.numero, it.nome, it.foto) }.toMutableList()
    private var guardado = Equipas.limparJogadores(equipa.jogadores)
    private val linhas = LinearLayout(contexto).apply { orientation = LinearLayout.VERTICAL }
    private val estado = TextView(contexto).apply {
        tag = "jogadores-estado"
        text = "Fotografe a lista de participantes de perto, a direito e com boa luz. Toque na foto de um jogador para a mudar; mantenha para a tirar."
        setTextColor(0xFFCBD5E1.toInt())
    }
    private val estadoGuardar = TextView(contexto).apply { setTextColor(0xFFFCA5A5.toInt()) }
    private val encontrados = LinearLayout(contexto).apply {
        orientation = LinearLayout.VERTICAL
        visibility = android.view.View.GONE
    }
    private val botaoFoto = contexto.botao("📷 Tirar foto", "jogadores-foto") { pedirFoto(true) }
    private val botaoImagem = contexto.botao("🖼️ Escolher imagem", "jogadores-imagem") { pedirFoto(false) }
    private var janela: Dialog? = null
    private var lida: ListaLida? = null
    private var coluna: Int? = null // null = todas

    private class Linha(var numero: String, var nome: String, var foto: String = "")

    private var aDarFoto: Linha? = null

    /** Foto escolhida na galeria para o jogador tocado; null se não abriu. */
    fun fotoDoJogador(imagem: android.net.Uri?) {
        val linha = aDarFoto ?: return
        aDarFoto = null
        if (imagem == null) return
        val foto = LeitorFoto.miniatura(contexto, imagem)
        if (foto == null) {
            mensagem("Não foi possível abrir essa imagem.")
        } else {
            linha.foto = foto
            desenhar()
        }
    }

    fun mostrar() {
        val corpo = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(contexto.dp(14), contexto.dp(4), contexto.dp(14), contexto.dp(14))
            addView(contexto.linha(botaoFoto, botaoImagem))
            addView(estado)
            addView(encontrados)
            addView(contexto.titulo("Camisola  ·  Nome"))
            addView(linhas)
            addView(contexto.botao("+ Adicionar jogador", "jogadores-novo") { adicionar() }, contexto.margens(MATCH_PARENT))
            addView(estadoGuardar)
            addView(contexto.botao("Guardar jogadores", "jogadores-guardar", AZUL) { guardar() }, contexto.margens(MATCH_PARENT))
        }
        val cabecalho = LinearLayout(contexto).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(contexto.dp(16), contexto.dp(8), contexto.dp(16), contexto.dp(4))
            addView(TextView(contexto).apply {
                text = "👕 ${equipa.sigla}"
                textSize = 20f
                setTextColor(Color.WHITE)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(contexto.botao("✕", "jogadores-fechar") { fechar() })
        }
        janela = Dialog(atividade, android.R.style.Theme_Material_NoActionBar).apply {
            setContentView(LinearLayout(contexto).apply {
                orientation = LinearLayout.VERTICAL
                fitsSystemWindows = true
                setBackgroundColor(0xFF090D16.toInt())
                addView(cabecalho)
                addView(ScrollView(contexto).apply { addView(corpo) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            })
            window?.setLayout(MATCH_PARENT, MATCH_PARENT)
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setOnCancelListener { fechar() }
            setOnKeyListener { _, tecla, evento ->
                if (tecla == android.view.KeyEvent.KEYCODE_BACK && evento.action == android.view.KeyEvent.ACTION_UP) {
                    fechar()
                    true
                } else {
                    false
                }
            }
            setOnDismissListener { aoFechar() }
            show()
        }
        desenhar()
    }

    private fun atuais() = Equipas.limparJogadores(rascunho.map { Jogador(it.numero, it.nome, it.foto) })

    private fun fechar() {
        if (atuais() == guardado) {
            janela?.dismiss()
            return
        }
        atividade.confirmar("Sair sem guardar?", "As alterações à lista de jogadores perdem-se.", "Sair sem guardar", {}) {
            janela?.dismiss()
        }
    }

    private fun mensagem(texto: String, bom: Boolean = false) {
        estado.text = texto
        estado.setTextColor(if (bom) 0xFF6EE7B7.toInt() else 0xFFCBD5E1.toInt())
    }

    private fun ocupado(sim: Boolean) {
        botaoFoto.isEnabled = !sim
        botaoImagem.isEnabled = !sim
        botaoFoto.alpha = if (sim) 0.45f else 1f
        botaoImagem.alpha = if (sim) 0.45f else 1f
    }

    /** Chamado quando começa a leitura da foto. */
    fun aLer() {
        encontrados.visibility = android.view.View.GONE
        lida = null
        ocupado(true)
        mensagem("A ler a lista…")
    }

    /** Resultado da leitura: null se não foi possível ler a imagem. */
    fun fotoLida(resultado: ListaLida?) {
        ocupado(false)
        if (resultado == null) {
            mensagem("Não foi possível ler essa imagem. Tente outra vez.")
        } else if (resultado.jogadores.isEmpty()) {
            mensagem("Não encontrei jogadores com número nesta imagem. Tente de mais perto, a direito e com boa luz.")
        } else {
            lida = resultado
            coluna = if (resultado.colunas == 2) 0 else null
            desenharEncontrados()
            mensagem(
                if (resultado.jogadores.any { it.numero.isEmpty() }) {
                    "Esta lista não traz o número da camisola: depois de a usar, preencha-o à mão. Confirme os nomes."
                } else {
                    "Confirme a lista antes de a usar."
                },
                true,
            )
        }
    }

    private fun escolhidos() = lida?.jogadores.orEmpty().filter { coluna == null || it.coluna == coluna }

    private fun desenharEncontrados() {
        encontrados.removeAllViews()
        val l = lida ?: return
        encontrados.visibility = android.view.View.VISIBLE
        if (l.colunas == 2) {
            encontrados.addView(TextView(contexto).apply {
                text = "A imagem tem duas listas. Qual é a desta equipa?"
                setTextColor(0xFFCBD5E1.toInt())
            })
            encontrados.addView(contexto.linha(
                *listOf(0 to "Esquerda", 1 to "Direita").map { (c, texto) ->
                    val total = l.jogadores.count { it.coluna == c }
                    contexto.botao("$texto ($total)", "jogadores-coluna-$c", if (coluna == c) VERDE else ESCURO) {
                        coluna = c
                        desenharEncontrados()
                    }
                }.toTypedArray(),
            ))
        }
        val lista = escolhidos()
        val comFoto = lista.count { it.foto.isNotEmpty() }
        encontrados.addView(contexto.titulo("Encontrei ${lista.size} jogador(es)" + if (comFoto > 0) " ($comFoto com foto)" else ""))
        encontrados.addView(TextView(contexto).apply {
            tag = "jogadores-encontrados"
            text = lista.joinToString("\n") { "${it.numero.ifEmpty { "?" }}  ${it.nome}" }
            setTextColor(Color.WHITE)
        })
        val temLista = atuais().isNotEmpty()
        val botoes = mutableListOf(
            contexto.botao(if (temLista) "Substituir a lista" else "Usar esta lista", "jogadores-usar", AZUL) { aplicar(false) },
        )
        if (temLista) botoes += contexto.botao("Juntar à lista", "jogadores-juntar") { aplicar(true) }
        botoes += contexto.botao("Ignorar", "jogadores-ignorar") {
            lida = null
            encontrados.visibility = android.view.View.GONE
        }
        encontrados.addView(contexto.linha(*botoes.toTypedArray()))
    }

    private fun aplicar(juntar: Boolean) {
        val novos = escolhidos().map { Linha(it.numero, it.nome, it.foto) }
        if (!juntar) {
            rascunho.clear()
            rascunho.addAll(novos)
        } else {
            // O mesmo número de camisola (ou o mesmo nome sem número) é atualizado
            for (p in novos) {
                val igual = rascunho.firstOrNull {
                    if (p.numero.isNotEmpty()) it.numero == p.numero else it.nome.equals(p.nome, ignoreCase = true)
                }
                if (igual != null) {
                    igual.nome = p.nome
                    if (p.foto.isNotEmpty()) igual.foto = p.foto
                } else {
                    rascunho += p
                }
            }
        }
        rascunho.sortBy { it.numero.toIntOrNull() ?: 100 }
        while (rascunho.size > Equipas.MAXIMO_JOGADORES) rascunho.removeAt(rascunho.size - 1)
        lida = null
        encontrados.visibility = android.view.View.GONE
        desenhar()
        mensagem("Corrija o que for preciso e toque em \"Guardar jogadores\".", true)
    }

    private fun adicionar() {
        if (rascunho.size >= Equipas.MAXIMO_JOGADORES) return
        rascunho += Linha("", "")
        desenhar()
    }

    private fun desenhar() {
        linhas.removeAllViews()
        rascunho.forEachIndexed { i, jogador ->
            val numero = EditText(contexto).apply {
                tag = "jogador-numero-$i"
                inputType = InputType.TYPE_CLASS_NUMBER
                filters = arrayOf(InputFilter.LengthFilter(2))
                setText(jogador.numero)
                gravity = Gravity.CENTER
                setSingleLine()
                addTextChangedListener(depois { jogador.numero = it.replace(Regex("\\D"), "").trimStart('0') })
            }
            val nome = EditText(contexto).apply {
                tag = "jogador-nome-$i"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                filters = arrayOf(InputFilter.LengthFilter(60))
                setText(jogador.nome)
                setSingleLine()
                addTextChangedListener(depois { jogador.nome = it })
            }
            val foto = ImageView(contexto).apply {
                tag = "jogador-foto-$i"
                scaleType = ImageView.ScaleType.CENTER_CROP
                val imagem = if (jogador.foto.isEmpty()) null else LeitorFoto.abrirFoto(jogador.foto)
                if (imagem != null) {
                    setImageBitmap(imagem)
                } else {
                    setImageDrawable(null)
                    pintarRedondo(0xFF1E293B.toInt())
                }
                outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(view: android.view.View, contorno: android.graphics.Outline) {
                        contorno.setOval(0, 0, view.width, view.height)
                    }
                }
                clipToOutline = true
                contentDescription = "Foto do jogador (tocar para escolher, manter para tirar)"
                isClickable = true
                setOnClickListener {
                    aDarFoto = jogador
                    pedirFotoDoJogador()
                }
                setOnLongClickListener {
                    jogador.foto = ""
                    desenhar()
                    true
                }
            }
            val linha = LinearLayout(contexto).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(foto, contexto.margens(contexto.dp(44), contexto.dp(44)))
                addView(numero, LinearLayout.LayoutParams(contexto.dp(64), WRAP_CONTENT))
                addView(nome, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(contexto.botao("✕", "jogador-remover-$i") {
                    rascunho.remove(jogador)
                    desenhar()
                })
            }
            linhas.addView(linha)
        }
    }

    private fun depois(acao: (String) -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: Editable?) = acao(s.toString())
    }

    private fun guardar() {
        val lista = atuais()
        val repetidos = lista.map { it.numero }.filter { it.isNotEmpty() }.groupBy { it }.filter { it.value.size > 1 }.keys
        if (repetidos.isNotEmpty()) {
            estadoGuardar.text = "Há números de camisola repetidos: ${repetidos.joinToString(", ")}."
            return
        }
        estadoGuardar.text = ""
        if (!aGuardar(lista)) {
            estadoGuardar.text = "Não foi possível guardar no telemóvel."
            return
        }
        guardado = lista
        janela?.dismiss()
    }
}
