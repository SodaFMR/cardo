package io.github.sodafmr.cardo.voice

import java.text.Normalizer

/**
 * Finds the wake phrase at the start of what the recogniser wrote.
 *
 * The recogniser rarely knows the word "Cardo". It writes "hey Carter", "oyecardo" or "hoy ecardo", so the beginning of the text is
 * compared by sound: the edit distance between the letters, where similar sounds cost less. "Cardo" alone is 1 away from the phrase, so it
 * passes too, with less room for mistakes. `ml/voice/cardo_voice/wake_text.py` is the
 * same code and measures the limits.
 */
class WakeText(private val language: VoiceLanguage) {
    /** [distance] of the best beginning to the phrase, and where that beginning ends in the text. */
    internal data class Match(val distance: Float, val end: Int)

    /**
     * The words after the phrase, or null when [text] does not start with it. The words must be closer to the phrase when the
     * wake detector was not [sure].
     */
    fun command(text: String, sure: Boolean): String? {
        val match = closest(text)
        val limit = if (sure) SURE else UNSURE
        return if (match.distance > limit) null else text.substring(match.end).trimStart { !it.isLetterOrDigit() && it !in "¿¡" }
    }

    internal fun closest(text: String): Match {
        val targets = TARGETS.getValue(language)
        var best = Match(Float.MAX_VALUE, 0)
        var heard = ""
        for (word in WORD.findAll(text).take(LONGEST)) {
            val sound = sounds(word.value)
            if (sound in OTHERS) break
            heard += sound
            val distance = targets.minOf { distance(heard, it) }
            if (distance < best.distance) best = Match(distance, word.range.last + 1)
        }
        return best
    }

    private companion object {
        const val SURE = 2.5f
        const val UNSURE = 2f
        const val LONGEST = 4
        const val VOWELS = "aeiou"

        /** Names close to the phrase that the recogniser spells well: with one of them somebody else is being called. */
        val OTHERS = setOf("karlos", "karla", "karmen", "karol", "karolina", "karen")
        val TARGETS = mapOf(VoiceLanguage.EN to listOf("heikardo", "eikardo"), VoiceLanguage.ES to listOf("oiekardo", "oikardo"))
        val SIMILAR = listOf("kg", "td", "pb", "rl", "mn", "sf")
        val WORD = Regex("[\\p{L}\\p{M}\\p{N}_]+")
        val MARKS = Regex("\\p{M}+")
        val TWICE = Regex("(.)\\1+")
        val PAIRS = listOf("ch" to "x", "ll" to "i", "qu" to "k", "ck" to "k", "ph" to "f", "ce" to "se", "ci" to "si")
        val LETTERS = mapOf('c' to 'k', 'q' to 'k', 'y' to 'i', 'j' to 'i', 'v' to 'b', 'z' to 's', 'w' to 'u')

        fun sounds(word: String): String {
            val plain = MARKS.replace(Normalizer.normalize(word.lowercase(), Normalizer.Form.NFD), "")
            val spelled = PAIRS.fold(plain) { w, (from, to) -> w.replace(from, to) }
            return TWICE.replace(spelled.map { LETTERS[it] ?: it }.joinToString(""), "$1")
        }

        fun cost(c: Char) = if (c in VOWELS || c == 'h') 0.5f else 1f

        fun change(a: Char, b: Char) = when {
            a == b -> 0f
            a in VOWELS && b in VOWELS || SIMILAR.any { a in it && b in it } -> 0.5f
            else -> 1f
        }

        fun distance(heard: String, target: String): Float {
            var row = target.runningFold(0f) { sum, t -> sum + cost(t) }
            for (h in heard) {
                val next = ArrayList<Float>(row.size)
                next += row[0] + cost(h)
                target.forEachIndexed { j, t -> next += minOf(row[j] + change(h, t), row[j + 1] + cost(h), next[j] + cost(t)) }
                row = next
            }
            return row.last()
        }
    }
}
