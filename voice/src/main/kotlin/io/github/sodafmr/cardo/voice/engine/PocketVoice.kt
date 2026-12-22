package io.github.sodafmr.cardo.voice.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.res.AssetManager
import android.util.Half
import io.github.sodafmr.cardo.voice.VoiceLanguage
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.nio.channels.FileChannel
import java.util.Random
import kotlin.math.sqrt

/**
 * Pocket TTS. A transformer reads the text and writes one frame of 80 ms at a time, a small network gives the frame its sound and
 * a decoder turns the frames into audio, so the first words are ready long before the last ones. [voice] is a file with what the
 * transformer remembers after hearing the chosen speaker, made by `ml/voice/cardo_voice/pocket_voice.py`.
 *
 * [folder] holds the published files of one language. They are read in place, so they must not be compressed in the APK.
 */
class PocketVoice(assets: AssetManager, language: VoiceLanguage, folder: String, voice: String, threads: Int = 2) : VoiceModel {
    private val env = OrtEnvironment.getEnvironment()
    private val opened = ArrayList<AutoCloseable>()
    private val about = JSONObject(assets.open("$folder/bundle.json").use { it.readBytes() }.decodeToString())
    private val tokenizer = PieceTokenizer(assets.open("$folder/tokenizer.model").use { it.readBytes() })
    private val frameSize = about.getInt("latent_dim")
    private val framesPerSecond = about.getDouble("frame_rate")
    private val conditioner: OrtSession
    private val flow: OrtSession
    private val speaker: Memory
    private val decoder: Memory
    private val voiceFrames: Int
    private val random = Random()
    private val spoken = SpokenText(language)

    override val sampleRate = about.getInt("sample_rate")

