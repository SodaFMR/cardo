package io.github.sodafmr.cardo.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WakeTextTest {
    private val english = WakeText(VoiceLanguage.EN)
    private val spanish = WakeText(VoiceLanguage.ES)

    @Test
    fun `returns the words after the phrase`() {
        assertEquals("set a timer.", english.command("Hey Cardo, set a timer.", bareName = false, sure = false))
        assertEquals("¿qué tiempo hará?", spanish.command("Oye, Cardo, ¿qué tiempo hará?", bareName = false, sure = false))
        assertEquals("", spanish.command("¡Oye cardó!", bareName = false, sure = false))
        assertEquals("play music", english.command("hey car do play music", bareName = false, sure = false))
    }

    @Test
    fun `words that only sound similar need a sure hit`() {
        assertEquals("set a timer", english.command("Hey Carter, set a timer", bareName = false, sure = true))
        assertNull(english.command("Hey Carter, set a timer", bareName = false, sure = false))
        assertEquals("gracias", spanish.command("Hoy Ricardo gracias", bareName = false, sure = true))
        assertNull(spanish.command("Hoy Ricardo gracias", bareName = false, sure = false))
    }

    @Test
    fun `other words are never the phrase`() {
        for (text in listOf("", "Hey", "Hey, how are you", "What is the time", "The car door is open")) {
            assertNull(text, english.command(text, bareName = false, sure = true))
        }
        for (text in listOf("", "Oye", "Oye Carmen, ven", "¿Qué hora es?", "Hoy hace calor")) {
            assertNull(text, spanish.command(text, bareName = false, sure = true))
        }
    }

    @Test
    fun `the name alone counts with the setting`() {
        assertEquals("pon música", spanish.command("Cardo, pon música", bareName = true, sure = false))
        assertEquals("pon música", spanish.command("Oye Cardo, pon música", bareName = true, sure = false))
        assertEquals(0f, spanish.closest("Cardo", bareName = true).distance)
        assertEquals(1f, spanish.closest("Cardo", bareName = false).distance)
    }

    /** The limits were measured with the Python twin, so both must give the same distances. */
    @Test
    fun `gives the distances of the measured version`() {
        val lines = javaClass.getResource("/wake_text.tsv")!!.readText().trimEnd('\n').split('\n').map { it.split('\t') }
        assertNotNull(lines.find { it[0] == "es" })
        for ((language, bare, text, distance, end) in lines) {
            val match = (if (language == "en") english else spanish).closest(text, bare == "1")
            assertEquals(text, distance.toFloat(), match.distance.coerceAtMost(99f))
            assertEquals(text, end.toInt(), match.end)
        }
    }
}
