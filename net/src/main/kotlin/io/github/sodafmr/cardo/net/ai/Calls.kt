package io.github.sodafmr.cardo.net.ai

import io.github.sodafmr.cardo.net.Gate
import io.github.sodafmr.cardo.net.NetHost
import io.github.sodafmr.cardo.net.NotAllowed
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URLEncoder
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.json.JSONException
import org.json.JSONObject

/** One request to a provider. As text it only says where it goes. */
internal class Call(val host: NetHost, val path: String, val body: ByteArray?, val type: String, val headers: Map<String, String>) {
    override fun toString() = "Call(${host.host})"

    companion object {
        const val JSON = "application/json"

        fun get(host: NetHost, path: String, headers: Map<String, String> = emptyMap()) = Call(host, path, null, JSON, headers)

        fun json(host: NetHost, path: String, body: JSONObject, headers: Map<String, String> = emptyMap()) = Call(host, path, body.toString().toByteArray(), JSON, headers)

        fun form(host: NetHost, path: String, fields: Map<String, String>) =
            Call(host, path, fields.entries.joinToString("&") { (name, value) -> encoded(name) + "=" + encoded(value) }.toByteArray(), "application/x-www-form-urlencoded", emptyMap())
    }
}

internal fun encoded(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

/** An answer that is complete. */
internal class Reply(val status: Int, val body: String) {
    /** An empty object when the body is not JSON, so what is missing in it is simply missing. */
    val json: JSONObject by lazy { jsonOrNull(body) ?: JSONObject() }

    override fun toString() = "Reply($status)"
}

/** What a stream brings: an answer that is not a stream ([Refused]), or one [Event] after the other. */
internal sealed interface Streamed {
    class Refused(val reply: Reply) : Streamed

    class Event(val data: JSONObject) : Streamed
}

/** How long a request may take and how much it may bring. */
internal class Limits(val silenceMillis: Int, val wholeMillis: Long, val answerBytes: Int) {
    companion object {
        /** Signing in, the list of models and what was used. */
        val SHORT = Limits(15_000, 30_000, 4 * 1024 * 1024)
    }
}

/** The phone could not reach the provider, so nothing was sent. */
internal class NeverSent : AiException(AiFailure.NO_CONNECTION)

internal fun jsonOrNull(text: String): JSONObject? =
    try {
        JSONObject(text)
    } catch (_: JSONException) {
        null
    } catch (_: StackOverflowError) {
        // Thousands of brackets inside each other. No provider writes that.
        null
    }

/**
 * The requests of the user's AI. They follow no redirect, keep no cookie and no cache, and are never repeated by
 * themselves. A problem comes out as an [AiException], which carries nothing of what was sent.
 */
internal class Calls(private val gate: Gate, private val userAgent: String) {
    suspend fun send(call: Call, limits: Limits = Limits.SHORT): Reply = guarded(limits) { exchange(call, limits, ::whole) }

    /** The events of a streamed answer, as they come. */
    fun stream(call: Call, limits: Limits): Flow<Streamed> = channelFlow {
        guarded(limits) {
            exchange(call, limits) { connection ->
                if (connection.responseCode != HttpURLConnection.HTTP_OK || !connection.isStream) {
                    trySendBlocking(Streamed.Refused(whole(connection)))
                } else {
                    connection.inputStream.use { input -> events(input, limits.answerBytes) { trySendBlocking(it).isSuccess } }
                }
                Unit
            }
        }
    }

    private suspend fun <T> guarded(limits: Limits, work: suspend () -> T): T =
        try {
            withTimeout(limits.wholeMillis) { work() }
        } catch (_: TimeoutCancellationException) {
            throw AiException(AiFailure.TIMEOUT)
        } catch (_: NotAllowed) {
            throw AiException(AiFailure.OFF)
        } catch (e: AiException) {
            throw e
        } catch (_: SocketTimeoutException) {
            throw AiException(AiFailure.TIMEOUT)
        } catch (_: IOException) {
            throw AiException(AiFailure.NO_CONNECTION)
        }

    private suspend fun <T> exchange(call: Call, limits: Limits, read: (HttpURLConnection) -> T): T {
        if ((call.body?.size ?: 0) > MAX_REQUEST) throw AiException(AiFailure.BAD_ANSWER)
        val connection = gate.open(call.host, call.path)
        return suspendCancellableCoroutine { waiting ->
            // Closing the connection is what ends a blocked read. It must not run on the main thread.
            waiting.invokeOnCancellation { Dispatchers.IO.dispatch(EmptyCoroutineContext) { connection.disconnect() } }
            Dispatchers.IO.dispatch(EmptyCoroutineContext) {
                val result = runCatching {
                    prepare(connection, call, limits)
                    read(connection)
                }
                connection.disconnect()
                result.fold({ waiting.resume(it) }, { waiting.resumeWithException(it as? IOException ?: AiException(AiFailure.BAD_ANSWER)) })
            }
        }
    }

    private fun prepare(connection: HttpURLConnection, call: Call, limits: Limits) {
        connection.requestMethod = if (call.body == null) "GET" else "POST"
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = CONNECT_MILLIS
        connection.readTimeout = limits.silenceMillis
        connection.setRequestProperty("User-Agent", userAgent)
        for ((name, value) in call.headers) connection.setRequestProperty(name, value)
        if (call.body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", call.type)
            // With the length given beforehand the connection cannot send the request a second time by itself.
            connection.setFixedLengthStreamingMode(call.body.size)
        }
        try {
            connection.connect()
        } catch (_: IOException) {
            throw NeverSent()
        }
        call.body?.let { body -> connection.outputStream.use { it.write(body) } }
    }

    private fun whole(connection: HttpURLConnection): Reply {
        val status = connection.responseCode
        val body = (if (status >= 400) connection.errorStream else connection.inputStream)?.use { text(it, Limits.SHORT.answerBytes) }.orEmpty()
        return Reply(status, body)
    }

    private val HttpURLConnection.isStream get() = contentType?.substringBefore(';')?.trim().equals("text/event-stream", ignoreCase = true)

    private fun text(input: InputStream, limit: Int): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return out.toString("UTF-8")
            if (out.size() + count > limit) throw AiException(AiFailure.BAD_ANSWER)
            out.write(buffer, 0, count)
        }
    }

    private companion object {
        const val CONNECT_MILLIS = 5_000
        const val MAX_REQUEST = 4 * 1024 * 1024
    }
}