    init {
        try {
            OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(threads)
                options.setInterOpNumThreads(1)
                // Threads that wait in a loop would use the battery between frames.
                options.addConfigEntry("session.intra_op.allow_spinning", "0")
                fun load(name: String, change: (ByteBuffer) -> ByteBuffer = { it }) =
                    env.createSession(change(read(assets, "$folder/$name")), options).also { opened += it }
                conditioner = load("text_conditioner_int8.onnx")
                flow = load("flow_lm_flow_int8.onnx")
                speaker = Memory(load("flow_lm_main_int8.onnx", ::shorten), about.getJSONArray("flow_lm_state_manifest"), MEMORY).also { opened += it }
                decoder = Memory(load("mimi_decoder_int8.onnx"), about.getJSONArray("mimi_state_manifest"), PUBLISHED_MEMORY).also { opened += it }
            }
            voiceFrames = assets.open(voice).use { speaker.remember(it.readBytes()) }
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    override fun generate(text: String, onAudio: (FloatArray) -> Boolean) {
        for (sentence in sentences(spoken.of(text)) { tokenizer.encode(it).size <= LONGEST_TEXT }) {
            if (!say(sentence, onAudio)) return
        }
    }

    private fun say(text: String, onAudio: (FloatArray) -> Boolean): Boolean {
        val ids = tokenizer.encode(text)
        val words = text.split(' ').size
        val extra = if (words <= 4) 5 else 3
        val longest = minOf(((ids.size / 3 + 2) * framesPerSecond).toInt(), MEMORY - voiceFrames - ids.size)
        speaker.restart()
        decoder.restart()
        floats(0, 1, 0, frameSize).use { noFrames ->
            tensor(ids).use { conditioner.run(mapOf("token_ids" to it)) }.use {
                speaker.run(mapOf("sequence" to noFrames, "text_embeddings" to it.get(0) as OnnxTensor))
            }
        }
        val pending = FloatArray(CHUNKS.last() * frameSize)
        var waiting = 0
        var chunk = 0
        val frame = FloatArray(frameSize) { Float.NaN }
        var last = Int.MAX_VALUE
        floats(0, 1, 0, about.getInt("conditioning_dim")).use { noText ->
            for (i in 0 until longest) {
                val step = tensor(frame, 1, 1, frameSize).use { speaker.run(mapOf("sequence" to it, "text_embeddings" to noText)) }
                if (last == Int.MAX_VALUE && (step.get(1) as OnnxTensor).floatBuffer.get(0) > END_LOGIT) last = i + extra
                if (i >= last) break
                next(step.get(0) as OnnxTensor, frame)
                frame.copyInto(pending, waiting++ * frameSize)
                if (waiting == CHUNKS[chunk]) {
                    if (!onAudio(decode(pending, waiting))) return false
                    waiting = 0
                    if (chunk < CHUNKS.lastIndex) chunk++
                }
            }
        }
        return waiting == 0 || onAudio(decode(pending, waiting))
    }

    /** Replaces [frame] with the next one, drawn from noise. */
    private fun next(hidden: OnnxTensor, frame: FloatArray) {
        for (i in frame.indices) frame[i] = (random.nextGaussian() * NOISE).toFloat()
        tensor(frame, 1, frameSize).use { x ->
            tensor(floatArrayOf(0f), 1, 1).use { from ->
                tensor(floatArrayOf(1f), 1, 1).use { to ->
                    flow.run(mapOf("c" to hidden, "s" to from, "t" to to, "x" to x)).use {
                        val move = (it.get(0) as OnnxTensor).floatBuffer
                        for (i in frame.indices) frame[i] += move.get(i)
                    }
                }
            }
        }
    }

    private fun decode(frames: FloatArray, count: Int): FloatArray =
        tensor(frames.copyOf(count * frameSize), 1, count, frameSize).use { latent ->
            val audio = (decoder.run(mapOf("latent" to latent)).get(0) as OnnxTensor).floatBuffer
            FloatArray(audio.remaining()).also { audio.get(it) }
        }

    override fun close() {
        opened.asReversed().forEach { it.close() }
        opened.clear()
    }

    /** A model that takes its own memory in every call and returns the new one. */
    private inner class Memory(private val session: OrtSession, manifest: JSONArray, private val length: Int) : AutoCloseable {
        private inner class Part(about: JSONObject) {
            val input: String = about.getString("input_name")
            val output: String = about.getString("output_name")
            val key: String = about.getString("key")
            private val type = about.getString("dtype")
            private val fill = about.getString("fill")
            val shape = about.getJSONArray("shape").let { s ->
                LongArray(s.length()) { if (s.getInt(it) == PUBLISHED_MEMORY) length.toLong() else s.getLong(it) }
            }

            fun start(): OnnxTensor {
                val size = shape.fold(1L, Long::times).toInt()
                return when (type) {
                    "bool" -> OnnxTensor.createTensor(env, BooleanArray(size) { fill == "ones" })
                    "int64" -> OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(size) { if (fill == "ones") 1 else 0 }), shape)
                    else -> {
                        val value = when (fill) {
                            "nan" -> Float.NaN
                            "ones" -> 1f
                            else -> 0f
                        }
                        val data = direct(size)
                        if (value != 0f) for (i in 0 until size) data.put(i, value)
                        OnnxTensor.createTensor(env, data, shape)
                    }
                }
            }
        }

        private val parts = List(manifest.length()) { Part(manifest.getJSONObject(it)) }
        private var first = parts.associate { it.input to it.start() }
        private var now: Map<String, OnnxTensor> = first
        private var result: OrtSession.Result? = null

        /** The result is valid until the next call. */
        fun run(inputs: Map<String, OnnxTensor>): OrtSession.Result {
            val new = session.run(now + inputs)
            now = parts.associate { it.input to new.get(it.output).get() as OnnxTensor }
            result?.close()
            result = new
            return new
        }

        fun restart() {
            now = first
            result?.close()
            result = null
        }

