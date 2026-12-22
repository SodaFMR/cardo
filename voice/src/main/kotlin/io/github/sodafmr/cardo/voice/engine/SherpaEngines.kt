package io.github.sodafmr.cardo.voice.engine

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import io.github.sodafmr.cardo.voice.audio.SAMPLE_RATE

/** The first [n] samples, without a copy when that is all of them. */
private fun FloatArray.first(n: Int) = if (n == size) this else copyOf(n)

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

/** A streaming transducer. The words arrive while the user speaks. */
class StreamingRecognizer(assets: AssetManager, model: OnlineModelConfig) : SpeechRecognizer {
    private val recognizer = OnlineRecognizer(
        assets,
        OnlineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = model,
            enableEndpoint = false,
        ),
    )

    override fun open(): SpeechRecognizer.Utterance = object : SpeechRecognizer.Utterance {
        private val stream = recognizer.createStream()
        private var closed = false

        override fun accept(samples: FloatArray, n: Int): String {
            stream.acceptWaveform(samples.first(n), SAMPLE_RATE)
            return decode()
        }

        override fun finish(): String {
            // The model needs audio after the last word before it writes it.
            stream.acceptWaveform(FloatArray(TAIL), SAMPLE_RATE)
            stream.inputFinished()
            return decode()
        }

        private fun decode(): String {
            while (recognizer.isReady(stream)) recognizer.decode(stream)
            return recognizer.getResult(stream).text.trim()
        }

        override fun close() {
            if (!closed) stream.release()
            closed = true
        }
    }

    override fun close() = recognizer.release()

    private companion object {
        const val TAIL = SAMPLE_RATE * 7 / 10
    }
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
