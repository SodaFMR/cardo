package io.github.sodafmr.cardo.voice.speaker

import io.github.sodafmr.cardo.voice.VoiceLanguage
import kotlin.math.sqrt

/**
 * The enrolled voice: one unit vector per enrolment phrase, taken from the wake phrase alone ([phrases]) and from the whole
 * recording ([sentences]). Short audio is compared with short audio.
 */
class SpeakerProfile(
    val language: VoiceLanguage,
    val modelId: String,
    val phrases: List<FloatArray>,
    val sentences: List<FloatArray>,
) {
    init {
        require(phrases.isNotEmpty() && sentences.isNotEmpty()) { "A profile needs at least one vector of each kind" }
        val size = phrases.first().size
        require((phrases + sentences).all { it.size == size }) { "All vectors must have the same size" }
    }

    /** Never prints the vectors. */
    override fun toString() = "SpeakerProfile(${language.tag}, ${phrases.size}+${sentences.size})"
}

/** [vector] scaled to length one. */
internal fun unit(vector: FloatArray): FloatArray {
    val length = sqrt(vector.sumOf { (it * it).toDouble() }).toFloat()
    return if (length > 0f) FloatArray(vector.size) { vector[it] / length } else vector.copyOf()
}

/** The mean cosine between [voice] and the enrolled vectors. The maximum would let one bad phrase accept strangers. */
internal fun similarity(voice: FloatArray, enrolled: List<FloatArray>): Float {
    val v = unit(voice)
    return enrolled.map { e -> v.indices.sumOf { (v[it] * e[it]).toDouble() } }.average().toFloat()
}
