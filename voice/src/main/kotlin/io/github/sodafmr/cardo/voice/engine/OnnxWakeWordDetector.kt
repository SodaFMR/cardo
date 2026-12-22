package io.github.sodafmr.cardo.voice.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import io.github.sodafmr.cardo.voice.audio.SAMPLE_RATE
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Scores from which a hit is worth checking ([possible]) and from which it needs no check ([certain]). */
data class WakeThresholds(val possible: Float, val certain: Float)

/**
 * The dedicated wake model of one language. It takes 80 ms of audio and its own state, and returns one score for the phrase and one
 * for the name alone. [quietState] is the state after silence, where every stream starts.
 */
class OnnxWakeWordDetector(
    model: ByteArray,
    quietState: ByteArray,
    private val phrase: Map<Sensitivity, WakeThresholds>,
    private val name: Map<Sensitivity, WakeThresholds>,
) : WakeWordDetector {
    override var sensitivity = Sensitivity.NORMAL
    override var bareName = false

    private val env = OrtEnvironment.getEnvironment()
    private val session = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(1)
        options.setInterOpNumThreads(1)
        env.createSession(model, options)
    }
    private val quiet = floats(quietState.size / Float.SIZE_BYTES).also {
        it.put(ByteBuffer.wrap(quietState).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()).rewind()
    }
    private val audio = floats(STEP)
    private val state = floats(quiet.capacity())
    private var pending = 0
    private var rest = 0

    init {
        reset()
    }

    override fun accept(samples: FloatArray, n: Int): WakeHit? {
        var hit: WakeHit? = null
        var at = 0
        while (at < n) {
            val count = minOf(STEP - pending, n - at)
            for (i in 0 until count) audio.put(pending + i, samples[at + i])
            pending += count
            at += count
            if (pending == STEP) {
                pending = 0
                hit = step() ?: hit
            }
        }
        return hit
    }

    private fun step(): WakeHit? {
        val scores = OnnxTensor.createTensor(env, audio.rewind() as FloatBuffer, longArrayOf(1, STEP.toLong())).use { a ->
            OnnxTensor.createTensor(env, state.rewind() as FloatBuffer, longArrayOf(1, state.capacity().toLong())).use { s ->
                session.run(mapOf("audio" to a, "state" to s)).use { result ->
                    state.rewind()
                    state.put((result.get("next").get() as OnnxTensor).floatBuffer)
                    (result.get("score").get() as OnnxTensor).floatBuffer.let { floatArrayOf(it.get(0), it.get(1)) }
                }
            }
        }
        if (rest > 0) {
            rest--
            return null
        }
        val best = listOfNotNull(
            hit(scores[0], phrase.getValue(sensitivity)),
            if (bareName) hit(scores[1], name.getValue(sensitivity)) else null,
        ).maxWithOrNull(compareBy({ it.certain }, { it.score })) ?: return null
        // The score stays high for several steps after the phrase. A doubtful hit may still become certain.
        if (best.certain) rest = REST_STEPS
        return best
    }

    private fun hit(score: Float, limits: WakeThresholds) =
        if (score >= limits.possible) WakeHit(score, certain = score >= limits.certain) else null

    override fun reset() {
        quiet.rewind()
        state.rewind()
        state.put(quiet)
        pending = 0
        rest = 0
    }

    override fun close() = session.close()

    private companion object {
        const val STEP = SAMPLE_RATE * 8 / 100
        const val REST_STEPS = 12

        fun floats(n: Int): FloatBuffer = ByteBuffer.allocateDirect(n * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer()
    }
}
