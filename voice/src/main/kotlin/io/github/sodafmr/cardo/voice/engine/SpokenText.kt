package io.github.sodafmr.cardo.voice.engine

import io.github.sodafmr.cardo.voice.VoiceLanguage
import java.math.BigDecimal

/** Writes figures, hours, money and units as words and removes what has no sound. The voice models learned to read words. */
internal class SpokenText(language: VoiceLanguage) {
    private val spanish = language == VoiceLanguage.ES
    private val words = NumberWords(spanish)
    private val units = if (spanish) UNITS_ES else UNITS_EN
    private val amount = Regex(
        "(?<![\\p{L}\\p{N}])(?:([€$£]) ?)?(${if (spanish) NUMBER_ES else NUMBER_EN})" +
            "(?: ?(${(units.keys + if (spanish) emptySet() else ORDINALS).joinToString("|") { Regex.escape(it) }})(?![\\p{L}\\p{N}]))?",
    )

    fun of(text: String): String {
        var s = SILENT.replace(text, " ").replace("…", "...")
        if (spanish) s = SpanishReading.of(s)
        s = DASH.replace(s, ", ")
        s = MINUS.replace(s, if (spanish) "menos " else "minus ")
        s = CODE.replace(s) { digits(it.value) }
        if (spanish) s = CLOCK.replace(s) { clock(it.groupValues[1], it.groupValues[2], it.groupValues[3].toInt(), it.groupValues[4].toInt()) }
        s = HOUR.replace(s) { hour(it.groupValues[1].toLong(), it.groupValues[2].toLong()) }
        val written = s
        s = amount.replace(s) { m ->
            val (sign, number, unit) = m.destructured
            say(value(number), number, sign.ifEmpty { unit }, written.substring(m.range.last + 1))
        }
        s = s.replace("&", if (spanish) " y " else " and ")
        return s.replace(Regex("\\s+([,.;:!?])"), "$1").replace(Regex("[ \\t]+"), " ").trim()
    }

    private fun value(number: String) =
        BigDecimal(if (spanish) number.replace(".", "").replace(',', '.') else number.replace(",", ""))

    private fun say(value: BigDecimal, written: String, unit: String, rest: String): String {
        if (value >= NumberWords.LIMIT.toBigDecimal()) return digits(written)
        val whole = value.toLong()
        val cents = ((value - whole.toBigDecimal()) * 100.toBigDecimal()).toLong()
        // "un euro", "un euro con cincuenta" but "uno coma cinco kilos".
        val single = if (unit in MONEY) whole == 1L else value.compareTo(BigDecimal.ONE) == 0
        val name = units[unit]?.let { if (single) it.first else it.second }
        val next = NEXT_WORD.find(rest)?.value?.trim()?.lowercase().orEmpty()
        return when {
            unit in ORDINALS -> words.ordinal(whole)
            unit in MONEY && cents > 0 -> "${count(whole, unit)} $name ${if (spanish) "con " else ""}${words.cardinal(cents)}"
            value.scale() > 0 -> listOfNotNull(words.decimal(value), name).joinToString(" ")
            name != null -> "${count(whole, unit)} $name"
            !spanish -> if (written.length == 4 && whole in YEARS) words.year(whole) else words.cardinal(whole)
            next.isEmpty() || next in SMALL_WORDS -> words.cardinal(whole)
            else -> words.cardinal(whole, if (next.endsWith("a") || next.endsWith("as")) Gender.FEMININE else Gender.MASCULINE)
        }
    }

    private fun count(n: Long, unit: String) = words.cardinal(n, if (unit == "£") Gender.FEMININE else Gender.MASCULINE)

    /** "Son las 17:30" is "son las cinco y media de la tarde". From 1:00 to 12:59 the half of the day is not said: in a message it can be the other one. */
    private fun clock(verb: String, article: String, hour: Int, minute: Int): String {
        val before = minute > 30 && minute % 5 == 0
        val named = if (before) hour + 1 else hour
        val number = (named + 11) % 12 + 1
        val start = when {
            verb.isEmpty() -> article.take(2) + if (number == 1) "" else "s"
            number == 1 -> if (verb[0].isUpperCase()) "Es la" else "es la"
            else -> if (verb[0].isUpperCase()) "Son las" else "son las"
        }
        val minutes = when (minute) {
            0 -> ""
            15 -> " y cuarto"
            30 -> " y media"
            45 -> " menos cuarto"
            else -> if (before) " menos ${words.cardinal(60L - minute)}" else " y ${words.cardinal(minute.toLong())}"
        }
        val part = if (hour in 1..12) "" else if (named in 13..20) " de la tarde" else " de la noche"
        return "$start ${words.cardinal(number.toLong(), Gender.FEMININE)}$minutes$part"
    }

