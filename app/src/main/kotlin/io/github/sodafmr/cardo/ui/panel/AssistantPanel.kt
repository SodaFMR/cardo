package io.github.sodafmr.cardo.ui.panel

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.UiAction
import io.github.sodafmr.cardo.ui.flower.CardoFlower
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.CardHost
import io.github.sodafmr.cardo.ui.panel.cards.InLanguage
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Motion
import io.github.sodafmr.cardo.ui.theme.PanelTheme
import kotlin.math.min

/**
 * The assistant panel: what users see every time they say "Cardo". Full-screen and transparent; P7 hosts it in the
 * VoiceInteractionSession window. Stateless apart from animation and the text being typed.
 *
 * Layout, bottom to top:
 * - the flower, centred and growing out of the bottom edge, flanked by the keyboard (bottom-left) and close
 *   (bottom-right) buttons; while typing, the flower sinks away and the type bar takes the bottom;
 * - the response buttons (Send/Call/Yes, Cancel, …), pinned so they never scroll away;
 * - the content: the transcript (28 sp, revealed word by word), Cardo's reply (20 sp) and the result card springing
 *   up from 24 dp below. It is bottom-anchored, never taller than 75% of the screen, and scrolls (newest at the bottom,
 *   older text fading out at the top) when it would be taller;
 * - a scrim: Night from 92% at the bottom edge to transparent around 55% of the height, extended upward behind taller
 *   content so text always sits on 92% Night. With [PanelUiState.blurBehind] it is lighter.
 *
 * Tapping outside the content, the close button or back calls [onDismiss] (back first closes the type bar if open).
 * The keyboard button and [UiAction.Type] open the type bar and also report [UiAction.Type], so the mic can stop.
 *
 * @param level live audio level 0..1 (the microphone while listening, Cardo's voice while speaking), read every frame.
 */
@Composable
fun AssistantPanel(
    state: PanelUiState,
    level: () -> Float,
    onUiAction: (UiAction) -> Unit,
    onTyped: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AssistantPanelContent(state, level, onUiAction, onTyped, onDismiss, modifier, flowerFrame = null)
}

/** Height of the flower's box, and so how far above the bottom edge the content starts. */
internal val DockHeight = 200.dp

/** [AssistantPanel] with the flower pinned to fixed frames ([flowerFrame] maps the live state to a frame) for tests. */
@Composable
internal fun AssistantPanelContent(
    state: PanelUiState,
    level: () -> Float,
    onUiAction: (UiAction) -> Unit,
    onTyped: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    flowerFrame: ((FlowerState) -> FlowerFrame)? = null,
) = PanelTheme {
    val visible = state.phase != PanelPhase.Hidden
    var typeBarRequested by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(visible) { if (!visible) typeBarRequested = false }
    val typing = visible && (state.typing || typeBarRequested)
    val flowerState = rememberPanelFlowerState(state.phase, state.successPulse, typing)
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val shown by animateFloatAsState(if (visible) 1f else 0f, if (reduced) tween(CROSSFADE_MS) else Motion.panelSpring, label = "panel")
    val openTypeBar = {
        typeBarRequested = true
        onUiAction(UiAction.Type)
    }

    // Without a dispatcher owner (a bare session window) the host handles back itself: VoiceInteractionSession.onBackPressed.
    if (visible && LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler { if (typeBarRequested) typeBarRequested = false else onDismiss() }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val screenHeight = maxHeight
        val contentTop = remember { mutableFloatStateOf(Float.NaN) }
        Scrim(
            shown = { shown },
            contentTop = contentTop.floatValue,
            blurBehind = state.blurBehind,
            enabled = visible,
            onDismiss = onDismiss,
            modifier = Modifier.matchParentSize(),
        )
        CardoFlower(
            state = flowerState,
            level = level,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(DockHeight).testTag(PanelTags.FLOWER),
            frameOverride = flowerFrame?.invoke(flowerState),
        )
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(top = 16.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            AnimatedVisibility(
                visible = visible,
                modifier = Modifier.weight(1f, fill = false),
                enter = panelEnter(reduced, density),
                exit = panelExit(reduced, density),
                label = "content",
            ) {
                PanelContent(
                    state = state,
                    typing = typing,
                    maxHeight = screenHeight * MAX_CONTENT_FRACTION,
                    onUiAction = onUiAction,
                    onType = openTypeBar,
                    onTop = { contentTop.floatValue = it },
                )
            }
            BottomControls(
                typing = typing,
                shown = { shown },
                enabled = visible,
                onType = openTypeBar,
                onSubmit = {
                    typeBarRequested = false
                    onTyped(it)
                },
                onDismiss = onDismiss,
            )
        }
    }
}

/** The content never takes more than this share of the screen height (Review Focus 1). */
internal const val MAX_CONTENT_FRACTION = 0.75f
private const val CROSSFADE_MS = 250

