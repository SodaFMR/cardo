package io.github.sodafmr.cardo.creations

import android.content.Context

/**
 * A creation as a file that opens in any browser: the page with the stylesheet of Cardo in it, and a stand-in for
 * `cardo` that keeps the data in that browser. What the creation has saved in Cardo is not in the file.
 */
internal object CreationFile {
    const val TYPE = "text/html"
    private const val START = "<!-- cardo:start -->"
    private const val END = "<!-- cardo:end -->"

    fun write(context: Context, title: String, html: String): String {
        fun asset(name: String) = context.assets.open("creations/$name").use { it.readBytes().decodeToString() }
        // The font stays in Cardo. A browser uses the one of its system.
        val style = asset("cardo.css").lineSequence().filterNot { it.startsWith("@font-face") }.joinToString("\n")
        return buildString {
            append("<!doctype html>\n<meta charset=\"utf-8\">\n").append(START)
            append("\n<title>").append(title.replace("&", "&amp;").replace("<", "&lt;")).append("</title>")
            append("\n<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n<style>\n").append(style)
            append("\n</style>\n<script>\n").append(asset("browser.js")).append("</script>\n").append(END).append('\n').append(html)
        }
    }

    /** What was read from a file: a page from anywhere, or one that [write] made, without what Cardo had added to it. */
    class Read(val title: String?, val html: String)

    fun read(text: String): Read {
        val whole = text.removePrefix("\uFEFF")
        val start = whole.indexOf(START)
        val end = whole.indexOf(END)
        if (start < 0 || end < start) return Read(Page.read(whole).title, whole)
        return Read(Page.read(whole.substring(start, end)).title, whole.substring(end + END.length).trimStart())
    }

    /** A name for the file that every system takes. */
    fun name(title: String): String = title.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ").trim().trimEnd('.').ifEmpty { "Cardo" } + ".html"
}
