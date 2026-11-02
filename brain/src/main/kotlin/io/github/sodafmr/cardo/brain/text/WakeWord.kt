package io.github.sodafmr.cardo.brain.text

import java.text.Normalizer

/**
 * Detects the "Cardo" wake word at the start of an already normalized transcript
 * (see [TextNormalizer]). Matching is accent-insensitive but otherwise exact; there is no edit
 * distance, so the Python mirror stays trivial.
 *
 * The input is split into tokens on spaces (and, defensively, commas). Each token is folded
 * (NFD, then every `\p{Mn}` removed, so "cardó", "cárdo" and "cardò" all become "cardo"), and
 * the leading folded tokens must equal one of:
 *  - `cardo`, `kardo`, or `car do` (two tokens), optionally preceded by one of the prefixes
 *    `hey`, `hei`, `oye`, `oie`, `ok`.
 *
 * Every matched token must be a whole word, so "ricardo", "cardio", "cardos", "cardo's", "cardó's"
 * and "cardo-x" never match. Apostrophes and hyphens are NOT folded away (unlike [Fold.key]).
 */
object WakeWord {
    /**
     * [variant] is the matched text exactly as it appears in the input (accents included);
     * [endIndex] is its exclusive end offset in that input.
     */
    data class Match(val variant: String, val endIndex: Int)

    private val prefixes = setOf("hey", "hei", "oye", "oie", "ok")
    private val singleTokenBases = setOf("cardo", "kardo")
    private val tokenRegex = Regex("[^ ,]+")
    private val combiningMarks = Regex("\\p{Mn}+")

    private class Token(val folded: String, val start: Int, val end: Int)

    private fun fold(token: String): String =
        combiningMarks.replace(Normalizer.normalize(token, Normalizer.Form.NFD), "")

    fun leading(normalized: String): Match? {
        // Three tokens are enough: prefix + "car" + "do" is the longest variant.
        val tokens = tokenRegex.findAll(normalized).take(3)
            .map { Token(fold(it.value), it.range.first, it.range.last + 1) }
            .toList()
        var i = 0
        if (tokens.isNotEmpty() && tokens[0].folded in prefixes && gapIsSpace(normalized, tokens, 0)) i = 1
        val end = baseEnd(normalized, tokens, i) ?: return null
        return Match(normalized.substring(0, end), end)
    }

    private fun baseEnd(text: String, tokens: List<Token>, i: Int): Int? {
        val first = tokens.getOrNull(i) ?: return null
        if (first.folded in singleTokenBases) return first.end
        if (first.folded == "car") {
            val second = tokens.getOrNull(i + 1) ?: return null
            if (second.folded == "do" && gapIsSpace(text, tokens, i)) return second.end
        }
        return null
    }

    /** True when exactly one space separates token [i] from token [i] + 1. */
    private fun gapIsSpace(text: String, tokens: List<Token>, i: Int): Boolean {
        val next = tokens.getOrNull(i + 1) ?: return false
        return next.start - tokens[i].end == 1 && text[tokens[i].end] == ' '
    }

    /** Removes the leading wake word and one following separator; unchanged when there is none. */
    fun strip(normalized: String): String {
        val match = leading(normalized) ?: return normalized
        var i = match.endIndex
        if (i < normalized.length && normalized[i] == ',') i++
        if (i < normalized.length && normalized[i] == ' ') i++
        return normalized.substring(i)
    }
}
