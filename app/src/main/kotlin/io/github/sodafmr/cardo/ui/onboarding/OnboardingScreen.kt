package io.github.sodafmr.cardo.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.ui.components.NoInternetBadge
import io.github.sodafmr.cardo.ui.flower.CardoFlower
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Motion

/**
 * First run: six calm steps from "Meet Cardo" to saying its name for the first time. Stateless: [state] says which
 * step is showing and what is already set up; every action goes to [callbacks] (P7 wires the real permission dialog
 * and settings screens). Host it inside [io.github.sodafmr.cardo.ui.theme.CardoTheme]; it follows light/dark.
 *
 * Layout, top to bottom: the back button and a six-dot progress indicator; the step itself (scrolling when it is
 * taller than the screen, for long Spanish copy or large fonts); and a pinned action bar with the primary button and,
 * where a step can be set up later, a text button under it. The primary button keeps its place on every step.
 *
 * - Steps change with a horizontal shared-axis spring (forward slides in from the end, back from the start), or a
 *   crossfade under reduced motion.
 * - Only the microphone gates: Continue unlocks once it is allowed, with "Set up later" to skip. The digital
 *   assistant and battery steps never block (Continue is enabled, quieter until the step is done). Try it finishes
 *   once "Cardo" is heard, or later.
 * - While the try-it step is on screen it calls [OnboardingCallbacks.startTryIt], and [OnboardingCallbacks.stopTryIt]
 *   when it leaves (or the screen goes away).
 * - Back (button or system gesture) calls [OnboardingCallbacks.back] on every step but the first.
 *
 * @param level live microphone level 0..1 for the try-it flower, read every frame.
 */
@Composable
fun OnboardingScreen(state: OnboardingUiState, level: () -> Float, callbacks: OnboardingCallbacks) =
    OnboardingScreenContent(state, level, callbacks, flowerFrame = null)

internal object OnboardingTags {
    const val PRIMARY = "onboarding_primary"
    const val SECONDARY = "onboarding_secondary"
    const val PROGRESS = "onboarding_progress"
}

/** [OnboardingScreen] with the flowers pinned to fixed frames ([flowerFrame] maps a flower state to a frame) for tests. */
@Composable
internal fun OnboardingScreenContent(
    state: OnboardingUiState,
    level: () -> Float,
    callbacks: OnboardingCallbacks,
    flowerFrame: ((FlowerState) -> FlowerFrame)?,
) {
    val currentCallbacks by rememberUpdatedState(callbacks)
    if (state.step == OnboardingStep.TRY_IT) {
        DisposableEffect(Unit) {
            currentCallbacks.startTryIt()
            onDispose { currentCallbacks.stopTryIt() }
        }
    }
    if (state.step != OnboardingStep.WELCOME && LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler { currentCallbacks.back() }
    }

    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        TopBar(state.step, onBack = { currentCallbacks.back() })
        AnimatedContent(
            targetState = state.step,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                stepTransition(forward = forward != rtl, reduced = reduced, distance = with(density) { SlideDistance.roundToPx() })
            },
            label = "step",
        ) { step ->
            StepPage(centered = step == OnboardingStep.WELCOME || step == OnboardingStep.TRY_IT) {
                when (step) {
                    OnboardingStep.WELCOME -> WelcomeStep(flowerFrame)
                    OnboardingStep.PRIVACY -> PrivacyStep()
                    OnboardingStep.MICROPHONE -> MicrophoneStep(state.micGranted, onAllow = { currentCallbacks.requestMicrophone() })
                    OnboardingStep.ASSISTANT ->
                        AssistantStep(state.isDefaultAssistant, onOpen = { currentCallbacks.openAssistantSettings() })
                    OnboardingStep.BATTERY ->
                        BatteryStep(state.batteryUnrestricted, state.manufacturer, onOpen = { currentCallbacks.openBatterySettings() })
                    OnboardingStep.TRY_IT -> TryItStep(state.heardWake, level, flowerFrame)
                }
            }
        }
        ActionBar(actionsFor(state, currentCallbacks))
    }
}

// --- chrome ------------------------------------------------------------------------------------------

