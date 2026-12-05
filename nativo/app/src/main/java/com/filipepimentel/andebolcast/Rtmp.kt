package com.filipepimentel.andebolcast

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Random
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLSocketFactory

/** Endereço RTMP separado em partes. */
class EnderecoRtmp(val seguro: Boolean, val servidor: String, val porta: Int, val aplicacao: String, val nome: String) {
    val tcUrl: String get() = "${if (seguro) "rtmps" else "rtmp"}://$servidor:$porta/$aplicacao"

    companion object {
        /**
         * "rtmp://a.rtmp.youtube.com/live2" + chave, ou o endereço completo já com a chave no fim.
         * Devolve null se não for um endereço RTMP/RTMPS válido.
         */
        fun ler(endereco: String, chave: String = ""): EnderecoRtmp? {
            val limpo = endereco.trim().trimEnd('/')
            val seguro = limpo.startsWith("rtmps://", ignoreCase = true)
            if (!seguro && !limpo.startsWith("rtmp://", ignoreCase = true)) return null
            val resto = limpo.substring(limpo.indexOf("://") + 3)
            val barra = resto.indexOf('/')
            if (barra <= 0) return null
            val anfitriao = resto.substring(0, barra)
            val caminho = (resto.substring(barra + 1) + (if (chave.isNotBlank()) "/" + chave.trim() else "")).trim('/')
            val dois = anfitriao.split(":")
            val servidor = dois[0]
            val porta = dois.getOrNull(1)?.toIntOrNull() ?: if (seguro) 443 else 1935
            val partes = caminho.split("/").filter { it.isNotEmpty() }
            if (servidor.isEmpty() || partes.size < 2) return null
            return EnderecoRtmp(seguro, servidor, porta, partes.dropLast(1).joinToString("/"), partes.last())
        }
    }
}

/** Corpos das mensagens de vídeo e áudio no formato FLV, que é o que o RTMP transporta. */
object Flv {
    /** Cabeçalho do vídeo H.264 (SPS e PPS sem o prefixo 00 00 00 01). */
    fun videoConfig(sps: ByteArray, pps: ByteArray): ByteArray {
        val s = ByteArrayOutputStream()
        s.write(0x17); s.write(0); s.write(0); s.write(0); s.write(0) // chave, AVC sequence header, composição 0
        s.write(1); s.write(sps[1].toInt()); s.write(sps[2].toInt()); s.write(sps[3].toInt())
        s.write(0xFF) // comprimentos de 4 bytes
        s.write(0xE1); s.write(sps.size shr 8); s.write(sps.size and 0xFF); s.write(sps)
        s.write(1); s.write(pps.size shr 8); s.write(pps.size and 0xFF); s.write(pps)
        return s.toByteArray()
    }

    /** Imagem H.264 em "Annex B" (com prefixos 00 00 01) passada a comprimentos de 4 bytes. */
    fun videoQuadro(annexB: ByteArray, chave: Boolean): ByteArray {
        val s = ByteArrayOutputStream(annexB.size + 16)
        s.write(if (chave) 0x17 else 0x27); s.write(1); s.write(0); s.write(0); s.write(0)
        for ((inicio, fim) in unidades(annexB)) {
            val n = fim - inicio
            s.write(n ushr 24); s.write(n ushr 16 and 0xFF); s.write(n ushr 8 and 0xFF); s.write(n and 0xFF)
            s.write(annexB, inicio, n)
        }
        return s.toByteArray()
    }

    /** Posições [início, fim) de cada unidade NAL dentro de dados com prefixos 00 00 01 / 00 00 00 01. */
    fun unidades(d: ByteArray): List<Pair<Int, Int>> {
        val inicios = mutableListOf<Int>() // primeiro byte depois do prefixo
        var i = 0
        while (i + 2 < d.size) {
            if (d[i].toInt() == 0 && d[i + 1].toInt() == 0 && d[i + 2].toInt() == 1) {
                inicios += i + 3
                i += 3
            } else {
                i++
            }
        }
        return inicios.mapIndexed { k, ini ->
            var fim = if (k + 1 < inicios.size) inicios[k + 1] - 3 else d.size
            // o prefixo seguinte pode ter um zero a mais (00 00 00 01)
            while (k + 1 < inicios.size && fim > ini && d[fim - 1].toInt() == 0) fim--
            ini to fim
        }
    }

