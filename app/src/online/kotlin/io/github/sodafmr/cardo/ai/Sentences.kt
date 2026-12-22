package io.github.sodafmr.cardo.ai

/**
 * Cuts a text that is still being written into sentences to say, each as soon as it is complete. The text only ever
 * grows; [next] gets all of it every time.
 */
internal class Sentences {
    private var said = 0

    /** The sentences that are complete and have not been given yet. With [finished] the rest goes too. */
    fun next(text: String, finished: Boolean = false): List<String> {
        val out = mutableListOf<String>()
        var from = said
        var at = from
        while (at < text.length) {
            if (ends(text, from, at, finished)) {
                out += text.substring(from, at + 1)
                from = at + 1
            }
            at++
        }
        if (finished && from < text.length) {
            out += text.substring(from)
            from = text.length
        }
        said = from
        return out.map { it.trim().trimStart('–', ' ').replace('\n', ' ') }.filter { sentence -> sentence.any(Char::isLetterOrDigit) }
    }

    private fun ends(text: String, from: Int, at: Int, finished: Boolean): Boolean {
        val c = text[at]
        if (c == '\n') return true
        if (c !in ENDINGS) return false
        // What follows says whether it is the end: "3.5" goes on, and so does "e.g."
        val next = text.getOrNull(at + 1) ?: return finished
        if (next in CLOSERS || next in ENDINGS) return false
        if (!next.isWhitespace()) return false
        if (c != '.') return true
        val word = text.substring(from, at).takeLastWhile { !it.isWhitespace() }.trimStart('(', '"', '“', '«', '¿', '¡')
        return when {
            // "1. Milk"
            word.isNotEmpty() && word.all(Char::isDigit) && text.substring(from, at).trim() == word -> false
            word.length == 1 && word[0].isLetter() -> false
            else -> word.lowercase() !in SHORT
        }
    }

    private companion object {
        const val ENDINGS = ".!?…"
        const val CLOSERS = ")\"”»'’"
        val SHORT = setOf(
            "mr", "mrs", "ms", "dr", "st", "vs", "etc", "e.g", "i.e", "no", "approx", "a.m", "p.m",
            "sr", "sra", "srta", "dra", "d", "dª", "p.ej", "ej", "pág", "núm", "aprox", "av", "avda", "ee.uu", "ud", "uds",
        )
    }
}
