package io.github.sodafmr.cardo.settings

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.net.NetMode
import org.junit.Assert.assertEquals
import org.junit.Test

class GoogleVoiceChoiceTest {
    private val spanish = CardoPrefs(lang = Lang.ES)

    @Test
    fun `Cardo starts with it, and Cardo Offline waits to be asked`() {
        assertEquals(true, spanish.wantsGoogleVoice(NetMode.entries.toSet()))
        assertEquals(false, spanish.wantsGoogleVoice(setOf(NetMode.OFFLINE)))
        assertEquals(true, spanish.copy(googleVoice = true).wantsGoogleVoice(setOf(NetMode.OFFLINE)))
        assertEquals(false, spanish.copy(googleVoice = false).wantsGoogleVoice(NetMode.entries.toSet()))
    }

    @Test
    fun `it only speaks Spanish`() = assertEquals(false, CardoPrefs(googleVoice = true).wantsGoogleVoice(NetMode.entries.toSet()))
}