    fun audioConfig(especifico: ByteArray) = byteArrayOf(0xAF.toByte(), 0) + especifico
    fun audioQuadro(aac: ByteArray) = byteArrayOf(0xAF.toByte(), 1) + aac
}

/** Mensagens AMF0 mínimas (o suficiente para ligar e publicar). */
internal object Amf {
    fun texto(s: ByteArrayOutputStream, v: String) {
        val b = v.toByteArray(Charsets.UTF_8)
        s.write(2); s.write(b.size shr 8); s.write(b.size and 0xFF); s.write(b)
    }

    fun numero(s: ByteArrayOutputStream, v: Double) {
        s.write(0)
        val bits = java.lang.Double.doubleToLongBits(v)
        for (i in 7 downTo 0) s.write((bits shr (8 * i)).toInt() and 0xFF)
    }

    fun nulo(s: ByteArrayOutputStream) = s.write(5)

    private fun chave(s: ByteArrayOutputStream, k: String) {
        val b = k.toByteArray(Charsets.UTF_8)
        s.write(b.size shr 8); s.write(b.size and 0xFF); s.write(b)
    }

    private fun valor(s: ByteArrayOutputStream, v: Any) {
        when (v) {
            is String -> texto(s, v)
            is Boolean -> { s.write(1); s.write(if (v) 1 else 0) }
            is Number -> numero(s, v.toDouble())
        }
    }

    fun objeto(s: ByteArrayOutputStream, campos: Map<String, Any>) {
        s.write(3)
        for ((k, v) in campos) { chave(s, k); valor(s, v) }
        s.write(0); s.write(0); s.write(9)
    }

    fun tabela(s: ByteArrayOutputStream, campos: Map<String, Any>) {
        s.write(8)
        val n = campos.size
        s.write(n ushr 24); s.write(n ushr 16 and 0xFF); s.write(n ushr 8 and 0xFF); s.write(n and 0xFF)
        for ((k, v) in campos) { chave(s, k); valor(s, v) }
        s.write(0); s.write(0); s.write(9)
    }

    /** Lê todos os valores AMF0 de uma mensagem de comando. */
    fun ler(d: ByteArray): List<Any?> {
        val r = mutableListOf<Any?>()
        val p = intArrayOf(0)
        try {
            while (p[0] < d.size) r += um(d, p)
        } catch (_: IndexOutOfBoundsException) {
        }
        return r
    }

    private fun u16(d: ByteArray, p: IntArray): Int {
        val v = (d[p[0]].toInt() and 0xFF shl 8) or (d[p[0] + 1].toInt() and 0xFF)
        p[0] += 2
        return v
    }

    private fun um(d: ByteArray, p: IntArray): Any? {
        val marca = d[p[0]++].toInt() and 0xFF
        return when (marca) {
            0 -> {
                var bits = 0L
                for (i in 0 until 8) bits = (bits shl 8) or (d[p[0] + i].toLong() and 0xFF)
                p[0] += 8
                java.lang.Double.longBitsToDouble(bits)
            }
            1 -> d[p[0]++].toInt() != 0
            2 -> {
                val n = u16(d, p)
                String(d, p[0], n, Charsets.UTF_8).also { p[0] += n }
            }
            3, 8 -> {
                if (marca == 8) p[0] += 4
                val m = LinkedHashMap<String, Any?>()
                while (true) {
                    val n = u16(d, p)
                    if (n == 0 && d[p[0]].toInt() == 9) { p[0]++; break }
                    val k = String(d, p[0], n, Charsets.UTF_8)
                    p[0] += n
                    m[k] = um(d, p)
                }
                m
            }
            10 -> {
                val n = ((d[p[0]].toInt() and 0xFF) shl 24) or ((d[p[0] + 1].toInt() and 0xFF) shl 16) or
                    ((d[p[0] + 2].toInt() and 0xFF) shl 8) or (d[p[0] + 3].toInt() and 0xFF)
                p[0] += 4
                List(n) { um(d, p) }
            }
            else -> null // nulo, indefinido, fim de objeto
        }
    }
}

/**
 * Cliente RTMP mínimo para publicar vídeo H.264 e áudio AAC (por exemplo no YouTube).
 * Só usa Java puro, por isso também se testa fora do telemóvel.
 */
class ClienteRtmp(private val endereco: EnderecoRtmp, private val aoFalhar: (Throwable) -> Unit = {}) {
    private class Mensagem(val csid: Int, val tipo: Int, val ms: Long, val corpo: ByteArray, val descartavel: Boolean)

