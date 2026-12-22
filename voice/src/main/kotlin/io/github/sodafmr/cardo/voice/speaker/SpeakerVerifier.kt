package io.github.sodafmr.cardo.voice.speaker

import io.github.sodafmr.cardo.voice.VoiceCheck
import io.github.sodafmr.cardo.voice.audio.SAMPLE_RATE
import io.github.sodafmr.cardo.voice.audio.dbfs
import io.github.sodafmr.cardo.voice.engine.SpeakerEmbedder

/** How close a voice must be. [NORMAL] accepts about one stranger in twenty, [STRICT] about one in a hundred. */
enum class Strictness { NORMAL, STRICT }

/**
 * Compares a voice with the enrolled one. It decides whether Cardo opens, and nothing else: a recording, a cloned voice or a
 * relative with a similar voice can pass, so the lock screen rules apply in every case.
 *
 * Scores and vectors are personal data and are never logged.
 */
class SpeakerVerifier(
    private val embedder: SpeakerEmbedder,
    private val profile: SpeakerProfile,
    strictness: Strictness,
) : VoiceCheck {
    private val limits = SpeakerThresholds.of(strictness)

    init {
        require(profile.modelId == embedder.modelId) { "The profile was made with another model" }
    }

    override fun atWake(phrase: FloatArray) = similarity(embedder.embed(phrase), profile.phrases) >= limits.wake

    override fun atEnd(speech: FloatArray): Boolean {
        val voiced = trimSilence(speech)
        val short = voiced.size < SHORT_SPEECH
        val score = similarity(embedder.embed(voiced), if (short) profile.phrases else profile.sentences)
        return score >= if (short) limits.phrase else limits.sentence
    }

    private companion object {
        const val SHORT_SPEECH = SAMPLE_RATE * 18 / 10
    }
}

private const val FRAME = SAMPLE_RATE / 40
private const val VOICED_RANGE_DB = 30f

/** [audio] from its first to its last 25 ms frame within 30 dB of the loudest one. */
internal fun trimSilence(audio: FloatArray): FloatArray {
    val levels = FloatArray(audio.size / FRAME) { dbfs(audio, it * FRAME, FRAME) }
    val limit = (levels.maxOrNull() ?: return audio) - VOICED_RANGE_DB
    val first = levels.indexOfFirst { it >= limit }
    val last = levels.indexOfLast { it >= limit }
    return audio.copyOfRange(first * FRAME, (last + 1) * FRAME)
}
