package io.github.sodafmr.cardo.creations

/**
 * Reads a page before it is kept and says what would not work in the box: anything from outside, other pages, and the
 * parts of a browser a creation does not have. Each problem is a sentence whoever wrote the page can act on.
 *
 * It is not what keeps the user safe. A page that hides an address from this check is still closed in by the box, which
 * trusts nothing said here.
 */
internal object CreationCheck {
    const val MAX_HTML_BYTES = 512 * 1024
    const val MAX_TITLE = 40

    /** More than these would not help anyone to repair a page. */
    private const val MAX_PROBLEMS = 12

    fun problems(html: String): List<String> {
        if (html.isBlank()) return listOf("The page is empty.")
        val size = html.toByteArray().size
        if (size > MAX_HTML_BYTES) return listOf("The page has ${size / 1024} KB and the limit is ${MAX_HTML_BYTES / 1024} KB. Use fewer or smaller pictures.")
        val page = Page.read(html)
        val found = LinkedHashSet<String>()
        page.tags.forEach { check(it, found::add) }
        page.styles.forEach { checkStyle(it, found::add) }
        page.scripts.forEach { checkScript(it, found::add) }
        return found.take(MAX_PROBLEMS)
    }

    /** A name fit to show: one line, no marks that hide or turn around letters. Null when nothing is left. */
    fun cleanTitle(title: String): String? {
        val line = title.replace(Hidden, "").replace(Blank, " ").trim()
        val end = line.offsetByCodePoints(0, minOf(MAX_TITLE, line.codePointCount(0, line.length)))
        return line.substring(0, end).trim().ifEmpty { null }
    }

    private fun check(tag: Tag, problem: (String) -> Unit) {
        when (tag.name) {
            "iframe", "frame", "frameset", "object", "embed", "applet", "portal", "fencedframe" ->
                problem("Remove the <${tag.name}> element. A creation is one page and nothing else opens inside it.")
            "base" -> problem("Remove the <base> element. A creation has no addresses of its own.")
            "link" -> problem("Remove the <link> element. Write the CSS inside a <style> element. Cardo adds its stylesheet and its font by itself.")
            "script" -> if (tag["src"] != null) problem("Write the JavaScript inside a <script> element. The file “${tag["src"].short()}” cannot be loaded.")
            "meta" -> if (tag["http-equiv"] != null && !tag["http-equiv"].equals("content-type", ignoreCase = true)) {
                problem("Remove the <meta http-equiv=\"${tag["http-equiv"].short()}\"> element. Cardo decides those rules.")
            }
            "form" -> if (!tag["action"].isNullOrBlank() || tag["method"].equals("post", ignoreCase = true)) {
                problem("Remove action and method from the <form> element. Handle its submit event in JavaScript, call preventDefault() and keep what was typed with cardo.save().")
            }
        }
        for ((name, value) in tag.attributes) {
            when {
                name == "srcdoc" -> problem("Remove the srcdoc attribute. A creation is one page.")
                name == "formaction" -> problem("Remove the formaction attribute. Handle the button in JavaScript.")
                name == "ping" -> problem("Remove the ping attribute. A creation has no internet.")
                name == "download" -> problem("Remove the download attribute. A creation cannot make files. Use cardo.share() to send text.")
                name == "href" && tag.name in Links && !local(value) ->
                    problem("Remove the link to “${value.short()}”. Links do not open anything in a creation. Show the address as text.")
                name in AddressAttributes && tag.name !in Named && !local(value) ->
                    problem("“${value.short()}” in ${name}= is outside the page and cannot be loaded. Put pictures and sounds in as data: addresses, or draw them with SVG.")
            }
        }
    }

    private fun checkStyle(css: String, problem: (String) -> Unit) {
        if (Regex("@import", RegexOption.IGNORE_CASE).containsMatchIn(css)) problem("Remove @import from the CSS. Write all the CSS inside the page.")
        for (match in CssAddress.findAll(css)) {
            val value = match.groupValues[1].trim()
            if (!local(value)) problem("“${value.short()}” in the CSS is outside the page and cannot be loaded. Use a data: address, or draw it with SVG.")
        }
    }

