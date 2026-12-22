package io.github.sodafmr.cardo.ui.voice

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.ui.components.BarActions
import io.github.sodafmr.cardo.ui.components.CROSSFADE_MS
import io.github.sodafmr.cardo.ui.components.FadeSpring
import io.github.sodafmr.cardo.ui.components.HeroFlower
import io.github.sodafmr.cardo.ui.components.HeroLayout
import io.github.sodafmr.cardo.ui.components.PillLook
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space
import kotlinx.coroutines.delay

internal object VoiceTags {
    const val PROGRESS = "voice_progress"
    const val STATUS = "voice_status"
    const val PHRASE = "voice_phrase"
}

/**
 * Runs the voice step against an [OwnerVoice]: starts each phrase, keeps the level for the bloom, moves on when a
 * phrase is accepted and saves after the last one. The screen shows [state] and calls [start], [retry] and [cancel].
 */
@Stable
internal class EnrolmentRunner(private val voice: OwnerVoice, private val phrases: List<String>, private val lang: Lang) {
    var state by mutableStateOf(Enrolment(phrases.size))
        private set
    private val heardLevel = mutableFloatStateOf(0f)

    /** The microphone level right now, read by the bloom every frame. */
    val level: () -> Float = { heardLevel.floatValue }

    /** The phrase to say now. */
    val phrase: String get() = phrases[state.index.coerceIn(phrases.indices)]

    fun start() {
        voice.discard()
        state = state.start()
    }

    fun retry() {
        state = if (state.step == Enrolment.Step.FAILED) Enrolment(phrases.size).start().also { voice.discard() } else state.retry()
    }

    /** Leaves the step: what was heard so far is forgotten unless it was already saved. */
    fun cancel() {
        if (state.step != Enrolment.Step.DONE) voice.discard()
    }

    /** Does what [state] is waiting for. Run it again every time [state] changes; cancelling it stops the microphone. */
    suspend fun advance() {
        when (state.step) {
            Enrolment.Step.LISTENING -> {
                val result = try {
                    voice.listen(phrase, lang) { heardLevel.floatValue = it.coerceIn(0f, 1f) }
                } finally {
                    heardLevel.floatValue = 0f
                }
                state = state.heard(result)
            }
            Enrolment.Step.ACCEPTED -> {
                delay(ACCEPTED_PAUSE_MS)
                state = state.next()
            }
            Enrolment.Step.SAVING -> state = state.saved(voice.save(lang))
            else -> Unit
        }
    }

    private companion object {
        /** How long "Got it" stays before the next phrase. */
        const val ACCEPTED_PAUSE_MS = 1_100L
    }
}

/**
 * An [EnrolmentRunner] for the five phrases of the current language. It listens only while [active], so a step that
 * is off screen never holds the microphone, and it forgets unsaved phrases when it leaves the composition.
 */
@Composable
internal fun rememberEnrolmentRunner(voice: OwnerVoice, lang: Lang, active: Boolean = true): EnrolmentRunner {
    val phrases = stringArrayResource(R.array.voice_phrases).toList()
    val runner = remember(voice, lang, phrases) { EnrolmentRunner(voice, phrases, lang) }
    LaunchedEffect(runner, runner.state, active) { if (active) runner.advance() }
    DisposableEffect(runner) { onDispose { runner.cancel() } }
    return runner
}

/**
 * The buttons of the voice step for a state: Start, Try again or the closing one, with "Not now" under it while the
 * step can still be left. Nothing to press while Cardo listens or saves.
 *
 * @param onLeave the step is left unfinished.
 * @param onFinish the voiceprint is stored and the user moves on.
 */