/** Shared-axis X on springs: the incoming step slides in from [SlideDistance] while the outgoing one slides away. */
private fun stepTransition(forward: Boolean, reduced: Boolean, distance: Int): ContentTransform {
    if (reduced) return fadeIn(tween(CROSSFADE_MS)) togetherWith fadeOut(tween(CROSSFADE_MS))
    val sign = if (forward) 1 else -1
    return (slideInHorizontally(SlideSpring) { sign * distance } + fadeIn(FadeSpring)) togetherWith
        (slideOutHorizontally(SlideSpring) { -sign * distance } + fadeOut(FadeSpring))
}

private val SlideDistance = 48.dp
private const val CROSSFADE_MS = 250
private val SlideSpring = spring(Motion.panelSpring.dampingRatio, Motion.panelSpring.stiffness, IntOffset.VisibilityThreshold)
private val FadeSpring = spring<Float>(stiffness = Spring.StiffnessMediumLow)

/** The back button (from the second step on) and the progress dots, centred. */
@Composable
private fun TopBar(step: OnboardingStep, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp)) {
        if (step != OnboardingStep.WELCOME) {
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
        ProgressDots(step, Modifier.align(Alignment.Center))
    }
}

/** Six dots; the current one stretches into a pill. Steps already done stay violet. */
@Composable
private fun ProgressDots(step: OnboardingStep, modifier: Modifier = Modifier) {
    val count = OnboardingStep.entries.size
    val current = step.ordinal + 1
    val description = stringResource(R.string.onboarding_step_of, current, count)
    val reduced = LocalReducedMotion.current
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .testTag(OnboardingTags.PROGRESS)
            .clearAndSetSemantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(current.toFloat(), 1f..count.toFloat(), steps = count - 2)
            },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OnboardingStep.entries.forEach { dot ->
            val width by animateDpAsState(
                if (dot == step) 24.dp else 8.dp,
                if (reduced) snap() else spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
                label = "dot",
            )
            val color by animateColorAsState(
                if (dot.ordinal <= step.ordinal) colors.primary else colors.outlineVariant,
                if (reduced) snap() else spring(stiffness = Spring.StiffnessMediumLow),
                label = "dotColor",
            )
            Box(Modifier.size(width, 8.dp).clip(CircleShape).background(color))
        }
    }
}

/** How the primary button looks: the violet gradient, a quieter tonal pill (enabled), or disabled grey. */
private enum class PrimaryLook { Filled, Tonal, Disabled }

/**
 * What the action bar shows for a step: the primary button and an optional text button under it.
 * [disabledReason] is what TalkBack hears while the primary button is disabled ("Allow the microphone first").
 */
private class StepActions(
    val primary: String,
    val look: PrimaryLook,
    val onPrimary: () -> Unit,
    val secondary: String? = null,
    val onSecondary: () -> Unit = {},
    val disabledReason: String? = null,
)

/**
 * - MICROPHONE gates: Continue stays disabled until the microphone is allowed, with "Set up later" to skip.
 * - ASSISTANT and BATTERY never gate (Android cannot always tell us they are done, e.g. Xiaomi Autostart): until
 *   the step is detected as done the card's own button is the call to action and Continue is a tonal pill, still
 *   enabled; once done Continue turns violet.
 * - TRY_IT finishes once "Cardo" is heard, or later via "Try later".
 */
@Composable
private fun actionsFor(state: OnboardingUiState, callbacks: OnboardingCallbacks): StepActions {
    val next = { callbacks.next() }
    val continueLabel = stringResource(R.string.onboarding_continue)
    fun lookFor(done: Boolean, gates: Boolean) = when {
        done -> PrimaryLook.Filled
        gates -> PrimaryLook.Disabled
        else -> PrimaryLook.Tonal
    }
    return when (state.step) {
        OnboardingStep.WELCOME -> StepActions(stringResource(R.string.onboarding_get_started), PrimaryLook.Filled, next)
        OnboardingStep.PRIVACY -> StepActions(continueLabel, PrimaryLook.Filled, next)
        OnboardingStep.MICROPHONE -> StepActions(
            continueLabel, lookFor(state.micGranted, gates = true), next,
            secondary = stringResource(R.string.onboarding_set_up_later).takeUnless { state.micGranted },
            onSecondary = next,
            disabledReason = stringResource(R.string.onboarding_mic_needed_first),
        )
        OnboardingStep.ASSISTANT -> StepActions(continueLabel, lookFor(state.isDefaultAssistant, gates = false), next)
        OnboardingStep.BATTERY -> StepActions(continueLabel, lookFor(state.batteryUnrestricted, gates = false), next)
        OnboardingStep.TRY_IT -> {
            val finish = { callbacks.finish() }
            StepActions(
                stringResource(R.string.onboarding_try_finish), lookFor(state.heardWake, gates = true), finish,
                secondary = stringResource(R.string.onboarding_try_later).takeUnless { state.heardWake },
                onSecondary = finish,
                disabledReason = stringResource(R.string.onboarding_try_needed_first),
            )
        }
    }
}

