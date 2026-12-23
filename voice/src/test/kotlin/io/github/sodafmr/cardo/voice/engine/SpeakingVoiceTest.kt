package io.github.sodafmr.cardo.voice.engine

import io.github.sodafmr.cardo.voice.Speaker
import io.github.sodafmr.cardo.voice.VoiceChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeakingVoiceTest {
    private val events = mutableListOf<String>()

    private inner class Model(private val who: Speaker) : VoiceModel {
        override val sampleRate = 24_000
        override var spent = false

        override fun generate(text: String, onAudio: (FloatArray) -> Boolean) = Unit

        override fun close() {
            events += "close $who"
        }
    }

    @Test
    fun `another speaker takes the place of the one before`() = runBlocking {
        var who = Speaker.WOMAN
        val voice = SpeakingVoice(Dispatchers.Unconfined, { VoiceChoice(who) }) { events += "load ${it.speaker}"; Model(it.speaker) }
        voice.prepare()
        voice.prepare()
        who = Speaker.MAN
        voice.prepare()
        voice.close()
        assertEquals(listOf("load WOMAN", "close WOMAN", "load MAN", "close MAN"), events)
    }

    @Test
    fun `a voice that failed loads again`() = runBlocking {
        val models = mutableListOf<Model>()
        val voice = SpeakingVoice(Dispatchers.Unconfined, { VoiceChoice() }) { Model(it.speaker).also(models::add) }
        voice.prepare()
        models.single().spent = true
        voice.prepare()
        voice.prepare()
        assertEquals(2, models.size)
        assertEquals(listOf("close WOMAN"), events)
    }
}
