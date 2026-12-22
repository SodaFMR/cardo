package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.Recurrence
import java.time.Clock
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.MonthDay
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * Bilingual (EN/ES) date, time and recurrence parsing. The WHOLE input must be a date/time
 * expression (plus the fillers at/on/for/the, a las/a la/el/la/las/para/de/del/por); any other word makes
 * the result null. Input goes through [TextNormalizer][io.github.sodafmr.cardo.brain.text.TextNormalizer]
 * and is matched accent-insensitively. Nothing here throws. "Now" is `LocalDateTime.now(clock)`.
 *
 * Rules (the numbers below are for the fixture clock `2026-11-04T10:15`, a Wednesday):
 *  - **Missing date.** A time with no date and no recurrence gets the next future occurrence: today if
 *    it is still ahead, otherwise tomorrow ("a las 10" -> today 22:00). With a recurrence `date` stays null.
 *  - **12-hour ambiguity.** An hour 1-12 with no am/pm and no day-part (also "10:30", "half past seven",
 *    "a las siete y media") is the earliest future of h:mm and (h+12):mm; for 12 the candidates are 12:mm
 *    and 00:mm. That "next future occurrence" rule also covers an explicit date of today. On any other
 *    explicit date, and with a recurrence, there is no "now" to beat and the [TimeContext] decides:
 *    ALARM reads it as am (12 is noon): "tomorrow at 3" -> 03:00, "every weekday at 6:45" -> 06:45.
 *    REMINDER, EVENT and QUERY read 7-11 as am, 12 as noon and 1-6 as pm: "tomorrow at 3" -> 15:00,
 *    "tomorrow at 9" -> 09:00. See `contextReading`.
 *    A leading zero ("07:30") or an hour of 0 or 13+ is 24-hour and never ambiguous.
 *  - **Day-parts.** "7 pm", "7 de la tarde", "7 in the evening" -> 19:00; "de la manana"/"am" -> morning.
 *    A day-part alone uses the defaults: morning 09:00, afternoon 16:00, evening 19:00, tonight/night
 *    21:00, noon 12:00. "12 de la noche" and "12 am" are 00:00. "midnight/medianoche" is 00:00 of the NEXT
 *    day after the reference date (today, or the stated date: "tomorrow at midnight" is the day after).
 *  - **Dates.** A bare weekday, "next <weekday>", "el proximo lunes" and "el lunes que viene" are the next
 *    occurrence strictly after today; "this friday"/"este viernes" counts today. A month-day already past
 *    rolls to next year, "the 12th"/"el dia 12" is this month if still ahead (today counts) else next month
 *    (months without that day are skipped). A date alone leaves `time` null.
 *  - **Named days.** "christmas", "nochevieja" and the other fixed dates of the year count as that date.
 *  - **"manana"** is tomorrow, except after "por la"/"de la"/"en la"/"esta" where it is the morning.
 *  - **Relative.** "in/dentro de/en <duration>" is now + duration with `relative = true`, date and time filled.
 *    It cannot be combined with anything else.
 *  - **Recurrence.** Daily phrases are all 7 days, weekdays / entre semana / "de lunes a viernes" are
 *    MON-FRI, weekends SAT-SUN, "every monday" / "todos los lunes" / "los lunes" / "mondays" that day;
 *    weekday lists and ranges combine ("lunes y miercoles", "monday to friday"). "every morning" is daily
 *    plus the morning default.
 *
 * [TimeContext] only matters for the 12-hour ambiguity above; every other rule is context independent.
 */
class DateTimeParser(private val clock: Clock) {
    fun parse(text: String, lang: Lang, context: TimeContext): DateTimeValue? =
        guarded { Scan(RuleText.tokens(text), lang, context, LocalDateTime.now(clock)).run() }

    /**
     * Ranges for calendar queries: today/hoy, tomorrow/manana, "this week" (today..Sunday), "this weekend"
     * (upcoming Sat..Sun, today..Sun on a weekend), "next week" (next Mon..Sun), and a single weekday or date
     * as a one-day range. Anything else is null.
     */
    fun parseRange(text: String, lang: Lang): DateRange? = guarded {
        val today = LocalDate.now(clock)
        val tokens = RuleText.tokens(text).dropWhile { it in RANGE_FILLERS }
        val sunday = today.plusDays((7 - today.dayOfWeek.value).toLong())
        when {
            tokens.isEmpty() -> null
            tokens in RANGE_WORDS.getValue(lang).thisWeek -> DateRange(today, sunday)
            tokens in RANGE_WORDS.getValue(lang).nextWeek -> DateRange(sunday.plusDays(1), sunday.plusDays(7))
            tokens in RANGE_WORDS.getValue(lang).thisWeekend -> {
                val saturday = sunday.minusDays(1)
                DateRange(if (today.isAfter(saturday)) today else saturday, sunday)
            }
            else -> parse(text, lang, TimeContext.QUERY)
                ?.takeIf { it.date != null && it.time == null && it.repeat.days.isEmpty() && !it.relative }
                ?.let { DateRange(it.date!!, it.date) }
        }
    }

