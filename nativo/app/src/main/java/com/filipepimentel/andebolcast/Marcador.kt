package com.filipepimentel.andebolcast

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Duração da marca de água do golo. */
const val DURACAO_MARCA_MS = 2000L

/** Desenha o marcador numa imagem com [largura] x [altura] pontos, já na posição direita. */
class Marcador(private val emblema: Bitmap? = null, private val marca: Bitmap? = null) {
    private val caixa = Paint(Paint.ANTI_ALIAS_FLAG)
    private val texto = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val retangulo = RectF()
    private val contorno = Path()
    private val desenho = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val negrito = letra(Typeface.SANS_SERIF, 800)
    private val forte = letra(Typeface.SANS_SERIF, 900)
    private val relogio = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

    private fun letra(base: Typeface, peso: Int): Typeface =
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(base, peso, false)
        else Typeface.create(base, Typeface.BOLD)

    fun desenhar(canvas: Canvas, largura: Int, altura: Int, q: Quadro) {
        val cw = largura.toFloat()
        val ch = altura.toFloat()
        val base = min(cw, ch) / 720f
        val s = base * max(0.72f, min(1.5f, cw / base / 920f))
        fun px(v: Int) = (v * s).roundToInt().toFloat()

        marcaDeAgua(canvas, cw, ch, q)

        val alturaCaixa = px(44)
        texto.typeface = negrito
        texto.textSize = px(16)
        texto.textScaleX = 1f
        fun larguraNome(nome: String) =
            min(140 * s, max(78 * s, texto.measureText(nome) + 14 * s)).roundToInt().toFloat()
        val nomeCasa = larguraNome(q.nomeCasa)
        val nomeFora = larguraNome(q.nomeFora)
        val golos = px(46)
        val tempo = px(96)
        val caixaLogo = px(44)
        val folga = px(3)
        val clube = emblema.takeIf { q.mostrarEmblema }
        val logoCasa = Logotipos.redondo(q.logoCasa)
        val logoFora = Logotipos.redondo(q.logoFora)
        // O placar tem as pontas em meia-lua, com a cor de cada equipa
        val raio = alturaCaixa / 2
        // O emblema fica à parte, num círculo antes do placar
        val espacoEmblema = if (clube != null) alturaCaixa + px(6) else 0f
        val placar = (raio + golos) * 2 + nomeCasa + nomeFora + tempo +
            listOfNotNull(logoCasa, logoFora).size * caixaLogo
        val total = espacoEmblema + placar

        val margem = px(20)
        var x = when (q.posicao) {
            Posicao.CIMA_ESQUERDA, Posicao.BAIXO_ESQUERDA -> margem
            Posicao.CIMA_CENTRO, Posicao.BAIXO_CENTRO -> (cw - total) / 2
            Posicao.CIMA_DIREITA -> cw - total - margem
        }
        // Fica afastado dos botões: ao alto estes ocupam mais altura
        val aoAlto = ch > cw
        val deBaixo = if (aoAlto) max(px(112), ch * 0.24f) else px(112)
        // Com a imagem a encher um ecrã comprido, o topo dela fica atrás das duas filas de botões
        val folgaEmCima = if (ch >= cw * 1.9f) 0.19f else 0.13f
        val deCima = if (aoAlto) max(px(58), ch * folgaEmCima) else px(58)
        var y = if (q.posicao.emBaixo) ch - alturaCaixa - deBaixo else deCima
        x = max(8f, x)
        y = max(8f, min(ch - alturaCaixa - px(8), y))
        val inicioEmblema = x
        val inicio = x + espacoEmblema

        caixa.color = Color.argb(235, 15, 23, 42)
        caixa.setShadowLayer(12 * s, 0f, 4 * s, Color.argb(115, 0, 0, 0))
        if (clube != null) canvas.drawCircle(inicioEmblema + raio, y + raio, raio, caixa)
        arredondado(canvas, inicio, y, placar, alturaCaixa, raio)
        caixa.clearShadowLayer()

        /** Meia-lua de uma das pontas do placar. */
        fun ponta(cor: Int, esquerda: Boolean) {
            caixa.color = cor
            retangulo.set(x, y, x + raio, y + alturaCaixa)
            val cantos = if (esquerda) {
                floatArrayOf(raio, raio, 0f, 0f, 0f, 0f, raio, raio)
            } else {
                floatArrayOf(0f, 0f, raio, raio, raio, raio, 0f, 0f)
            }
            contorno.rewind()
            contorno.addRoundRect(retangulo, cantos, Path.Direction.CW)
            canvas.drawPath(contorno, caixa)
            x += raio
        }
        fun bloco(w: Float, cor: Int) {
            caixa.color = cor
            canvas.drawRect(x, y, x + w, y + alturaCaixa, caixa)
        }
        fun escrever(t: String, w: Float, centro: Float, tamanho: Float, fonte: Typeface, cor: Int) {
            texto.typeface = fonte
            texto.textSize = tamanho
            texto.color = cor
            texto.textScaleX = 1f
            val disponivel = w - 6 * s
            val medida = texto.measureText(t)
            if (medida > disponivel) texto.textScaleX = disponivel / medida
            val m = texto.fontMetrics
            canvas.drawText(t, x + w / 2, centro - (m.ascent + m.descent) / 2, texto)
        }
        val meio = y + alturaCaixa / 2
        fun logotipo(imagem: Bitmap) {
            val r = caixaLogo / 2 - folga
            retangulo.set(x + caixaLogo / 2 - r, meio - r, x + caixaLogo / 2 + r, meio + r)
            canvas.drawBitmap(imagem, null, retangulo, desenho)
            x += caixaLogo
        }

        clube?.let {
            retangulo.set(inicioEmblema + folga, y + folga, inicioEmblema + alturaCaixa - folga, y + alturaCaixa - folga)
            canvas.drawBitmap(it, null, retangulo, desenho)
        }
        x = inicio
        ponta(q.corCasa, esquerda = true)
        logoCasa?.let(::logotipo)
        escrever(q.nomeCasa, nomeCasa, meio, px(16), negrito, Color.WHITE)
        x += nomeCasa
        bloco(golos, Color.rgb(30, 41, 59))
        escrever(q.golosCasa.toString(), golos, meio, px(21), forte, Color.WHITE)
        x += golos
        bloco(tempo, Color.rgb(2, 6, 23))
        escrever(q.parte, tempo, y + alturaCaixa * 0.27f, px(9), negrito, Color.rgb(250, 204, 21))
        escrever(q.tempo, tempo, y + alturaCaixa * 0.68f, px(16), relogio, Color.rgb(248, 250, 252))
        x += tempo
        bloco(golos, Color.rgb(30, 41, 59))
        escrever(q.golosFora.toString(), golos, meio, px(21), forte, Color.WHITE)
        x += golos
        escrever(q.nomeFora, nomeFora, meio, px(16), negrito, Color.WHITE)
        x += nomeFora
        logoFora?.let(::logotipo)
        ponta(q.corFora, esquerda = false)

        // Exclusões: caixas amarelas do lado da equipa, por baixo (ou por cima) do marcador
        val alturaExcl = px(22)
        val larguraExcl = px(74)
        val yExcl = if (q.posicao.emBaixo) y - alturaExcl - px(4) else y + alturaCaixa + px(4)
        fun exclusao(esquerda: Float, segundos: Int) {
            caixa.color = Color.rgb(250, 204, 21)
            arredondado(canvas, esquerda, yExcl, larguraExcl, alturaExcl, alturaExcl / 2)
            x = esquerda
            escrever("2' " + Jogo.formatar(segundos), larguraExcl, yExcl + alturaExcl / 2,
                px(12), relogio, Color.rgb(9, 13, 22))
        }
        q.exclusoesCasa.forEachIndexed { i, seg ->
            exclusao(inicio + px(12) + i * (larguraExcl + px(4)), seg)
        }
        q.exclusoesFora.forEachIndexed { i, seg ->
            exclusao(inicio + placar - px(12) - larguraExcl - i * (larguraExcl + px(4)), seg)
        }

        q.apresentacao?.let {
            val topo = if (q.posicao.emBaixo) px(58) else y + alturaCaixa + px(36)
            val fundo = if (q.posicao.emBaixo) y - alturaExcl - px(16) else ch - deBaixo
            apresentar(canvas, cw, s, topo, fundo, it, q)
        }
        if (q.patrocinioTexto.isNotBlank() || q.patrocinioLogo.isNotEmpty()) rodape(canvas, cw, ch, s, q)
    }

