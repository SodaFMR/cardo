package io.github.sodafmr.cardo.brain.respond

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.text.Fold
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Language-aware formatting of times, durations, numbers, lists, days and phone digits, plus speech clean-up. */
object Formats {
    private fun t(key: String, lang: Lang, vararg args: String) = Phrasebook.get(key, lang, *args)

    // ---- times ---------------------------------------------------------------------------------------------------

    /** EN `7:30 AM` (12 h); ES `7:30` / `19:30` (24 h, no leading zero). */
    fun time(time: LocalTime, lang: Lang): String {
        val minute = time.minute.toString().padStart(2, '0') // not String.format, which uses the phone's own digits
        if (lang == Lang.ES) return "${time.hour}:$minute"
        val hour = if (time.hour % 12 == 0) 12 else time.hour % 12
        return "$hour:$minute$NBSP${if (time.hour < 12) "AM" else "PM"}"
    }

    /** The times that [time] wrote in [text], as a phone with the 24-hour clock shows them. The voice keeps saying "5 PM". */
    fun on24Hours(text: String): String = TWELVE_HOURS.replace(text) {
        val (hour, minute, half) = it.destructured
        (hour.toInt() % 12 + if (half == "PM") 12 else 0).toString().padStart(2, '0') + ":" + minute
    }

    /** The other way round for Spanish, which [time] writes with 24 hours: "a las 13:05." is "a la 1:05 p. m.". What stands in quotes is not Cardo's. */
    fun on12Hours(text: String): String = SPANISH_HOURS.replace(text) {
        val (article, time, minute) = it.destructured
        if (time.isEmpty()) return@replace it.value
        val hour = (time.toInt() + 11) % 12 + 1
        val start = if (article.isEmpty()) "" else article + (if (hour == 1) "a " else "as ")
        "$start$hour:$minute$NBSP${if (time.toInt() < 12) "a" else "p"}.${NBSP}m."
    }

    /** Keeps "5:00 PM" on one line, and tells Cardo's own times from those in a message. */
    private const val NBSP = '\u00A0'
    private val TWELVE_HOURS = Regex("(\\d{1,2}):(\\d{2})$NBSP(AM|PM)")
    private val SPANISH_HOURS = Regex("“[^”]*”|(?:\\b([Ll])as? |^)(\\d{1,2}):(\\d{2})\\b\\.?")

    /** "at 7:30 AM" / "a las 7:30" ("a la 1:05"). */
    fun atTime(time: LocalTime, lang: Lang): String = t(if (time.hour == 1) "time.at.one" else "time.at", lang, time(time, lang))

    /** Like [atTime] but with "for" in English: "for 7:30 AM" / "a las 7:30". */
    fun forTime(time: LocalTime, lang: Lang): String = t(if (time.hour == 1) "time.for.one" else "time.for", lang, time(time, lang))

    /** "7:30 AM" / "de las 7:30", to say which alarm. */
    fun ofTime(time: LocalTime, lang: Lang): String = t(if (time.hour == 1) "time.of.one" else "time.of", lang, time(time, lang))

    /** "7:30 AM" / "las 7:30". */
    fun theTime(time: LocalTime, lang: Lang): String = t(if (time.hour == 1) "time.the.one" else "time.the", lang, time(time, lang))

    // ---- durations and numbers -----------------------------------------------------------------------------------

    /** "5 minutes", "1 hour 30 minutes" / "1 hora y 30 minutos"; seconds only when non-zero. */
    fun duration(duration: Duration, lang: Lang): String {
        val total = duration.seconds.coerceAtLeast(0)
        val parts = mutableListOf<String>()
        fun add(n: Long, unit: String) {
            if (n > 0) parts += "$n ${t(if (n == 1L) "unit.$unit.one" else "unit.$unit.other", lang)}"
        }
        add(total / 3600, "hour")
        add(total % 3600 / 60, "minute")
        add(total % 60, "second")
        if (parts.isEmpty()) return "0 ${t("unit.second.other", lang)}"
        return if (lang == Lang.EN) parts.joinToString(" ") else list(parts, lang)
    }

    /** Up to four decimals, trailing zeros trimmed, no grouping, decimal comma in Spanish. */
    fun number(value: Double, lang: Lang): String {
        if (!value.isFinite()) return value.toString()
        val exact = BigDecimal.valueOf(value)
        // A small length in kilometers is not zero, but the leftovers of a subtraction are.
        val rounded = if (abs(value) in 1e-9..5e-5) exact.round(MathContext(2)) else exact.setScale(4, RoundingMode.HALF_UP)
        val plain = rounded.stripTrailingZeros().toPlainString()
        return if (lang == Lang.ES) plain.replace('.', ',') else plain
    }

    /** [value] to two decimals, or to two significant digits below one: enough to listen to. */
    fun rounded(value: Double): Double {
        if (!value.isFinite()) return value
        val exact = BigDecimal.valueOf(value)
        return (if (abs(value) >= 1) exact.setScale(2, RoundingMode.HALF_UP) else exact.round(MathContext(2))).toDouble()
    }

