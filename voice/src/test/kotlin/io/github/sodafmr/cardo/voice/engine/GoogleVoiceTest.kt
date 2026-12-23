package io.github.sodafmr.cardo.voice.engine

import io.github.sodafmr.cardo.voice.Speaker
import io.github.sodafmr.cardo.voice.VoiceLanguage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class GoogleVoiceTest {
    private val heard = mutableListOf<FloatArray>()

    @Test
    fun `audio of any length comes out in whole slices`() {
        val slices = Slices(2) { heard += it; true }
        slices.add(byteArrayOf(0, 64, 0))
        slices.add(byteArrayOf(-64, 0, 64))
        slices.end()
        assertEquals(listOf(2, 2), heard.map { it.size })
        assertArrayEquals(floatArrayOf(.5f, -.5f), heard[0], 0f)
        assertArrayEquals(floatArrayOf(.5f, 0f), heard[1], 0f)
    }

    @Test
    fun `English has no voice of Google`() {
        val own = object : VoiceModel {
            override val sampleRate = 24_000

            override fun generate(text: String, onAudio: (FloatArray) -> Boolean) = Unit

            override fun close() = Unit
        }
        val context = RuntimeEnvironment.getApplication()
        assertSame(own, GoogleVoice.openOr(context, VoiceLanguage.EN, Speaker.WOMAN) { own })
    }
}