    private fun hour(hour: Long, minute: Long): String {
        val zero = if (minute !in 1..9) "" else if (spanish) "cero " else "oh "
        return words.cardinal(hour, Gender.FEMININE) + if (minute == 0L) "" else " $zero${words.cardinal(minute)}"
    }

    /** Telephone numbers and codes, in groups of three. */
    private fun digits(code: String): String {
        val plus = if (!code.startsWith("+")) "" else if (spanish) "más " else "plus "
        return plus + code.filter { it in '0'..'9' }.chunked(3)
            .joinToString(", ") { group -> group.map { words.cardinal(it.digitToInt().toLong()) }.joinToString(" ") }
    }

    private companion object {
        const val NUMBER_ES = "[0-9]{1,3}(?:\\.[0-9]{3})+(?:,[0-9]+)?|[0-9]+(?:,[0-9]+)?"
        const val NUMBER_EN = "[0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]+)?|[0-9]+(?:\\.[0-9]+)?"

        /** Quotes, brackets, list marks, joiners and pictures. */
        val SILENT = Regex("[\"«»“”()\\[\\]{}*_#`~|<>\\uFE0F\\u200D[\\p{So}&&[^°]]]")
        val DASH = Regex("\\s*[—–]\\s*|\\s+-\\s+")
        val MINUS = Regex("(?<![\\p{L}\\p{N}])[-−](?=[0-9])")
        val HOUR = Regex("(?<![[0-9]:.,])([01]?[0-9]|2[0-3]):([0-5][0-9])(?!:?[0-9])")
        val CLOCK = Regex(
            "\\b(?:(son|es) )?(las?) ([01]?[0-9]|2[0-3]):([0-5][0-9])(?!:?[0-9]| (?:h|horas?|[ap]\\.? ?m|de la|del)\\b)", RegexOption.IGNORE_CASE,
        )
        val CODE = Regex("(?<![[0-9].,])(?:\\+[0-9][[0-9] ]{6,}[0-9]|0[0-9]{2,}|[0-9]{7,}|[0-9]{3}(?: [0-9]{2,3}){2,3})(?![[0-9].,:]*[0-9])")
        val NEXT_WORD = Regex("^ \\p{L}+")
        val YEARS = 1100L..2099L
        val SMALL_WORDS = setOf("a", "al", "de", "del", "y", "o", "e", "u", "en", "por", "con", "para", "más", "menos", "es", "son")
        val MONEY = setOf("€", "$", "£")
        val ORDINALS = setOf("st", "nd", "rd", "th")

        /** One and many. The longer names go first, because the first one that fits wins. */
        val UNITS_ES = mapOf(
            "€" to ("euro" to "euros"), "$" to ("dólar" to "dólares"), "£" to ("libra" to "libras"), "%" to ("por ciento" to "por ciento"),
            "°C" to ("grado" to "grados"), "ºC" to ("grado" to "grados"), "°" to ("grado" to "grados"), "º" to ("grado" to "grados"),
            "km/h" to ("kilómetro por hora" to "kilómetros por hora"), "km" to ("kilómetro" to "kilómetros"),
            "mm" to ("milímetro" to "milímetros"), "min" to ("minuto" to "minutos"), "m" to ("metro" to "metros"),
            "kg" to ("kilo" to "kilos"),
        )
        val UNITS_EN = mapOf(
            "€" to ("euro" to "euros"), "$" to ("dollar" to "dollars"), "£" to ("pound" to "pounds"), "%" to ("percent" to "percent"),
            "°C" to ("degree" to "degrees"), "°F" to ("degree" to "degrees"), "°" to ("degree" to "degrees"),
            "km/h" to ("kilometer per hour" to "kilometers per hour"), "km" to ("kilometer" to "kilometers"),
            "mph" to ("mile per hour" to "miles per hour"), "mm" to ("millimeter" to "millimeters"),
            "min" to ("minute" to "minutes"), "mi" to ("mile" to "miles"), "m" to ("meter" to "meters"), "kg" to ("kilo" to "kilos"),
        )
    }
}
