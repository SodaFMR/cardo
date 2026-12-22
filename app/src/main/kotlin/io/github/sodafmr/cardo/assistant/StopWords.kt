package io.github.sodafmr.cardo.assistant

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.text.Fold

/** The words that make Cardo stop in the middle of a long answer, heard over its own voice. */
internal object StopWords {
    private val words = mapOf(
        Lang.EN to listOf("stop", "be quiet", "shut up", "enough"),
        Lang.ES to listOf("para", "callate", "basta", "silencio", "stop"),
    )

    /** The user says it last, so further back there are only words that Cardo said. */
    private const val REACH = 3

    /**
     * Whether [heard] ends with one of them. The microphone hears Cardo as well, so a word that is in [said], even as a
     * part of another one, does not count. The user can say a different one, or tap.
     */
    fun endIn(heard: String, said: String, lang: Lang): Boolean {
        val last = Fold.key(heard).split(' ').takeLast(REACH).joinToString(" ", " ", " ")
        val own = Fold.key(said).replace(" ", "")
        return words.getValue(lang).any { " $it " in last && it.replace(" ", "") !in own }
    }
}
