package io.github.sodafmr.cardo.brain.text

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class WakeWordTest {
    @Test
    fun leadingReportsExclusiveEndOfMatchedVariant() {
        val m = WakeWord.leading("hey cardo set a timer")!!
        assertEquals("hey cardo", m.variant)
        assertEquals(9, m.endIndex)
    }

    @Test
    fun stripRemovesWakeWordAndOneSpace() {
        assertEquals("pon una alarma", WakeWord.strip("oye cardo pon una alarma"))
    }

    @Test
    fun stripDropsDefensiveLeadingCommaAndSpace() {
        assertEquals("hola", WakeWord.strip("cardo, hola"))
        assertEquals("hola", WakeWord.strip("cardo,hola"))
    }

    @Test
    fun ricardoAndLookalikesNeverMatch() {
        for (s in listOf("ricardo dice hola", "cardio", "cardio hola", "cardos", "cardos hola", "cardo's", "cardo-x", "cardo2")) {
            assertNull(WakeWord.leading(s), s)
            assertEquals(s, WakeWord.strip(s))
        }
    }

    @Test
    fun wakeWordAloneMatchesAndStripsToEmpty() {
        val m = WakeWord.leading("cardo")
        assertNotNull(m)
        assertEquals(5, m!!.endIndex)
        assertEquals("", WakeWord.strip("cardo"))
        assertEquals("", WakeWord.strip("hey cardo"))
    }

    @Test
    fun onlyTheFirstOccurrenceMatches() {
        val m = WakeWord.leading("ok cardo ok cardo llama a ana")!!
        assertEquals("ok cardo", m.variant)
        assertEquals(8, m.endIndex)
        assertEquals("ok cardo llama a ana", WakeWord.strip("ok cardo ok cardo llama a ana"))
        assertEquals("cardo", WakeWord.strip("cardo cardo"))
    }

    @Test
    fun wakeWordNotAtStartIsUntouched() {
        assertNull(WakeWord.leading("llama a cardo"))
        assertEquals("llama a cardo", WakeWord.strip("llama a cardo"))
        assertNull(WakeWord.leading("por favor hey cardo"))
    }

    @Test
    fun everyListedVariantMatches() {
        val variants = listOf(
            "cardo", "hey cardo", "hei cardo", "oye cardo", "oie cardo", "ok cardo",
            "kardo", "cardó", "car do",
        )
        for (v in variants) {
            val alone = WakeWord.leading(v)!!
            assertEquals(v, alone.variant)
            assertEquals(v.length, alone.endIndex)
            val withCommand = WakeWord.leading("$v llama a ana")!!
            assertEquals(v, withCommand.variant)
            assertEquals(v.length, withCommand.endIndex)
            assertEquals("llama a ana", WakeWord.strip("$v llama a ana"))
        }
    }

    @Test
    fun accentedVariantSurvivesNormalizationAndMatches() {
        val normalized = TextNormalizer.normalize("Cardó, ¿qué hora es?")
        assertEquals("cardó", WakeWord.leading(normalized)!!.variant)
        assertEquals("qué hora es", WakeWord.strip(normalized))
    }

    @Test
    fun preferredPartialsAreWholeWordsOnly() {
        assertNull(WakeWord.leading("hey cardos"))
        assertNull(WakeWord.leading("hey"))
        assertNull(WakeWord.leading(""))
        assertNull(WakeWord.leading("car dos"))
        assertNull(WakeWord.leading("okcardo"))
    }
}
