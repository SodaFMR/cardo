package io.github.sodafmr.cardo.assistant

import android.content.Context
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.system.CardoLog
import io.github.sodafmr.cardo.ui.voice.OwnerVoice
import io.github.sodafmr.cardo.ui.voice.PhraseResult
import io.github.sodafmr.cardo.voice.VoiceCheck
import io.github.sodafmr.cardo.voice.VoiceModels
import io.github.sodafmr.cardo.voice.VoiceState
import io.github.sodafmr.cardo.voice.audio.AudioSource
import io.github.sodafmr.cardo.voice.audio.AudioUnavailableException
import io.github.sodafmr.cardo.voice.speaker.Enrollment
import io.github.sodafmr.cardo.voice.speaker.EnrollmentProblem
import io.github.sodafmr.cardo.voice.speaker.EnrollmentStep
import io.github.sodafmr.cardo.voice.speaker.SpeakerProfileStore
import io.github.sodafmr.cardo.voice.speaker.SpeakerVerifier
import io.github.sodafmr.cardo.voice.speaker.StoredProfile
import io.github.sodafmr.cardo.voice.speaker.Strictness
import java.io.IOException
import java.security.GeneralSecurityException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/** Whose voice may wake Cardo. */
sealed interface Owner {
    data object Anybody : Owner

    /** A voiceprint is stored and it does not open: it was made for another language or model, or it is damaged. Nobody passes until it is made again. */
    data object Unknown : Owner

    class Known(val check: VoiceCheck) : Owner
}

/** Learns, keeps and checks the voice of the phone's owner. It only decides whether Cardo opens, and never what Cardo may do. */
class Voiceprint(context: Context, private val engine: VoiceEngine) : OwnerVoice {
    private val store = SpeakerProfileStore(context)
    private val stored = MutableStateFlow(false)
    override val enrolled: StateFlow<Boolean> = stored.asStateFlow()

    private val using = MutableStateFlow(false)

    /** True while the voice step has the microphone, which nothing else may use then. */
    val recording: StateFlow<Boolean> = using.asStateFlow()

    private var lessons: Enrollment? = null
    private var level: (Float) -> Unit = {}

    /** Who may wake Cardo in the language of [voice]. */
    suspend fun owner(voice: LoadedVoice, onlyMyVoice: Boolean): Owner {
        val profile = withContext(Dispatchers.IO) { store.load(voice.models.language, VoiceModels.SPEAKER_MODEL) }
        stored.value = profile is StoredProfile.Ready
        return when {
            !onlyMyVoice || profile == StoredProfile.None -> Owner.Anybody
            profile is StoredProfile.Ready -> Owner.Known(withContext(engine.audio) { SpeakerVerifier(voice.models.speakerEmbedder, profile.profile, Strictness.NORMAL) })
            else -> Owner.Unknown
        }
    }

    override suspend fun listen(phrase: String, lang: Lang, onLevel: (Float) -> Unit): PhraseResult {
        using.value = true
        val voice = engine.load(lang)
        voice.pipeline.stop()
        voice.pipeline.state.first { it == VoiceState.IDLE }
        val asking = currentCoroutineContext().job
        return withContext(engine.audio) {
            level = onLevel
            val index = Enrollment.phrases(voice.models.language).indexOf(phrase.replace('’', '\''))
            val current = lessons?.takeIf { index > 0 || it.current == 0 } ?: Enrollment(voice.models.language, voice.models, voice.models.speakerEmbedder, { level(it) }).also { lessons = it }
            if (current.current != index) return@withContext PhraseResult.NOT_THE_PHRASE
            try {
                until(asking, engine.microphone(null)).use { source ->
                    source.start()
                    when (val step = current.record(source)) {
                        EnrollmentStep.Accepted -> PhraseResult.ACCEPTED
                        // After the last phrase an earlier one can stand out. This one was right, and the others are enough.
                        is EnrollmentStep.Rejected -> if (current.current != index) PhraseResult.ACCEPTED.also { current.skip() } else step.problem.result
                    }
                }
            } catch (_: AudioUnavailableException) {
                PhraseResult.NO_MICROPHONE
            }
        }
    }

    /** [source] until [asking] is cancelled, because a recording does not look at that by itself. */
    private fun until(asking: Job, source: AudioSource): AudioSource = object : AudioSource by source {
        override fun read(buffer: FloatArray) = if (asking.isActive) source.read(buffer) else -1
    }

    override suspend fun save(lang: Lang): Boolean {
        val profile = lessons?.profile()
        val saved = profile != null && withContext(Dispatchers.IO) {
            try {
                store.save(profile)
                true
            } catch (_: IOException) {
                false
            } catch (_: GeneralSecurityException) {
                false
            }
        }
        if (!saved) CardoLog.event(CardoLog.Event.VOICEPRINT_FAILED)
        discard()
        if (saved) stored.value = true
        return saved
    }

    override fun discard() {
        lessons = null
        using.value = false
    }

    override suspend fun delete() {
        withContext(Dispatchers.IO) { store.delete() }
        stored.value = false
    }
}

private val EnrollmentProblem.result: PhraseResult
    get() = when (this) {
        EnrollmentProblem.TOO_SHORT -> PhraseResult.TOO_SHORT
        EnrollmentProblem.TOO_LOUD -> PhraseResult.TOO_LOUD
        EnrollmentProblem.TOO_NOISY -> PhraseResult.TOO_NOISY
        EnrollmentProblem.OTHER_WORDS -> PhraseResult.NOT_THE_PHRASE
        EnrollmentProblem.OTHER_VOICE -> PhraseResult.DIFFERENT_VOICE
    }