    private var socket: Socket? = null
    private var entrada: DataInputStream? = null
    private var saida: OutputStream? = null
    private val comandos = LinkedBlockingQueue<List<Any?>>()
    private val fila = LinkedBlockingQueue<Mensagem>()
    private val escrita = Any()
    private var tamanhoEnvio = 128
    private var tamanhoRececao = 128
    private var janelaConfirmacao = 2_500_000L
    private val recebidos = AtomicLong()
    private var confirmado = 0L
    private var idFluxo = 1
    @Volatile private var aberto = false
    @Volatile var enviados = 0L
        private set
    @Volatile var descartados = 0L
        private set

    val ligado: Boolean get() = aberto

    /** Liga, publica e deixa o canal pronto para vídeo e áudio. Lança IOException se não conseguir. */
    fun ligar(largura: Int, altura: Int, fps: Int, kbpsVideo: Int, comAudio: Boolean) {
        val s = if (endereco.seguro) SSLSocketFactory.getDefault().createSocket() else Socket()
        s.tcpNoDelay = true
        s.connect(InetSocketAddress(endereco.servidor, endereco.porta), 10_000)
        if (s is javax.net.ssl.SSLSocket) s.startHandshake()
        s.soTimeout = 10_000
        socket = s
        entrada = DataInputStream(s.getInputStream().buffered(32 * 1024))
        saida = BufferedOutputStream(s.getOutputStream(), 32 * 1024)
        aberto = true
        try {
            apertoDeMao(entrada!!, saida!!)
            // O leitor corre à parte para atender o servidor (ping, confirmações, respostas)
            Thread({ ler() }, "rtmp-leitor").apply { isDaemon = true }.start()
            enviar(Mensagem(2, 1, 0, byteArrayOf(0, 0, 0x10, 0), false))
            tamanhoEnvio = 4096

            comando(3, 0, "connect", 1.0) { b ->
                Amf.objeto(
                    b,
                    mapOf(
                        "app" to endereco.aplicacao, "type" to "nonprivate", "flashVer" to "FMLE/3.0 (compatible; AndebolCast)",
                        "tcUrl" to endereco.tcUrl, "fpad" to false, "capabilities" to 15.0,
                        "audioCodecs" to 4071.0, "videoCodecs" to 252.0, "videoFunction" to 1.0,
                    ),
                )
            }
            esperar("o servidor aceitar a ligação") { it.firstOrNull() == "_result" && it.getOrNull(1) == 1.0 }
            comando(3, 0, "releaseStream", 2.0) { b -> Amf.nulo(b); Amf.texto(b, endereco.nome) }
            comando(3, 0, "FCPublish", 3.0) { b -> Amf.nulo(b); Amf.texto(b, endereco.nome) }
            comando(3, 0, "createStream", 4.0) { b -> Amf.nulo(b) }
            val resposta = esperar("o servidor criar o canal") { it.firstOrNull() == "_result" && it.getOrNull(1) == 4.0 }
            idFluxo = (resposta.getOrNull(3) as? Double)?.toInt() ?: 1
            comando(4, idFluxo, "publish", 5.0) { b -> Amf.nulo(b); Amf.texto(b, endereco.nome); Amf.texto(b, "live") }
            val estado = esperar("o servidor aceitar a emissão") { it.firstOrNull() == "onStatus" }
            val codigo = ((estado.getOrNull(3) as? Map<*, *>)?.get("code") as? String).orEmpty()
            if (codigo != "NetStream.Publish.Start") throw IOException("O servidor recusou a emissão ($codigo)")
            s.soTimeout = 0

            val dados = ByteArrayOutputStream()
            Amf.texto(dados, "@setDataFrame")
            Amf.texto(dados, "onMetaData")
            val meta = linkedMapOf<String, Any>(
                "width" to largura.toDouble(), "height" to altura.toDouble(), "framerate" to fps.toDouble(),
                "videocodecid" to 7.0, "videodatarate" to kbpsVideo.toDouble(), "encoder" to "AndebolCast",
            )
            if (comAudio) {
                meta["audiocodecid"] = 10.0; meta["audiodatarate"] = 128.0
                meta["audiosamplerate"] = 44100.0; meta["audiosamplesize"] = 16.0; meta["stereo"] = false
            }
            Amf.tabela(dados, meta)
            enviar(Mensagem(4, 18, 0, dados.toByteArray(), false), idFluxo)
            Thread({ escrever() }, "rtmp-escritor").apply { isDaemon = true }.start()
        } catch (e: Throwable) {
            fechar()
            throw if (e is IOException) e else IOException(e.message, e)
        }
    }