    private fun checkScript(script: String, problem: (String) -> Unit) {
        for ((pattern, sentence) in ScriptRules) if (pattern.containsMatchIn(script)) problem(sentence)
        Outside.findAll(script).filterNot { it.value.startsWith(NAMESPACE) }.forEach {
            problem("“${it.value.short()}” in the JavaScript is an outside address. A creation has no internet, so everything it needs has to be in the page.")
        }
    }

    private const val NO_INTERNET = "A creation has no internet, so everything it needs has to be in the page."
    private const val SAVE = "Keep data with cardo.save(value) and read it with cardo.load()."

    private val ScriptRules: List<Pair<Regex, String>> = listOf(
        """(?<![\w$.])(window\.|self\.|globalThis\.)?fetch\s*\(""" to "Remove fetch(). $NO_INTERNET",
        """\bXMLHttpRequest\b""" to "Remove XMLHttpRequest. $NO_INTERNET",
        """\b(WebSocket|EventSource|WebTransport)\b""" to "Remove WebSocket, EventSource and WebTransport. $NO_INTERNET",
        """\b(webkit)?RTC(PeerConnection|DataChannel)\b""" to "Remove RTCPeerConnection. $NO_INTERNET",
        """\bsendBeacon\b""" to "Remove navigator.sendBeacon(). $NO_INTERNET",
        """\b(localStorage|sessionStorage|indexedDB)\b|\bdocument\.cookie\b|(?<![\w$.])caches\.""" to "Remove localStorage, sessionStorage, indexedDB and cookies. $SAVE",
        """\bnew\s+(Shared)?Worker\s*\(|\bimportScripts\b|\bserviceWorker\b""" to "Remove workers. Do the work in the page, in short steps.",
        """(?<![\w$.])import\s*\(|(?m)^\s*import\s+[\w{*'"]""" to "Remove import. Write all the JavaScript inside the page, without libraries.",
        """(?<![\w$.])eval\s*\(|\bnew\s+Function\s*\(""" to "Remove eval() and new Function(). Code made from text does not run in a creation.",
        """(?<![\w$.])(?<!function )(window\.)?(alert|confirm|prompt)\s*\(""" to "Remove alert(), confirm() and prompt(). Ask in the page, with a <dialog> element or a line of text.",
        """\bwindow\.open\s*\(""" to "Remove window.open(). A creation is one page.",
        """(?<![\w$.])(?<!(const|let|var) )((window|document|self)\.)?location(\.href)?\s*=(?!=)|\blocation\.(assign|replace)\s*\(""" to "Remove the change of location. A creation is one page: show and hide parts of it.",
        """\bnavigator\.(geolocation|mediaDevices|getUserMedia|bluetooth|usb|serial|hid|contacts|credentials|clipboard|share)\b""" to
            "Remove the use of the camera, the microphone, the location, the clipboard and other parts of the phone. A creation can only use cardo.vibrate() and cardo.share(text).",
    ).map { (pattern, sentence) -> Regex(pattern) to sentence }

    /** What an address inside the page looks like. A page may name itself and nothing else. */
    private fun local(value: String?): Boolean {
        val address = value.orEmpty().replace(Blank, "").lowercase()
        return address.isEmpty() || address.startsWith("#") || address.startsWith("data:") || address.startsWith("blob:") || address.startsWith("javascript:")
    }

    private fun String?.short(): String = orEmpty().replace(Hidden, "").replace(Blank, " ").trim().let { if (it.length > 60) it.take(57) + "…" else it }

    private const val NAMESPACE = "http://www.w3.org/"
    private val Links = setOf("a", "area")

