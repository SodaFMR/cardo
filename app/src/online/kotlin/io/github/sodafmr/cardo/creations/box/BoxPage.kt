package io.github.sodafmr.cardo.creations.box

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.creations.CreationStore
import java.io.InputStream

/**
 * Everything the engine can ask for, answered from inside the app: the page, and the stylesheet, the script and the font
 * that Cardo adds to every page. Whatever else it asks for is refused, so nothing is ever left for the network to answer.
 *
 * @param saved what the creation had saved, read again each time the page is loaded.
 */
internal class BoxPage(
    private val context: Context,
    id: String,
    private val html: String,
    private val saved: () -> String?,
    private val language: String,
    private val textScale: Float,
    walls: Set<Wall> = Wall.All,
) {
    /**
     * A name of its own for each creation, under the ending that is reserved for names that never exist
     * (https://www.rfc-editor.org/rfc/rfc6761#section-6.4). Without the lock of https the engine itself keeps the location,
     * the camera, workers that outlive the page and other powers away from it.
     */
    val address = "http://$id.cardo.invalid/"

    private val policy = if (Wall.POLICY in walls) POLICY.replace("SELF/", address) else null

    // The font is read as the file it is.
    @SuppressLint("ResourceType")
    fun answer(method: String, url: Uri): WebResourceResponse {
        if (method != "GET") return refused()
        return when (url.toString()) {
            address -> response("text/html", (HEAD + html).byteInputStream())
            address + STYLE -> response("text/css", (":root{--text:$textScale}\n" + asset(STYLE)).byteInputStream())
            address + SCRIPT -> response("text/javascript", script().byteInputStream())
            address + FONT -> response("font/ttf", context.resources.openRawResource(R.font.plus_jakarta_sans))
            else -> refused()
        }
    }

    private fun script() = asset(SCRIPT)
        .replace("LANGUAGE", quoted(language))
        .replace("LIMIT", CreationStore.MAX_DATA_BYTES.toString())
        .replace("SAVED", saved()?.let(::quoted) ?: "null")

    private fun asset(name: String) = context.assets.open("creations/$name").use { it.readBytes().decodeToString() }

    private fun response(type: String, body: InputStream) = WebResourceResponse(type, "utf-8", 200, "OK", headers(), body)

    private fun refused() = WebResourceResponse("text/plain", "utf-8", 403, "Refused", headers(), "".byteInputStream())

    private fun headers(): Map<String, String> = buildMap {
        policy?.let { put("Content-Security-Policy", it) }
        put("Permissions-Policy", NO_POWERS)
        put("Referrer-Policy", "no-referrer")
        put("X-DNS-Prefetch-Control", "off")
        put("X-Content-Type-Options", "nosniff")
        put("Cache-Control", "no-store")
        // The sandboxed page has no origin of its own, so its font counts as somebody else's.
        put("Access-Control-Allow-Origin", "*")
    }

    companion object {
        const val STYLE = "cardo.css"
        private const val SCRIPT = "cardo.js"
        private const val FONT = "cardo.ttf"

        /** Goes before the page. A second doctype or head further down is ignored by the engine. */
        private const val HEAD = "<!doctype html><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
            "<link rel=\"stylesheet\" href=\"$STYLE\"><script src=\"$SCRIPT\"></script>\n"

        /**
         * The page may hold its own script, style, pictures and sounds, and load nothing. `sandbox` gives it an origin that
         * is only for this visit, which closes the engine's own storage, cookies, windows, dialogs and downloads. Forms are
         * allowed so that their submit event exists, and `form-action` keeps them from going anywhere.
         */
        private const val POLICY = "default-src 'none'; script-src 'unsafe-inline' SELF/$SCRIPT; style-src 'unsafe-inline' SELF/$STYLE; " +
            "font-src SELF/$FONT; img-src data: blob:; media-src data: blob:; form-action 'none'; base-uri 'none'; " +
            "frame-ancestors 'none'; webrtc 'block'; sandbox allow-scripts allow-forms"

        private const val NO_POWERS = "accelerometer=(), ambient-light-sensor=(), autoplay=(), bluetooth=(), camera=(), clipboard-read=(), " +
            "display-capture=(), fullscreen=(), geolocation=(), gyroscope=(), hid=(), idle-detection=(), magnetometer=(), microphone=(), " +
            "midi=(), payment=(), picture-in-picture=(), publickey-credentials-get=(), screen-wake-lock=(), serial=(), usb=(), web-share=()"

        /** [text] as a string of JavaScript: only letters, digits and a few signs go in as they are. */
        internal fun quoted(text: String): String = buildString(text.length + 2) {
            append('"')
            for (c in text) if (c.code < 128 && (c.isLetterOrDigit() || c in " ,.:;{}[]()-_+")) append(c) else append("\\u").append(c.code.toString(16).padStart(4, '0'))
            append('"')
        }
    }
}
