package io.github.sodafmr.cardo.voice.engine

import java.math.BigDecimal

/** Spanish numbers agree with what they count: "un euro", "una libra", "el número uno". */
internal enum class Gender { NONE, MASCULINE, FEMININE }

/** Numbers written as words. Android has this in ICU, but not in its public API. */
internal class NumberWords(private val spanish: Boolean) {
    fun cardinal(n: Long, gender: Gender = Gender.NONE): String {
        require(n in 0 until LIMIT) { "Out of range" }
        return if (spanish) spanish(n, gender) else english(n)
    }

    /** "three point one four", "tres coma catorce". */
    fun decimal(value: BigDecimal): String {
        val whole = cardinal(value.toLong())
        val digits = value.toPlainString().substringAfter('.', "")
        if (digits.isEmpty()) return whole
        if (!spanish) return "$whole point " + digits.map { english(it.digitToInt().toLong()) }.joinToString(" ")
        val zeros = digits.takeWhile { it == '0' }.map { "cero" }
        val rest = digits.trimStart('0').takeIf { it.isNotEmpty() }?.let { spanish(it.take(6).toLong(), Gender.NONE) }
        return "$whole coma " + (zeros + listOfNotNull(rest)).joinToString(" ")
    }

    /** English only: "twenty-second". */
    fun ordinal(n: Long): String {
        val words = english(n)
        val last = words.substringAfterLast(' ').substringAfterLast('-')
        return words.removeSuffix(last) + (IRREGULAR[last] ?: if (last.endsWith("y")) last.dropLast(1) + "ieth" else last + "th")
    }

    /** English only: "twenty twenty-six", "nineteen oh five". */
    fun year(n: Long): String {
        val low = n % 100
        return when {
            n in 2000..2009 -> english(n)
            low == 0L -> english(n / 100) + " hundred"
            low < 10 -> "${english(n / 100)} oh ${english(low)}"
            else -> "${english(n / 100)} ${english(low)}"
        }
    }

    private fun english(n: Long): String = when {
        n < 20 -> EN[n.toInt()]
        n < 100 -> EN_TENS[(n / 10).toInt()] + if (n % 10 > 0) "-" + EN[(n % 10).toInt()] else ""
        n < 1000 -> EN[(n / 100).toInt()] + " hundred" + rest(n % 100) { english(it) }
        n < 1_000_000 -> english(n / 1000) + " thousand" + rest(n % 1000) { english(it) }
        n < 1_000_000_000 -> english(n / 1_000_000) + " million" + rest(n % 1_000_000) { english(it) }
        else -> english(n / 1_000_000_000) + " billion" + rest(n % 1_000_000_000) { english(it) }
    }

    private fun spanish(n: Long, gender: Gender): String = when {
        n % 10 == 1L && n < 100 && n != 11L -> {
            val head = if (n == 1L) "" else if (n == 21L) "veinti" else ES_TENS[(n / 10).toInt()] + " y "
            head + when (gender) {
                Gender.NONE -> "uno"
                Gender.MASCULINE -> if (n == 21L) "ún" else "un"
                Gender.FEMININE -> "una"
            }
        }
        n < 30 -> ES[n.toInt()]
        n < 100 -> ES_TENS[(n / 10).toInt()] + if (n % 10 > 0) " y " + ES[(n % 10).toInt()] else ""
        n == 100L -> "cien"
        n < 1000 -> ES_HUNDREDS[(n / 100).toInt()].let { if (gender == Gender.FEMININE && n >= 200) it.dropLast(2) + "as" else it } +
            rest(n % 100) { spanish(it, gender) }
        n < 2000 -> "mil" + rest(n % 1000) { spanish(it, gender) }
        n < 1_000_000 -> spanish(n / 1000, if (gender == Gender.NONE) Gender.MASCULINE else gender) + " mil" +
            rest(n % 1000) { spanish(it, gender) }
        n < 2_000_000 -> "un millón" + rest(n % 1_000_000) { spanish(it, gender) }
        else -> spanish(n / 1_000_000, Gender.MASCULINE) + " millones" + rest(n % 1_000_000) { spanish(it, gender) }
    }

    private fun rest(n: Long, words: (Long) -> String) = if (n > 0) " " + words(n) else ""

    companion object {
        const val LIMIT = 1_000_000_000_000L
        private val EN = (
            "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen " +
                "eighteen nineteen"
            ).split(' ')
        private val EN_TENS = "- - twenty thirty forty fifty sixty seventy eighty ninety".split(' ')
        private val IRREGULAR = mapOf(
            "one" to "first", "two" to "second", "three" to "third", "five" to "fifth", "eight" to "eighth", "nine" to "ninth",
            "twelve" to "twelfth",
        )
        private val ES = (
            "cero uno dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciséis diecisiete " +
                "dieciocho diecinueve veinte veintiuno veintidós veintitrés veinticuatro veinticinco veintiséis veintisiete " +
                "veintiocho veintinueve"
            ).split(' ')
        private val ES_TENS = "- - veinte treinta cuarenta cincuenta sesenta setenta ochenta noventa".split(' ')
        private val ES_HUNDREDS =
            "- ciento doscientos trescientos cuatrocientos quinientos seiscientos setecientos ochocientos novecientos".split(' ')
    }
}
