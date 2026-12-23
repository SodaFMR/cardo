package io.github.sodafmr.cardo.brain.text

import io.github.sodafmr.cardo.brain.Lang

/** Puts right what the recogniser or a hurried thumb writes wrong. */
object Written {
    /** Long words that a command hangs on, and that no other word is one letter away from. */
    private val WORDS = "temporizador temporizadores cronómetro recordatorio recordatorios despertador despertadores calendario calculadora stopwatch calculator flashlight"
        .split(' ').associateBy(Fold::ofNormalized)

    /** The start is what the recogniser hears worst ("trenporizador"), and no other word ends like this one. */
    private val TIMER = Regex("^t\\w{0,4}porizador(?=(es)?$)")
    private val LONG_WORD = Regex("\\p{L}{8,}")

    /** "Pon un tremporizador": a word with one letter wrong, too many or missing becomes the one it was. */
    fun mend(text: String): String = LONG_WORD.replace(text) { found ->
        val heard = Fold.key(found.value)
        val meant = if (heard in WORDS) null else WORDS[heard.replace(TIMER, "temporizador")] ?: WORDS.entries.firstOrNull { oneApart(heard, it.key) }?.value
        if (meant == null) found.value else if (found.value[0].isUpperCase()) capital(meant) else meant
    }

    /**
     * "That a timer for ten minutes": the recognisers often miss the first sound of "set" and "pon". Before a timer, an alarm or a
     * reminder with its time or its task, it can have been nothing else. Only for a command: in a message those words are the message.
     */
    fun mendCommand(text: String): String = mend(text)
        .replace(NOT_YES, "Sí.")
        .replace(NOT_SET) { "Set ${if (it.groupValues[1].startsWith("a", ignoreCase = true)) "an" else "a"} ${it.groupValues[1]} " }
        .replace(NOT_PON) { "Pon ${if (it.groupValues[1].startsWith("a", ignoreCase = true)) "una" else "un"} ${it.groupValues[1]} " }

    /** What the recogniser writes now and then for a short "sí". It is no word. */
    private val NOT_YES = Regex("^sil[.]?$", RegexOption.IGNORE_CASE)
    private val NOT_SET = Regex(
        "^(?:(?:(?:it's|its|it|is|let's|let|that|then|sat|said|say|head|had|did|get|got|sit|sent|set) ){1,3}an?|setter|set her) (timer|alarm|reminder) (?=for |to |at )",
        RegexOption.IGNORE_CASE,
    )
    private val NOT_PON = Regex("^(?:fue|con|por|pues|son|bon|un|una) una? (temporizador|alarma|recordatorio) (?=de |para |a las? )", RegexOption.IGNORE_CASE)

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
        val sentence = capital(text)
        return if (lang == Lang.ES && sentence.endsWith('?') && '¿' !in sentence) "¿$sentence" else sentence
    }
}
