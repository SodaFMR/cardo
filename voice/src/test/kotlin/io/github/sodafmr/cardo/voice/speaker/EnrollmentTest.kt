package io.github.sodafmr.cardo.voice.speaker

import io.github.sodafmr.cardo.voice.ListeningEngines
import io.github.sodafmr.cardo.voice.VoiceLanguage
import io.github.sodafmr.cardo.voice.WakeText
import io.github.sodafmr.cardo.voice.audio.AudioSource
import io.github.sodafmr.cardo.voice.audio.SAMPLE_RATE
import io.github.sodafmr.cardo.voice.engine.EndpointDetector
import io.github.sodafmr.cardo.voice.engine.Sensitivity
import io.github.sodafmr.cardo.voice.engine.SpeakerEmbedder
import io.github.sodafmr.cardo.voice.engine.SpeechRecognizer
import io.github.sodafmr.cardo.voice.engine.WakeHit
import io.github.sodafmr.cardo.voice.engine.WakeWordDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnrollmentTest {
    /** One recording: quiet, then speech, then silence. The fakes read [text] and [voice] from here. */
    private class Take(
        val text: String,
        val seconds: Double,
        val loud: Float = 0.2f,
        val quiet: Float = 0.001f,
        val wakes: Boolean = true,
        val voice: FloatArray = ENROLLED,
    ) : AudioSource {
        private val blocks = List(25) { quiet } + List((seconds * 50).toInt()) { loud } + List(200) { 0f }
        private var at = 0
        override val deviceSampleRate = SAMPLE_RATE
        override val silenced = false
        override val available = true
        override fun start() = Unit
        override fun stop() = Unit
        override fun read(buffer: FloatArray): Int {
            if (at == blocks.size) return -1
            buffer.fill(blocks[at++])
            return buffer.size
        }
    }

    private lateinit var take: Take

    private val engines = object : ListeningEngines {
        override val wake = object : WakeWordDetector {
            override var sensitivity = Sensitivity.NORMAL
            override var bareName = false
            private var speech = 0
            override fun accept(samples: FloatArray, n: Int): WakeHit? {
                if (samples[0] == take.loud) speech++
                return if (take.wakes && speech == 30) WakeHit(1f, true) else null
            }
            override fun reset() {
                speech = 0
            }
            override fun close() = Unit
        }
        override val endpoint = object : EndpointDetector {
            override fun accept(samples: FloatArray, n: Int) = samples[0] == take.loud
            override fun reset() = Unit
            override fun close() = Unit
        }
        override val recognizer = object : SpeechRecognizer {
            override fun open() = object : SpeechRecognizer.Utterance {
                override fun accept(samples: FloatArray, n: Int) = ""
                override fun finish(silence: Int) = take.text
                override fun close() = Unit
            }
            override fun close() = Unit
        }
        override val wakeText = WakeText(VoiceLanguage.EN)
    }
    private val embedder = object : SpeakerEmbedder {
        override val modelId = "fake"
        override fun embed(samples: FloatArray) = take.voice
        override fun close() = Unit
    }
    private val enrollment = Enrollment(VoiceLanguage.EN, engines, embedder)

    private fun say(next: Take): EnrollmentStep {
        take = next
        return enrollment.record(next)
    }

    private fun problem(next: Take) = (say(next) as EnrollmentStep.Rejected).problem

    @Test
    fun `five good phrases make a profile that accepts the voice and rejects another`() {
        for (phrase in enrollment.phrases) {
            assertNull(enrollment.profile())
            assertEquals(EnrollmentStep.Accepted, say(Take(phrase, 2.0)))
        }
        assertNull(enrollment.current)
        val profile = checkNotNull(enrollment.profile())
        assertEquals(5, profile.phrases.size)

        val verifier = SpeakerVerifier(embedder, profile, Strictness.NORMAL)
        val speech = FloatArray(3 * SAMPLE_RATE) { 0.1f }
        take = Take("", 1.0, voice = ENROLLED)
        assertTrue(verifier.atWake(speech) && verifier.atEnd(speech))
        take = Take("", 1.0, voice = STRANGER)
        assertFalse(verifier.atWake(speech) || verifier.atEnd(speech))
    }

    @Test
    fun `each check has its own problem`() {
        assertEquals(EnrollmentProblem.TOO_SHORT, problem(Take("Hey Cardo", 0.4)))
        assertEquals(EnrollmentProblem.TOO_SHORT, problem(Take("", 0.0)))
        assertEquals(EnrollmentProblem.TOO_LOUD, problem(Take("Hey Cardo", 1.0, loud = 1f)))
        assertEquals(EnrollmentProblem.TOO_NOISY, problem(Take("Hey Cardo", 1.0, quiet = 0.1f)))
        assertEquals(EnrollmentProblem.OTHER_WORDS, problem(Take("Hello there", 1.0, wakes = false)))
        assertEquals(EnrollmentStep.Accepted, say(Take("Hey Cardo", 1.0)))
        assertEquals("a command needs more time", EnrollmentProblem.TOO_SHORT, problem(Take(enrollment.phrases[1], 1.0)))
        assertEquals(EnrollmentProblem.OTHER_WORDS, problem(Take("Hey Cardo, call my office", 2.0)))
        assertEquals(EnrollmentProblem.OTHER_VOICE, problem(Take(enrollment.phrases[1], 2.0, voice = STRANGER)))
        assertEquals(1, enrollment.current)
    }

    @Test
    fun `three failures on a phrase offer to skip it`() {
        val bad = { say(Take("no", 1.0, wakes = false)) as EnrollmentStep.Rejected }
        assertFalse(bad().maySkip)
        assertFalse(bad().maySkip)
        assertTrue(bad().maySkip)
        enrollment.skip()
        assertEquals(1, enrollment.current)
        assertFalse((say(Take("no", 2.0, wakes = false)) as EnrollmentStep.Rejected).maySkip)
        for (i in 1..4) say(Take(enrollment.phrases[i], 2.0))
        assertNotNull(enrollment.profile())
    }

    @Test
    fun `too few phrases make no profile`() {
        repeat(3) { enrollment.skip() }
        for (i in 3..4) say(Take(enrollment.phrases[i], 2.0))
        assertNull(enrollment.current)
        assertNull(enrollment.profile())
    }

    @Test
    fun `the phrase least like the rest is asked again at the end`() {
        // Each phrase is close enough to the ones before it, but the first one ends up far from most.
        val degrees = listOf(0.0, 60.0, 85.0, 90.0, 90.0)
        val steps = enrollment.phrases.zip(degrees) { phrase, angle ->
            val radians = Math.toRadians(angle)
            say(Take(phrase, 2.0, voice = floatArrayOf(Math.cos(radians).toFloat(), Math.sin(radians).toFloat())))
        }
        assertEquals(EnrollmentStep.Rejected(EnrollmentProblem.OTHER_VOICE, maySkip = false), steps.last())
        assertEquals(0, enrollment.current)
        assertEquals(EnrollmentStep.Accepted, say(Take(enrollment.phrases[0], 1.0, voice = STRANGER)))
        assertNotNull(enrollment.profile())
    }

    @Test
    fun `small recogniser mistakes are allowed`() {
        assertTrue(Enrollment.says("hey car, what's the wether tomorrow", "Hey Cardo, what's the weather tomorrow?"))
        assertTrue(Enrollment.says("Oye Cardo, pon un temporizador de 3 minutos", "Oye Cardo, pon un temporizador de tres minutos"))
        assertTrue(Enrollment.says("anything", "Oye Cardo"))
        assertFalse(Enrollment.says("Oye Cardo, pon la radio", "Oye Cardo, llama a mamá"))
    }

    private companion object {
        val ENROLLED = floatArrayOf(1f, 0f)
        val STRANGER = floatArrayOf(0f, 1f)
    }
}
