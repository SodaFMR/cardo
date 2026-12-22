package io.github.sodafmr.cardo.voice.engine

import io.github.sodafmr.cardo.voice.Speaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeakingVoiceTest {
    private val events = mutableListOf<String>()

    private inner class Model(private val who: Speaker) : VoiceModel {
        override val sampleRate = 24_000

        override fun generate(text: String, onAudio: (FloatArray) -> Boolean) = Unit

        override fun close() {
            events += "close $who"
        }
    }

    @Test
    fun `another speaker takes the place of the one before`() = runBlocking {
        var who = Speaker.WOMAN
        val voice = SpeakingVoice(Dispatchers.Unconfined, { who }) { events += "load $it"; Model(it) }
        voice.prepare()
        voice.prepare()
        who = Speaker.MAN
        voice.prepare()
        voice.close()
        assertEquals(listOf("load WOMAN", "close WOMAN", "load MAN", "close MAN"), events)
    }
}