/**
 * Pinned to the bottom: the primary button, then a slot for the text button. The slot keeps its height when empty so
 * the primary button never jumps between steps.
 */
@Composable
private fun ActionBar(actions: StepActions) {
    Column(Modifier.fillMaxWidth().padding(start = Margin, end = Margin, top = 12.dp, bottom = 8.dp)) {
        PrimaryButton(
            actions.primary, actions.look, actions.onPrimary, actions.disabledReason,
            Modifier.testTag(OnboardingTags.PRIMARY),
        )
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            Crossfade(actions.secondary, animationSpec = FadeSpring, label = "secondary") { label ->
                if (label != null) TextButton(label, actions.onSecondary, Modifier.testTag(OnboardingTags.SECONDARY))
            }
        }
    }
}

/**
 * The bottom pill. [PrimaryLook.Filled] is the panel's violet gradient with white text, [PrimaryLook.Tonal] a lilac
 * container (enabled, but quieter than the card's own button above it), [PrimaryLook.Disabled] a quiet grey that
 * tells TalkBack why ([disabledReason]). Looks change with springs.
 */
@Composable
private fun PrimaryButton(label: String, look: PrimaryLook, onClick: () -> Unit, disabledReason: String?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val enabled = look != PrimaryLook.Disabled
    val gradient by animateFloatAsState(
        if (look == PrimaryLook.Filled) 1f else 0f,
        if (reduced) tween(CROSSFADE_MS) else FadeSpring,
        label = "gradient",
    )
    val colorSpec: FiniteAnimationSpec<Color> = if (reduced) tween(CROSSFADE_MS) else spring(stiffness = Spring.StiffnessMediumLow)
    // Tonal: lilac container on light; on dark the panel's tonal night violet (Cancel's colour), since the dark
    // primaryContainer is a saturated violet that would compete with the card's gradient button.
    val light = isLightTheme
    val fill by animateColorAsState(
        when {
            look == PrimaryLook.Disabled -> colors.onSurface.copy(alpha = 0.10f)
            light -> colors.primaryContainer
            else -> PanelPalette.Tonal
        },
        colorSpec,
        label = "primaryFill",
    )
    val textColor by animateColorAsState(
        when (look) {
            PrimaryLook.Filled -> PanelPalette.OnPrimary
            PrimaryLook.Tonal -> if (light) colors.onPrimaryContainer else PanelPalette.Text
            PrimaryLook.Disabled -> colors.onSurface.copy(alpha = 0.38f)
        },
        colorSpec,
        label = "primaryText",
    )
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(CircleShape)
            .drawWithCache {
                onDrawBehind {
                    drawRect(fill)
                    drawRect(PanelPalette.PrimaryGradient, alpha = gradient)
                }
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (!enabled && disabledReason != null) stateDescription = disabledReason }
            .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = ButtonText, color = textColor, textAlign = TextAlign.Center)
    }
}

@Composable
private fun TextButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = ButtonText, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
    }
}

/** A filled action inside a card ("Allow microphone", "Open Settings"): the same violet pill, a little shorter. */
@Composable
private fun CardButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(PanelPalette.PrimaryGradient)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = ButtonText, color = PanelPalette.OnPrimary, textAlign = TextAlign.Center)
    }
}

private val ButtonText: TextStyle
    @Composable get() = MaterialTheme.typography.titleMedium

// --- page scaffolding --------------------------------------------------------------------------------

/** Side margin of every step. */
private val Margin = 24.dp

/**
 * One step's content, scrolling when it does not fit. Hero steps ([centered]) sit in the middle of the space; the
 * others start at the top so titles line up from step to step. A soft fade at the bottom hints at more content.
 */
