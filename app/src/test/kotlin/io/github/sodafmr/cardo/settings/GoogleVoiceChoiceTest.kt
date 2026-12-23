package io.github.sodafmr.cardo.settings

import io.github.sodafmr.cardo.brain.Lang
import org.junit.Assert.assertEquals
import org.junit.Test

class GoogleVoiceChoiceTest {
    @Test
    fun `Google's voice waits to be asked, and only speaks Spanish`() {
        assertEquals(false, CardoPrefs(lang = Lang.ES).googleSpeaks)
        assertEquals(true, CardoPrefs(lang = Lang.ES, googleVoice = true).googleSpeaks)
        assertEquals(false, CardoPrefs(googleVoice = true).googleSpeaks)
    }
}