@Composable
private fun PanelContent(
    state: PanelUiState,
    typing: Boolean,
    maxHeight: Dp,
    onUiAction: (UiAction) -> Unit,
    onType: () -> Unit,
    onTop: (Float) -> Unit,
) {
    val response = state.response
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val hasReply = !response?.display.isNullOrBlank()
    val status = when {
        hasReply || typing -> null
        // An error always says so, even when the response carries no text (reduced motion relies on it).
        state.phase == PanelPhase.Error -> stringResource(R.string.panel_error)
        response != null -> null
        state.phase == PanelPhase.Listening && state.transcript.isBlank() -> stringResource(R.string.panel_listening)
        state.phase == PanelPhase.Thinking -> stringResource(R.string.panel_thinking)
        else -> null
    }
    // Picks without a Choices card become one, so every way of choosing looks the same.
    val picks = response?.buttons.orEmpty().filterIsInstance<UiAction.Pick>().map { it.choice }
    val cards = listOfNotNull(response?.card) + if (picks.isNotEmpty() && response?.card !is Card.Choices) listOf(Card.Choices(picks)) else emptyList()
    val actions = response?.buttons.orEmpty().filter { it !is UiAction.Pick }
    val onAction: (UiAction) -> Unit = { if (it == UiAction.Type) onType() else onUiAction(it) }
    val scroll = rememberScrollState()

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .testTag(PanelTags.CONTENT)
            .onGloballyPositioned { onTop(it.positionInRoot().y) }
            // Taps on the content are not taps "outside": keep them from reaching the scrim.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        InLanguage(response?.lang) {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .fadeTopWhenScrolled(scroll)
                    .verticalScroll(scroll, reverseScrolling = true)
                    .padding(horizontal = PanelMargin),
            ) {
                if (state.transcript.isNotBlank()) TranscriptText(state.transcript, Modifier.fillMaxWidth().padding(top = 8.dp))
                val reply = response?.display?.takeIf { it.isNotBlank() } ?: status
                if (reply != null) {
                    ResponseText(reply, Modifier.fillMaxWidth().padding(top = if (state.transcript.isNotBlank()) 12.dp else 8.dp), status = !hasReply)
                }
                CardSlot(cards, reduced, onAction)
                Spacer(Modifier.height(12.dp))
            }
            AnimatedVisibility(
                visible = actions.isNotEmpty(),
                enter = cardEnter(reduced, density),
                exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)),
                label = "actions",
            ) {
                // Keep the last buttons on screen while they leave.
                val last = remember { mutableStateOf(actions) }
                if (actions.isNotEmpty()) last.value = actions
                ActionButtons(last.value, response?.card, onAction, Modifier.padding(horizontal = PanelMargin).padding(bottom = 12.dp))
            }
        }
    }
}

/** The cards, springing up from 24 dp below as they arrive (crossfading under reduced motion). */
@Composable
private fun CardSlot(cards: List<Card>, reduced: Boolean, onAction: (UiAction) -> Unit) {
    val density = LocalDensity.current
    AnimatedContent(
        targetState = cards,
        transitionSpec = {
            cardEnter(reduced, density) togetherWith fadeOut(spring(stiffness = Spring.StiffnessMedium)) using
                SizeTransform(clip = false) { _, _ -> spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntSize.VisibilityThreshold) }
        },
        label = "cards",
    ) { shown ->
        Column {
            shown.forEach { card ->
                Spacer(Modifier.height(16.dp))
                CardHost(card, onUiAction = onAction)
            }
        }
    }
}

@Composable
private fun BottomControls(
    typing: Boolean,
    shown: () -> Float,
    enabled: Boolean,
    onType: () -> Unit,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    AnimatedContent(
        targetState = typing,
        modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = shown() },
        transitionSpec = {
            panelEnter(reduced, density) togetherWith panelExit(reduced, density) using
                SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntSize.VisibilityThreshold) }
        },
        label = "controls",
    ) { typeBar ->
        if (typeBar) {
            TypeBar(
                onSubmit = onSubmit,
                onClose = onDismiss,
                modifier = Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp),
            )
        } else {
            Box(Modifier.fillMaxWidth().height(DockHeight)) {
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = PanelMargin)
                        .padding(bottom = ControlBottomMargin),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleButton(CardoIcons.Keyboard, stringResource(R.string.panel_type_to_cardo), onType, enabled = enabled)
                    Spacer(Modifier.weight(1f))
                    CircleButton(CardoIcons.Close, stringResource(R.string.panel_close), onDismiss, enabled = enabled)
                }
            }
        }
    }
}

/**
 * The scrim. Night rises from transparent (about 55% of the height, or 180 dp above taller content) through an eased
 * ramp to 92% just above the content's top, and stays there to the bottom edge. Its top follows the content on the panel
 * spring. Tapping it dismisses.
 */