@Composable
private fun StepPage(centered: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val background = MaterialTheme.colorScheme.background
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .heightIn(min = maxHeight)
                // Hero steps sit a little above the middle (the optical centre), clear of the action bar.
                .padding(start = Margin, end = Margin, top = 8.dp, bottom = if (centered) 56.dp else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (centered) Arrangement.Center else Arrangement.Top,
            content = content,
        )
        AnimatedVisibility(
            visible = scroll.canScrollForward,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(FadeSpring),
            exit = fadeOut(FadeSpring),
        ) {
            Box(Modifier.fillMaxWidth().height(32.dp).background(Brush.verticalGradient(listOf(background.copy(alpha = 0f), background))))
        }
    }
}

@Composable
private fun Title(text: String, style: TextStyle = MaterialTheme.typography.headlineMedium, modifier: Modifier = Modifier) {
    Text(
        text,
        style = style.copy(lineBreak = LineBreak.Heading),
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().semantics { heading() },
    )
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        // Balanced lines: short centred copy should not leave one word dangling on the last line.
        style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The step's symbol: a white glyph on the violet gradient, inside a faint halo. */
@Composable
private fun Medallion(icon: ImageVector) {
    Box(
        Modifier.padding(top = 16.dp).size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(PanelPalette.PrimaryGradient), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = PanelPalette.OnPrimary, modifier = Modifier.size(36.dp))
        }
    }
}

private val isLightTheme: Boolean
    @Composable get() = MaterialTheme.colorScheme.background.luminance() > 0.5f

/** Card fill: white on Petal White (light), a lifted night violet (dark). */
private val cardColor: Color
    @Composable get() = onboardingCardColor(MaterialTheme.colorScheme)

internal fun onboardingCardColor(scheme: ColorScheme): Color =
    if (scheme.background.luminance() > 0.5f) scheme.surfaceContainerLowest else scheme.surfaceContainer

private val CardShape = RoundedCornerShape(24.dp)

/** A rounded group, the onboarding's one card style (setup status, privacy points, battery guide). */
@Composable
internal fun OnboardingCard(modifier: Modifier = Modifier, borderColor: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val border = borderColor ?: MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isLightTheme) 0.6f else 0.5f)
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(cardColor)
            .border(1.dp, border, CardShape)
            .padding(20.dp),
        content = content,
    )
}

// --- the flower hero ---------------------------------------------------------------------------------

/**
 * The flower in a square box (its resting bloom sits on the box's bottom edge). The flower is drawn for a dark
 * backdrop; on Petal White a soft lilac halo behind the crown gives its glow somewhere to land, so it reads as lit
 * rather than smudged. Here there is no bezel for the stem to grow out of, so it dissolves into the page instead of
 * ending on a cut.
 */
@Composable
private fun HeroFlower(state: FlowerState, level: () -> Float, frame: FlowerFrame?, size: Dp) {
    val light = isLightTheme
    val background = MaterialTheme.colorScheme.background
    Box(
        Modifier
            .size(size)
            .drawWithCache {
                val center = Offset(this.size.width / 2f, this.size.height * 0.42f)
                val radius = this.size.width * 0.5f
                val halo = Brush.radialGradient(
                    0f to CardoColors.Lilac.copy(alpha = if (light) 0.42f else 0.16f),
                    0.55f to CardoColors.Lilac.copy(alpha = if (light) 0.16f else 0.05f),
                    1f to CardoColors.Lilac.copy(alpha = 0f),
                    center = center,
                    radius = radius,
                )
                val fadeTop = this.size.height - StemFade.toPx()
                val stemFade = Brush.verticalGradient(listOf(background.copy(alpha = 0f), background), startY = fadeTop, endY = this.size.height)
                onDrawWithContent {
                    drawCircle(halo, radius, center)
                    drawContent()
                    drawRect(stemFade, topLeft = Offset(0f, fadeTop))
                }
            },
    ) {
        CardoFlower(state = state, level = level, modifier = Modifier.fillMaxSize(), frameOverride = frame)
    }
}

/** How much of the stem fades into the page under the hero flower. */
private val StemFade = 16.dp

// --- steps -------------------------------------------------------------------------------------------

