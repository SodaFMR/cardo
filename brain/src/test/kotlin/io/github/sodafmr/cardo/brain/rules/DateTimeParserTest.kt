package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.Recurrence
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Table-driven tests for [DateTimeParser]. The default clock is the fixture
 * `2026-11-04T10:15` Europe/Madrid (a Wednesday).
 *
 * `datetimes.tsv` columns: `lang`, `context` (alarm|reminder|event|query), `input`, `expected`,
 * and an optional 5th column with a clock override (`2026-11-04T23:50`, `2026-11-04T10:15:30`).
 * `expected` is `date=YYYY-MM-DD|-;time=HH:mm[:ss]|-;days=MON,TUE,...|-;relative=true|false`, or the
 * whole value `null` when the parser must return null. A field that is omitted counts as `-`
 * (`relative` as `false`), so `date=2026-11-05` is a date-only result. Days are listed in
 * [DayOfWeek] order. Fields are compared after canonicalization, so their order in the row is free.
 */
class DateTimeParserTest {
    private data class Case(val lang: Lang, val context: TimeContext, val input: String, val expected: String?, val now: LocalDateTime)

    private val zone = ZoneId.of("Europe/Madrid")
    private val fixture = LocalDateTime.parse("2026-11-04T10:15")

    private fun clockAt(now: LocalDateTime) = Clock.fixed(now.atZone(zone).toInstant(), zone)

    private fun parserAt(now: LocalDateTime = fixture) = DateTimeParser(clockAt(now))

    private val cases: List<Case> by lazy {
        val stream = checkNotNull(javaClass.getResourceAsStream("/rules/datetimes.tsv")) { "datetimes.tsv missing" }
        stream.bufferedReader(Charsets.UTF_8).readLines().filter { it.isNotEmpty() }.map { line ->
            val parts = line.split('\t')
            require(parts.size in 4..5) { "row needs 4 or 5 tab-separated columns: $line" }
            Case(
                lang = Lang.valueOf(parts[0].uppercase()),
                context = TimeContext.valueOf(parts[1].uppercase()),
                input = parts[2],
                expected = parts[3].takeUnless { it == "null" }?.let(::canonical),
                now = parts.getOrNull(4)?.let(LocalDateTime::parse) ?: fixture,
            )
        }
    }

    @Test
    fun aTimeTheUserDidNotFullyStateIsInferred() {
        val parser = parserAt()
        fun inferred(text: String, lang: Lang) = checkNotNull(parser.parse(text, lang, TimeContext.EVENT)) { text }.inferred
        for (text in listOf("tomorrow afternoon", "tonight", "tomorrow at 5", "at 5", "every monday at 9")) assertTrue(inferred(text, Lang.EN), text)
        for (text in listOf("mañana por la tarde", "mañana a las 5", "esta noche")) assertTrue(inferred(text, Lang.ES), text)
        for (text in listOf("tomorrow at 4 pm", "tomorrow at noon", "at midnight", "at 17:30", "tomorrow", "in 20 minutes", "at 7 in the evening")) {
            assertFalse(inferred(text, Lang.EN), text)
        }
        for (text in listOf("mañana a las 5 de la tarde", "a las 17", "al mediodía", "mañana")) assertFalse(inferred(text, Lang.ES), text)
    }

    /** Parses an `expected` cell into the canonical string produced by [format]. */
    private fun canonical(expected: String): String {
        val fields = expected.split(';').associate {
            val (key, value) = it.split('=', limit = 2)
            key to value
        }
        require(fields.keys.all { it in setOf("date", "time", "days", "relative") }) { "unknown field in $expected" }
        val date = fields["date"]?.takeIf { it != "-" }?.let(LocalDate::parse)
        val time = fields["time"]?.takeIf { it != "-" }?.let(LocalTime::parse)
        val days = fields["days"]?.takeIf { it != "-" }?.split(',')?.map { code -> DayOfWeek.entries.single { it.name.take(3) == code } }?.toSet().orEmpty()
        val relative = fields["relative"]?.toBooleanStrict() ?: false
        return format(DateTimeValue(date, time, Recurrence(days), relative))
    }

    private fun format(v: DateTimeValue): String =
        "date=${v.date ?: "-"};time=${v.time ?: "-"};" +
            "days=${v.repeat.days.sorted().joinToString(",") { it.name.take(3) }.ifEmpty { "-" }};relative=${v.relative}"