/**
 * Reads server-sent events and gives each one that holds a JSON object to [take], until it returns false. The names of
 * the events are inside the data with every provider, so the `event:` lines are not needed. Comments and `[DONE]` are
 * skipped, and data that is not JSON ends the reading.
 */
internal fun events(input: InputStream, maxBytes: Int, take: (Streamed.Event) -> Boolean) {
    val lines = Lines(input, maxBytes)
    val data = StringBuilder()
    while (true) {
        val line = lines.next()
        if (line.isNullOrEmpty()) {
            if (data.isNotEmpty() && data.toString().trim() != "[DONE]") {
                if (!take(Streamed.Event(jsonOrNull(data.toString()) ?: throw AiException(AiFailure.BAD_ANSWER)))) return
            }
            data.clear()
            if (line == null) return
        } else if (line.startsWith("data:")) {
            if (data.isNotEmpty()) data.append('\n')
            data.append(line.substring(5).removePrefix(" "))
        }
    }
}

/** The lines of a stream that may never end, up to [maxBytes] in all. */
private class Lines(private val input: InputStream, private val maxBytes: Int) {
    private val buffer = ByteArray(8192)
    private var from = 0
    private var to = 0
    private var total = 0
    private var skipFeed = false

    fun next(): String? {
        val line = ByteArrayOutputStream()
        while (true) {
            if (from == to) {
                to = input.read(buffer)
                from = 0
                if (to < 0) {
                    to = 0
                    // What came without its end of line is not an event.
                    return null
                }
                total += to
                if (total > maxBytes) throw AiException(AiFailure.BAD_ANSWER)
            }
            val byte = buffer[from++]
            if (skipFeed) {
                skipFeed = false
                if (byte == FEED) continue
            }
            if (byte == FEED || byte == RETURN) {
                skipFeed = byte == RETURN
                return line.toString("UTF-8")
            }
            line.write(byte.toInt())
        }
    }

    private companion object {
        const val FEED = '\n'.code.toByte()
        const val RETURN = '\r'.code.toByte()
    }
}