@Composable
private fun ColumnScope.WelcomeStep(flowerFrame: ((FlowerState) -> FlowerFrame)?) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        HeroFlower(FlowerState.Appear, level = { 0f }, flowerFrame?.invoke(FlowerState.Appear), heroSize(maxWidth))
    }
    Spacer(Modifier.height(24.dp))
    Title(stringResource(R.string.onboarding_welcome_title), MaterialTheme.typography.displaySmall)
    Spacer(Modifier.height(12.dp))
    Body(stringResource(R.string.onboarding_welcome_body))
    Spacer(Modifier.height(24.dp))
    Text(
        stringResource(R.string.onboarding_welcome_note),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

/** The hero flower: most of the width, but never so tall that the text below is pushed far down. */
private fun heroSize(width: Dp): Dp = min(width * 0.86f, 340.dp)

@Composable
private fun ColumnScope.PrivacyStep() {
    Medallion(CardoIcons.VerifiedUser)
    Spacer(Modifier.height(24.dp))
    Title(stringResource(R.string.onboarding_privacy_title))
    Spacer(Modifier.height(12.dp))
    Body(stringResource(R.string.onboarding_privacy_body))
    Spacer(Modifier.height(24.dp))
    NoInternetBadge()
    Spacer(Modifier.height(24.dp))
    OnboardingCard {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            PrivacyPoint(CardoIcons.Lock, stringResource(R.string.onboarding_privacy_offline))
            PrivacyPoint(CardoIcons.Mic, stringResource(R.string.onboarding_privacy_audio))
            PrivacyPoint(CardoIcons.History, stringResource(R.string.onboarding_privacy_history))
        }
    }
}

@Composable
private fun PrivacyPoint(icon: ImageVector, text: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ColumnScope.MicrophoneStep(granted: Boolean, onAllow: () -> Unit) {
    Medallion(CardoIcons.Mic)
    Spacer(Modifier.height(24.dp))
    Title(stringResource(R.string.onboarding_mic_title))
    Spacer(Modifier.height(12.dp))
    Body(stringResource(R.string.onboarding_mic_body))
    Spacer(Modifier.height(32.dp))
    SetupCard(
        leading = { IconTile(CardoIcons.Mic) },
        title = stringResource(R.string.onboarding_mic_card),
        status = stringResource(if (granted) R.string.onboarding_mic_allowed else R.string.onboarding_mic_needed),
        done = granted,
        action = stringResource(R.string.onboarding_mic_allow),
        onAction = onAllow,
    )
}

@Composable
private fun ColumnScope.AssistantStep(selected: Boolean, onOpen: () -> Unit) {
    Medallion(CardoIcons.Assistant)
    Spacer(Modifier.height(24.dp))
    Title(stringResource(R.string.onboarding_assistant_title))
    Spacer(Modifier.height(12.dp))
    Body(stringResource(R.string.onboarding_assistant_body))
    Spacer(Modifier.height(32.dp))
    val path = stringResource(R.string.onboarding_assistant_path)
    SetupCard(
        header = {
            Text(
                path,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { contentDescription = spokenPath(path) },
            )
        },
        leading = { AppIconTile() },
        title = stringResource(R.string.app_name),
        status = stringResource(if (selected) R.string.onboarding_assistant_selected else R.string.onboarding_assistant_choose),
        done = selected,
        action = stringResource(R.string.onboarding_assistant_open),
        onAction = onOpen,
    )
}

@Composable
private fun ColumnScope.BatteryStep(unrestricted: Boolean, manufacturer: String, onOpen: () -> Unit) {
    Medallion(CardoIcons.BatteryChargingFull)
    Spacer(Modifier.height(24.dp))
    Title(stringResource(R.string.onboarding_battery_title))
    Spacer(Modifier.height(12.dp))
    Body(stringResource(R.string.onboarding_battery_body))
    Spacer(Modifier.height(32.dp))
    SetupCard(
        leading = { IconTile(CardoIcons.BatteryChargingFull) },
        title = stringResource(R.string.onboarding_battery_card),
        status = stringResource(if (unrestricted) R.string.onboarding_battery_unrestricted else R.string.onboarding_battery_restricted),
        done = unrestricted,
        action = stringResource(R.string.onboarding_battery_open),
        onAction = onOpen,
    )
    Spacer(Modifier.height(16.dp))
    OemBatteryGuide(manufacturer)
}

@Composable
private fun ColumnScope.TryItStep(heard: Boolean, level: () -> Float, flowerFrame: ((FlowerState) -> FlowerFrame)?) {
    val flowerState = if (heard) FlowerState.Success else FlowerState.Listening
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        HeroFlower(flowerState, level, flowerFrame?.invoke(flowerState), heroSize(maxWidth))
    }
    Spacer(Modifier.height(24.dp))
    val reduced = LocalReducedMotion.current
    AnimatedContent(
        targetState = heard,
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(CROSSFADE_MS)) togetherWith fadeOut(tween(CROSSFADE_MS))
            } else {
                (fadeIn(FadeSpring) + scaleIn(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.92f)) togetherWith
                    fadeOut(FadeSpring)
            }
        },
        label = "heard",
    ) { done ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Title(
                stringResource(if (done) R.string.onboarding_try_heard_title else R.string.onboarding_try_title),
                MaterialTheme.typography.displaySmall,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(Modifier.height(12.dp))
            Body(stringResource(if (done) R.string.onboarding_try_heard_body else R.string.onboarding_try_body))
        }
    }
}