    /** Vídeo (corpo FLV). As imagens que não são chave podem ser descartadas se a rede não aguentar. */
    fun enviarVideo(ms: Long, corpo: ByteArray, chave: Boolean) {
        if (!aberto) return
        if (!chave && fila.size > 120) { descartados++; return }
        fila.offer(Mensagem(6, 9, ms, corpo, !chave))
    }

    fun enviarAudio(ms: Long, corpo: ByteArray) {
        if (!aberto) return
        fila.offer(Mensagem(5, 8, ms, corpo, false))
    }

    fun fechar() {
        aberto = false
        try { socket?.close() } catch (_: IOException) {}
    }

    // ---- envio

    private fun escrever() {
        try {
            while (aberto) {
                val m = fila.poll(500, TimeUnit.MILLISECONDS) ?: continue
                enviar(m, idFluxo)
                enviados++
            }
        } catch (e: Throwable) {
            falhou(e)
        }
    }

    private fun falhou(e: Throwable) {
        if (!aberto) return
        aberto = false
        try { socket?.close() } catch (_: IOException) {}
        aoFalhar(e)
    }

    private fun comando(csid: Int, fluxo: Int, nome: String, transacao: Double, resto: (ByteArrayOutputStream) -> Unit) {
        val b = ByteArrayOutputStream()
        Amf.texto(b, nome)
        Amf.numero(b, transacao)
        resto(b)
        enviar(Mensagem(csid, 20, 0, b.toByteArray(), false), fluxo)
    }

    private fun enviar(m: Mensagem, fluxo: Int = 0) {
        val o = saida ?: throw IOException("Sem ligação")
        synchronized(escrita) {
            val estendido = m.ms >= 0xFFFFFF
            val ts = if (estendido) 0xFFFFFF else m.ms.toInt()
            val cabecalho = ByteArrayOutputStream(16)
            cabecalho.write(m.csid) // formato 0
            cabecalho.write(ts ushr 16 and 0xFF); cabecalho.write(ts ushr 8 and 0xFF); cabecalho.write(ts and 0xFF)
            val n = m.corpo.size
            cabecalho.write(n ushr 16 and 0xFF); cabecalho.write(n ushr 8 and 0xFF); cabecalho.write(n and 0xFF)
            cabecalho.write(m.tipo)
            // identificador do canal em little-endian
            cabecalho.write(fluxo and 0xFF); cabecalho.write(fluxo ushr 8 and 0xFF)
            cabecalho.write(fluxo ushr 16 and 0xFF); cabecalho.write(fluxo ushr 24 and 0xFF)
            fun extra() {
                if (estendido) {
                    val e = m.ms.toInt()
                    cabecalho.write(e ushr 24); cabecalho.write(e ushr 16 and 0xFF); cabecalho.write(e ushr 8 and 0xFF); cabecalho.write(e and 0xFF)
                }
            }
            extra()
            o.write(cabecalho.toByteArray())
            var pos = 0
            while (pos < n) {
                val parte = minOf(tamanhoEnvio, n - pos)
                o.write(m.corpo, pos, parte)
                pos += parte
                if (pos < n) {
                    val c = ByteArrayOutputStream(8)
                    c.write(0xC0 or m.csid)
                    if (estendido) {
                        val e = m.ms.toInt()
                        c.write(e ushr 24); c.write(e ushr 16 and 0xFF); c.write(e ushr 8 and 0xFF); c.write(e and 0xFF)
                    }
                    o.write(c.toByteArray())
                }
            }
            o.flush()
        }
    }

    // ---- receção

    private fun apertoDeMao(i: InputStream, o: OutputStream) {
        val c1 = ByteArray(1536)
        Random().nextBytes(c1)
        for (k in 0 until 8) c1[k] = 0
        o.write(3)
        o.write(c1)
        o.flush()
        val s0 = i.read()
        if (s0 != 3) throw IOException("Resposta inesperada do servidor")
        val s1 = ByteArray(1536)
        DataInputStream(i).readFully(s1)
        val s2 = ByteArray(1536)
        DataInputStream(i).readFully(s2)
        o.write(s1)
        o.flush()
    }

    private class Estado { var tipo = 0; var tamanho = 0; var corpo = ByteArray(0); var lidos = 0; var estendido = false }

