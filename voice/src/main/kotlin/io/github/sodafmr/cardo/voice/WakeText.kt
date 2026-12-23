package io.github.sodafmr.cardo.voice

import java.text.Normalizer

/**
 * Finds the wake phrase at the start of what the recogniser wrote.
 *
 * The recogniser rarely knows the word "Cardo". It writes "hey Carter", "oyecardo" or "hoy ecardo", so the beginning of the text is
 * compared by sound: the edit distance between the letters, where similar sounds cost less. "Cardo" alone is 1 away from the phrase, so it
 * passes too, with less room for mistakes. `ml/voice/cardo_voice/wake_text.py` is the same code and measures the limits.
 */
class WakeText(private val language: VoiceLanguage) {
    /** [distance] of the best beginning to the phrase, and where that beginning ends in the text. */
    internal data class Match(val distance: Float, val end: Int)

    /**
     * The words after the phrase, or null when the beginning of [text] is more than [limit] away from it: [UNSURE], [SURE] or
     * [CONFIRMED].
     */
    fun command(text: String, limit: Float): String? {
        val match = closest(text)
        return if (match.distance > limit) null else text.substring(withName(text, match.end)).trimStart { !it.isLetterOrDigit() && it !in "¿¡" }
    }

    /** "Eight Cardos had a timer": the first word can be the closest to the whole phrase. The name goes with it when it only comes after. */
    private fun withName(text: String, end: Int): Int {
        fun fromName(word: MatchResult) = distance(sounds(word.value), "kardo")
        val next = WORD.find(text, end) ?: return end
        val last = WORD.findAll(text.substring(0, end)).lastOrNull() ?: return end
        return if (fromName(next) <= 1f && fromName(next) < fromName(last)) next.range.last + 1 else end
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

    companion object {
        /** After a doubtful hit of the wake detector the words must be close to the phrase. */
        internal const val UNSURE = 2f

        /** After a certain hit. */
        internal const val SURE = 2.5f

        /** Once a shorter text had the phrase. The recogniser may write the beginning in another way when it hears the rest. */
        internal const val CONFIRMED = 3.5f
        private const val LONGEST = 4
        private const val VOWELS = "aeiou"

        /** Names close to the phrase that the recogniser spells well: with one of them somebody else is being called. */
        private val OTHERS = setOf("karlos", "karla", "karmen", "karol", "karolina", "karen")
        private val TARGETS = mapOf(VoiceLanguage.EN to listOf("heikardo", "eikardo"), VoiceLanguage.ES to listOf("oiekardo", "oikardo"))
        private val SIMILAR = listOf("kg", "td", "pb", "rl", "mn", "sf")
        private val WORD = Regex("[\\p{L}\\p{M}\\p{N}_]+")
        private val MARKS = Regex("\\p{M}+")
        private val TWICE = Regex("(.)\\1+")
        private val PAIRS = listOf("ch" to "x", "ll" to "i", "qu" to "k", "ck" to "k", "ph" to "f", "ce" to "se", "ci" to "si")
        private val LETTERS = mapOf('c' to 'k', 'q' to 'k', 'y' to 'i', 'j' to 'i', 'v' to 'b', 'z' to 's', 'w' to 'u')

        private fun sounds(word: String): String {
            val plain = MARKS.replace(Normalizer.normalize(word.lowercase(), Normalizer.Form.NFD), "")
            val spelled = PAIRS.fold(plain) { w, (from, to) -> w.replace(from, to) }
            return TWICE.replace(spelled.map { LETTERS[it] ?: it }.joinToString(""), "$1")
        }

        private fun cost(c: Char) = if (c in VOWELS || c == 'h') 0.5f else 1f

        private fun change(a: Char, b: Char) = when {
            a == b -> 0f
            a in VOWELS && b in VOWELS || SIMILAR.any { a in it && b in it } -> 0.5f
            else -> 1f
        }

        private fun distance(heard: String, target: String): Float {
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
