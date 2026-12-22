package io.github.sodafmr.cardo.voice.engine

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import io.github.sodafmr.cardo.voice.VoiceLanguage
import io.github.sodafmr.cardo.voice.audio.SAMPLE_RATE
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/** Silero's speech probability with two limits, so that a weak syllable does not end the speech. */
class SileroEndpointDetector(assets: AssetManager, model: String) : EndpointDetector {
    private val vad = Vad(
        assets,
        VadModelConfig(sileroVadModelConfig = SileroVadModelConfig(model = model, windowSize = WINDOW), sampleRate = SAMPLE_RATE),
    )
    private val window = FloatArray(WINDOW)
    private var filled = 0
    private var talking = false

    override fun accept(samples: FloatArray, n: Int): Boolean {
        var at = 0
        while (at < n) {
            val count = minOf(WINDOW - filled, n - at)
            samples.copyInto(window, filled, at, at + count)
            filled += count
            at += count
            if (filled == WINDOW) {
                filled = 0
                talking = vad.compute(window) >= if (talking) STOP else START
            }
        }
        return talking
    }

    override fun reset() {
        vad.reset()
        window.fill(0f)
        filled = 0
        talking = false
    }

    override fun close() = vad.release()

    private companion object {
        const val WINDOW = 512
        const val START = 0.5f
        const val STOP = 0.35f
    }
}

/**
 * The most accurate small models read whole recordings, so this one reads everything heard so far again after every
 * [NEW_AUDIO] and gives the words while the user speaks. Reading has its own thread and never delays the microphone. When the user
 * stops, the last reading usually has all the speech already and [SpeechRecognizer.Utterance.finish] returns at once.
 */
class RereadingRecognizer(assets: AssetManager, model: OfflineModelConfig, private val language: VoiceLanguage) : SpeechRecognizer {
    private val recognizer = OfflineRecognizer(
        assets,
        OfflineRecognizerConfig(featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80), modelConfig = model),
    )
    private val reader = Executors.newSingleThreadExecutor { Thread(it, "cardo-words") }

    override fun open(): SpeechRecognizer.Utterance = Reading()

    private inner class Reading : SpeechRecognizer.Utterance {
        private var audio = FloatArray(4 * SAMPLE_RATE)
        private var size = 0

        @Volatile
        private var text = ""
        private var asked = 0
        private var task: Future<*>? = null

        override fun accept(samples: FloatArray, n: Int): String {
            if (size + n > audio.size) audio = audio.copyOf(maxOf(2 * audio.size, size + n)).also { audio.fill(0f) }
            samples.copyInto(audio, size, 0, n)
            size += n
            if (size - asked >= NEW_AUDIO && task?.isDone != false) read()
            return text
        }

        private fun read() {
            val heard = audio.copyOf(size)
            asked = size
            task = reader.submit {
                val stream = recognizer.createStream()
                try {
                    stream.acceptWaveform(heard, SAMPLE_RATE)
                    recognizer.decode(stream)
                    text = corrected(recognizer.getResult(stream).text.trim(), language)
                } finally {
                    stream.release()
                    heard.fill(0f)
                }
            }
        }

        override fun finish(silence: Int): String {
            task?.get()
            // The models write the last word better with a little silence after it.
            if (asked < minOf(size, size - silence + QUIET_END)) {
                read()
                task?.get()
            }
            return text
        }

        override fun close() {
            audio.fill(0f)
            size = 0
        }
    }

    override fun close() {
        reader.shutdown()
        reader.awaitTermination(5, TimeUnit.SECONDS)
        recognizer.release()
    }

    private companion object {
        const val NEW_AUDIO = SAMPLE_RATE * 3 / 10
        const val QUIET_END = SAMPLE_RATE * 2 / 10
    }
}

private val APART = Regex("""\b(to) (morrow|night)\b""", RegexOption.IGNORE_CASE)

private val WIFE = Regex("""(?<!\p{L})w(?:\p{L}{1,3}f{1,2}[iíye]{1,2}|\p{L}{1,2} f[iíy])(?!\p{L})""", RegexOption.IGNORE_CASE)

/** The English model sometimes writes "to morrow", which would no longer be a day, and the Spanish one "wife", "wafi" or "way fi" for "wifi". */
internal fun corrected(text: String, language: VoiceLanguage) = when (language) {
    VoiceLanguage.EN -> APART.replace(text, "$1$2")
    VoiceLanguage.ES -> WIFE.replace(text, "wifi")
}

class SherpaSpeakerEmbedder(assets: AssetManager, model: String, override val modelId: String) : SpeakerEmbedder {
    private val extractor = SpeakerEmbeddingExtractor(
        assets,
        SpeakerEmbeddingExtractorConfig(model = model, numThreads = 2, debug = false, provider = "cpu"),
    )

    override fun embed(samples: FloatArray): FloatArray {
        val stream = extractor.createStream()
        try {
            // Shorter audio gives the model no frames to work on.
            stream.acceptWaveform(if (samples.size >= SHORTEST) samples else samples.copyOf(SHORTEST), SAMPLE_RATE)
            stream.inputFinished()
            return extractor.compute(stream)
        } finally {
            stream.release()
        }
    }

    override fun close() = extractor.release()

    private companion object {
        const val SHORTEST = SAMPLE_RATE / 2
    }
}
