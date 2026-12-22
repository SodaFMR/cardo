package io.github.sodafmr.cardo.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.ui.components.ActionBar
import io.github.sodafmr.cardo.ui.components.BarActions
import io.github.sodafmr.cardo.ui.components.CROSSFADE_MS
import io.github.sodafmr.cardo.ui.components.FadeSpring
import io.github.sodafmr.cardo.ui.components.PillLook
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Motion
import io.github.sodafmr.cardo.ui.theme.Space
import io.github.sodafmr.cardo.ui.voice.EnrolmentRunner
import io.github.sodafmr.cardo.ui.voice.OwnerVoice
import io.github.sodafmr.cardo.ui.voice.VoiceEnrolmentPane
import io.github.sodafmr.cardo.ui.voice.enrolmentActions
import io.github.sodafmr.cardo.ui.voice.rememberEnrolmentRunner

/**
 * First run, from the language to the first thing to say. Stateless: [state] says which step is showing and what is
 * already set up; every action goes to [callbacks], whose host shows the system questions and settings screens. Host
 * it inside [io.github.sodafmr.cardo.ui.theme.CardoTheme]; it follows light and dark.
 *
 * Layout, top to bottom: the back button and a progress line; the step itself, which scrolls when it is taller than
 * the window; and a pinned bar with the main button and, on steps that ask for a decision, a quiet one under it to
 * leave it for later. The main button keeps its place on every step.
 *
 * - The first screen is the language: two names, each in its own language, and nothing else to read. Choosing one
 *   changes the screen at once.
 * - Steps change with a horizontal spring (forward slides in from the end, back from the start), or a crossfade
 *   under reduced motion.
 * - The microphone and assistant steps are always shown and never block: their own button opens the system question,
 *   and Continue is quieter until the step is done.
 * - The voice step runs against [voice]; the host leaves the step out of [OnboardingUiState.steps] when there is none.
 * - Back (button or system gesture) calls [OnboardingCallbacks.back] on every step but the first.
 */
@Composable
fun OnboardingScreen(state: OnboardingUiState, voice: OwnerVoice?, callbacks: OnboardingCallbacks) =
    OnboardingScreenContent(state, voice, callbacks, flowerFrame = null)

internal object OnboardingTags {
    const val PROGRESS = "onboarding_progress"
    fun language(tag: String) = "onboarding_language_$tag"
    fun mode(mode: NetMode) = "onboarding_mode_${mode.name.lowercase()}"
}

/** [OnboardingScreen] with the flowers pinned to fixed frames ([flowerFrame] maps a flower state to a frame) for tests. */
@Composable
internal fun OnboardingScreenContent(
    state: OnboardingUiState,
    voice: OwnerVoice?,
    callbacks: OnboardingCallbacks,
    flowerFrame: ((FlowerState) -> FlowerFrame)?,
) {
    val currentCallbacks by rememberUpdatedState(callbacks)
    val first = state.steps.firstOrNull() ?: OnboardingStep.LANGUAGE
    if (state.step != first && LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler { currentCallbacks.back() }
    }
    // Kept across the step change, so the voice page still has something to show while it slides away.
    val runner = voice?.let { rememberEnrolmentRunner(it, state.lang, active = state.step == OnboardingStep.VOICE) }
    val wakePhrase = stringResource(if (state.bareWakeWord) R.string.wake_word_bare else R.string.wake_phrase)

    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        TopBar(state, first, onBack = { currentCallbacks.back() })
        AnimatedContent(
            targetState = state.step,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                stepTransition(forward = forward != rtl, reduced = reduced, distance = with(density) { SlideDistance.roundToPx() })
            },
            label = "step",
        ) { step ->
            when (step) {
                OnboardingStep.LANGUAGE -> LanguageStep(state.lang, flowerFrame) { currentCallbacks.chooseLanguage(it) }
                OnboardingStep.WELCOME -> WelcomeStep(flowerFrame)
                OnboardingStep.ABILITIES -> AbilitiesStep(online = state.modes.any { it != NetMode.OFFLINE })
                OnboardingStep.MODE -> ModeStep(state.modes, state.mode) { currentCallbacks.chooseMode(it) }
                OnboardingStep.MICROPHONE -> MicrophoneStep(state.micGranted, state.micAsked) { currentCallbacks.requestMicrophone() }
                OnboardingStep.ASSISTANT -> AssistantStep(state.isDefaultAssistant) { currentCallbacks.openAssistantSettings() }
                OnboardingStep.VOICE -> if (runner != null) {
                    VoiceEnrolmentPane(runner.state, runner.phrase, wakePhrase, runner.level, flowerFrame = flowerFrame)
                }
                OnboardingStep.WAKE -> WakeStep(wakePhrase, state.batteryUnrestricted, state.manufacturer) { currentCallbacks.openBatterySettings() }
                OnboardingStep.PERMISSIONS -> PermissionsStep(state.permissions) { currentCallbacks.grant(it) }
                OnboardingStep.DONE -> DoneStep(wakePhrase, state.micGranted, flowerFrame)
            }
        }
        ActionBar(actionsFor(state, runner, currentCallbacks))
    }
}

