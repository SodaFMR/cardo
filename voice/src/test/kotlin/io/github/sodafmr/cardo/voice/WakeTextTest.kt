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
        assertEquals("set a timer.", english.command("Hey Cardo, set a timer.", sure = false))
        assertEquals("¿qué tiempo hará?", spanish.command("Oye, Cardo, ¿qué tiempo hará?", sure = false))
        assertEquals("", spanish.command("¡Oye cardó!", sure = false))
        assertEquals("play music", english.command("hey car do play music", sure = false))
    }

    @Test
    fun `words that sound less similar need a sure hit`() {
        assertEquals("set a timer", english.command("Hey Carter, set a timer", sure = false))
        assertEquals("is open", english.command("The car door is open", sure = true))
        assertNull(english.command("The car door is open", sure = false))
        assertEquals("gracias", spanish.command("Hoy Ricardo gracias", sure = false))
        assertEquals("palabra", spanish.command("Y a cada palabra", sure = true))
        assertNull(spanish.command("Y a cada palabra", sure = false))
    }

    @Test
    fun `other words are never the phrase`() {
        for (text in listOf("", "Hey", "Hey, how are you", "What is the time", "Hey Carlos, come here")) {
            assertNull(text, english.command(text, sure = true))
        }
        for (text in listOf("", "Oye", "Oye Carmen, ven", "Oye, Carlos, ven", "Oye Karla", "¿Qué hora es?", "Hoy hace calor")) {
            assertNull(text, spanish.command(text, sure = true))
        }
    }

    @Test
    fun `the name alone has less room for mistakes`() {
        assertEquals("pon música", spanish.command("Cardo, pon música", sure = false))
        assertNull(spanish.command("Claro, pon música", sure = true))
        assertEquals(1f, spanish.closest("Cardo").distance)
    }

    /** The limits were measured with the Python twin, so both must give the same distances. */
    @Test
    fun `gives the distances of the measured version`() {
        val lines = javaClass.getResource("/wake_text.tsv")!!.readText().trimEnd('\n').split('\n').map { it.split('\t') }
        assertNotNull(lines.find { it[0] == "es" })
        for ((language, text, distance, end) in lines) {
            val match = (if (language == "en") english else spanish).closest(text)
            assertEquals(text, distance.toFloat(), match.distance.coerceAtMost(99f))
            assertEquals(text, end.toInt(), match.end)
        }
    }
}
