package io.github.sodafmr.cardo.brain.text

import io.github.sodafmr.cardo.brain.Lang
import java.text.Normalizer

/**
 * Finds the wake phrase at the start of an already normalized transcript (see [TextNormalizer]): "hey Cardo" in
 * English and "oye Cardo" in Spanish, only the one of the chosen language. "Cardo" alone counts only when `bare` is
 * set.
 *
 * Matching is accent-insensitive but otherwise exact, with a few recogniser spellings ("hei", "oie", "kardo",
 * "car do") and no edit distance, so the Python mirror stays trivial. Every matched token must be a whole word:
 * "oye ricardo", "cardio", "cardos", "cardo's" and "cardo-x" never match.
 */
object WakeWord {
    private val prefixes = mapOf(Lang.EN to setOf("hey", "hei"), Lang.ES to setOf("oye", "oie"))
    private val names = setOf("cardo", "kardo")
    private val token = Regex("[^ ,]+")
    private val combiningMarks = Regex("\\p{Mn}+")

    /** The exclusive end offset of the wake phrase that [normalized] starts with, or null. */
    fun end(normalized: String, lang: Lang, bare: Boolean = false): Int? {
        // Three tokens are enough: prefix + "car" + "do" is the longest variant.
        val tokens = token.findAll(normalized).take(3).toList()
        val words = tokens.map { combiningMarks.replace(Normalizer.normalize(it.value, Normalizer.Form.NFD), "") }
        val name = if (words.firstOrNull() in prefixes.getValue(lang)) 1 else if (bare) 0 else return null
        val last = when {
            words.getOrNull(name) in names -> name
            words.getOrNull(name) == "car" && words.getOrNull(name + 1) == "do" -> name + 1
            else -> return null
        }
        return tokens[last].range.last + 1
    }

    /** [normalized] without its leading wake phrase and the separator after it; unchanged when there is none. */
    fun strip(normalized: String, lang: Lang, bare: Boolean = false): String {
        val end = end(normalized, lang, bare) ?: return normalized
        return normalized.substring(end).trimStart(' ', ',')
    }
}
