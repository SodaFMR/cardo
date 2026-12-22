package io.github.sodafmr.cardo.net.ai

import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers

/**
 * Receives the answer of a sign-in that runs in the user's browser, on this phone only: it listens on 127.0.0.1, on a
 * port that Android picks, for as long as the sign-in lasts. It answers one address, [path], and only when the request
 * carries the [state] that this sign-in made up. Everything else gets a "not found" and changes nothing.
 *
 * It is the one place in Cardo that opens a socket, and the build fails when there is another one.
 */
internal class Loopback(
    private val path: String,
    private val state: String,
    private val page: (Boolean) -> String,
    /** False for a provider that leaves the state out when the user says no. */
    private val stateInRefusal: Boolean = true,
) : AutoCloseable {
    private val socket = ServerSocket(0, BACKLOG, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
    private val answer = CompletableDeferred<Map<String, String>>()

    val port: Int get() = socket.localPort

    init {
        Dispatchers.IO.dispatch(EmptyCoroutineContext) {
            while (!socket.isClosed && !answer.isCompleted) {
                try {
                    socket.accept().use(::serve)
                } catch (_: IOException) {
                    // One browser connection that broke, or the end of the sign-in.
                }
            }
        }
    }

    /** The parameters of the callback. */
    suspend fun callback(): Map<String, String> = answer.await()

    private fun serve(client: Socket) {
        client.soTimeout = READ_MILLIS
        val target = requested(client.getInputStream())
        val found = target?.takeIf { it.substringBefore('?') == path }?.let { parameters(it.substringAfter('?', "")) }
        val ours = found != null && (found["state"] == state || (!stateInRefusal && "state" !in found && "code" !in found && "error" in found))
        val body = if (ours) page("code" in found.orEmpty()) else ""
        val head = listOf(
            if (ours) "HTTP/1.1 200 OK" else "HTTP/1.1 404 Not Found",
            "Content-Type: text/html; charset=utf-8", "Content-Length: ${body.toByteArray().size}", "Cache-Control: no-store",
            "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'", "Referrer-Policy: no-referrer", "Connection: close",
        )
        client.getOutputStream().run {
            write((head.joinToString("\r\n") + "\r\n\r\n" + body).toByteArray())
            flush()
        }
        if (ours) answer.complete(found.orEmpty())
    }

    /** The address of a GET request, or null for anything else. The headers are read and dropped. */
    private fun requested(input: InputStream): String? {
        val head = StringBuilder()
        while (head.length < MAX_HEAD && !head.endsWith("\r\n\r\n")) {
            val next = input.read()
            if (next < 0) break
            head.append(next.toChar())
        }
        val line = head.substring(0, head.indexOf("\r\n").coerceAtLeast(0)).split(' ')
        return line.getOrNull(1).takeIf { line.size == 3 && line[0] == "GET" }
    }

    private fun parameters(query: String): Map<String, String> {
        val pairs = query.split('&').filter { '=' in it }.map { it.substringBefore('=') to it.substringAfter('=') }
        // The same name twice is not something a provider sends.
        if (pairs.map { it.first }.toSet().size != pairs.size) return emptyMap()
        return try {
            pairs.associate { (name, value) -> name to URLDecoder.decode(value, "UTF-8") }
        } catch (_: IllegalArgumentException) {
            emptyMap()
        }
    }

    override fun close() {
        answer.cancel()
        socket.close()
    }

    private companion object {
        const val BACKLOG = 4
        const val READ_MILLIS = 3_000
        const val MAX_HEAD = 16 * 1024
    }
}
