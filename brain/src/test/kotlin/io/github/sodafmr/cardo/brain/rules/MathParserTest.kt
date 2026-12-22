package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import kotlin.math.abs
import kotlin.math.max
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Table-driven tests for [MathParser]; `math.tsv` columns are `lang`, `input`, `expected|null`. */
class MathParserTest {
    private val rows = TsvRows.load("/rules/math.tsv")

    private fun close(expected: Double, actual: Double) = abs(expected - actual) <= 1e-9 * max(1.0, abs(expected))

    @Test
    fun tsvHasAtLeast120RowsInBothLanguages() {
        assertTrue(rows.size >= 120, "only ${rows.size} rows")
        assertTrue(rows.count { it.lang == Lang.EN } >= 50)
        assertTrue(rows.count { it.lang == Lang.ES } >= 50)
    }

    @Test
    fun tsvRowsEvaluateAsExpected() {
        val failures = rows.mapNotNull { (lang, input, expected) ->
            val actual = MathParser.evaluate(input, lang)
            val ok = if (expected == null) actual == null else actual != null && close(expected.toDouble(), actual)
            if (ok) null else "$lang '$input' -> $actual (expected $expected)"
        }
        assertTrue(failures.isEmpty(), "${failures.size} mismatches:\n" + failures.joinToString("\n"))
    }

    @Test
    fun briefExamples() {
        assertEquals(12.0, MathParser.evaluate("el 15 por ciento de 80", Lang.ES))
        assertEquals(1024.0, MathParser.evaluate("2 to the power of 10", Lang.EN))
        assertEquals(12.0, MathParser.evaluate("raíz cuadrada de 144", Lang.ES))
        assertNull(MathParser.evaluate("5 divided by 0", Lang.EN))
    }

    @Test
    fun floatingPointNoiseIsRoundedAway() {
        assertEquals(0.3, MathParser.evaluate("0.1 plus 0.2", Lang.EN))
        assertEquals(12.0, MathParser.evaluate("15% of 80", Lang.EN))
    }

    @Test
    fun resultsAreAlwaysFiniteOrNull() {
        val junk = listOf("", " ", "%", "%%", "^", "- - -", "2 ^ ^ 3", "√", "√ √ 4", "1/0", "0/0", "9999999999 ^ 9999999999", "minus", "por", "por ciento", "of", "de de")
        for (lang in Lang.entries) for (s in junk) {
            val v = MathParser.evaluate(s, lang)
            assertTrue(v == null || v.isFinite(), "$lang '$s' -> $v")
        }
    }

    @Test
    fun wrongLanguageWordsAreNotAccepted() {
        assertNull(MathParser.evaluate("2 más 3", Lang.EN))
        assertNull(MathParser.evaluate("2 plus 3", Lang.ES))
    }
}