    @Test
    fun tsvCoversBothLanguagesAllContextsAndNegatives() {
        assertTrue(cases.size >= 300, "only ${cases.size} rows")
        assertTrue(cases.count { it.lang == Lang.EN } >= 120)
        assertTrue(cases.count { it.lang == Lang.ES } >= 120)
        for (context in TimeContext.entries) assertTrue(cases.count { it.context == context } >= 10, "few $context rows")
        assertTrue(cases.count { it.expected == null } >= 40, "too few negative rows")
        assertTrue(cases.count { it.now != fixture } >= 20, "too few clock-override rows")
    }

    @Test
    fun tsvRowsParseAsExpected() {
        val failures = cases.mapNotNull { c ->
            val actual = parserAt(c.now).parse(c.input, c.lang, c.context)?.let(::format)
            if (actual == c.expected) null else "${c.lang} ${c.context} '${c.input}' @${c.now} -> $actual (expected ${c.expected})"
        }
        assertTrue(failures.isEmpty(), "${failures.size} mismatches:\n" + failures.joinToString("\n"))
    }

    @Test
    fun contextOnlyPicksAmOrPmForAmbiguousHoursOnOtherDays() {
        // REMINDER, EVENT and QUERY always agree; ALARM may differ from them only in the time of day.
        val failures = cases.mapNotNull { c ->
            val parser = parserAt(c.now)
            fun at(context: TimeContext) = parser.parse(c.input, c.lang, context)
            val others = listOf(TimeContext.REMINDER, TimeContext.EVENT, TimeContext.QUERY).map { at(it)?.let(::format) }
            val alarm = at(TimeContext.ALARM)
            val sameShape = (alarm == null) == (others[0] == null) &&
                (alarm == null || at(TimeContext.REMINDER)!!.copy(time = alarm.time) == alarm)
            if (others.distinct().size == 1 && sameShape) null else "${c.lang} '${c.input}' -> alarm=$alarm others=$others"
        }
        assertTrue(failures.isEmpty(), "${failures.size} context-dependent rows:\n" + failures.joinToString("\n"))
    }