@Composable
internal fun enrolmentActions(runner: EnrolmentRunner, finishLabel: String, onLeave: () -> Unit, onFinish: () -> Unit): BarActions? {
    val notNow = stringResource(R.string.voice_not_now)
    val state = runner.state
    return when (state.step) {
        Enrolment.Step.INTRO -> BarActions(stringResource(R.string.voice_start), runner::start, secondary = notNow, onSecondary = onLeave)
        Enrolment.Step.PROBLEM, Enrolment.Step.FAILED -> BarActions(
            stringResource(R.string.voice_try_again), runner::retry,
            look = if (state.suggestsSkipping) PillLook.Tonal else PillLook.Filled,
            secondary = notNow, onSecondary = onLeave,
        )
        Enrolment.Step.DONE -> BarActions(finishLabel, onFinish)
        Enrolment.Step.LISTENING, Enrolment.Step.ACCEPTED, Enrolment.Step.SAVING -> null
    }
}

/**
 * The voice step itself: the bloom answering the voice, how many of the five phrases are done, the phrase to say and
 * how the last try went. Before the first phrase it says what is created and where it stays; after the last one, that
 * it is stored. Stateless: [state] and [phrase] come from an [EnrolmentRunner].
 *
 * @param wakePhrase the wake phrase of the chosen language, for the explanation.
 * @param level the microphone level 0..1, read every frame.
 * @param flowerFrame pins the bloom to fixed frames (tests and screenshots).
 */
@Composable
internal fun VoiceEnrolmentPane(
    state: Enrolment,
    phrase: String,
    wakePhrase: String,
    level: () -> Float,
    modifier: Modifier = Modifier,
    flowerFrame: ((FlowerState) -> FlowerFrame)? = null,
) {
    val flower = when (state.step) {
        Enrolment.Step.INTRO -> FlowerState.Appear
        Enrolment.Step.LISTENING -> FlowerState.Listening
        Enrolment.Step.ACCEPTED, Enrolment.Step.DONE -> FlowerState.Success
        Enrolment.Step.PROBLEM, Enrolment.Step.FAILED -> FlowerState.Error
        Enrolment.Step.SAVING -> FlowerState.Thinking
    }
    HeroLayout(
        modifier,
        hero = { side -> HeroFlower(flower, level, flowerFrame?.invoke(flower), side) },
    ) {
        val saying = state.step == Enrolment.Step.LISTENING || state.step == Enrolment.Step.ACCEPTED || state.step == Enrolment.Step.PROBLEM
        if (saying || state.step == Enrolment.Step.SAVING) {
            PhraseProgress(state.accepted, state.count)
            Spacer(Modifier.height(Space.XL))
        }
        when (state.step) {
            Enrolment.Step.INTRO -> {
                Words(stringResource(R.string.voice_title), stringResource(R.string.voice_intro_body))
                Spacer(Modifier.height(Space.XL))
                // One of the five, so the step is clear before it starts.
                Phrase(stringArrayResource(R.array.voice_phrases)[SAMPLE_PHRASE], CardoType.Subtitle)
                Spacer(Modifier.height(Space.XL))
                Note(stringResource(R.string.voice_intro_after, wakePhrase))
            }
            Enrolment.Step.DONE -> Words(stringResource(R.string.voice_done_title), stringResource(R.string.voice_done_body, wakePhrase))
            Enrolment.Step.FAILED -> Words(stringResource(R.string.voice_failed_title), stringResource(R.string.voice_failed_body))
            Enrolment.Step.SAVING -> Status(stringResource(R.string.voice_saving), problem = false)
            else -> {
                Status(state.statusText(), problem = state.step == Enrolment.Step.PROBLEM)
                Spacer(Modifier.height(Space.M))
                Phrase(phrase)
                val hint = state.problem?.hint
                if (state.step == Enrolment.Step.PROBLEM && hint != null) {
                    Spacer(Modifier.height(Space.M))
                    Note(stringResource(hint) + if (state.suggestsSkipping) " " + stringResource(R.string.voice_skip_hint) else "")
                }
            }
        }
    }
}

@Composable
private fun Enrolment.statusText(): String = when (step) {
    Enrolment.Step.ACCEPTED -> stringResource(R.string.voice_accepted)
    Enrolment.Step.PROBLEM -> stringResource(problem?.title ?: R.string.voice_problem_phrase)
    else -> stringResource(R.string.voice_listening)
}

