package io.github.sodafmr.cardo.voice.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.res.AssetManager
import org.json.JSONObject
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer

/**
 * A Piper voice. The model writes the whole sentence as a plan of 86 frames a second and then turns the plan into audio, which takes
 * longer. Here it is cut between both steps, so that the audio comes in pieces and the first one is ready early.
 *
 * [path] is the published `.onnx` file, with its `.onnx.json` next to it. It is read in place, so it must not be compressed in the APK.
 * [phonemes] writes a text with the symbols that the voice learned.
 */
class PiperVoice(
    assets: AssetManager,
    path: String,
    private val clean: (String) -> String,
    private val phonemes: (String) -> String,
    private val gain: Float = 1f,
    threads: Int = 2,
) : VoiceModel {
    private val env = OrtEnvironment.getEnvironment()
    private val symbols: PiperSymbols
    private val scales: FloatArray
    private val planner: OrtSession
    private val decoder: OrtSession
    override val sampleRate: Int

    init {
        val about = JSONObject(assets.open("$path.json").use { it.readBytes() }.decodeToString())
        sampleRate = about.getJSONObject("audio").getInt("sample_rate")
        val ids = about.getJSONObject("phoneme_id_map")
        symbols = PiperSymbols(ids.keys().asSequence().associateWith { ids.getJSONArray(it).getLong(0) })
        scales = about.getJSONObject("inference").let { i ->
            FloatArray(3) { i.getDouble(arrayOf("noise_scale", "length_scale", "noise_w")[it]).toFloat() }
        }
        val (first, second) = OnnxCut.cut(readInPlace(assets, path), "/dec/")
        voiceOptions(threads).use { options ->
            planner = env.createSession(first, options)
            decoder = try {
                env.createSession(second, options)
            } catch (e: Throwable) {
                planner.close()
                throw e
            }
        }
    }

    override fun generate(text: String, onAudio: (FloatArray) -> Boolean) {
        for (sentence in sentences(clean(text)) { it.length <= LONGEST_TEXT }) {
            if (sentence.any { it.isLetter() } && !say(symbols.of(phonemes(sentence)), onAudio)) return
        }
    }

    private fun say(ids: LongArray, onAudio: (FloatArray) -> Boolean): Boolean {
        val plan = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, ids.size.toLong())).use { input ->
            OnnxTensor.createTensor(env, longArrayOf(ids.size.toLong())).use { length ->
                OnnxTensor.createTensor(env, scales).use { scales ->
                    planner.run(mapOf("input" to input, "input_lengths" to length, "scales" to scales)).use {
                        val value = it.get(0) as OnnxTensor
                        FrameTable(value.floatBuffer, value.info.shape[1].toInt(), value.info.shape[2].toInt())
                    }
                }
            }
        }
        return pieces(plan.count).all { (from, to) -> onAudio(decode(plan, from, to)) }
    }

    /** The audio of the frames [from] until [to]. It looks at [REACH] more to each side, so that the seams are exact. */
    private fun decode(plan: FrameTable, from: Int, to: Int): FloatArray {
        val a = maxOf(0, from - REACH)
        val b = minOf(plan.count, to + REACH)
        val shape = longArrayOf(1, plan.size.toLong(), (b - a).toLong())
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(plan.part(a, b)), shape).use { input ->
            decoder.run(mapOf(decoder.inputNames.single() to input)).use { result ->
                val audio = (result.get(0) as OnnxTensor).floatBuffer
                audio.position((from - a) * HOP)
                FloatArray((to - from) * HOP).also { out ->
                    audio.get(out)
                    for (i in out.indices) out[i] = (out[i] * gain).coerceIn(-1f, 1f)
                }
            }
        }
    }

    override fun close() {
        planner.close()
        decoder.close()
    }

    /** [count] frames of [size] numbers, stored number by number. */
    private class FrameTable(values: FloatBuffer, val size: Int, val count: Int) {
        private val all = FloatArray(values.remaining()).also { values.get(it) }

        fun part(from: Int, to: Int) = FloatArray(size * (to - from)).also { out ->
            for (row in 0 until size) all.copyInto(out, row * (to - from), row * count + from, row * count + to)
        }
    }

    internal companion object {
        /** Samples in a frame, and how many frames to each side change a sample. */
        private const val HOP = 256
        private const val REACH = 12

        /** Letters in one go. The plan of a longer sentence would take too long. */
        private const val LONGEST_TEXT = 140

        /** Frames in each piece. The first are short, so that Cardo starts to speak soon. */
        private val CHUNKS = intArrayOf(16, 24, 40, 60)

        fun pieces(frames: Int): List<Pair<Int, Int>> {
            val out = ArrayList<Pair<Int, Int>>()
            var at = 0
            while (at < frames) {
                var to = minOf(frames, at + CHUNKS[minOf(out.size, CHUNKS.lastIndex)])
                if (frames - to < CHUNKS[0] / 2) to = frames
                out += at to to
                at = to
            }
            return out
        }
    }
}

/** The numbers of the phonemes in a Piper voice. */
internal class PiperSymbols(private val ids: Map<String, Long>) {
    fun of(phonemes: String): LongArray {
        val out = arrayListOf(START, SPACER)
        val text = Normalizer.normalize(phonemes, Normalizer.Form.NFD)
        var at = 0
        while (at < text.length) {
            // Some voices have one number for a diphthong.
            val length = if (at + 2 <= text.length && text.substring(at, at + 2) in ids) 2 else 1
            ids[text.substring(at, at + length)]?.let {
                out += it
                out += SPACER
            }
            at += length
        }
        out += END
        return out.toLongArray()
    }

    private companion object {
        const val SPACER = 0L
        const val START = 1L
        const val END = 2L
    }
}