    @Test
    fun briefExamples() {
        val p = parserAt()
        assertEquals(
            DateTimeValue(LocalDate.parse("2026-11-04"), LocalTime.of(22, 0), Recurrence(emptySet()), false, inferred = true, assumedDate = true),
            p.parse("a las 10", Lang.ES, TimeContext.ALARM),
        )
        assertEquals(
            DateTimeValue(LocalDate.parse("2026-11-05"), LocalTime.of(9, 0), Recurrence(emptySet()), false, inferred = true, partOfDay = true),
            p.parse("mañana por la mañana", Lang.ES, TimeContext.REMINDER),
        )
        assertEquals(
            DateTimeValue(null, LocalTime.of(6, 45), Recurrence(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)), false, inferred = true),
            p.parse("every weekday at 6:45", Lang.EN, TimeContext.ALARM),
        )
        assertEquals(
            DateTimeValue(LocalDate.parse("2026-11-06"), null, Recurrence(emptySet()), false),
            p.parse("el viernes", Lang.ES, TimeContext.EVENT),
        )
        assertEquals(
            DateTimeValue(LocalDate.parse("2026-11-05"), LocalTime.of(0, 20), Recurrence(emptySet()), true),
            parserAt(LocalDateTime.parse("2026-11-04T23:50")).parse("in 30 minutes", Lang.EN, TimeContext.REMINDER),
        )
    }

    @Test
    fun resultsFollowTheClockZoneNotTheSystemZone() {
        // The clock is 22:50 UTC; in UTC "in 30 minutes" is 23:20 on the same day (Madrid would already be on the next day).
        val utc = Clock.fixed(LocalDateTime.parse("2026-11-04T22:50").atZone(ZoneId.of("UTC")).toInstant(), ZoneId.of("UTC"))
        val v = DateTimeParser(utc).parse("in 30 minutes", Lang.EN, TimeContext.ALARM)
        assertEquals(DateTimeValue(LocalDate.parse("2026-11-04"), LocalTime.of(23, 20), Recurrence(emptySet()), true), v)
    }

    @Test
    fun neverThrowsOnOddInput() {
        val odd = listOf(
            "", " ", "-", ":", "::", "7:", ":30", "\u0000", "9".repeat(400), "9".repeat(30) + " pm", "in " + "9".repeat(30) + " hours",
            "november " + "9".repeat(30), "every ".repeat(50), "at ".repeat(200), "7:30:15:20", "7.30.15", "+7", "-7", "1e9",
            "tomorrow".repeat(20), "1 2 3 4 5 6 7 8 9 10 11 12", "a m", "p m", "de de de", "el 12 de 2027", "november 12 99999",
            "february 29 2027", "the 99999999999th", "a las 99999999999", "menos cuarto", "y media", "quarter to", "to eight",
            "monday to", "to friday", "from", "from monday", "in the", "dentro de dentro de", "next", "proximo", "que viene",
        )
        for (lang in Lang.entries) for (context in TimeContext.entries) for (s in odd) parserAt().parse(s, lang, context)
        for (lang in Lang.entries) for (s in odd) parserAt().parseRange(s, lang)
    }

    // ---- parseRange ----

    private val rangeRows = TsvRows.load("/rules/dateranges.tsv")

    @Test
    fun rangeTsvRowsParseAsExpected() {
        assertTrue(rangeRows.size >= 50, "only ${rangeRows.size} range rows")
        val parser = parserAt()
        val failures = rangeRows.mapNotNull { (lang, input, expected) ->
            val actual = parser.parseRange(input, lang)?.let { "${it.start}..${it.endInclusive}" }
            if (actual == expected) null else "$lang '$input' -> $actual (expected $expected)"
        }
        assertTrue(failures.isEmpty(), "${failures.size} mismatches:\n" + failures.joinToString("\n"))
    }

    private fun range(now: String, input: String, lang: Lang = Lang.EN): DateRange? =
        parserAt(LocalDateTime.parse(now)).parseRange(input, lang)

    private fun span(start: String, end: String) = DateRange(LocalDate.parse(start), LocalDate.parse(end))

    @Test
    fun thisWeekEndsOnSunday() {
        assertEquals(span("2026-11-08", "2026-11-08"), range("2026-11-08T09:00", "this week")) // Sunday
        assertEquals(span("2026-11-09", "2026-11-15"), range("2026-11-09T09:00", "this week")) // Monday
        assertEquals(span("2026-11-09", "2026-11-15"), range("2026-11-09T09:00", "esta semana", Lang.ES))
    }

    @Test
    fun thisWeekendIsTheUpcomingOneOrTheRemainderOfTheCurrentOne() {
        assertEquals(span("2026-11-07", "2026-11-08"), range("2026-11-04T10:15", "this weekend")) // Wednesday
        assertEquals(span("2026-11-07", "2026-11-08"), range("2026-11-07T10:00", "this weekend")) // Saturday
        assertEquals(span("2026-11-08", "2026-11-08"), range("2026-11-08T10:00", "this weekend")) // Sunday
        assertEquals(span("2026-11-14", "2026-11-15"), range("2026-11-09T10:00", "este fin de semana", Lang.ES)) // Monday
        assertEquals(span("2026-11-08", "2026-11-08"), range("2026-11-08T10:00", "este fin de semana", Lang.ES))
    }

    @Test
    fun nextWeekIsAlwaysMondayToSunday() {
        assertEquals(span("2026-11-09", "2026-11-15"), range("2026-11-08T09:00", "next week")) // Sunday
        assertEquals(span("2026-11-16", "2026-11-22"), range("2026-11-09T09:00", "next week")) // Monday
        assertEquals(span("2026-11-16", "2026-11-22"), range("2026-11-09T09:00", "la semana que viene", Lang.ES))
        assertEquals(span("2026-12-28", "2027-01-03"), range("2026-12-24T09:00", "la próxima semana", Lang.ES))
    }

    @Test
    fun singleDayRangesFollowTheDateRules() {
        assertEquals(span("2026-11-15", "2026-11-15"), range("2026-11-08T09:00", "sunday")) // strictly after today
        assertEquals(span("2027-01-01", "2027-01-01"), range("2026-12-31T22:00", "tomorrow"))
        assertEquals(span("2027-01-01", "2027-01-01"), range("2026-12-31T22:00", "el 1", Lang.ES))
    }

    @Test
    fun parseRangeReturnsNullForRecurrencesRelativesAndTimes() {
        val parser = parserAt()
        for (s in listOf("every monday", "in 20 minutes", "tomorrow at 7", "7 pm", "weekdays", "")) assertNull(parser.parseRange(s, Lang.EN), s)
    }
}
