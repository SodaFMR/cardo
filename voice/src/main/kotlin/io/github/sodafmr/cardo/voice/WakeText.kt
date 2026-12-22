package io.github.sodafmr.cardo.voice

import java.text.Normalizer

/** Finds the wake phrase at the start of what the recogniser wrote. */
class WakeText(language: VoiceLanguage) {
    private val openers = OPENERS.getValue(language)

    /** The words after the phrase, or null when [text] does not start with it. */
    fun command(text: String, bareName: Boolean): String? {
        val words = WORD.findAll(text).take(LONGEST).toList()
        val folded = words.map { fold(it.value) }
        for (first in 0..minOf(1, words.lastIndex)) {
            if (first == 1 && folded[0] !in openers) break
            if (first == 0 && !bareName) continue
            for (count in 1..2) {
                val end = words.getOrNull(first + count - 1) ?: break
                if (folded.subList(first, first + count).joinToString("") in NAMES) {
                    return text.substring(end.range.last + 1).trimStart { !it.isLetterOrDigit() && it !in "¿¡" }
                }
            }
        }
        return null
    }

    private fun fold(word: String): String = MARKS.replace(Normalizer.normalize(word.lowercase(), Normalizer.Form.NFD), "")

    private companion object {
        const val LONGEST = 3
        val WORD = Regex("[\\p{L}\\p{M}\\p{N}]+")
        val MARKS = Regex("\\p{M}+")
        val OPENERS = mapOf(
            VoiceLanguage.EN to setOf("hey", "hei", "hay", "hi", "a", "ay"),
            VoiceLanguage.ES to setOf("oye", "oie", "hoy", "oy", "oiga", "o"),
        )
        val NAMES = setOf("cardo", "kardo", "carto", "karto")
    }
}