    /** Marca de água do golo: 2 s, à esquerda se for da casa e espelhada à direita se for do adversário. */
    private fun marcaDeAgua(canvas: Canvas, cw: Float, ch: Float, q: Quadro) {
        val m = q.marcaGolo ?: return
        val imagem = marca ?: return
        val t = android.os.SystemClock.elapsedRealtime() - m.inicioMs
        if (t < 0 || t >= DURACAO_MARCA_MS) return
        val opacidade = min(1f, min(t / 250f, (DURACAO_MARCA_MS - t) / 400f))
        val h = ch * 0.425f
        val w = h * imagem.width / imagem.height
        desenho.alpha = (255 * opacidade).roundToInt()
        canvas.save()
        if (m.lado == Lado.CASA) {
            retangulo.set(0f, ch - h, w, ch)
        } else {
            canvas.scale(-1f, 1f, cw / 2f, 0f) // espelha em torno do centro: fica à direita, virada ao contrário
            retangulo.set(0f, ch - h, w, ch)
        }
        canvas.drawBitmap(imagem, null, retangulo, desenho)
        canvas.restore()
        desenho.alpha = 255
    }

    /** Rodapé do patrocinador: faixa por baixo de tudo, com o logótipo fixo à esquerda e o texto a rolar. */
    private fun rodape(canvas: Canvas, cw: Float, ch: Float, s: Float, q: Quadro) {
        val altura = 34f * s
        val topoFaixa = ch - altura
        var inicio = 0f
        Logotipos.foto(q.patrocinioLogo)?.let { logo ->
            val h = altura - 8f * s
            val w = h * logo.width / logo.height
            val x0 = if (q.patrocinioTexto.isBlank()) (cw - w) / 2 else 10f * s
            retangulo.set(x0, topoFaixa + 4f * s, x0 + w, ch - 4f * s)
            canvas.drawBitmap(logo, null, retangulo, desenho)
            inicio = x0 + w + 12f * s
        }
        val mensagem = q.patrocinioTexto.trim()
        if (mensagem.isEmpty()) return
        texto.typeface = negrito
        texto.textSize = 16f * s
        texto.textScaleX = 1f
        texto.textAlign = Paint.Align.LEFT
        texto.color = Color.WHITE
        // Sem fundo: a sombra mantém o texto branco legível sobre qualquer imagem
        texto.setShadowLayer(3f * s, 0f, 1f * s, Color.argb(220, 0, 0, 0))
        val unidade = "$mensagem        •        "
        val passo = texto.measureText(unidade)
        if (passo > 0f) {
            val velocidade = 70f * s // pontos por segundo
            val deslocamento = (System.nanoTime() / 1_000_000_000.0 * velocidade % passo).toFloat()
            val m = texto.fontMetrics
            val linha = ch - altura / 2 - (m.ascent + m.descent) / 2
            canvas.save()
            canvas.clipRect(inicio, topoFaixa, cw, ch)
            var x = inicio - deslocamento
            while (x < cw) {
                canvas.drawText(unidade, x, linha, texto)
                x += passo
            }
            canvas.restore()
        }
        texto.clearShadowLayer()
        texto.textAlign = Paint.Align.CENTER
    }

