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
        private val normal = SpeakerThresholds(wake = 0.20f, phrase = 0.27f, sentence = 0.34f)
        private val strict = SpeakerThresholds(wake = 0.24f, phrase = 0.34f, sentence = 0.42f)

        /** Two phrases of one person during enrolment. */
        const val enrollment = 0.35f

        fun of(strictness: Strictness) = when (strictness) {
            Strictness.NORMAL -> normal
            Strictness.STRICT -> strict
        }
    }
}