private val PhraseResult.title: Int
    get() = when (this) {
        PhraseResult.ACCEPTED -> R.string.voice_accepted
        PhraseResult.TOO_QUIET -> R.string.voice_problem_quiet
        PhraseResult.TOO_NOISY -> R.string.voice_problem_noisy
        PhraseResult.TOO_LOUD -> R.string.voice_problem_loud
        PhraseResult.TOO_SHORT -> R.string.voice_problem_short
        PhraseResult.NOT_THE_PHRASE -> R.string.voice_problem_phrase
        PhraseResult.DIFFERENT_VOICE -> R.string.voice_problem_voice
        PhraseResult.NO_MICROPHONE -> R.string.voice_problem_mic
    }

private val PhraseResult.hint: Int?
    get() = when (this) {
        PhraseResult.ACCEPTED -> null
        PhraseResult.TOO_QUIET -> R.string.voice_hint_quiet
        PhraseResult.TOO_NOISY -> R.string.voice_hint_noisy
        PhraseResult.TOO_LOUD -> R.string.voice_hint_loud
        PhraseResult.TOO_SHORT -> R.string.voice_hint_short
        PhraseResult.NOT_THE_PHRASE -> R.string.voice_hint_phrase
        PhraseResult.DIFFERENT_VOICE -> R.string.voice_hint_voice
        PhraseResult.NO_MICROPHONE -> R.string.voice_hint_mic
    }

/** Five segments that fill as phrases are accepted, read by TalkBack as "Phrase 2 of 5". */
@Composable
private fun PhraseProgress(accepted: Int, count: Int) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val current = (accepted + 1).coerceAtMost(count)
    val description = stringResource(R.string.voice_progress, current, count)
    Row(
        Modifier
            .testTag(VoiceTags.PROGRESS)
            .clearAndSetSemantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(accepted.toFloat(), 0f..count.toFloat(), steps = count - 1)
            },
        horizontalArrangement = Arrangement.spacedBy(Space.S),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val color by animateColorAsState(
                when {
                    i < accepted -> colors.primary
                    i == accepted -> colors.primary.copy(alpha = 0.38f)
                    else -> colors.outlineVariant
                },
                if (reduced) snap() else spring(stiffness = Spring.StiffnessMediumLow),
                label = "segment",
            )
            Box(Modifier.size(width = 28.dp, height = 6.dp).clip(CircleShape).background(color))
        }
    }
}

/** What is happening, in a word or two: ink while it goes well, the error colour when a try is not accepted. */
@Composable
private fun Status(text: String, problem: Boolean) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    AnimatedContent(
        targetState = text to problem,
        transitionSpec = {
            if (reduced) fadeIn(tween(CROSSFADE_MS)) togetherWith fadeOut(tween(CROSSFADE_MS))
            else (fadeIn(FadeSpring) + scaleIn(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.92f)) togetherWith fadeOut(FadeSpring)
        },
        label = "status",
    ) { (label, wrong) ->
        Row(
            Modifier.testTag(VoiceTags.STATUS).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (wrong) {
                Icon(CardoIcons.ErrorOutline, contentDescription = null, tint = colors.error, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Space.S))
            }
            Text(label, style = CardoType.BodyStrong, color = if (wrong) colors.error else colors.onSurface, textAlign = TextAlign.Center)
        }
    }
}

/** The phrase to say, large and in quotes. */
@Composable
private fun Phrase(text: String, style: TextStyle = CardoType.Title) {
    Text(
        stringResource(R.string.quoted, text),
        style = style.copy(lineBreak = LineBreak.Heading),
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().testTag(VoiceTags.PHRASE),
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = CardoType.Body.copy(lineBreak = LineBreak.Heading),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A title and a short paragraph under it. */
@Composable
private fun Words(title: String, body: String) {
    Text(
        title,
        style = CardoType.Title.copy(lineBreak = LineBreak.Heading),
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().semantics { heading() },
    )
    Spacer(Modifier.height(Space.M))
    Note(body)
}

/** Which of the five phrases the introduction shows: a whole command, not the wake phrase alone. */
private const val SAMPLE_PHRASE = 3