    /** [rounded], with thousands separators from five digits on: "17,098.2" / "17.098,2". */
    fun amount(value: Double, lang: Lang): String {
        val plain = number(rounded(value), lang)
        val whole = plain.removePrefix("-").takeWhile { it.isDigit() }
        if (whole.length < 5) return plain
        val separator = if (lang == Lang.EN) "," else "."
        return plain.replaceFirst(whole, whole.reversed().chunked(3).joinToString(separator).reversed())
    }

    /** [amount], with millions as a word: "47.4 million" / "47,4 millones de". */
    fun big(value: Double, lang: Lang): String {
        if (abs(value) < 1e6) return amount(value, lang)
        val short = BigDecimal.valueOf(value).round(MathContext(3)).toDouble()
        return t(if (abs(value) < 1e9) "number.million" else "number.billion", lang, amount(short / 1e6, lang), amount(short / 1e9, lang))
    }

    // ---- lists ---------------------------------------------------------------------------------------------------

    /** "Ana, Luis and Marta" / "Ana, Luis y Marta" (Spanish "e" before i-/hi- words). */
    fun list(items: List<String>, lang: Lang): String = join(items, lang, "list.and", "list.and.alt", Regex("^h?i(?![aeou])"))

    /** "Ana, Luis or Marta" / "Ana, Luis o Marta" (Spanish "u" before o-/ho- words). */
    fun listOr(items: List<String>, lang: Lang): String = join(items, lang, "list.or", "list.or.alt", Regex("^h?o"))

    private fun join(items: List<String>, lang: Lang, word: String, altWord: String, altBefore: Regex): String {
        if (items.size <= 1) return items.firstOrNull().orEmpty()
        val last = items.last()
        val connector = t(if (lang == Lang.ES && altBefore.containsMatchIn(Fold.key(last))) altWord else word, lang)
        return items.dropLast(1).joinToString(", ") + " $connector $last"
    }

    // ---- days and dates ------------------------------------------------------------------------------------------

    private fun weekday(date: LocalDate, lang: Lang) = t("weekday.${date.dayOfWeek.name}", lang)

    /** "November 4" / "4 de noviembre"; the year is added when it is not [today]'s year. */
    fun shortDate(date: LocalDate, today: LocalDate, lang: Lang): String {
        val month = t("month.${date.monthValue}", lang)
        return if (date.year == today.year) {
            t("date.short", lang, month, date.dayOfMonth.toString())
        } else {
            t("date.short.year", lang, month, date.dayOfMonth.toString(), date.year.toString())
        }
    }

    /** "November 7, 1867" / "7 de noviembre de 1867". */
    fun longDate(date: LocalDate, lang: Lang): String = t("date.short.year", lang, t("month.${date.monthValue}", lang), date.dayOfMonth.toString(), date.year.toString())

    /** "Wednesday, November 4" / "miércoles, 4 de noviembre". */
    fun fullDate(date: LocalDate, today: LocalDate, lang: Lang): String = t("date.full", lang, weekday(date, lang), shortDate(date, today, lang))

    /**
     * A day relative to [today]: today/tomorrow/yesterday, a weekday within the next six days, "last Monday" within
     * the past six, else the date. With [on], English weekdays and dates get "on" ("on Friday").
     */
    fun day(date: LocalDate, today: LocalDate, lang: Lang, on: Boolean = false): String {
        fun withOn(text: String) = if (on) t("day.on", lang, text) else text
        return when (ChronoUnit.DAYS.between(today, date)) {
            0L -> t("day.today", lang)
            1L -> t("day.tomorrow", lang)
            -1L -> t("day.yesterday", lang)
            in 2L..6L -> withOn(t("day.weekday", lang, weekday(date, lang)))
            in -6L..-2L -> t("day.last", lang, weekday(date, lang))
            else -> withOn(t("day.date", lang, shortDate(date, today, lang)))
        }
    }

    /** "tomorrow at 9:00 AM" / "mañana a las 9:00". */
    fun whenText(at: LocalDateTime, today: LocalDate, lang: Lang, on: Boolean = false): String = day(at.toLocalDate(), today, lang, on) + " " + atTime(at.toLocalTime(), lang)

    private val weekdaySet = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    private val weekendSet = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

    /** "every day", "on weekdays", "every Monday and Wednesday"; null for a one-off. */
    fun recurrence(repeat: Recurrence, lang: Lang): String? {
        val days = repeat.days
        return when {
            days.isEmpty() -> null
            days.size == 7 -> t("repeat.daily", lang)
            days == weekdaySet -> t("repeat.weekdays", lang)
            days == weekendSet -> t("repeat.weekends", lang)
            else -> t("repeat.days", lang, list(days.sorted().map { t("weekdays.${it.name}", lang) }, lang))
        }
    }

