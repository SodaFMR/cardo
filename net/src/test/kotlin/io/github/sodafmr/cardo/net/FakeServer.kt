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

    /** An answer that comes in pieces, with [pauseMillis] before each one. It has no length, so it ends when the connection closes. */
    class Stream(val pieces: Sequence<String>, val pauseMillis: Long = 0, val type: String = "text/event-stream; charset=utf-8")

    private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val routes = CopyOnWriteArrayList<Pair<String, Any>>()

    /** The request lines without the verb, in order, and the headers of each. */
    val requests = CopyOnWriteArrayList<String>()
    val headers = CopyOnWriteArrayList<Map<String, String>>()
    val bodies = CopyOnWriteArrayList<String>()

    /** How many streams the other side closed before their end. */
    @Volatile var abandoned = 0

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

    fun on(part: String, stream: Stream) = apply { routes += part to stream }

    /** Answers with what [answer] makes of the body of the request: an [Answer] or a [Stream]. */
    fun onBody(part: String, answer: (String) -> Any) = apply { routes += part to answer }

    fun forget(part: String) = apply { routes.removeAll { it.first == part } }

    fun recorded(part: String, file: String, type: String = "application/json; charset=utf-8") =
        on(part, Answer(checkNotNull(javaClass.getResourceAsStream("/recorded/$file")) { file }.readBytes(), type = type))

    fun connect(host: NetHost, path: String): HttpURLConnection = URL("http://127.0.0.1:${socket.localPort}/${host.host}$path").openConnection() as HttpURLConnection

    private fun serve(client: Socket) {
        val lines = generateSequence { readLine(client) }.takeWhile { it.isNotEmpty() }.toList()
        val address = lines.first().split(' ')[1]
        requests += address
        val sent = lines.drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        headers += sent
        val body = String(client.getInputStream().readNBytes(sent["content-length"]?.toInt() ?: 0))
        bodies += body
        val route = routes.firstOrNull { it.first in address }?.second
        @Suppress("UNCHECKED_CAST")
        val answer = (if (route is Function1<*, *>) (route as (String) -> Any)(body) else route) ?: Answer("{}".toByteArray(), status = 404)
        if (answer is Stream) return pour(client, answer)
        answer as Answer
        if (answer.delayMillis > 0) Thread.sleep(answer.delayMillis)
        val head = listOf("HTTP/1.1 ${answer.status} X", "Content-Type: ${answer.type}", "Content-Length: ${answer.body.size}", "Connection: close") + answer.headers
        client.getOutputStream().apply {
            write((head.joinToString("\r\n") + "\r\n\r\n").toByteArray())
            write(answer.body)
            flush()
        }
    }

    private fun pour(client: Socket, stream: Stream) {
        try {
            client.getOutputStream().run {
                write("HTTP/1.1 200 OK\r\nContent-Type: ${stream.type}\r\nConnection: close\r\n\r\n".toByteArray())
                for (piece in stream.pieces) {
                    if (stream.pauseMillis > 0) Thread.sleep(stream.pauseMillis)
                    write(piece.toByteArray())
                    flush()
                }
            }
        } catch (_: java.io.IOException) {
            abandoned++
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
