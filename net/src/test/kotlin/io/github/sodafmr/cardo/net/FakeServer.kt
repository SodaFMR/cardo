package io.github.sodafmr.cardo.net

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread

/** Stands in for every host: a request for `https://host/path` arrives here as `/host/path`. */
class FakeServer : AutoCloseable {
    class Answer(val body: ByteArray, val status: Int = 200, val type: String = "application/json; charset=utf-8", val headers: List<String> = emptyList(), val delayMillis: Long = 0)

    private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val routes = CopyOnWriteArrayList<Pair<String, Answer>>()

    /** The request lines without the verb, in order, and the headers of each. */
    val requests = CopyOnWriteArrayList<String>()
    val headers = CopyOnWriteArrayList<Map<String, String>>()

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (_: java.io.IOException) { break }
                thread(isDaemon = true) { runCatching { client.use { serve(it) } } }
            }
        }
    }

    /** Answers any address that contains [part]; the first match wins. */
    fun on(part: String, answer: Answer) = apply { routes += part to answer }

    fun recorded(part: String, file: String, type: String = "application/json; charset=utf-8") =
        on(part, Answer(checkNotNull(javaClass.getResourceAsStream("/recorded/$file")) { file }.readBytes(), type = type))

    fun connect(host: NetHost, path: String): HttpURLConnection = URL("http://127.0.0.1:${socket.localPort}/${host.host}$path").openConnection() as HttpURLConnection

    private fun serve(client: Socket) {
        val lines = generateSequence { readLine(client) }.takeWhile { it.isNotEmpty() }.toList()
        val address = lines.first().split(' ')[1]
        requests += address
        headers += lines.drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val answer = routes.firstOrNull { it.first in address }?.second ?: Answer("{}".toByteArray(), status = 404)
        if (answer.delayMillis > 0) Thread.sleep(answer.delayMillis)
        val head = listOf("HTTP/1.1 ${answer.status} X", "Content-Type: ${answer.type}", "Content-Length: ${answer.body.size}", "Connection: close") + answer.headers
        client.getOutputStream().apply {
            write((head.joinToString("\r\n") + "\r\n\r\n").toByteArray())
            write(answer.body)
            flush()
        }
    }

    private fun readLine(client: Socket): String? {
        val out = StringBuilder()
        while (true) {
            val c = client.getInputStream().read()
            if (c < 0) return null
            if (c == '\n'.code) return out.toString().trimEnd('\r')
            out.append(c.toChar())
        }
    }

    override fun close() = socket.close()

    companion object {
        fun gzip(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()
    }
}

class FakeChoices(override var mode: NetMode? = NetMode.ONLINE_ANSWERS, var accepted: Set<String> = NetHost.entries.map { it.host }.toSet()) : NetChoices {
    override fun accepts(host: String) = host in accepted
}
