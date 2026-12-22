package io.github.sodafmr.cardo.voice.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class RecognizedTextTest {
    @Test
    fun wordsWrittenInTwoAreJoined() {
        assertEquals("Call the dentist tomorrow at five PM.", joined("Call the dentist to morrow at five PM."))
        assertEquals("Tonight at nine", joined("To night at nine"))
        assertEquals("Go to Nightingale Road tomorrow", joined("Go to Nightingale Road tomorrow"))
    }
}
