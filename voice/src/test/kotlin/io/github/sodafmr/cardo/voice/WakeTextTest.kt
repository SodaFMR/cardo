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
        assertEquals("set a timer.", english.command("Hey Cardo, set a timer.", WakeText.UNSURE))
        assertEquals("¿qué tiempo hará?", spanish.command("Oye, Cardo, ¿qué tiempo hará?", WakeText.UNSURE))
        assertEquals("", spanish.command("¡Oye cardó!", WakeText.UNSURE))
        assertEquals("play music", english.command("hey car do play music", WakeText.UNSURE))
        assertEquals("had a timer", english.command("Eight Cardos had a timer", WakeText.CONFIRMED))
        assertEquals("cargo los datos", spanish.command("Oye Cardo, cargo los datos", WakeText.UNSURE))
    }

    @Test
    fun `how close the words must be depends on what is already known`() {
        assertEquals("set a timer", english.command("Hey Carter, set a timer", WakeText.UNSURE))
        assertEquals("is open", english.command("The car door is open", WakeText.SURE))
        assertNull(english.command("The car door is open", WakeText.UNSURE))
        assertEquals("gracias", spanish.command("Hoy Ricardo gracias", WakeText.UNSURE))
        assertEquals("palabra", spanish.command("Y a cada palabra", WakeText.SURE))
        assertNull(spanish.command("Y a cada palabra", WakeText.UNSURE))
        assertNull(spanish.command("Hoy ha quedado linterna encendida", WakeText.SURE))
        assertEquals("linterna encendida", spanish.command("Hoy ha quedado linterna encendida", WakeText.CONFIRMED))
    }

    @Test
    fun `other words are never the phrase`() {
        for (text in listOf("", "Hey", "Hey, how are you", "What is the time")) {
            assertNull(text, english.command(text, WakeText.SURE))
        }
        for (text in listOf("", "Oye", "¿Qué hora es?", "Hoy hace calor")) {
            assertNull(text, spanish.command(text, WakeText.SURE))
        }
    }

    @Test
    fun `somebody else is being called`() {
        assertNull(english.command("Hey Carlos, come here", WakeText.CONFIRMED))
        for (text in listOf("Oye Carmen, ven", "Oye, Carlos, ven", "Oye Karla")) assertNull(text, spanish.command(text, WakeText.CONFIRMED))
        assertEquals("llama a Carlos", spanish.command("Oye Cardo, llama a Carlos", WakeText.UNSURE))
    }

    @Test
    fun `the name alone has less room for mistakes`() {
        assertEquals("pon música", spanish.command("Cardo, pon música", WakeText.UNSURE))
        assertNull(spanish.command("Claro, pon música", WakeText.SURE))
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
