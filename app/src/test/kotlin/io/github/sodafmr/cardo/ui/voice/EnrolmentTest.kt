package io.github.sodafmr.cardo.ui.voice

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.testing.FakeOwnerVoice
import io.github.sodafmr.cardo.ui.voice.Enrolment.Step
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnrolmentTest {
    private val phrases = listOf("one", "two", "three", "four", "five")

    @Test
    fun fiveAcceptedPhrasesLeadToSaving() {
        var state = Enrolment(5).start()
        repeat(5) { index ->
            assertEquals(Step.LISTENING, state.step)
            assertEquals(index, state.index)
            assertEquals(index, state.accepted)
            state = state.heard(PhraseResult.ACCEPTED)
            assertEquals(index + 1, state.accepted)
            state = state.next()
        }
        assertEquals(Step.SAVING, state.step)
        assertEquals(5, state.accepted)
        assertEquals(Step.DONE, state.saved(true).step)
        assertEquals(Step.FAILED, state.saved(false).step)
    }

    @Test
    fun aRefusedPhraseIsSaidAgainAndDoesNotCount() {
        for (problem in PhraseResult.entries - PhraseResult.ACCEPTED) {
            val refused = Enrolment(5).start().heard(problem)
            assertEquals(Step.PROBLEM, refused.step)
            assertEquals(problem, refused.problem)
            assertEquals(0, refused.accepted)
            val again = refused.retry()
            assertEquals(Step.LISTENING, again.step)
            assertEquals(0, again.index)
            assertEquals(null, again.problem)
        }
    }

    @Test
    fun afterThreeFailuresOnOnePhraseItSuggestsLeavingIt() {
        var state = Enrolment(5).start()
        repeat(2) { state = state.heard(PhraseResult.TOO_NOISY).retry() }
        assertFalse(state.suggestsSkipping)
        state = state.heard(PhraseResult.TOO_NOISY)
        assertTrue(state.suggestsSkipping)
        // An accepted phrase starts the count again.
        assertFalse(state.retry().heard(PhraseResult.ACCEPTED).next().suggestsSkipping)
    }

    @Test
    fun theRunnerHearsEveryPhraseOnceAndSaves() = runTest {
        val voice = FakeOwnerVoice()
        val runner = EnrolmentRunner(voice, phrases, Lang.EN)
        runner.start()
        while (runner.state.step !in setOf(Step.DONE, Step.FAILED)) runner.advance()
        assertEquals(phrases, voice.heard)
        assertEquals(Step.DONE, runner.state.step)
        assertTrue(voice.enrolled.value)
        assertEquals(0f, runner.level())
    }

    @Test
    fun theRunnerRepeatsARefusedPhraseAndForgetsWhatItHeardWhenLeft() = runTest {
        val voice = FakeOwnerVoice(PhraseResult.ACCEPTED, PhraseResult.NOT_THE_PHRASE)
        val runner = EnrolmentRunner(voice, phrases, Lang.ES)
        runner.start()
        repeat(3) { runner.advance() } // heard, pause, heard
        assertEquals(Step.PROBLEM, runner.state.step)
        assertEquals("two", runner.phrase)
        runner.retry()
        runner.advance()
        assertEquals(listOf("one", "two", "two"), voice.heard)
        val before = voice.discarded
        runner.cancel()
        assertEquals(before + 1, voice.discarded)
    }

    @Test
    fun aFailedSaveStartsOverFromTheFirstPhrase() = runTest {
        val voice = FakeOwnerVoice(saves = false)
        val runner = EnrolmentRunner(voice, phrases, Lang.EN)
        runner.start()
        while (runner.state.step !in setOf(Step.DONE, Step.FAILED)) runner.advance()
        assertEquals(Step.FAILED, runner.state.step)
        assertFalse(voice.enrolled.value)
        runner.retry()
        assertEquals(Step.LISTENING, runner.state.step)
        assertEquals(0, runner.state.index)
    }
}