    /** Anuncia os jogadores: uma coluna de cada equipa, uma de cada lado, com a foto, o número e o nome. */
    private fun apresentar(canvas: Canvas, cw: Float, s: Float, topo: Float, fundo: Float, a: Apresentacao, q: Quadro) {
        fun px(v: Int) = (v * s).roundToInt().toFloat()
        val margem = px(14)
        val largura = min(px(236), cw * 0.46f)
        val cabecalho = px(30)
        val minimo = px(22)
        fun coluna(direita: Boolean, nome: String, cor: Int, lista: List<Jogador>) {
            if (lista.isEmpty()) return
            val disponivel = fundo - topo - cabecalho - px(8)
            // Todos os jogadores aparecem: se não couberem numa coluna, o painel passa a duas ou três
            var subcolunas = 1
            while (subcolunas < 3 && disponivel / ceil(lista.size / subcolunas.toFloat()) < minimo) subcolunas++
            val porColuna = ceil(lista.size / subcolunas.toFloat()).toInt()
            val painel = min(largura * subcolunas, cw * 0.48f)
            val sub = painel / subcolunas
            val esquerda = if (direita) cw - margem - painel else margem
            val linha = max(px(8), min(px(54), disponivel / porColuna))
            val altura = cabecalho + porColuna * linha + px(8)
            val larguraNumero = min(px(30), sub * 0.16f)
            caixa.color = Color.argb(150, 107, 114, 128)
            caixa.setShadowLayer(10 * s, 0f, 3 * s, Color.argb(110, 0, 0, 0))
            arredondado(canvas, esquerda, topo, painel, altura, px(14))
            caixa.clearShadowLayer()
            // Cabeçalho com o nome e a cor da equipa
            caixa.color = (cor and 0x00FFFFFF) or (0xE0 shl 24)
            retangulo.set(esquerda, topo, esquerda + painel, topo + cabecalho)
            contorno.rewind()
            contorno.addRoundRect(retangulo, floatArrayOf(px(14), px(14), px(14), px(14), 0f, 0f, 0f, 0f), Path.Direction.CW)
            canvas.drawPath(contorno, caixa)
            esquerdaDe(canvas, nome, esquerda + px(12), topo + cabecalho / 2, px(15), negrito, corDoTexto(cor), painel - px(24))
            lista.forEachIndexed { i, j ->
                val c = i / porColuna
                val e0 = esquerda + c * sub
                val meio = topo + cabecalho + px(4) + (i % porColuna) * linha + linha / 2
                val d = linha * 0.84f
                val cx = e0 + px(10) + d / 2
                val foto = Logotipos.foto(j.foto)
                if (foto != null) {
                    canvas.save()
                    contorno.rewind()
                    contorno.addCircle(cx, meio, d / 2, Path.Direction.CW)
                    canvas.clipPath(contorno)
                    retangulo.set(cx - d / 2, meio - d / 2, cx + d / 2, meio + d / 2)
                    canvas.drawBitmap(foto, null, retangulo, desenho)
                    canvas.restore()
                } else {
                    caixa.color = cor
                    canvas.drawCircle(cx, meio, d / 2, caixa)
                }
                val tamanho = min(px(17), linha * 0.46f)
                val x0 = e0 + px(10) + d + px(8)
                esquerdaDe(canvas, j.numero, x0, meio, tamanho, forte, Color.rgb(250, 204, 21), larguraNumero)
                esquerdaDe(canvas, j.nome, x0 + larguraNumero, meio, tamanho, negrito, Color.WHITE, sub - (x0 + larguraNumero - e0) - px(8))
            }
        }
        coluna(false, q.nomeCasa, q.corCasa, a.casa)
        coluna(true, q.nomeFora, q.corFora, a.fora)
    }