// --- setup card --------------------------------------------------------------------------------------

/**
 * A setup item: its icon, name and status, and the button that sets it up. When it is done the button folds away, the
 * border turns violet and a check springs onto the icon: "✓ Selected".
 */
@Composable
private fun SetupCard(
    leading: @Composable () -> Unit,
    title: String,
    status: String,
    done: Boolean,
    action: String,
    onAction: () -> Unit,
    header: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val border by animateColorAsState(
        if (done) colors.primary.copy(alpha = 0.55f) else colors.outlineVariant.copy(alpha = if (isLightTheme) 0.6f else 0.5f),
        if (reduced) tween(CROSSFADE_MS) else spring(stiffness = Spring.StiffnessMediumLow),
        label = "border",
    )
    OnboardingCard(borderColor = border) {
        if (header != null) {
            header()
            Spacer(Modifier.height(16.dp))
        }
        Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            Box {
                leading()
                CheckBadge(done, Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                Spacer(Modifier.height(2.dp))
                StatusLine(status, done)
            }
        }
        AnimatedVisibility(
            visible = !done,
            enter = if (reduced) fadeIn(tween(CROSSFADE_MS)) else fadeIn(FadeSpring) + expandVertically(SizeSpring),
            exit = if (reduced) fadeOut(tween(CROSSFADE_MS)) else fadeOut(FadeSpring) + shrinkVertically(SizeSpring),
        ) {
            Column {
                Spacer(Modifier.height(20.dp))
                CardButton(action, onAction)
            }
        }
    }
}

private val SizeSpring = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntSize.VisibilityThreshold)

@Composable
private fun StatusLine(status: String, done: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (done) {
            Icon(CardoIcons.Check, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            status,
            style = if (done) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (done) colors.primary else colors.onSurfaceVariant,
        )
    }
}

/** A 48 dp round tile with the setting's glyph. */
@Composable
private fun IconTile(icon: ImageVector) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(48.dp).clip(CircleShape).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(24.dp))
    }
}

/** Cardo as the system's app picker shows it: the flower on Night, like the launcher icon. */
@Composable
private fun AppIconTile() {
    Box(Modifier.size(48.dp).clip(CircleShape).background(CardoColors.Night), contentAlignment = Alignment.BottomCenter) {
        // An icon, so always the resting bloom: never animating.
        CardoFlower(
            state = FlowerState.Appear,
            level = { 0f },
            modifier = Modifier.size(40.dp).offset(y = (-2).dp),
            frameOverride = RestingBloom,
        )
    }
}

private val RestingBloom = FlowerFrame(FlowerState.Appear, progress = 1f, level = 0f)

/** The reward: a violet check that springs onto the tile once a step is done (fades under reduced motion). */
@Composable
private fun CheckBadge(done: Boolean, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(
        visible = done,
        modifier = modifier,
        enter = if (reduced) fadeIn(tween(CROSSFADE_MS)) else scaleIn(BadgeSpring) + fadeIn(FadeSpring),
        exit = fadeOut(if (reduced) tween(CROSSFADE_MS) else FadeSpring),
    ) {
        val colors = MaterialTheme.colorScheme
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(cardColor)
                .padding(2.dp)
                .clip(CircleShape)
                .background(colors.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(CardoIcons.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(14.dp))
        }
    }
}

/** Bouncy on purpose: the one moment of play in setup. */
private val BadgeSpring: FiniteAnimationSpec<Float> = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium)
