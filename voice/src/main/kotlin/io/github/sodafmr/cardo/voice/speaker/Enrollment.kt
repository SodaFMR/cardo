package io.github.sodafmr.cardo.voice.speaker

import io.github.sodafmr.cardo.voice.ListeningEngines
import io.github.sodafmr.cardo.voice.VoiceLanguage
import io.github.sodafmr.cardo.voice.audio.AudioSource
import io.github.sodafmr.cardo.voice.audio.SAMPLE_RATE
import io.github.sodafmr.cardo.voice.audio.dbfs
import io.github.sodafmr.cardo.voice.audio.levelOf
import io.github.sodafmr.cardo.voice.engine.SpeakerEmbedder
import java.text.Normalizer
import kotlin.math.abs

/** Why a recording cannot be used. */
enum class EnrollmentProblem {
    /** Nobody spoke, or for less time than the phrase needs. */
    TOO_SHORT,

    /** The microphone was overloaded. */
    TOO_LOUD,

    /** The speech is not clearly above the background. */
    TOO_NOISY,

    /** The words are not the ones asked for. */
    OTHER_WORDS,

    /** The voice does not match the other phrases. */
    OTHER_VOICE,
}

sealed interface EnrollmentStep {
    data object Accepted : EnrollmentStep

    /** Ask for [Enrollment.current] again. With [maySkip] it has failed three times, so offer to leave it out. */
    data class Rejected(val problem: EnrollmentProblem, val maySkip: Boolean) : EnrollmentStep
}

/**
 * Teaches Cardo a voice with five guided phrases. For each one show [current], call [record] and show the result, until [current]
 * is null; then [profile] has the result. The words are used only for the checks and never leave this class.
 *
 * Record with the phone's microphone and with the pipeline stopped. The audio stays in memory and is overwritten after each phrase.
 * All calls block, so make them from one background thread.
 */