    /** Texto alinhado à esquerda, apertado se não couber em [largura]. */
    private fun esquerdaDe(canvas: Canvas, t: String, x: Float, meio: Float, tamanho: Float, fonte: Typeface, cor: Int, largura: Float) {
        if (t.isEmpty()) return
        texto.typeface = fonte
        texto.textSize = tamanho
        texto.color = cor
        texto.textAlign = Paint.Align.LEFT
        texto.textScaleX = 1f
        // Aperta até 70%; se ainda não couber, usa só o primeiro e o último nome e, no fim, corta com "…"
        fun cabe(s: String) = texto.measureText(s) * 0.7f <= largura
        var escrito = t
        if (!cabe(escrito)) {
            val p = t.trim().split(" ").filter { it.isNotEmpty() }
            if (p.size > 2) escrito = p.first() + " " + p.last()
        }
        while (escrito.length > 1 && !cabe(escrito)) escrito = escrito.dropLast(if (escrito.endsWith("…")) 2 else 1) + "…"
        val medida = texto.measureText(escrito)
        if (medida > largura) texto.textScaleX = max(0.7f, largura / medida)
        val m = texto.fontMetrics
        canvas.drawText(escrito, x, meio - (m.ascent + m.descent) / 2, texto)
        texto.textAlign = Paint.Align.CENTER
        texto.textScaleX = 1f
    }

    private fun arredondado(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, r: Float) {
        retangulo.set(x, y, x + w, y + h)
        canvas.drawRoundRect(retangulo, r, r, caixa)
    }
}