/** Shared-axis X on springs: the incoming step slides in from [SlideDistance] while the outgoing one slides away. */
private fun stepTransition(forward: Boolean, reduced: Boolean, distance: Int): ContentTransform {
    if (reduced) return fadeIn(tween(CROSSFADE_MS)) togetherWith fadeOut(tween(CROSSFADE_MS))
    val sign = if (forward) 1 else -1
    return (slideInHorizontally(SlideSpring) { sign * distance } + fadeIn(FadeSpring)) togetherWith
        (slideOutHorizontally(SlideSpring) { -sign * distance } + fadeOut(FadeSpring))
}

private val SlideDistance = Space.Page
private val SlideSpring = spring(Motion.panelSpring.dampingRatio, Motion.panelSpring.stiffness, IntOffset.VisibilityThreshold)

/** The back button (from the second step on) and the progress line, centred. The language screen shows neither. */
@Composable
private fun TopBar(state: OnboardingUiState, first: OnboardingStep, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Space.M)) {
        if (state.step != first) {
            val label = stringResource(R.string.onboarding_back)
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Icon(CardoIcons.ArrowBack, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
            }
        }
        val counted = state.steps.filter { it != OnboardingStep.LANGUAGE }
        val current = counted.indexOf(state.step) + 1
        if (current > 0) ProgressLine(current, counted.size, Modifier.align(Alignment.Center))
    }
}

/** A short line that fills as the steps go by, read by TalkBack as "Step 3 of 9". */
@Composable
private fun ProgressLine(current: Int, count: Int, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.onboarding_step_of, current, count)
    val reduced = LocalReducedMotion.current
    val colors = MaterialTheme.colorScheme
    val fraction by animateFloatAsState(
        current / count.toFloat(),
        if (reduced) snap() else spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "progress",
    )
    Box(
        modifier
            .testTag(OnboardingTags.PROGRESS)
            .size(width = 120.dp, height = 4.dp)
            .clip(CircleShape)
            .background(colors.outlineVariant)
            .clearAndSetSemantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(current.toFloat(), 1f..count.toFloat(), steps = (count - 2).coerceAtLeast(0))
            },
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).clip(CircleShape).background(colors.primary))
    }
}

/**
 * The buttons of each step.
 * - The language, welcome and what-Cardo-does steps only continue.
 * - The mode step applies the choice on Continue; "Decide later" leaves it open and Cardo asks the first time an
 *   answer needs the internet. An app that offers a single mode only continues.
 * - The microphone and assistant steps never block: until the step is done their own button is the call to action
 *   and Continue is a tonal pill; once done it turns violet.
 * - The voice step has its own buttons, see [enrolmentActions].
 * - The wake step continues too, quieter while the battery setting is still to do.
 */
@Composable
private fun actionsFor(state: OnboardingUiState, runner: EnrolmentRunner?, callbacks: OnboardingCallbacks): BarActions? {
    val next = { callbacks.next() }
    val continueLabel = stringResource(R.string.onboarding_continue)
    fun whenDone(done: Boolean) = if (done) PillLook.Filled else PillLook.Tonal
    return when (state.step) {
        OnboardingStep.LANGUAGE, OnboardingStep.ABILITIES, OnboardingStep.PERMISSIONS -> BarActions(continueLabel, next)
        OnboardingStep.WELCOME -> BarActions(stringResource(R.string.onboarding_get_started), next)
        OnboardingStep.MODE -> when {
            state.modes.size <= 1 -> BarActions(continueLabel, next)
            state.mode == null -> BarActions(continueLabel, next, PillLook.Tonal, secondary = stringResource(R.string.onboarding_mode_later), onSecondary = next)
            else -> BarActions(continueLabel, next)
        }
        OnboardingStep.MICROPHONE -> BarActions(continueLabel, next, whenDone(state.micGranted))
        OnboardingStep.ASSISTANT -> BarActions(continueLabel, next, whenDone(state.isDefaultAssistant))
        OnboardingStep.VOICE -> runner?.let { enrolmentActions(it, continueLabel, onLeave = next, onFinish = next) }
        OnboardingStep.WAKE -> BarActions(continueLabel, next, whenDone(state.batteryUnrestricted))
        OnboardingStep.DONE -> BarActions(stringResource(R.string.onboarding_done_finish), { callbacks.finish() })
    }
}