class Enrollment(
    private val language: VoiceLanguage,
    private val engines: ListeningEngines,
    private val embedder: SpeakerEmbedder,
    private val onLevel: (Float) -> Unit = {},
) {
    private class Voiceprint(val phrase: FloatArray, val sentence: FloatArray)

    val phrases: List<String> = phrases(language)
    private val accepted = arrayOfNulls<Voiceprint>(phrases.size)
    private val skipped = BooleanArray(phrases.size)
    private var failures = 0

    /** The index in [phrases] of the phrase to say now, or null when all are done. */
    val current: Int?
        get() = phrases.indices.firstOrNull { accepted[it] == null && !skipped[it] }

    /** Listens until the user has said the phrase, or for eight seconds, and checks it. [source] must be started. */
    fun record(source: AudioSource): EnrollmentStep {
        val index = checkNotNull(current) { "All phrases are done" }
        val audio = FloatArray(LONGEST)
        try {
            return check(index, audio, listen(source, audio))
        } finally {
            audio.fill(0f)
        }
    }

    /** Leaves out the current phrase. */
    fun skip() {
        current?.let { skipped[it] = true }
        failures = 0
    }

    /** The finished profile, or null when too few phrases were accepted. */
    fun profile(): SpeakerProfile? {
        val done = accepted.filterNotNull()
        if (current != null || done.size < FEWEST) return null
        return SpeakerProfile(language, embedder.modelId, done.map { it.phrase }, done.map { it.sentence })
    }

    /** Fills [audio] and returns where the speech starts and ends and where the wake phrase ended, in samples. */
    private fun listen(source: AudioSource, audio: FloatArray): Heard {
        val block = FloatArray(SAMPLE_RATE / 50)
        engines.endpoint.reset()
        engines.wake.reset()
        val words = engines.recognizer.open()
        var size = 0
        var start = -1
        var end = 0
        var wakeEnd = -1
        try {
            while (size + block.size <= audio.size) {
                val n = source.read(block)
                if (n < 0) break
                block.copyInto(audio, size, 0, n)
                size += n
                onLevel(levelOf(block, 0, n))
                words.accept(block, n)
                if (engines.wake.accept(block, n) != null && wakeEnd < 0) wakeEnd = size
                if (engines.endpoint.accept(block, n)) {
                    if (start < 0) start = maxOf(0, size - n)
                    end = size
                } else if (start >= 0 && size - end >= END_SILENCE) {
                    break
                }
            }
            return Heard(start, end, wakeEnd, words.finish())
        } finally {
            onLevel(0f)
            block.fill(0f)
            words.close()
        }
    }

    private class Heard(val start: Int, val end: Int, val wakeEnd: Int, val text: String)

    private fun check(index: Int, audio: FloatArray, heard: Heard): EnrollmentStep {
        val shortest = if (index == 0) SHORTEST_PHRASE else SHORTEST_SENTENCE
        if (heard.start < 0 || heard.end - heard.start < shortest) return rejected(EnrollmentProblem.TOO_SHORT)
        val clipped = (heard.start until heard.end).count { abs(audio[it]) >= CLIPPED }
        if (clipped > (heard.end - heard.start) * MOST_CLIPPED) return rejected(EnrollmentProblem.TOO_LOUD)
        // The detector notices speech a moment late, so the last tenth of a second before it is not counted as background.
        val quiet = heard.start - SAMPLE_RATE / 10
        val background = if (quiet >= SAMPLE_RATE / 10) dbfs(audio, 0, quiet) else FLOOR_DB
        if (dbfs(audio, heard.start, heard.end - heard.start) - background < CLEAREST_DB) return rejected(EnrollmentProblem.TOO_NOISY)
        if (heard.wakeEnd < 0 || !says(heard.text, phrases[index])) return rejected(EnrollmentProblem.OTHER_WORDS)

        val wake = audio.copyOfRange(maxOf(0, heard.wakeEnd - WAKE_WINDOW), heard.wakeEnd)
        val sentence = trimSilence(audio.copyOfRange(heard.start, heard.end))
        val print = Voiceprint(unit(embedder.embed(wake)), unit(embedder.embed(sentence)))
        wake.fill(0f)
        sentence.fill(0f)
        val others = accepted.filterNotNull().map { it.sentence }
        if (others.isNotEmpty() && similarity(print.sentence, others) < SpeakerThresholds.enrollment) {
            return rejected(EnrollmentProblem.OTHER_VOICE)
        }
        accepted[index] = print
        failures = 0
        val odd = if (current == null) oddOneOut() else null
        if (odd != null) {
            accepted[odd] = null
            return rejected(EnrollmentProblem.OTHER_VOICE)
        }
        return EnrollmentStep.Accepted
    }

    /** With all phrases recorded, the one least like the rest, if it is too different. */
    private fun oddOneOut(): Int? {
        val done = accepted.indices.filter { accepted[it] != null }
        if (done.size < FEWEST) return null
        val scores = done.associateWith { i -> similarity(accepted[i]!!.sentence, (done - i).map { accepted[it]!!.sentence }) }
        return scores.minBy { it.value }.takeIf { it.value < SpeakerThresholds.enrollment }?.key
    }

    private fun rejected(problem: EnrollmentProblem): EnrollmentStep {
        failures++
        return EnrollmentStep.Rejected(problem, maySkip = failures >= FAILURES_TO_SKIP)
    }

    companion object {
        private const val LONGEST = SAMPLE_RATE * 8
        private const val END_SILENCE = SAMPLE_RATE * 8 / 10
        private const val WAKE_WINDOW = SAMPLE_RATE * 12 / 10
        private const val SHORTEST_PHRASE = SAMPLE_RATE * 6 / 10
        private const val SHORTEST_SENTENCE = SAMPLE_RATE * 15 / 10
        private const val CLIPPED = 0.999f
        private const val MOST_CLIPPED = 0.001
        private const val CLEAREST_DB = 15f
        private const val FLOOR_DB = -120f
        private const val FEWEST = 3
        private const val FAILURES_TO_SKIP = 3
        private const val WORDS_NEEDED = 0.6
        private val WORD = Regex("[\\p{L}\\p{N}]+")
        private val MARKS = Regex("\\p{M}+")

        private val PHRASES = mapOf(
            VoiceLanguage.EN to listOf(
                "Hey Cardo",
                "Hey Cardo, what's the weather tomorrow?",
                "Hey Cardo, set a timer for three minutes",
                "Hey Cardo, call mom",
                "Hey Cardo, play some music",
            ),
            VoiceLanguage.ES to listOf(
                "Oye Cardo",
                "Oye Cardo, ¿qué tiempo hará mañana?",
                "Oye Cardo, pon un temporizador de tres minutos",
                "Oye Cardo, llama a mamá",
                "Oye Cardo, pon música",
            ),
        )

        /** What to say, in order: the wake phrase alone, and then with a command. */
        fun phrases(language: VoiceLanguage): List<String> = PHRASES.getValue(language)

        private fun words(text: String) =
            WORD.findAll(MARKS.replace(Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD), "")).map { it.value }.toList()

        /** Whether most of the words after the wake phrase were heard. The detector has already checked the phrase itself. */
        internal fun says(heard: String, asked: String): Boolean {
            val expected = words(asked).drop(2)
            if (expected.isEmpty()) return true
            val said = words(heard).map { if (it == "3") "tres three" else it }.joinToString(" ").split(' ')
            return expected.count { e -> said.any { near(it, e) } } >= expected.size * WORDS_NEEDED
        }

        /** Equal, or one letter apart in words of four letters or more. */
        private fun near(a: String, b: String): Boolean {
            if (a == b) return true
            if (minOf(a.length, b.length) < 4 || abs(a.length - b.length) > 1) return false
            var start = 0
            while (start < minOf(a.length, b.length) && a[start] == b[start]) start++
            var end = 0
            while (end < minOf(a.length, b.length) - start && a[a.lastIndex - end] == b[b.lastIndex - end]) end++
            return maxOf(a.length, b.length) - start - end <= 1
        }
    }
}