    /** Every parser entry point swallows runtime failures (overflow, invalid dates) as "not a date/time". */
    private inline fun <T> guarded(block: () -> T?): T? = try {
        block()
    } catch (_: RuntimeException) {
        null
    }

    private class RangeWords(val thisWeek: Set<List<String>>, val nextWeek: Set<List<String>>, val thisWeekend: Set<List<String>>)

    private companion object {
        val RANGE_FILLERS = setOf("at", "on", "for", "the", "a", "las", "la", "el", "para", "de", "del", "por")
        val RANGE_WORDS = mapOf(
            Lang.EN to RangeWords(
                thisWeek = setOf(listOf("this", "week")),
                nextWeek = setOf(listOf("next", "week")),
                thisWeekend = setOf(listOf("this", "weekend"), listOf("weekend")),
            ),
            Lang.ES to RangeWords(
                thisWeek = setOf(listOf("esta", "semana")),
                nextWeek = setOf(
                    listOf("semana", "que", "viene"), listOf("proxima", "semana"), listOf("semana", "proxima"),
                ),
                thisWeekend = setOf(
                    listOf("este", "fin", "de", "semana"), listOf("fin", "de", "semana"),
                    listOf("este", "finde"), listOf("finde"),
                ),
            ),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Vocabulary
// ---------------------------------------------------------------------------------------------

private enum class Part(val default: LocalTime?) {
    AM(null),
    PM(null),
    MORNING(LocalTime.of(9, 0)),
    AFTERNOON(LocalTime.of(16, 0)),
    EVENING(LocalTime.of(19, 0)),
    NIGHT(LocalTime.of(21, 0)),
    DAWN(null),
    ;

    /** The 24-hour value of the 12-hour clock hour [h] (1..12) under this day-part. */
    fun hour24(h: Int): Int = when (this) {
        AM, MORNING, DAWN -> if (h == 12) 0 else h
        PM, AFTERNOON, EVENING -> if (h == 12) 12 else h + 12
        NIGHT -> when (h) {
            12 -> 0
            in 6..11 -> h + 12
            else -> h
        }
    }
}

private class Recur(val days: Set<DayOfWeek>, val part: Part? = null)

private val ALL_DAYS: Set<DayOfWeek> = DayOfWeek.entries.toSet()
private val WORKDAYS: Set<DayOfWeek> = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
private val WEEKEND: Set<DayOfWeek> = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

private class Words(
    val weekdays: Map<String, DayOfWeek>,
    val pluralWeekdays: Set<String>,
    val months: Map<String, Int>,
    val today: String,
    val tomorrow: String,
    val dayAfterTomorrow: List<String>,
    val article: String,
    val dayWord: String?,
    val ofWord: String,
    val namedDays: List<Pair<List<String>, MonthDay>>,
    val noon: List<List<String>>,
    val midnight: List<List<String>>,
    val fillers: List<List<String>>,
    val partPrefixes: List<List<String>>,
    val partWords: Map<String, Part>,
    val partNeedsPrefix: Set<String>,
    val recurrences: List<Pair<List<String>, Recur>>,
    val markers: List<List<String>>,
    val nextWords: Set<String>,
    val thisWords: Set<String>,
    val trailingNext: List<List<String>>,
    val rangeWords: Set<String>,
    val listJoiners: Set<String>,
    val listArticles: Set<String>,
    val relativePrefixes: List<List<String>>,
    val minuteWords: Set<String>,
    val jointWords: Set<String>,
)

private fun byLengthDesc(phrases: List<List<String>>) = phrases.sortedByDescending { it.size }

/** Longest phrase first, so "every business day" wins over a shorter prefix. */
private fun recurrences(vararg entries: Pair<List<String>, Recur>): List<Pair<List<String>, Recur>> =
    entries.sortedByDescending { it.first.size }

private fun phrase(text: String) = text.split(' ')

/** Longest name first, so "christmas eve" wins over "christmas". */
private fun namedDays(vararg days: Pair<String, MonthDay>): List<Pair<List<String>, MonthDay>> =
    days.flatMap { (names, day) -> names.split(", ").map { phrase(it) to day } }.sortedByDescending { it.first.size }

private val EN_WORDS = run {
    val names = DayOfWeek.entries.associateBy { it.name.lowercase() }
    val plurals = names.mapKeys { it.key + "s" }
    val parts = mapOf("morning" to Part.MORNING, "afternoon" to Part.AFTERNOON, "evening" to Part.EVENING, "night" to Part.NIGHT)
    Words(
        weekdays = names + plurals,
        pluralWeekdays = plurals.keys,
        months = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")
            .withIndex().associate { (n, m) -> m to n + 1 },
        today = "today",
        tomorrow = "tomorrow",
        dayAfterTomorrow = phrase("day after tomorrow"),
        article = "the",
        dayWord = null,
        ofWord = "of",
        namedDays = namedDays(
            "christmas, christmas day, xmas" to MonthDay.of(12, 25),
            "christmas eve" to MonthDay.of(12, 24),
            "new years eve, new year eve" to MonthDay.of(12, 31),
            "new year, new years, new years day, new year day" to MonthDay.of(1, 1),
            "valentines, valentines day, valentine day" to MonthDay.of(2, 14),
            "halloween" to MonthDay.of(10, 31),
        ),
        noon = byLengthDesc(listOf(phrase("noon"), phrase("midday"))),
        midnight = byLengthDesc(listOf(phrase("midnight"))),
        fillers = byLengthDesc(listOf(phrase("at the"), phrase("at"), phrase("on"), phrase("for"), phrase("the"))),
        partPrefixes = byLengthDesc(listOf(phrase("in the"), phrase("this"), phrase("at"), emptyList())),
        partWords = parts + ("tonight" to Part.NIGHT),
        partNeedsPrefix = emptySet(),
        recurrences = recurrences(
            phrase("every day") to Recur(ALL_DAYS),
            phrase("everyday") to Recur(ALL_DAYS),
            phrase("each day") to Recur(ALL_DAYS),
            phrase("daily") to Recur(ALL_DAYS),
            phrase("weekdays") to Recur(WORKDAYS),
            phrase("every weekday") to Recur(WORKDAYS),
            phrase("each weekday") to Recur(WORKDAYS),
            phrase("workdays") to Recur(WORKDAYS),
            phrase("every workday") to Recur(WORKDAYS),
            phrase("business days") to Recur(WORKDAYS),
            phrase("every business day") to Recur(WORKDAYS),
            phrase("weekends") to Recur(WEEKEND),
            phrase("every weekend") to Recur(WEEKEND),
            phrase("each weekend") to Recur(WEEKEND),
            *listOf("every", "each").flatMap { marker ->
                parts.map { (word, part) -> listOf(marker, word) to Recur(ALL_DAYS, part) }
            }.toTypedArray(),
        ),
        markers = byLengthDesc(listOf(phrase("every"), phrase("each"))),
        nextWords = setOf("next"),
        thisWords = setOf("this"),
        trailingNext = emptyList(),
        rangeWords = setOf("to", "through", "thru"),
        listJoiners = setOf("and"),
        listArticles = setOf("the"),
        relativePrefixes = listOf(phrase("in")),
        minuteWords = setOf("minute", "minutes"),
        jointWords = setOf("and"),
    )
}

private val ES_WORDS = run {
    val days = mapOf(
        "lunes" to DayOfWeek.MONDAY, "martes" to DayOfWeek.TUESDAY, "miercoles" to DayOfWeek.WEDNESDAY,
        "jueves" to DayOfWeek.THURSDAY, "viernes" to DayOfWeek.FRIDAY, "sabado" to DayOfWeek.SATURDAY,
        "sabados" to DayOfWeek.SATURDAY, "domingo" to DayOfWeek.SUNDAY, "domingos" to DayOfWeek.SUNDAY,
    )
    val parts = mapOf("manana" to Part.MORNING, "tarde" to Part.AFTERNOON, "noche" to Part.NIGHT, "madrugada" to Part.DAWN)
    val everyPart = listOf("manana" to "mananas", "tarde" to "tardes", "noche" to "noches")
    Words(
        weekdays = days,
        pluralWeekdays = setOf("sabados", "domingos"),
        months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
            .withIndex().associate { (n, m) -> m to n + 1 } + ("setiembre" to 9),
        today = "hoy",
        tomorrow = "manana",
        dayAfterTomorrow = phrase("pasado manana"),
        article = "el",
        dayWord = "dia",
        ofWord = "de",
        namedDays = namedDays(
            "navidad, navidades, dia de navidad" to MonthDay.of(12, 25),
            "nochebuena" to MonthDay.of(12, 24),
            "nochevieja, fin de ano" to MonthDay.of(12, 31),
            "ano nuevo" to MonthDay.of(1, 1),
            "reyes, dia de reyes, reyes magos" to MonthDay.of(1, 6),
            "san valentin" to MonthDay.of(2, 14),
            "san juan" to MonthDay.of(6, 24),
            "halloween" to MonthDay.of(10, 31),
        ),
        noon = byLengthDesc(listOf(phrase("mediodia"), phrase("a mediodia"), phrase("al mediodia"))),
        midnight = byLengthDesc(listOf(phrase("medianoche"), phrase("a medianoche"), phrase("a la medianoche"))),
        fillers = byLengthDesc(
            listOf(phrase("a las"), phrase("a la"), phrase("el"), phrase("la"), phrase("las"), phrase("para"), phrase("de"), phrase("del"), phrase("por")),
        ),
        partPrefixes = byLengthDesc(listOf(phrase("por la"), phrase("de la"), phrase("en la"), phrase("esta"), emptyList())),
        partWords = parts,
        partNeedsPrefix = setOf("manana", "madrugada"),
        recurrences = recurrences(
            phrase("todos los dias") to Recur(ALL_DAYS),
            phrase("cada dia") to Recur(ALL_DAYS),
            phrase("diario") to Recur(ALL_DAYS),
            phrase("diariamente") to Recur(ALL_DAYS),
            phrase("a diario") to Recur(ALL_DAYS),
            phrase("entre semana") to Recur(WORKDAYS),
            phrase("dias laborables") to Recur(WORKDAYS),
            phrase("los dias laborables") to Recur(WORKDAYS),
            phrase("todos los dias laborables") to Recur(WORKDAYS),
            phrase("cada dia laborable") to Recur(WORKDAYS),
            phrase("dias de semana") to Recur(WORKDAYS),
            phrase("los dias de semana") to Recur(WORKDAYS),
            phrase("todos los dias de semana") to Recur(WORKDAYS),
            phrase("fines de semana") to Recur(WEEKEND),
            phrase("los fines de semana") to Recur(WEEKEND),
            phrase("todos los fines de semana") to Recur(WEEKEND),
            phrase("cada fin de semana") to Recur(WEEKEND),
            *everyPart.flatMap { (singular, plural) ->
                listOf(
                    phrase("cada $singular") to Recur(ALL_DAYS, parts.getValue(singular)),
                    phrase("todas las $plural") to Recur(ALL_DAYS, parts.getValue(singular)),
                )
            }.toTypedArray(),
        ),
        markers = byLengthDesc(listOf(phrase("todos los"), phrase("todas las"), phrase("cada"), phrase("los"))),
        nextWords = setOf("proximo", "proxima"),
        thisWords = setOf("este", "esta"),
        trailingNext = listOf(phrase("que viene"), phrase("proximo"), phrase("proxima")),
        rangeWords = setOf("a", "hasta"),
        listJoiners = setOf("y", "e"),
        listArticles = setOf("el", "los"),
        relativePrefixes = byLengthDesc(listOf(phrase("dentro de"), phrase("en"))),
        minuteWords = setOf("minuto", "minutos"),
        jointWords = setOf("y"),
    )
}

private fun wordsFor(lang: Lang) = if (lang == Lang.EN) EN_WORDS else ES_WORDS

private val ENGLISH_ORDINALS: Map<String, Int> = buildMap {
    listOf(
        "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth", "eleventh", "twelfth",
        "thirteenth", "fourteenth", "fifteenth", "sixteenth", "seventeenth", "eighteenth", "nineteenth",
    ).forEachIndexed { n, w -> put(w, n + 1) }
    put("twentieth", 20)
    put("thirtieth", 30)
}
private val ENGLISH_TENS = mapOf("twenty" to 20, "thirty" to 30)
private val ENGLISH_DIGIT_ORDINAL = Regex("(\\d+)(?:st|nd|rd|th)")
private val CLOCK_TOKEN = Regex("(\\d{1,2})(?:[:.](\\d{2})(?::(\\d{2}))?)?(am|pm)?")
private val YEAR_TOKEN = Regex("(?:19|20|21)\\d{2}")

// ---------------------------------------------------------------------------------------------
// Scanner
// ---------------------------------------------------------------------------------------------

/** Raised for input that was recognised but is contradictory (two dates, two times, ...); [DateTimeParser] maps it to null. */
private class Conflict : RuntimeException(null, null, false, false)

private fun conflict(): Nothing = throw Conflict()

private class HourSpec(val value: Int, val minute: Int, val second: Int, val explicit: Boolean)

private class Num(val value: Int, val next: Int)

private class DayToken(val value: Int, val next: Int, val ordinal: Boolean)

private sealed interface TimeSpec {
    class Single(val time: LocalTime) : TimeSpec

    /** Two 12-hour readings in chronological order. */
    class Either(val first: LocalTime, val second: LocalTime) : TimeSpec

    object Midnight : TimeSpec
}

private class Scan(
    private val t: List<String>,
    private val lang: Lang,
    private val context: TimeContext,
    private val now: LocalDateTime,
) {
    private val w = wordsFor(lang)
    private val today: LocalDate = now.toLocalDate()

    private var date: LocalDate? = null
    private var days: Set<DayOfWeek>? = null
    private var hour: HourSpec? = null
    private var noon = false
    private var midnight = false
    private var part: Part? = null
    private var needsHour = false

    fun run(): DateTimeValue? {
        relative()?.let { return it }
        var i = 0
        while (i < t.size) {
            i = matchRecurrence(i) ?: matchWeekday(i) ?: matchPart(i) ?: matchDate(i) ?: matchTime(i) ?: matchFiller(i) ?: return null
        }
        return resolve()
    }

    // ---- state -------------------------------------------------------------------------------

    private fun setDate(d: LocalDate) {
        if (date != null) conflict()
        date = d
    }

    private fun setDays(d: Set<DayOfWeek>) {
        if (days != null) conflict()
        days = d
    }

    private fun setPart(p: Part) {
        if (part != null) conflict()
        part = p
    }

    private fun setHour(spec: HourSpec) {
        if (hour != null) conflict()
        hour = spec
    }

    // ---- relative ----------------------------------------------------------------------------

    private fun relative(): DateTimeValue? {
        val prefix = w.relativePrefixes.firstOrNull { startsWith(0, it) } ?: return null
        val rest = t.drop(prefix.size)
        if (rest.isEmpty()) return null
        val duration = DurationParser.parse(rest.joinToString(" "), lang) ?: return null
        val at = now.plus(duration).truncatedTo(ChronoUnit.SECONDS)
        return DateTimeValue(at.toLocalDate(), at.toLocalTime(), Recurrence(emptySet()), true)
    }

    // ---- token helpers -----------------------------------------------------------------------

    private fun startsWith(i: Int, phrase: List<String>): Boolean =
        i + phrase.size <= t.size && phrase.indices.all { t[i + it] == phrase[it] }

    private fun at(i: Int): String? = t.getOrNull(i)

    /** The longest run of up to [longest] tokens at [i] that is an integer inside [range]. */
    private fun numRun(i: Int, range: IntRange, longest: Int = 3): Num? {
        for (len in minOf(longest, t.size - i) downTo 1) {
            val sub = t.subList(i, i + len)
            if (sub.first() in w.jointWords || sub.last() in w.jointWords) continue
            val v = try {
                NumberParser.cardinal(sub, lang)?.intValueExact()
            } catch (_: ArithmeticException) {
                null
            } ?: continue
            if (v in range) return Num(v, i + len)
        }
        return null
    }

    // ---- recurrence --------------------------------------------------------------------------

    private fun matchRecurrence(i: Int): Int? {
        for ((phrase, recur) in w.recurrences) {
            if (!startsWith(i, phrase)) continue
            setDays(recur.days)
            recur.part?.let(::setPart)
            return i + phrase.size
        }
        return null
    }

    private class Weekday(val day: DayOfWeek, val plural: Boolean)

    private fun weekdayAt(i: Int): Weekday? {
        val name = at(i) ?: return null
        val day = w.weekdays[name] ?: return null
        return Weekday(day, name in w.pluralWeekdays)
    }

    /** A weekday date ("friday", "next monday") or a weekday recurrence ("every monday", "lunes y miercoles"). */
    private fun matchWeekday(i: Int): Int? {
        var j = i
        var marker = false
        val markerPhrase = w.markers.firstOrNull { startsWith(j, it) }
        if (markerPhrase != null && weekdayAt(j + markerPhrase.size) != null) {
            marker = true
            j += markerPhrase.size
        }
        var modifier: Boolean? = null // true = strictly after today, false = today counts
        if (!marker) {
            val word = at(j)
            when {
                word in w.nextWords && weekdayAt(j + 1) != null -> { modifier = true; j++ }
                word in w.thisWords && weekdayAt(j + 1) != null -> { modifier = false; j++ }
                word == "from" && lang == Lang.EN && weekdayAt(j + 1) != null -> j++
            }
        }
        val first = weekdayAt(j) ?: return null
        j++
        val found = linkedSetOf(first.day)
        var plural = first.plural
        if (at(j) in w.rangeWords && weekdayAt(j + 1) != null) {
            val last = weekdayAt(j + 1)!!.day
            var d = first.day
            while (d != last) {
                d = d.plus(1)
                found.add(d)
            }
            j += 2
            plural = true
        } else {
            while (true) {
                var k = j
                if (at(k) in w.listJoiners) k++
                if (k > j && at(k) in w.listArticles) k++
                val next = weekdayAt(k) ?: break
                found.add(next.day)
                plural = plural || next.plural
                j = k + 1
            }
        }
        if (marker || plural || found.size > 1) {
            if (modifier != null) conflict()
            setDays(found)
            return j
        }
        val trailing = if (modifier == null) w.trailingNext.firstOrNull { startsWith(j, it) } else null
        if (trailing != null) {
            modifier = true
            j += trailing.size
        }
        setDate(weekdayDate(first.day, strictlyAfter = modifier != false))
        return j
    }

    private fun weekdayDate(day: DayOfWeek, strictlyAfter: Boolean): LocalDate {
        var delta = (day.value - today.dayOfWeek.value + 7) % 7
        if (delta == 0 && strictlyAfter) delta = 7
        return today.plusDays(delta.toLong())
    }

    // ---- day-parts ---------------------------------------------------------------------------

    private fun matchPart(i: Int): Int? {
        for (prefix in w.partPrefixes) {
            if (!startsWith(i, prefix)) continue
            val word = at(i + prefix.size) ?: continue
            val found = w.partWords[word] ?: continue
            if (prefix.isEmpty() && word in w.partNeedsPrefix) continue
            setPart(found)
            return i + prefix.size + 1
        }
        return null
    }

    // ---- dates -------------------------------------------------------------------------------

    private fun matchDate(i: Int): Int? {
        if (startsWith(i, w.dayAfterTomorrow)) {
            setDate(today.plusDays(2))
            return i + w.dayAfterTomorrow.size
        }
        when (t[i]) {
            w.today -> { setDate(today); return i + 1 }
            w.tomorrow -> { setDate(today.plusDays(1)); return i + 1 }
        }
        w.namedDays.firstOrNull { startsWith(i, it.first) }?.let { (name, day) ->
            setDate(monthDayDate(day.monthValue, day.dayOfMonth, null))
            return i + name.size
        }
        return matchMonthDay(i)
    }

    private fun monthAt(i: Int): Int? = at(i)?.let { w.months[it] }

    private fun dayAt(i: Int): DayToken? {
        for (len in minOf(3, t.size - i) downTo 1) {
            val (value, ordinal) = dayValue(t.subList(i, i + len)) ?: continue
            if (value in 1..31) return DayToken(value, i + len, ordinal)
        }
        return null
    }

    private fun dayValue(sub: List<String>): Pair<Int, Boolean>? {
        if (lang == Lang.EN) {
            val last = sub.last()
            ENGLISH_ORDINALS[last]?.let { n ->
                return when {
                    sub.size == 1 -> n to true
                    sub.size == 2 && n in 1..9 && sub[0] in ENGLISH_TENS -> (ENGLISH_TENS.getValue(sub[0]) + n) to true
                    else -> null
                }
            }
            ENGLISH_DIGIT_ORDINAL.matchEntire(last)?.let { m ->
                return if (sub.size == 1) m.groupValues[1].toIntOrNull()?.let { it to true } else null
            }
        }
        val n = NumberParser.parseInt(sub.joinToString(" "), lang) ?: return null
        return n to (lang == Lang.ES)
    }

    /**
     * "november 12", "the 12th of november", "12 de noviembre", "el dia 12 de noviembre de 2027" and the
     * month-less "the 12th" / "el dia 12" / "el 12".
     */
    private fun matchMonthDay(i: Int): Int? {
        monthAt(i)?.let { month ->
            var j = i + 1
            if (at(j) == w.article) j++
            val day = dayAt(j) ?: return null
            return finishMonthDay(month, day.value, day.next)
        }
        var j = i
        val article = at(j) == w.article
        if (article) j++
        val dayWord = w.dayWord != null && at(j) == w.dayWord
        if (dayWord) j++
        val day = dayAt(j) ?: return null
        var k = day.next
        if (at(k) == w.ofWord && monthAt(k + 1) != null) k++
        monthAt(k)?.let { month -> return finishMonthDay(month, day.value, k + 1) }
        if ((article || dayWord) && (lang == Lang.ES || day.ordinal)) {
            setDate(dayOfMonthDate(day.value))
            return day.next
        }
        return null
    }

    private fun finishMonthDay(month: Int, day: Int, next: Int): Int {
        var j = next
        var year: Int? = null
        if (at(j) == w.ofWord && at(j + 1)?.let(YEAR_TOKEN::matches) == true) {
            year = t[j + 1].toInt()
            j += 2
        } else if (at(j)?.let(YEAR_TOKEN::matches) == true) {
            year = t[j].toInt()
            j++
        }
        setDate(monthDayDate(month, day, year))
        return j
    }

    /** The next occurrence of [month]/[day] (today counts), or exactly [year] when given. */
    private fun monthDayDate(month: Int, day: Int, year: Int?): LocalDate {
        if (year != null) return LocalDate.of(year, month, day)
        for (y in today.year..today.year + 8) {
            val candidate = try {
                LocalDate.of(y, month, day)
            } catch (_: DateTimeException) {
                continue
            }
            if (!candidate.isBefore(today)) return candidate
        }
        conflict()
    }

    /** This month's [day] if it is still ahead (today counts), else the next month that has such a day. */
    private fun dayOfMonthDate(day: Int): LocalDate {
        for (k in 0L..13L) {
            val month = YearMonth.from(today).plusMonths(k)
            if (day > month.lengthOfMonth()) continue
            val candidate = month.atDay(day)
            if (!candidate.isBefore(today)) return candidate
        }
        conflict()
    }

    // ---- times -------------------------------------------------------------------------------

    private fun matchTime(i: Int): Int? {
        w.noon.firstOrNull { startsWith(i, it) }?.let {
            setNoon()
            return i + it.size
        }
        w.midnight.firstOrNull { startsWith(i, it) }?.let {
            if (midnight || noon || hour != null) conflict()
            midnight = true
            return i + it.size
        }
        val word = t[i]
        if (word == "am" || word == "pm") {
            setPart(if (word == "am") Part.AM else Part.PM)
            return i + 1
        }
        if ((word == "a" || word == "p") && at(i + 1) == "m" && hour != null) {
            setPart(if (word == "a") Part.AM else Part.PM)
            return i + 2
        }
        if (word == "oclock") {
            needsHour = true
            return i + 1
        }
        if (lang == Lang.ES && word == "en" && at(i + 1) == "punto") {
            needsHour = true
            return i + 2
        }
        return matchClockToken(i) ?: matchPastTo(i) ?: matchHour(i)
    }

    private fun setNoon() {
        if (noon || midnight || hour != null) conflict()
        noon = true
    }

    /** "7:30", "19:30:15", "7pm", "7:30pm" (a token that already carries its minutes or its am/pm). */
    private fun matchClockToken(i: Int): Int? {
        val m = CLOCK_TOKEN.matchEntire(t[i]) ?: return null
        if (m.groups[2] == null && m.groups[4] == null) return null
        val hourText = m.groupValues[1]
        val h = hourText.toInt()
        val minute = m.groups[2]?.value?.toInt() ?: 0
        val second = m.groups[3]?.value?.toInt() ?: 0
        if (h > 23 || minute > 59 || second > 59) conflict()
        setHour(HourSpec(h, minute, second, explicit = h == 0 || h >= 13 || (hourText.length == 2 && hourText[0] == '0')))
        m.groups[4]?.value?.let { setPart(if (it == "am") Part.AM else Part.PM) }
        return i + 1
    }

    private fun hourAt(i: Int): Pair<HourSpec, Int>? {
        // "Las diez y ocho" is 10:08, although "diez y ocho" alone is eighteen.
        val run = numRun(i, 0..23, longest = if (startsWith(i, listOf("diez", "y"))) 1 else 3) ?: return null
        val leadingZero = run.next == i + 1 && t[i].length == 2 && t[i][0] == '0' && t[i][1].isDigit()
        return HourSpec(run.value, 0, 0, explicit = leadingZero || run.value == 0 || run.value >= 13) to run.next
    }

    private fun minusMinutes(h: HourSpec, minutes: Int): HourSpec {
        val (value, explicit) = when {
            h.value == 0 -> 23 to true
            h.value == 1 && h.explicit -> 0 to true
            h.value == 1 -> 12 to false
            else -> h.value - 1 to h.explicit
        }
        return HourSpec(value, 60 - minutes, 0, explicit)
    }

    /** EN "half past seven", "quarter to eight", "ten to eight", "five minutes past six". */
    private fun matchPastTo(i: Int): Int? {
        if (lang != Lang.EN) return null
        var j = i
        if (at(j) == "a" && at(j + 1) == "quarter") j++
        val minutes: Int
        var half = false
        when (at(j)) {
            "half" -> { minutes = 30; half = true; j++ }
            "quarter" -> { minutes = 15; j++ }
            else -> {
                val n = numRun(j, 1..59) ?: return null
                minutes = n.value
                j = n.next
                if (at(j) in w.minuteWords) j++
            }
        }
        val back = when (at(j)) {
            "past", "after" -> false
            "to", "before", "till" -> {
                if (half) return null // "half to eight" is not a time
                true
            }
            else -> return null
        }
        val (h, next) = hourAt(j + 1) ?: return null
        setHour(if (back) minusMinutes(h, minutes) else HourSpec(h.value, minutes, 0, h.explicit))
        return next
    }

    /** "7", "seven thirty", "a las siete y media", "a las ocho menos cuarto", "7 45", "seven oh five". */
    private fun matchHour(i: Int): Int? {
        // "730", and "seven hundred thirty", which is how a recogniser may write "seven thirty". "Seven hundred" is a number.
        numRun(i, 100..1259)?.takeIf { it.value % 100 in 1..59 && at(it.next) !in w.minuteWords }?.let {
            setHour(HourSpec(it.value / 100, it.value % 100, 0, explicit = false))
            return it.next
        }
        val (h, afterHour) = hourAt(i) ?: return null
        var j = afterHour
        var spec = h
        if (lang == Lang.EN) {
            if (at(j) == "oh" || at(j) == "o" || at(j) == "zero") {
                numRun(j + 1, 1..9)?.let { spec = HourSpec(h.value, it.value, 0, h.explicit); j = it.next }
            } else {
                numRun(j, 10..59)?.let { spec = HourSpec(h.value, it.value, 0, h.explicit); j = it.next }
            }
        } else {
            when (at(j)) {
                "y" -> {
                    val minutes: Int?
                    val next: Int
                    when {
                        at(j + 1) == "media" -> { minutes = 30; next = j + 2 }
                        at(j + 1) == "cuarto" -> { minutes = 15; next = j + 2 }
                        at(j + 1) == "un" && at(j + 2) == "cuarto" -> { minutes = 15; next = j + 3 }
                        else -> {
                            val n = numRun(j + 1, 1..59)
                            minutes = n?.value
                            next = if (n == null) j else if (at(n.next) in w.minuteWords) n.next + 1 else n.next
                        }
                    }
                    if (minutes != null) {
                        spec = HourSpec(h.value, minutes, 0, h.explicit)
                        j = next
                    }
                }
                "menos" -> {
                    var minutes: Int? = null
                    var next = j
                    when {
                        at(j + 1) == "cuarto" -> { minutes = 15; next = j + 2 }
                        at(j + 1) == "un" && at(j + 2) == "cuarto" -> { minutes = 15; next = j + 3 }
                        else -> numRun(j + 1, 1..59)?.let {
                            minutes = it.value
                            next = if (at(it.next) in w.minuteWords) it.next + 1 else it.next
                        }
                    }
                    minutes?.let {
                        spec = minusMinutes(h, it)
                        j = next
                    }
                }
                else -> numRun(j, 10..59)?.let { spec = HourSpec(h.value, it.value, 0, h.explicit); j = it.next }
            }
        }
        setHour(spec)
        return j
    }

    // ---- fillers -----------------------------------------------------------------------------

    private fun matchFiller(i: Int): Int? = w.fillers.firstOrNull { startsWith(i, it) }?.let { i + it.size }

    // ---- resolution --------------------------------------------------------------------------

    private fun timeSpec(): TimeSpec? {
        val spec = hour
        val p = part
        if (spec != null) {
            if (noon || midnight) conflict()
            val raw = spec.value
            return when {
                p != null && raw in 1..12 -> TimeSpec.Single(LocalTime.of(p.hour24(raw), spec.minute, spec.second))
                spec.explicit -> TimeSpec.Single(LocalTime.of(raw, spec.minute, spec.second))
                raw == 12 -> TimeSpec.Either(LocalTime.of(0, spec.minute, spec.second), LocalTime.of(12, spec.minute, spec.second))
                else -> TimeSpec.Either(LocalTime.of(raw, spec.minute, spec.second), LocalTime.of(raw + 12, spec.minute, spec.second))
            }
        }
        if (needsHour) conflict()
        if (midnight) {
            if (noon || p != null) conflict()
            return TimeSpec.Midnight
        }
        if (noon) {
            if (p != null) conflict()
            return TimeSpec.Single(LocalTime.NOON)
        }
        if (p == null) return null
        return TimeSpec.Single(p.default ?: conflict())
    }

    private fun resolve(): DateTimeValue? {
        val recurrence = days
        val d = date
        val spec = timeSpec()
        val partOfDay = spec is TimeSpec.Single && hour == null && !noon
        val inferred = partOfDay || spec is TimeSpec.Either
        if (recurrence != null) {
            if (d != null) conflict()
            val time = when (spec) {
                null -> null
                is TimeSpec.Single -> spec.time
                is TimeSpec.Either -> contextReading(spec)
                TimeSpec.Midnight -> LocalTime.MIDNIGHT
            }
            return DateTimeValue(null, time, Recurrence(recurrence), relative = false, inferred = inferred, partOfDay = partOfDay)
        }
        if (spec == null) return d?.let { DateTimeValue(it, null, Recurrence(emptySet()), false) }
        val (resultDate, resultTime) = when (spec) {
            TimeSpec.Midnight -> (d ?: today).plusDays(1) to LocalTime.MIDNIGHT
            is TimeSpec.Single -> if (d != null) d to spec.time else nextFuture(listOf(spec.time))
            is TimeSpec.Either -> {
                val options = listOf(spec.first, spec.second)
                when {
                    d == null -> nextFuture(options)
                    d == today -> d to (options.firstOrNull { d.atTime(it).isAfter(now) } ?: spec.first)
                    else -> d to contextReading(spec)
                }
            }
        }
        return DateTimeValue(resultDate, resultTime, Recurrence(emptySet()), relative = false, inferred, partOfDay, assumedDate = d == null)
    }

    /**
     * The one reading of an ambiguous hour when "now" cannot pick it (a date other than today, or a
     * recurrence). ALARM: am, 12 is noon. Other contexts: 7-11 am, 12 noon, 1-6 pm.
     */
    private fun contextReading(spec: TimeSpec.Either): LocalTime {
        val raw = if (spec.first.hour == 0) 12 else spec.first.hour
        val hour24 = when {
            raw == 12 -> 12
            context == TimeContext.ALARM || raw >= 7 -> raw
            else -> raw + 12
        }
        return spec.first.withHour(hour24)
    }

    /** The first of [options] (chronological) still ahead today, else the first one tomorrow. */
    private fun nextFuture(options: List<LocalTime>): Pair<LocalDate, LocalTime> {
        options.firstOrNull { today.atTime(it).isAfter(now) }?.let { return today to it }
        return today.plusDays(1) to options.first()
    }
}
