package io.github.sodafmr.cardo.voice

import android.content.Context
import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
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
                PHRASE_LIMITS.getValue(language),
                NAME_LIMITS.getValue(language),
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

        /** Changes with the file `speaker.onnx`, because a stored voice is only valid for the model that made it. */
        const val SPEAKER_MODEL = "campplus-zh-en-1"

        private val PHRASE_LIMITS = mapOf(
            VoiceLanguage.EN to limits(low = 0.8f to 0.98f, normal = 0.5f to 0.95f, high = 0.3f to 0.9f),
            VoiceLanguage.ES to limits(low = 0.8f to 0.98f, normal = 0.5f to 0.95f, high = 0.3f to 0.9f),
        )
        private val NAME_LIMITS = PHRASE_LIMITS

        private fun limits(low: Pair<Float, Float>, normal: Pair<Float, Float>, high: Pair<Float, Float>) =
            mapOf(Sensitivity.LOW to low, Sensitivity.NORMAL to normal, Sensitivity.HIGH to high)
                .mapValues { (_, pair) -> WakeThresholds(pair.first, pair.second) }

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
