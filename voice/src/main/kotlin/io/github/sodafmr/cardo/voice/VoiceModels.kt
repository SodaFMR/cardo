package io.github.sodafmr.cardo.voice

import android.content.Context
import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import io.github.sodafmr.cardo.voice.audio.SAMPLE_RATE
import io.github.sodafmr.cardo.voice.engine.OnnxWakeWordDetector
import io.github.sodafmr.cardo.voice.engine.PiperVoice
import io.github.sodafmr.cardo.voice.engine.PocketVoice
import io.github.sodafmr.cardo.voice.engine.RereadingRecognizer
import io.github.sodafmr.cardo.voice.engine.Sensitivity
import io.github.sodafmr.cardo.voice.engine.SherpaSpeakerEmbedder
import io.github.sodafmr.cardo.voice.engine.SileroEndpointDetector
import io.github.sodafmr.cardo.voice.engine.SpanishPhonemes
import io.github.sodafmr.cardo.voice.engine.SpeakerEmbedder
import io.github.sodafmr.cardo.voice.engine.SpeakingVoice
import io.github.sodafmr.cardo.voice.engine.SpeechRecognizer
import io.github.sodafmr.cardo.voice.engine.SpokenText
import io.github.sodafmr.cardo.voice.engine.VoiceModel
import io.github.sodafmr.cardo.voice.engine.WakeThresholds
import io.github.sodafmr.cardo.voice.engine.WakeWordDetector
import java.util.Random
import kotlinx.coroutines.CoroutineDispatcher

/**
 * The models that listen in one language. Loading them takes about a second, so create this away from the main thread, and close it
 * before the next language is loaded: only one is meant to be in memory.
 */
class VoiceModels(context: Context, val language: VoiceLanguage) : ListeningEngines, AutoCloseable {
    private val assets: AssetManager = context.applicationContext.assets
    private val opened = ArrayList<AutoCloseable>()

    override val wake: WakeWordDetector
    override val endpoint: SileroEndpointDetector
    override val recognizer: SpeechRecognizer
    override val wakeText = WakeText(language)
    override val lead = Random(1).let { noise -> FloatArray(if (language == VoiceLanguage.ES) SAMPLE_RATE / 2 else 0) { QUIET_ROOM * noise.nextGaussian().toFloat() } }

    /** Only for the check of the enrolled voice. It loads when it is first used. */
    val speakerEmbedder: SpeakerEmbedder by lazy {
        SherpaSpeakerEmbedder(assets, "$ROOT/speaker.onnx", SPEAKER_MODEL).also { opened += it }
    }

    init {
        val folder = "$ROOT/${language.tag}"
        try {
            wake = OnnxWakeWordDetector(
                bytes("$folder/wake.onnx"),
                bytes("$folder/wake.state"),
                WAKE_LIMITS,
            ).also { opened += it }
            endpoint = SileroEndpointDetector(assets, "$ROOT/silero_vad.onnx").also { opened += it }
            recognizer = RereadingRecognizer(
                assets,
                OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(
                        encoder = "$folder/words/encoder.int8.onnx",
                        decoder = "$folder/words/decoder.int8.onnx",
                        joiner = "$folder/words/joiner.int8.onnx",
                    ),
                    tokens = "$folder/words/tokens.txt",
                    modelType = "nemo_transducer",
                    numThreads = 2,
                ),
                language,
            ).also { opened += it }
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    private fun bytes(path: String) = assets.open(path).use { it.readBytes() }

    override fun close() {
        opened.asReversed().forEach { it.close() }
        opened.clear()
    }

    companion object {
        private const val ROOT = "voice"

        /** The noise of a phone in a quiet room, 66 dB under full scale. The recogniser reads better after it than after zeros. */
        private const val QUIET_ROOM = 0.0005f

        /** Changes with the file `speaker.onnx`, because a stored voice is only valid for the model that made it. */
        const val SPEAKER_MODEL = "campplus-zh-en-1"

        /** Measured together with the limits of [WakeText]. The same values are the best in both languages. */
        private val WAKE_LIMITS = mapOf(
            Sensitivity.LOW to WakeThresholds(possible = 0.8f, certain = 0.998f),
            Sensitivity.NORMAL to WakeThresholds(possible = 0.2f, certain = 0.995f),
            Sensitivity.HIGH to WakeThresholds(possible = 0.2f, certain = 0.9f),
        )

        /** The Spanish voice was recorded lower than the English one. */
        private const val SPANISH_GAIN = 1.6f

        /** Cardo's voice in [language]. The model loads on the first use and runs on [dispatcher]. */
        fun speakingVoice(context: Context, language: VoiceLanguage, dispatcher: CoroutineDispatcher): SpeakingVoice {
            val assets = context.applicationContext.assets
            return SpeakingVoice(dispatcher) { voiceModel(assets, language) }
        }

        internal fun voiceModel(assets: AssetManager, language: VoiceLanguage): VoiceModel {
            val folder = "$ROOT/${language.tag}"
            return when (language) {
                VoiceLanguage.EN -> PocketVoice(assets, language, "$folder/speech", "$folder/voice.bin")
                VoiceLanguage.ES -> PiperVoice(assets, "$folder/speech/voice.onnx", SpokenText(language)::of, SpanishPhonemes::of, SPANISH_GAIN)
            }
        }
    }
}
