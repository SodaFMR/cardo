package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PhoneNumberParserTest {
    private val rows = TsvRows.load("/rules/phones.tsv")

    @Test
    fun tsvHasAtLeast60RowsInBothLanguages() {
        assertTrue(rows.size >= 60, "only ${rows.size} rows")
        assertTrue(rows.count { it.lang == Lang.EN } >= 20)
        assertTrue(rows.count { it.lang == Lang.ES } >= 40)
    }

    @Test
    fun tsvRowsParseAsExpected() {
        val failures = rows.mapNotNull { (lang, input, expected) ->
            val actual = PhoneNumberParser.parse(input, lang)
            if (actual == expected) null else "$lang '$input' -> $actual (expected $expected)"
        }
        assertTrue(failures.isEmpty(), "${failures.size} mismatches:\n" + failures.joinToString("\n"))
    }

    @Test
    fun briefExample() {
        assertEquals(
            "+34612345678",
            PhoneNumberParser.parse("más treinta y cuatro seis uno dos tres cuatro cinco seis siete ocho", Lang.ES),
        )
    }

    @Test
    fun fewerThanThreeDigitsIsNull() {
        assertNull(PhoneNumberParser.parse("12", Lang.ES))
        assertNull(PhoneNumberParser.parse("+34", Lang.ES))
        assertEquals("112", PhoneNumberParser.parse("112", Lang.ES))
    }

    @Test
    fun neverThrowsOnOddInput() {
        val odd = listOf(
            "", " ", "+", "++34 612", "+ +", "-", "9".repeat(400), "double", "triple triple five", "treinta y",
            "ciento", "ciento ciento", "hundred hundred", "a", "\u0000", "٣٣٣", "mas mas 34 612",
        )
        for (lang in Lang.entries) for (s in odd) PhoneNumberParser.parse(s, lang)
    }
}
