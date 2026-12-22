package io.github.sodafmr.cardo.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WakeTextTest {
    private val english = WakeText(VoiceLanguage.EN)
    private val spanish = WakeText(VoiceLanguage.ES)

    @Test
    fun `returns the words after the phrase`() {
        assertEquals("set a timer.", english.command("Hey Cardo, set a timer.", bareName = false))
        assertEquals("¿qué tiempo hará?", spanish.command("Oye, Cardo, ¿qué tiempo hará?", bareName = false))
        assertEquals("", spanish.command("¡Oye cardó!", bareName = false))
        assertEquals("play music", english.command("hey car do play music", bareName = false))
    }

    @Test
    fun `only the phrase of the language counts`() {
        assertNull(english.command("Oye Cardo, pon música", bareName = false))
        assertNull(spanish.command("Hey Cardo, play music", bareName = false))
        assertNull(english.command("Hey Ricardo, how are you", bareName = false))
        assertNull(english.command("Hey", bareName = false))
        assertNull(english.command("", bareName = true))
    }

    @Test
    fun `the name alone needs the setting`() {
        assertNull(spanish.command("Cardo, pon música", bareName = false))
        assertEquals("pon música", spanish.command("Cardo, pon música", bareName = true))
        assertEquals("pon música", spanish.command("Oye Cardo, pon música", bareName = true))
        assertNull(spanish.command("cardos secos", bareName = true))
    }
}
