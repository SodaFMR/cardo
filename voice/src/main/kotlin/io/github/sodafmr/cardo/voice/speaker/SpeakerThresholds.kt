package io.github.sodafmr.cardo.voice.speaker

/** Similarity limits measured with the chosen model. See `docs/benchmarks/voice-bakeoff.md`. */
internal class SpeakerThresholds private constructor(
    /** For the quick look at the wake phrase. Low, because the decision comes later. */
    val wake: Float,
    /** For the wake phrase alone, about one second. */
    val phrase: Float,
    /** For the phrase and a command. */
    val sentence: Float,
) {
    companion object {
        private val normal = SpeakerThresholds(wake = 0.25f, phrase = 0.40f, sentence = 0.45f)
        private val strict = SpeakerThresholds(wake = 0.30f, phrase = 0.50f, sentence = 0.55f)

        /** Two phrases of one person during enrolment. */
        const val enrollment = 0.45f

        fun of(strictness: Strictness) = when (strictness) {
            Strictness.NORMAL -> normal
            Strictness.STRICT -> strict
        }
    }
}