        /** Starts from now on after what [file] holds: the number of frames, and the half-precision keys and values of each layer. */
        fun remember(file: ByteArray): Int {
            val data = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN)
            val frames = data.getInt()
            first = first.toMutableMap().apply {
                for (part in parts) {
                    val filled = when (part.key) {
                        "step" -> OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(frames.toLong())), part.shape)
                        "cache" -> {
                            val row = (part.shape[3] * part.shape[4]).toInt()
                            val cache = direct(2 * MEMORY * row)
                            for (i in 0 until cache.capacity()) cache.put(i, Float.NaN)
                            for (half in 0..1) for (i in 0 until frames * row) cache.put(half * MEMORY * row + i, Half.toFloat(data.getShort()))
                            OnnxTensor.createTensor(env, cache, part.shape)
                        }
                        else -> continue
                    }
                    put(part.input, filled)?.close()
                }
            }
            check(!data.hasRemaining()) { "The voice belongs to another model" }
            now = first
            return frames
        }

        override fun close() {
            result?.close()
            first.values.forEach { it.close() }
        }
    }

    private fun direct(size: Int): FloatBuffer =
        ByteBuffer.allocateDirect(size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private fun tensor(values: FloatArray, vararg shape: Int): OnnxTensor =
        OnnxTensor.createTensor(env, FloatBuffer.wrap(values), LongArray(shape.size) { shape[it].toLong() })

    private fun tensor(ids: LongArray): OnnxTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, ids.size.toLong()))

    private fun floats(size: Int, vararg shape: Int): OnnxTensor =
        OnnxTensor.createTensor(env, direct(size), LongArray(shape.size) { shape[it].toLong() })

    internal companion object {
        /** Frames of context in the published transformer, 80 seconds, and the ones used here. Each step copies all of them. */
        private const val PUBLISHED_MEMORY = 1000
        const val MEMORY = 400

        /** Pieces of text in one go. With the voice and the longest audio for that text it fits in [MEMORY]. */
        const val LONGEST_TEXT = 50
        private const val END_LOGIT = -4f
        private val NOISE = sqrt(0.7)

        /** Frames in each piece of audio. The first are short, so that Cardo starts to speak soon. */
        private val CHUNKS = intArrayOf(2, 3, 4, 6, 8)

        private fun read(assets: AssetManager, path: String): ByteBuffer = assets.openFd(path).use { fd ->
            FileInputStream(fd.fileDescriptor).use { file ->
                val mapped = file.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length)
                ByteBuffer.allocateDirect(mapped.capacity()).put(mapped).apply { flip() }
            }
        }

        /**
         * The transformer accepts a shorter memory, but its description fixes the size, and the runtime refuses any other. Writes
         * [MEMORY] over [PUBLISHED_MEMORY] in the sizes of the inputs and outputs, which are at the end of the file.
         */
        fun shorten(model: ByteBuffer): ByteBuffer {
            for (i in maxOf(0, model.limit() - DESCRIPTION)..model.limit() - 5) {
                if (model.get(i) == 0x0a.toByte() && model.get(i + 1) == 3.toByte() && model.get(i + 2) == 8.toByte() &&
                    model.get(i + 3) == (PUBLISHED_MEMORY and 0x7f or 0x80).toByte() && model.get(i + 4) == (PUBLISHED_MEMORY shr 7).toByte()
                ) {
                    model.put(i + 3, (MEMORY and 0x7f or 0x80).toByte())
                    model.put(i + 4, (MEMORY shr 7).toByte())
                }
            }
            return model
        }

        private const val DESCRIPTION = 1 shl 18

        /** Cuts [text] into sentences, and those that do not [fit] at commas or, at worst, between words. */
        fun sentences(text: String, fit: (String) -> Boolean): List<String> = text.split(SENTENCE_END).filter { it.isNotBlank() }
            .flatMap { cut(it.trim(), fit) }
            .map { line -> FIRST_LETTER.replace(line) { it.value.uppercase() }.let { if (it.last().isLetterOrDigit()) "$it." else it } }

        private fun cut(text: String, fit: (String) -> Boolean): List<String> {
            if (fit(text)) return listOf(text)
            val middle = text.length / 2
            val at = Regex("[,;:] ").findAll(text).map { it.range.last }.minByOrNull { kotlin.math.abs(it - middle) }
                ?: text.indices.filter { text[it] == ' ' }.minByOrNull { kotlin.math.abs(it - middle) }
                ?: return listOf(text)
            return cut(text.take(at).trim(), fit) + cut(text.substring(at).trim(), fit)
        }

        private val FIRST_LETTER = Regex("^[¿¡]?\\p{Ll}")
        private val SENTENCE_END = Regex("(?<=[.!?…])\\s+|\n+")
    }
}