    /** "for 7:00 AM every day" / "para mañana a las 7:00": when an alarm or reminder will go off. */
    fun scheduleFor(time: LocalTime, date: LocalDate?, repeat: Recurrence, today: LocalDate, lang: Lang): String {
        val rep = recurrence(repeat, lang)
        return when {
            rep != null -> forTime(time, lang) + " " + rep
            date != null -> t("for.when", lang, whenText(date.atTime(time), today, lang))
            else -> forTime(time, lang)
        }
    }

    // ---- phone digits --------------------------------------------------------------------------------------------

    /**
     * Digits in groups of three ("612 345 678", "+34 612 345 678"). When [spoken], every digit is its own word and
     * groups are separated by commas so the voice reads them one by one ("6 1 2, 3 4 5, 6 7 8"; "+" is "plus").
     */
    fun digits(digits: String, spoken: Boolean, lang: Lang): String {
        val plus = digits.trimStart().startsWith("+")
        val only = digits.filter { it.isDigit() }
        if (only.isEmpty()) return digits
        val groups = mutableListOf<String>()
        var rest = only
        if (plus && only.length > 9) {
            groups += only.take(only.length - 9)
            rest = only.drop(only.length - 9)
        }
        if (rest.length <= 4) {
            groups += rest
        } else {
            val chunks = rest.chunked(3).toMutableList()
            if (chunks.size > 1 && chunks.last().length == 1) chunks[chunks.size - 2] += chunks.removeAt(chunks.size - 1)
            groups += chunks
        }
        if (!spoken) return (if (plus) "+" else "") + groups.joinToString(" ")
        val words = groups.map { g -> g.toList().joinToString(" ") }.toMutableList()
        if (plus) words[0] = t("speak.plus", lang) + " " + words[0]
        return words.joinToString(", ")
    }

    /** "ana at example dot com" / "ana arroba example punto com". */
    fun speakEmail(address: String, lang: Lang): String =
        listOf("@" to "speak.at", "." to "speak.dot", "-" to "speak.dash", "_" to "speak.underscore").fold(address) { text, (symbol, key) -> text.replace(symbol, " ${t(key, lang)} ") }

    // ---- speech --------------------------------------------------------------------------------------------------

    private val ONE_DEGREE = Regex("(?<![\\d.,])1\\s*°")
    private val NEGATIVE = Regex("(?<![\\p{L}\\p{Nd}])[-−](?=\\d)")
    private val allowedPunctuation = ".,;:!?¿¡'’-"

    /**
     * Turns display text into something a voice can read: "%" and "°" become words, "&" and "+" too, and every
     * other symbol, markdown character, quote, bracket and emoji is dropped. The inverted ¿ and ¡ go as well.
     */
    fun speakable(text: String, lang: Lang): String {
        val words =
            Normalizer.normalize(text, Normalizer.Form.NFC)
                .replace(Regex("\\s*%"), " " + t("speak.percent", lang))
                .replace(ONE_DEGREE, "1 " + t("speak.degree", lang))
                .replace(Regex("\\s*°"), " " + t("speak.degrees", lang))
                .replace(NEGATIVE, t("speak.minus", lang) + " ")
                .replace("&", " " + t("speak.and", lang) + " ")
                .replace("+", " " + t("speak.plus", lang) + " ")
                .replace("=", " " + t("speak.equals", lang) + " ")
        val sb = StringBuilder()
        var afterLetterOrMark = false
        var i = 0
        while (i < words.length) {
            val cp = words.codePointAt(i)
            i += Character.charCount(cp)
            val type = Character.getType(cp)
            when {
                // invisible joiners and emoji variation selectors vanish without leaving a gap
                type == Character.FORMAT.toInt() || cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF -> Unit
                Character.isLetterOrDigit(cp) -> { sb.appendCodePoint(cp); afterLetterOrMark = true }
                // an accent stays only on the letter it modifies
                type == Character.NON_SPACING_MARK.toInt() && afterLetterOrMark -> sb.appendCodePoint(cp)
                cp < 0x10000 && cp.toChar() in allowedPunctuation -> { sb.appendCodePoint(cp); afterLetterOrMark = false }
                else -> { sb.append(' '); afterLetterOrMark = false }
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").replace(Regex("\\s+([.,;:!?])"), "$1").trim()
    }

    /** A maths expression as words: `15% of 80`, `10/4`, `2*3+1`, `5-3`. */
    fun speakExpression(expression: String, lang: Lang): String {
        val spelled =
            expression
                .replace("*", " " + t("speak.times", lang) + " ")
                .replace("×", " " + t("speak.times", lang) + " ")
                .replace("/", " " + t("speak.divided", lang) + " ")
                .replace("÷", " " + t("speak.divided", lang) + " ")
                .replace("^", " " + t("speak.power", lang) + " ")
                .replace("-", " " + t("speak.minus", lang) + " ")
                .replace("−", " " + t("speak.minus", lang) + " ")
        return speakable(spelled, lang)
    }
}
