package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NumberParserTest {
    private val rows = TsvRows.load("/rules/numbers.tsv")

    @Test
    fun tsvHasAtLeast200RowsInBothLanguages() {
        assertTrue(rows.size >= 200, "only ${rows.size} rows")
        assertTrue(rows.count { it.lang == Lang.EN } >= 80)
        assertTrue(rows.count { it.lang == Lang.ES } >= 80)
    }

    @Test
    fun tsvRowsParseAsExpected() {
        val failures = rows.mapNotNull { (lang, input, expected) ->
            val actual = NumberParser.parse(input, lang)
            if (actual == expected?.toDouble()) null else "$lang '$input' -> $actual (expected $expected)"
        }
        assertTrue(failures.isEmpty(), "${failures.size} mismatches:\n" + failures.joinToString("\n"))
    }

    @Test
    fun parseIntAgreesWithParseForIntegralValues() {
        val failures = rows.mapNotNull { (lang, input, expected) ->
            val value = expected?.toDouble()
            // "cuarto" is both the fraction 0.25 (parse) and the ordinal 4 (parseInt); see the test below.
            if (lang == Lang.ES && input == "cuarto") return@mapNotNull null
            val want = if (value != null && value == Math.rint(value) && Math.abs(value) < Int.MAX_VALUE) value.toInt() else null
            val actual = NumberParser.parseInt(input, lang)
            if (actual == want) null else "$lang '$input' -> $actual (expected $want)"
        }
        assertTrue(failures.isEmpty(), "${failures.size} mismatches:\n" + failures.joinToString("\n"))
    }

    @Test
    fun briefExamples() {
        assertEquals(1.5, NumberParser.parse("1,5", Lang.ES))
        assertEquals(1500.0, NumberParser.parse("1,500", Lang.EN))
        assertEquals(23.0, NumberParser.parse("veintitrés", Lang.ES))
        assertEquals(1999.0, NumberParser.parse("mil novecientos noventa y nueve", Lang.ES))
        assertEquals(105.0, NumberParser.parse("a hundred and five", Lang.EN))
        assertEquals(-3.0, NumberParser.parse("menos tres", Lang.ES))
    }

    @Test
    fun parseIntRejectsNonIntegralAndOutOfRange() {
        assertNull(NumberParser.parseInt("2.5", Lang.EN))
        assertNull(NumberParser.parseInt("dos y medio", Lang.ES))
        assertNull(NumberParser.parseInt("half", Lang.EN))
        assertNull(NumberParser.parseInt("ten billion", Lang.EN))
        assertEquals(2, NumberParser.parseInt("2.0", Lang.EN))
        assertEquals(-7, NumberParser.parseInt("menos siete", Lang.ES))
    }

    @Test
    fun cuartoIsAQuarterForParseAndTheFourthForParseInt() {
        assertEquals(0.25, NumberParser.parse("cuarto", Lang.ES))
        assertEquals(4, NumberParser.parseInt("cuarto", Lang.ES))
        assertEquals(4, NumberParser.parseInt("fourth", Lang.EN))
        assertEquals(3, NumberParser.parseInt("tercero", Lang.ES))
    }

    @Test
    fun accentsAndRawPunctuationDoNotMatter() {
        assertEquals(NumberParser.parse("veintitrés", Lang.ES), NumberParser.parse("VEINTITRES", Lang.ES))
        assertEquals(16.0, NumberParser.parse("DIECISÉIS", Lang.ES))
        assertEquals(7.0, NumberParser.parse("  Seven!!  ", Lang.EN))
    }

    @Test
    fun languagesDoNotLeakIntoEachOther() {
        assertNull(NumberParser.parse("veintitrés", Lang.EN))
        assertNull(NumberParser.parse("twenty", Lang.ES))
        assertEquals(1500.0, NumberParser.parse("1.500", Lang.ES))
        assertEquals(1.5, NumberParser.parse("1.500", Lang.EN))
    }

    @Test
    fun decimalWordAfterAFractionalLiteralIsNull() {
        assertNull(NumberParser.parse("2.0 point 5", Lang.EN))
        assertNull(NumberParser.parse("2.00 point 5", Lang.EN))
        assertNull(NumberParser.parse("1.5 million point 5", Lang.EN))
        assertNull(NumberParser.parse("2,0 coma 5", Lang.ES))
        assertEquals(1500.5, NumberParser.parse("1,500 point 5", Lang.EN))
        assertEquals(2.5, NumberParser.parse("2 point 5", Lang.EN))
    }

    @Test
    fun neverThrowsOnOddInput() {
        val odd = listOf(
            "", " ", "-", "+", "--5", "1e5", "9".repeat(400), "1." + "9".repeat(400), "1,".repeat(50),
            "mil ".repeat(30), "million ".repeat(30), "ciento ".repeat(5), "\u0000", "😀", "٣", "५",
            "minus minus", "2.0 point 5", "2.00 point 5", "1.5 million point 5", "2,0 coma 5", "de de", "y y y", "a a a", "1 2 3 4 5", "point point", "coma", "half half",
        )
        for (lang in Lang.entries) for (s in odd) {
            NumberParser.parse(s, lang)
            NumberParser.parseInt(s, lang)
        }
    }
}