    /** Checked by the name of the element, with its own sentence. */
    private val Named = setOf("script", "form", "link", "base", "iframe", "frame", "object", "embed", "a", "area")
    private val AddressAttributes = setOf("src", "srcset", "href", "xlink:href", "poster", "data", "background")
    private val Outside = Regex("""(?i)\b(?:https?|wss?|ftp):(?:\\?/){2}[^\s"'`<>)]*|(?<=["'`])//[a-z0-9-]+\.[^\s"'`<>)]*""")
    private val CssAddress = Regex("""(?i)url\(\s*["']?([^"')]*)""")
    private val Hidden = Regex("""[\p{Cc}\p{Cf}&&[^\s]]""")
    private val Blank = Regex("""[\s\u00A0]+""")
}

/** An element as it is opened in the page, with its attributes in lower case. */
internal class Tag(val name: String, val attributes: List<Pair<String, String>>) {
    operator fun get(attribute: String): String? = attributes.firstOrNull { it.first == attribute }?.second
}

/** The parts of a page the check looks at. It reads what a browser would, without building a tree. */
internal class Page(val tags: List<Tag>, val scripts: List<String>, val styles: List<String>, val title: String?) {
    /** The name of the sign it asks for in `<meta name="icon">`. */
    val icon: String? get() = tags.firstOrNull { it.name == "meta" && it["name"].equals("icon", ignoreCase = true) }?.get("content")

    companion object {
        private val RawText = setOf("script", "style", "textarea", "title")

        fun read(html: String): Page {
            val tags = mutableListOf<Tag>()
            val scripts = mutableListOf<String>()
            val styles = mutableListOf<String>()
            var title: String? = null
            var at = 0
            while (true) {
                at = html.indexOf('<', at)
                if (at < 0 || at + 1 >= html.length) break
                if (html.startsWith("<!--", at)) {
                    at = html.indexOf("-->", at + 2).let { if (it < 0) html.length else it + 3 }
                    continue
                }
                if (!html[at + 1].isLetter()) {
                    at++
                    continue
                }
                val reader = TagReader(html, at + 1)
                val tag = reader.read()
                at = reader.at
                tags += tag
                tag.attributes.forEach { (name, value) -> if (name.startsWith("on")) scripts += value else if (name == "style") styles += value }
                if (tag.name in RawText) {
                    val end = html.indexOf("</${tag.name}", at, ignoreCase = true).let { if (it < 0) html.length else it }
                    val text = html.substring(at, end)
                    if (tag.name == "script") scripts += text
                    if (tag.name == "style") styles += text
                    if (tag.name == "title" && title == null) title = plain(text)
                    at = end
                }
            }
            return Page(tags, scripts, styles, title)
        }

        private fun plain(text: String): String =
            text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").replace("&amp;", "&")
    }
}

/** Reads one opening tag from just after its `<`. [at] ends just after its `>`. */
private class TagReader(private val html: String, var at: Int) {
    private fun more() = at < html.length

    private inline fun take(while_: (Char) -> Boolean): String {
        val start = at
        while (more() && while_(html[at])) at++
        return html.substring(start, at)
    }

    fun read(): Tag {
        val name = take { !it.isWhitespace() && it != '>' && it != '/' }.lowercase()
        val attributes = mutableListOf<Pair<String, String>>()
        while (true) {
            take { it.isWhitespace() || it == '/' }
            if (!more()) break
            if (html[at] == '>') {
                at++
                break
            }
            val attribute = take { !it.isWhitespace() && it != '=' && it != '>' && it != '/' }
            take(Char::isWhitespace)
            var value = ""
            if (more() && html[at] == '=') {
                at++
                take(Char::isWhitespace)
                val quote = if (more()) html[at] else ' '
                if (quote == '"' || quote == '\'') {
                    at++
                    value = take { it != quote }
                    if (more()) at++
                } else {
                    value = take { !it.isWhitespace() && it != '>' }
                }
            } else if (attribute.isEmpty()) {
                at++ // A stray sign, as a browser would skip it.
            }
            if (attribute.isNotEmpty()) attributes += attribute.lowercase() to value
        }
        return Tag(name, attributes)
    }
}
