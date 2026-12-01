package com.filipepimentel.andebolcast

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Desenha o marcador numa imagem com [largura] x [altura] pontos, já na posição direita. */
class Marcador(private val emblema: Bitmap? = null) {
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
    }

    private fun arredondado(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, r: Float) {
        retangulo.set(x, y, x + w, y + h)
        canvas.drawRoundRect(retangulo, r, r, caixa)
    }
}
