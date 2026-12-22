package io.github.sodafmr.cardo.brain.text

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TextNormalizerTest {
    private val rows: List<Pair<String, String>> by lazy {
        val stream = checkNotNull(javaClass.getResourceAsStream("/text/normalize.tsv")) { "normalize.tsv missing" }
        stream.bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotEmpty() }
            .map { line ->
                val tab = line.indexOf('\t')
                require(tab >= 0) { "row without tab: $line" }
                line.substring(0, tab) to line.substring(tab + 1)
            }
    }

    @Test
    fun tsvHasAtLeast150Rows() {
        assertTrue(rows.size >= 150, "only ${rows.size} rows")
    }

    @Test
    fun tsvRowsNormalizeAsExpected() {
        val failures = rows.mapNotNull { (input, expected) ->
            val actual = TextNormalizer.normalize(input)
            if (actual == expected) null else "'$input' -> '$actual' (expected '$expected')"
        }
        assertTrue(failures.isEmpty(), "${failures.size} mismatches:\n" + failures.joinToString("\n"))
    }

    @Test
    fun expectedValuesAreFixedPoints() {
        val failures = rows.filter { (_, expected) -> TextNormalizer.normalize(expected) != expected }
        assertTrue(failures.isEmpty(), "not idempotent: $failures")
    }

    @Test
    fun anyWhitespaceCollapsesToSingleSpaces() {
        assertEquals("a b c d", TextNormalizer.normalize("a\nb\t c\r\n\u000b d"))
        assertEquals("", TextNormalizer.normalize(" \n\t "))
    }

    @Test
    fun blankExpectedValueIsRepresentable() {
        assertTrue(rows.any { it.second.isEmpty() })
        assertEquals("", TextNormalizer.normalize("!!!"))
    }
}
