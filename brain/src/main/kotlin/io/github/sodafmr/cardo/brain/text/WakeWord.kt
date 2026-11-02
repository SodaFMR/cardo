package io.github.sodafmr.cardo.brain.text

/**
 * Detects the "Cardo" wake word at the start of an already normalized transcript
 * (see [TextNormalizer]). Only the listed variants count: no accent folding, no fuzzy matching,
 * and only as whole words, so "ricardo", "cardio" and "cardos" never match.
 */
object WakeWord {
    /** [endIndex] is the exclusive end offset of [variant] in the normalized input. */
    data class Match(val variant: String, val endIndex: Int)

    // Longest first, so the most specific variant wins.
    private val variants = listOf(
        "cardo", "hey cardo", "hei cardo", "oye cardo", "oie cardo", "ok cardo",
        "kardo", "cardó", "car do",
    ).sortedByDescending { it.length }

    fun leading(normalized: String): Match? {
        for (v in variants) {
            if (!normalized.startsWith(v)) continue
            val end = v.length
            if (end == normalized.length || normalized[end] == ' ' || normalized[end] == ',') {
                return Match(v, end)
            }
        }
        return null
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