@Composable
private fun Scrim(
    shown: () -> Float,
    contentTop: Float,
    blurBehind: Boolean,
    enabled: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalReducedMotion.current
    val top = remember { Animatable(Float.NaN) }
    LaunchedEffect(contentTop) {
        if (contentTop.isNaN()) return@LaunchedEffect
        if (top.value.isNaN() || reduced) top.snapTo(contentTop) else top.animateTo(contentTop, Motion.panelSpring)
    }
    val peak = if (blurBehind) ScrimTint.BLUR_PEAK else ScrimTint.PEAK
    val edge = if (blurBehind) ScrimTint.BLUR_EDGE else ScrimTint.EDGE
    val base = if (blurBehind) ScrimTint.BLUR_BASE else 0f
    val density = LocalDensity.current
    val solidGap = with(density) { 8.dp.toPx() }
    val ramp = with(density) { 180.dp.toPx() }
    Box(
        modifier
            .testTag(PanelTags.SCRIM)
            .clickable(
                enabled = enabled,
                interactionSource = null,
                indication = null,
                onClickLabel = stringResource(R.string.panel_dismiss),
                onClick = onDismiss,
            )
            .drawWithCache {
                val h = size.height
                val contentY = top.value.takeUnless { it.isNaN() } ?: h
                val solid = (contentY - solidGap).coerceIn(1f, h)
                // The ramp may start above the screen when the content is tall: the top edge is then already dim.
                val start = min(h * SCRIM_START, solid - ramp)
                val span = h - start
                fun at(y: Float) = ((y - start) / span).coerceIn(0f, 1f)
                val night = CardoColors.Night
                val brush = Brush.verticalGradient(
                    0f to night.copy(alpha = base),
                    at(start + (solid - start) * 0.35f) to night.copy(alpha = base + (peak - base) * 0.3f),
                    at(start + (solid - start) * 0.7f) to night.copy(alpha = base + (peak - base) * 0.72f),
                    at(solid) to night.copy(alpha = peak),
                    1f to night.copy(alpha = edge),
                    startY = start,
                    endY = h,
                )
                onDrawBehind {
                    val a = shown()
                    if (a > 0f) drawRect(brush, alpha = a.coerceAtMost(1f))
                }
            },
    )
}

/**
 * Night opacities of the scrim. [PEAK] / [BLUR_PEAK] is what every line of panel text sits on (the scrim reaches it
 * just above the content); `PanelContrastTest` checks all panel text colours against it composited over white.
 */
internal object ScrimTint {
    const val PEAK = 0.92f
    const val EDGE = 0.92f

    /** With a real blur behind: lighter, yet the Lilac status line keeps 4.5:1 even if the blur were missing. */
    const val BLUR_PEAK = 0.8f
    const val BLUR_EDGE = 0.85f
    const val BLUR_BASE = 0.2f
}

/** Where the scrim starts when the content is short. */
private const val SCRIM_START = 0.55f

/** While scrolled away from the newest content, the oldest text fades out under the top edge instead of being cut. */
private fun Modifier.fadeTopWhenScrolled(scroll: ScrollState): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val fade = 32.dp.toPx()
            val mask = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = fade)
            onDrawWithContent {
                drawContent()
                // reverseScrolling: 0 shows the bottom; anything below maxValue has more above.
                if (scroll.value < scroll.maxValue) drawRect(mask, blendMode = BlendMode.DstIn)
            }
        }

/** Cards spring up from 24 dp below on [Motion.cardSpring]; reduced motion fades only. */
private fun cardEnter(reduced: Boolean, density: Density): EnterTransition {
    if (reduced) return fadeIn(tween(CROSSFADE_MS))
    val rise = with(density) { 24.dp.roundToPx() }
    return fadeIn(Motion.cardSpring) + slideInVertically(CardOffsetSpring) { rise }
}

private fun panelEnter(reduced: Boolean, density: Density): EnterTransition {
    if (reduced) return fadeIn(tween(CROSSFADE_MS))
    val rise = with(density) { 16.dp.roundToPx() }
    return fadeIn(Motion.panelSpring) + slideInVertically(PanelOffsetSpring) { rise }
}

private fun panelExit(reduced: Boolean, density: Density): ExitTransition {
    if (reduced) return fadeOut(tween(CROSSFADE_MS))
    val drop = with(density) { 12.dp.roundToPx() }
    return fadeOut(spring(stiffness = Spring.StiffnessMedium)) + slideOutVertically(PanelOffsetSpring) { drop }
}

/** [Motion.cardSpring] for offsets. */
private val CardOffsetSpring: FiniteAnimationSpec<IntOffset> =
    spring(Motion.cardSpring.dampingRatio, Motion.cardSpring.stiffness, IntOffset.VisibilityThreshold)

/** [Motion.panelSpring] for offsets. */
private val PanelOffsetSpring: FiniteAnimationSpec<IntOffset> =
    spring(Motion.panelSpring.dampingRatio, Motion.panelSpring.stiffness, IntOffset.VisibilityThreshold)
