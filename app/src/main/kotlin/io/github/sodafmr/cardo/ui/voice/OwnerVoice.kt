package io.github.sodafmr.cardo.ui.voice

import io.github.sodafmr.cardo.brain.Lang
import kotlinx.coroutines.flow.StateFlow

/** How one spoken phrase of the voice step went. */
enum class PhraseResult { ACCEPTED, TOO_QUIET, TOO_NOISY, TOO_LOUD, TOO_SHORT, NOT_THE_PHRASE, DIFFERENT_VOICE, NO_MICROPHONE }

/**
 * The owner's voice as the screens see it. The engine that listens and compares is outside the screens; they only
 * start a phrase, show its level and read how it went. No audio comes out of [listen]: what [save] keeps is the
 * voiceprint, encrypted on the phone.
 */
interface OwnerVoice {
    /** True while a voiceprint is stored. */
    val enrolled: StateFlow<Boolean>

    /**
     * Listens once for [phrase] in [lang] and judges it. [onLevel] gets the microphone level, 0 to 1, while it
     * listens. Cancelling the call stops the microphone.
     */
    suspend fun listen(phrase: String, lang: Lang, onLevel: (Float) -> Unit): PhraseResult

    /** Builds the voiceprint from the accepted phrases and stores it. False when it could not. */
    suspend fun save(lang: Lang): Boolean

    /** Forgets the phrases heard so far without storing anything. */
    fun discard()

    /** Deletes the stored voiceprint. */
    suspend fun delete()
}

/**
 * Where the voice step is: which of the phrases is being said and how the last try went. Every change is one of the
 * functions below, so the order of the step is tested without a microphone.
 *
 * @param index the phrase being said, from 0.
 * @param problem why the last try was not accepted, while [step] is [Step.PROBLEM].
 * @param failures tries in a row that were not accepted on this phrase.
 */
data class Enrolment(val count: Int, val step: Step = Step.INTRO, val index: Int = 0, val problem: PhraseResult? = null, val failures: Int = 0) {
    enum class Step { INTRO, LISTENING, ACCEPTED, PROBLEM, SAVING, DONE, FAILED }

    /** Phrases accepted so far. */
    val accepted: Int
        get() = when (step) {
            Step.ACCEPTED -> index + 1
            Step.SAVING, Step.DONE, Step.FAILED -> count
            else -> index
        }

    /** After this many failed tries on one phrase the step suggests leaving it for later. */
    val suggestsSkipping: Boolean get() = failures >= FAILURES_BEFORE_SKIP

    fun start(): Enrolment = copy(step = Step.LISTENING, index = 0, problem = null, failures = 0)

    fun heard(result: PhraseResult): Enrolment =
        if (result == PhraseResult.ACCEPTED) copy(step = Step.ACCEPTED, problem = null, failures = 0)
        else copy(step = Step.PROBLEM, problem = result, failures = failures + 1)

    /** Says the same phrase again. */
    fun retry(): Enrolment = copy(step = Step.LISTENING, problem = null)

    /** From an accepted phrase to the next one, or to saving after the last. */
    fun next(): Enrolment = if (index + 1 < count) copy(step = Step.LISTENING, index = index + 1) else copy(step = Step.SAVING)

    fun saved(ok: Boolean): Enrolment = copy(step = if (ok) Step.DONE else Step.FAILED)

    companion object {
        const val FAILURES_BEFORE_SKIP = 3
    }
}
