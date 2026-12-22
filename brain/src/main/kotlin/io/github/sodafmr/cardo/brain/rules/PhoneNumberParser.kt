package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang

/**
 * Spoken or written phone number to digits, with an optional leading `+`. The WHOLE input must be
 * a phone expression; otherwise (or with fewer than 3 or more than 15 digits, the E.164 maximum)
 * the result is null. Nothing here throws.
 *
 * Accepted: digit groups with `-`, `.` or spaces ("612-345-678"), a leading `+` or "plus/más"
 * (also "mas"), digit words ("seis uno dos"; EN "oh" is 0), pair words ("treinta y cuatro" is 34,
 * "twenty five" is 25, "doce" is 12), hundreds as three digits ("cien" is 100, "ciento doce" is
 * 112, "seiscientos doce" is 612, "eight hundred" is 800) and, in English, "double"/"triple" before a digit ("double five").
 */
object PhoneNumberParser {
    private const val MIN_DIGITS = 3
    private const val MAX_DIGITS = 15

    private val plusWords = setOf("plus", "mas")
    private val groupedDigits = Regex("\\d[\\d.,]*")

    fun parse(text: String, lang: Lang): String? {
        val tokens = RuleText.tokens(text).map { it.removePrefix("-") }
        if (tokens.isEmpty()) return null
        val table = NumberWords.table(lang)
        val and = if (lang == Lang.EN) "and" else "y"

        /** Value of a single digit word (0..9), or null. "un/una" are articles, not digits. */
        fun digit(token: String): Int? {
            if (lang == Lang.EN && token == "oh") return 0
            val word = table[token] ?: return null
            return if (word.kind == WordKind.UNIT && token != "un" && token != "una") word.value.toInt() else null
        }

        /** A number below 100 spoken as teen / tens (+ unit) / unit starting at [at]: value and tokens used. */
        fun pair(at: Int): Pair<Int, Int>? {
            val word = table[tokens.getOrNull(at) ?: return null] ?: return null
            digit(tokens[at])?.let { return it to 1 }
            if (word.kind == WordKind.TEEN) return word.value.toInt() to 1
            if (word.kind != WordKind.TENS) return null
            val tens = word.value.toInt()
            if (tens % 10 != 0) return tens to 1
            val joined = tokens.getOrNull(at + 1) == and
            val unit = tokens.getOrNull(at + if (joined) 2 else 1)?.let { digit(it) }
            return when {
                unit != null && unit > 0 -> tens + unit to (if (joined) 3 else 2)
                joined -> null // "treinta y" must be followed by a unit
                else -> tens to 1
            }
        }

        val digits = StringBuilder()
        var plus = false
        var i = 0
        if (tokens[0] in plusWords || tokens[0] == "+") {
            plus = true
            i = 1
        } else if (tokens[0].startsWith("+")) {
            plus = true
        }

        while (i < tokens.size) {
            var t = tokens[i]
            if (i == 0 && plus) t = t.removePrefix("+")
            val word = table[t]
            val dig = digit(t)
            when {
                groupedDigits.matches(t) -> {
                    digits.append(t.filter { it.isDigit() })
                    i++
                }
                lang == Lang.EN && (t == "double" || t == "triple") -> {
                    val repeated = tokens.getOrNull(i + 1)?.let { n -> digit(n) ?: n.singleOrNull()?.takeIf { it.isDigit() }?.digitToInt() }
                        ?: return null
                    digits.append(repeated.toString().repeat(if (t == "double") 2 else 3))
                    i += 2
                }
                lang == Lang.EN && (dig != null && dig > 0 || t == "a" || t == "an") && tokens.getOrNull(i + 1) == "hundred" -> {
                    digits.append(if (dig == null) "1" else dig.toString()).append("00")
                    i += 2
                }
                dig != null -> {
                    digits.append(dig)
                    i++
                }
                word != null && word.kind == WordKind.HUNDREDS -> {
                    // "cien" stands alone; every other hundred takes in the number below 100 that follows it.
                    val extra = if (t == "cien") null else pair(i + 1)?.takeIf { it.first > 0 }
                    digits.append(word.value + (extra?.first ?: 0))
                    i += 1 + (extra?.second ?: 0)
                }
                word != null && (word.kind == WordKind.TEEN || word.kind == WordKind.TENS) -> {
                    val (value, used) = pair(i) ?: return null
                    digits.append(value)
                    i += used
                }
                else -> return null
            }
        }
        if (digits.length < MIN_DIGITS || digits.length > MAX_DIGITS) return null
        return if (plus) "+$digits" else digits.toString()
    }
}