    private fun ler() {
        val i = entrada ?: return
        val estados = HashMap<Int, Estado>()
        try {
            while (aberto) {
                val b = i.readUnsignedByte()
                val formato = b shr 6
                var csid = b and 0x3F
                if (csid == 0) csid = i.readUnsignedByte() + 64
                else if (csid == 1) csid = i.readUnsignedByte() + (i.readUnsignedByte() shl 8) + 64
                val e = estados.getOrPut(csid) { Estado() }
                var lidosCabecalho = 0
                if (formato <= 2) {
                    val ts = (i.readUnsignedByte() shl 16) or (i.readUnsignedByte() shl 8) or i.readUnsignedByte()
                    e.estendido = ts == 0xFFFFFF
                    lidosCabecalho += 3
                    if (formato <= 1) {
                        e.tamanho = (i.readUnsignedByte() shl 16) or (i.readUnsignedByte() shl 8) or i.readUnsignedByte()
                        e.tipo = i.readUnsignedByte()
                        lidosCabecalho += 4
                        e.corpo = ByteArray(e.tamanho)
                        e.lidos = 0
                    }
                    if (formato == 0) { i.skipBytes(4); lidosCabecalho += 4 }
                    if (formato == 2) { e.corpo = ByteArray(e.tamanho); e.lidos = 0 }
                }
                if (e.estendido) { i.skipBytes(4); lidosCabecalho += 4 }
                if (formato == 3 && e.lidos == 0 && e.corpo.size != e.tamanho) e.corpo = ByteArray(e.tamanho)
                val parte = minOf(tamanhoRececao, e.tamanho - e.lidos)
                i.readFully(e.corpo, e.lidos, parte)
                e.lidos += parte
                recebidos.addAndGet((1 + lidosCabecalho + parte).toLong())
                if (e.lidos >= e.tamanho) {
                    val corpo = e.corpo
                    e.lidos = 0
                    e.corpo = ByteArray(e.tamanho)
                    tratar(e.tipo, corpo)
                    confirmar()
                }
            }
        } catch (ex: Throwable) {
            falhou(ex)
        }
    }

    private fun confirmar() {
        val total = recebidos.get()
        if (total - confirmado >= janelaConfirmacao / 2) {
            confirmado = total
            val v = (total and 0xFFFFFFFFL).toInt()
            enviar(Mensagem(2, 3, 0, byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()), false))
        }
    }

    private fun inteiro(d: ByteArray, de: Int) =
        ((d[de].toInt() and 0xFF) shl 24) or ((d[de + 1].toInt() and 0xFF) shl 16) or
            ((d[de + 2].toInt() and 0xFF) shl 8) or (d[de + 3].toInt() and 0xFF)

    private fun tratar(tipo: Int, d: ByteArray) {
        when (tipo) {
            1 -> if (d.size >= 4) tamanhoRececao = maxOf(1, inteiro(d, 0))
            5 -> if (d.size >= 4) janelaConfirmacao = inteiro(d, 0).toLong() and 0xFFFFFFFFL
            6 -> {
                if (d.size >= 4) janelaConfirmacao = inteiro(d, 0).toLong() and 0xFFFFFFFFL
                enviar(Mensagem(2, 5, 0, d.copyOf(4), false))
            }
            4 -> if (d.size >= 6 && ((d[0].toInt() and 0xFF) shl 8 or (d[1].toInt() and 0xFF)) == 6) {
                // ping do servidor: responde com o mesmo valor
                enviar(Mensagem(2, 4, 0, byteArrayOf(0, 7, d[2], d[3], d[4], d[5]), false))
            }
            20 -> comandos.offer(Amf.ler(d))
        }
    }

    private fun esperar(o_que: String, serve: (List<Any?>) -> Boolean): List<Any?> {
        val limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (true) {
            val restante = limite - System.nanoTime()
            if (restante <= 0) throw IOException("Tempo esgotado à espera de $o_que")
            val c = comandos.poll(restante, TimeUnit.NANOSECONDS) ?: continue
            if (c.firstOrNull() == "_error") throw IOException("Erro do servidor à espera de $o_que")
            if (serve(c)) return c
            if (c.firstOrNull() == "onStatus") {
                val codigo = ((c.getOrNull(3) as? Map<*, *>)?.get("code") as? String).orEmpty()
                if (codigo.contains("Failed") || codigo.contains("Rejected") || codigo.contains("BadName")) {
                    throw IOException("O servidor recusou ($codigo)")
                }
            }
        }
    }
}
