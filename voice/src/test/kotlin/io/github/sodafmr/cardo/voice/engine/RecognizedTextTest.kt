package io.github.sodafmr.cardo.voice.engine

import io.github.sodafmr.cardo.voice.VoiceLanguage.EN
import io.github.sodafmr.cardo.voice.VoiceLanguage.ES
import org.junit.Assert.assertEquals
import org.junit.Test

class RecognizedTextTest {
    @Test
    fun wordsWrittenInTwoAreJoined() {
        assertEquals("Call the dentist tomorrow at five PM.", corrected("Call the dentist to morrow at five PM.", EN))
        assertEquals("Tonight at nine", corrected("To night at nine", EN))
        assertEquals("Go to Nightingale Road tomorrow", corrected("Go to Nightingale Road tomorrow", EN))
    }

    @Test
    fun wifiIsNotAWifeInSpanishOnly() {
        assertEquals("Apaga el wifi.", corrected("Apaga el wife.", ES))
        assertEquals("Call my wife.", corrected("Call my wife.", EN))
    }
}
