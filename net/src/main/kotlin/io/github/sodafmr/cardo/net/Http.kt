package io.github.sodafmr.cardo.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URLEncoder
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Plain GET requests with nothing in them but the address. No redirects, cookies, cache or retries, and an answer that
 * is not a small, complete 200 of the expected type is an [IOException].
 */
internal class Http(private val gate: Gate, private val userAgent: String) {
    /** The body, or null when the service says that it does not exist (404). */
    suspend fun get(host: NetHost, path: String, type: String): String? {
        val connection = gate.open(host, path)
        return suspendCancellableCoroutine { waiting ->
            // Closing the connection is what ends a blocked read. It must not run on the main thread.
            waiting.invokeOnCancellation { Dispatchers.IO.dispatch(EmptyCoroutineContext) { connection.disconnect() } }
            Dispatchers.IO.dispatch(EmptyCoroutineContext) {
                val result = runCatching { read(connection, type) }
                connection.disconnect()
                result.fold({ waiting.resume(it) }, { waiting.resumeWithException(if (it is IOException) it else IOException(it)) })
            }
        }
    }

    private fun read(connection: HttpURLConnection, type: String): String? {
        connection.requestMethod = "GET"
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = CONNECT_MILLIS
        connection.readTimeout = READ_MILLIS
        // The default one has the phone model and the Android build in it.
        connection.setRequestProperty("User-Agent", userAgent)
        connection.setRequestProperty("Accept", type)
        when (connection.responseCode) {
            HttpURLConnection.HTTP_OK -> Unit
            HttpURLConnection.HTTP_NOT_FOUND -> return null
            else -> throw IOException("status ${connection.responseCode}")
        }
        if (connection.contentType?.substringBefore(';')?.trim()?.equals(type, ignoreCase = true) != true) throw IOException("unexpected content type")
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        // The stream is already decompressed here, so a small answer that grows is cut too.
        connection.inputStream.use { body ->
            while (true) {
                val count = body.read(buffer)
                if (count < 0) break
                if (out.size() + count > MAX_BYTES) throw IOException("answer too large")
                out.write(buffer, 0, count)
            }
        }
        return out.toString("UTF-8")
    }

    companion object {
        const val CONNECT_MILLIS = 3_000
        const val READ_MILLIS = 4_000
        const val MAX_BYTES = 256 * 1024
        const val JSON = "application/json"

        fun encoded(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    }
}
