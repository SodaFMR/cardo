package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import java.time.Duration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DurationParserTest {
    private val rows = TsvRows.load("/rules/durations.tsv")

    @Test
    fun tsvHasAtLeast120RowsInBothLanguages() {
        assertTrue(rows.size >= 120, "only ${rows.size} rows")
        assertTrue(rows.count { it.lang == Lang.EN } >= 50)
        assertTrue(rows.count { it.lang == Lang.ES } >= 40)
    }

    @Test
    fun tsvRowsParseAsExpected() {
        val failures = rows.mapNotNull { (lang, input, expected) ->
            val actual = DurationParser.parse(input, lang)?.toString()
            if (actual == expected) null else "$lang '$input' -> $actual (expected $expected)"
        }
        assertTrue(failures.isEmpty(), "${failures.size} mismatches:\n" + failures.joinToString("\n"))
    }

    @Test
    fun briefExamples() {
        assertEquals(Duration.parse("PT1H30M"), DurationParser.parse("an hour and a half", Lang.EN))
        assertEquals(Duration.parse("PT2H15M"), DurationParser.parse("dos horas y cuarto", Lang.ES))
        assertEquals(Duration.parse("PT1H30M"), DurationParser.parse("hora y media", Lang.ES))
        assertEquals(Duration.parse("PT30M"), DurationParser.parse("media hora", Lang.ES))
        assertEquals(Duration.parse("PT5M30S"), DurationParser.parse("cinco minutos y medio", Lang.ES))
    }

    @Test
    fun zeroAndNegativeDurationsAreNull() {
        assertNull(DurationParser.parse("0 seconds", Lang.EN))
        assertNull(DurationParser.parse("-1 hour", Lang.EN))
        assertNull(DurationParser.parse("0h", Lang.EN))
    }

    @Test
    fun neverThrowsOnOddInput() {
        val odd = listOf(
            "", " ", "-", ":", "::", "1:", ":30", "9".repeat(400) + " hours", "9".repeat(30) + "h",
            "99999999 hours", "a million hours", "1:" + "9".repeat(30), "h", "m", "s", "hours hours",
            "half half hour", "\u0000", "1h30m15s20", "and and", "y y", "quarter of an", "de hora",
        )
        for (lang in Lang.entries) for (s in odd) DurationParser.parse(s, lang)
    }
}
