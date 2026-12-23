package io.github.sodafmr.cardo.brain.text

import io.github.sodafmr.cardo.brain.Lang

/** Puts right what the recogniser or a hurried thumb writes wrong. */
object Written {
    /** Long words that a command hangs on, and that no other word is one letter away from. */
    private val WORDS = "temporizador temporizadores cronómetro recordatorio recordatorios despertador despertadores calendario calculadora stopwatch calculator flashlight"
        .split(' ').associateBy(Fold::ofNormalized)
    private val LONG_WORD = Regex("\\p{L}{8,}")

    /** "Pon un tremporizador": a word with one letter wrong, too many or missing becomes the one it was. */
    fun mend(text: String): String = LONG_WORD.replace(text) { found ->
        val heard = Fold.key(found.value)
        val meant = if (heard in WORDS) null else WORDS.entries.firstOrNull { oneApart(heard, it.key) }?.value
        if (meant == null) found.value else if (found.value[0].isUpperCase()) capital(meant) else meant
    }

    /** The end has to be the same, because there one letter makes another word: "cronometra", "calculators". */
    private fun oneApart(a: String, b: String): Boolean {
        val start = a.commonPrefixWith(b).length
        val (restA, restB) = a.drop(start) to b.drop(start)
        return a.last() == b.last() && maxOf(restA.length, restB.length) - restA.commonSuffixWith(restB).length == 1
    }

    /** With its first letter in upper case, also behind "¿". */
    fun capital(text: String): String {
        val i = text.indexOfFirst { it.isLetterOrDigit() }
        return if (i < 0) text else text.substring(0, i) + text[i].uppercaseChar() + text.substring(i + 1)
    }

    /** What was heard, as the screen shows it. Without its "hey Cardo" it starts in lower case, and the "¿" is often missing. */
    fun heard(text: String, lang: Lang): String {
        val sentence = capital(mend(text))
        return if (lang == Lang.ES && sentence.endsWith('?') && '¿' !in sentence) "¿$sentence" else sentence
    }
}
