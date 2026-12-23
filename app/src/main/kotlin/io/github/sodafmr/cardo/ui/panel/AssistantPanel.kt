package io.github.sodafmr.cardo.ui.panel

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.shadow.ShadowContext
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.UiAction
import io.github.sodafmr.cardo.ui.flower.CardoFlower
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.CardHost
import io.github.sodafmr.cardo.ui.panel.cards.InLanguage
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.CardoTextStyles
import io.github.sodafmr.cardo.ui.theme.Corners
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Motion
import io.github.sodafmr.cardo.ui.theme.PanelTheme
import io.github.sodafmr.cardo.ui.theme.Space

/**
 * The assistant panel: what users see every time they call Cardo. Full-screen and transparent, so the app underneath
 * stays visible; the voice session hosts it in its window. Stateless apart from animation and the text being typed.
 *
 * Layout, bottom to top:
 * - the bloom, floating at the bottom centre over a faint haze of its colour, with the keyboard (bottom-left) and close
 *   (bottom-right) buttons in the corners; while typing, the bloom sinks away and the type bar takes the bottom;
 * - one compact sheet just above the bloom, of smoked glass, dark enough that its text meets contrast over any
 *   app: the transcript in small type, Cardo's reply (both revealed word by word), the result cards and the response
 *   buttons (Send/Call/Yes, Cancel, …) pinned at its foot so they never scroll away. The sheet grows out of the bloom
 *   on the bloom's own spring, and what is in it arrives in reading order. With only a transcript or a status line it
 *   is no bigger than that line. It is never taller than 75% of the screen and scrolls (newest at the bottom, older
 *   text fading out at the top) when it would be.
 *
 * The bloom is drawn over the sheet, so florets that stretch with the voice cross the sheet's edge instead of being
 * cut by it. Nothing dims the rest of the screen. Tapping outside the sheet and the bloom, the close button or back
 * calls [onDismiss] (back first closes the type bar if open). The keyboard button and [UiAction.Type] open the type
 * bar and also report [UiAction.Type], so the mic can stop.
 *
 * @param level live audio level 0..1 (the microphone while listening, Cardo's voice while speaking), read every frame.
 * @param onUndo the button shown while [PanelUiState.canUndo] was tapped.
 * @param onBloomTap the bloom was tapped while Cardo was not listening: it stops talking and listens.
 */
@Composable
fun AssistantPanel(
    state: PanelUiState,
    level: () -> Float,
    onUiAction: (UiAction) -> Unit,
    onTyped: (String) -> Unit,
    onUndo: () -> Unit,
    onBloomTap: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AssistantPanelContent(state, level, onUiAction, onTyped, onDismiss, modifier, onUndo, onBloomTap, flowerFrame = null)
}

/**
 * Side of the bloom's square box in a window of [width] x [height]. The bloom itself is about 0.56 of it across; the
 * rest is room for its glow. It steps down where the window is short (a phone on its side), so the sheet keeps its
 * room, and up on tablets and unfolded foldables.
 */
internal fun dockSize(width: Dp, height: Dp): Dp = when {
    height < 480.dp -> 150.dp
    min(width, height) >= 600.dp -> 260.dp
    else -> 220.dp
}

/**
 * How far the sheet reaches down into the bloom's box. No more than the padding at the foot of the sheet: the bloom
 * is on top, and nothing that can be tapped may lie under it.
 */
private val SheetOverlap = Space.M

@Composable
private fun PanelIn(lang: Lang?, content: @Composable () -> Unit) = InLanguage(lang) { PanelTheme(content) }

/** [AssistantPanel] with the flower pinned to fixed frames ([flowerFrame] maps the live state to a frame) for tests. */
@Composable
internal fun AssistantPanelContent(
    state: PanelUiState,
    level: () -> Float,
    onUiAction: (UiAction) -> Unit,
    onTyped: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onUndo: () -> Unit = {},
    onBloomTap: () -> Unit = {},
    flowerFrame: ((FlowerState) -> FlowerFrame)? = null,
) = PanelIn(state.lang) {
    val visible = state.phase != PanelPhase.Hidden
    var typeBarRequested by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(visible) { if (!visible) typeBarRequested = false }
    val typing = visible && (state.typing || typeBarRequested)
    val flowerState = rememberPanelFlowerState(state.phase, state.successPulse, typing)
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val shown by animateFloatAsState(if (visible) 1f else 0f, if (reduced) tween(CROSSFADE_MS) else Motion.panelSpring, label = "panel")
    val shade by animateFloatAsState(if (visible && !typing) 1f else 0f, if (reduced) tween(CROSSFADE_MS) else Motion.panelSpring, label = "shade")
    val sheet = CardoColors.Coal.copy(alpha = if (state.blurBehind) SheetTint.BLUR else SheetTint.SOLID)
    val openTypeBar = {
        typeBarRequested = true
        onUiAction(UiAction.Type)
    }

    PanelHaptics(state)

    // Without a dispatcher owner (a bare session window) the host handles back itself: VoiceInteractionSession.onBackPressed.
    if (visible && LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler { if (typeBarRequested) typeBarRequested = false else onDismiss() }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val screenHeight = maxHeight
        // The bloom's box stays clear of the corner buttons, however narrow the window.
        val dock = min(dockSize(maxWidth, maxHeight), maxWidth - (CornerControlSize + SheetMargin) * 2)
        Box(
            Modifier
                .matchParentSize()
                .testTag(PanelTags.OUTSIDE)
                .clickable(
                    enabled = visible,
                    interactionSource = null,
                    indication = null,
                    onClickLabel = stringResource(R.string.panel_dismiss),
                    onClick = onDismiss,
                ),
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .size(dock)
                .bloomShade { shade }
                // A tap where the bloom floats is never a tap "outside". While Cardo listens or works it does nothing.
                .pointerInput(Unit) { detectTapGestures { } },
        )
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(top = Space.L),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.CenterHorizontally,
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
                    sheet = sheet,
                    onUiAction = onUiAction,
                    onType = openTypeBar,
                    onUndo = onUndo,
                )
            }
            BottomControls(
                typing = typing,
                shown = { shown },
                enabled = visible,
                dock = dock,
                onType = openTypeBar,
                onSubmit = {
                    typeBarRequested = false
                    onTyped(it)
                },
                onDismiss = onDismiss,
            )
        }
        CardoFlower(
            state = flowerState,
            level = level,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().size(dock).testTag(PanelTags.FLOWER),
            frameOverride = flowerFrame?.invoke(flowerState),
        )
        // On top of the bloom, because the view it is drawn in keeps every touch from what lies under it.
        if (state.canInterrupt && !typing) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .size(dock)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        onClickLabel = stringResource(R.string.panel_talk),
                        onClick = onBloomTap,
                    ),
            )
        }
    }
}

/**
 * A click when Cardo starts to listen and one when its answer is there (a different one when it failed), through the
 * phone's own haptics, so they follow the system setting as well as Cardo's.
 */
@Composable
private fun PanelHaptics(state: PanelUiState) {
    val haptics = LocalHapticFeedback.current
    val on by rememberUpdatedState(state.haptics)
    val listening = state.phase == PanelPhase.Listening
    LaunchedEffect(listening) { if (listening && on) haptics.performHapticFeedback(HapticFeedbackType.ContextClick) }
    val failed by rememberUpdatedState(state.phase == PanelPhase.Error)
    LaunchedEffect(state.response) {
        if (state.response != null && on) haptics.performHapticFeedback(if (failed) HapticFeedbackType.Reject else HapticFeedbackType.Confirm)
    }
}

/** The sheet never takes more than this share of the screen height. */
internal const val MAX_CONTENT_FRACTION = 0.75f
private const val CROSSFADE_MS = 250

/** On wide screens the sheet stays a readable column instead of stretching edge to edge. */
private val SheetMaxWidth = 560.dp
private val SheetShape = RoundedCornerShape(Corners.Sheet)

/** The shadow of the sheet, only around it: under the glass it would darken what is seen through it. */
private fun Modifier.shadowAround(shadows: ShadowContext): Modifier = drawWithCache {
    val shadow = shadows.createDropShadowPainter(SheetShape, Shadow(radius = 32.dp, color = Color.Black, spread = -14.dp, offset = DpOffset(0.dp, 18.dp), alpha = 0.5f))
    val sheet = Path().apply { addOutline(SheetShape.createOutline(size, layoutDirection, this@drawWithCache)) }
    onDrawBehind {
        clipPath(sheet, ClipOp.Difference) { with(shadow) { draw(size) } }
    }
}

/** The edge of the glass, brighter where the light falls on it. */
private val SheetRim = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.34f), 0.35f to Color.White.copy(alpha = 0.12f), 1f to Color.White.copy(alpha = 0.16f))

/** How long Cardo listens in silence before it shows an example, and which one comes next. */
internal const val EXAMPLE_AFTER_MS = 2_000L
internal var exampleTurn = 0

/** How long after one part of an answer the next one starts to arrive. */
internal const val ARRIVAL_STAGGER_MS = 70L

@Composable
private fun PanelContent(
    state: PanelUiState,
    typing: Boolean,
    maxHeight: Dp,
    sheet: Color,
    onUiAction: (UiAction) -> Unit,
    onType: () -> Unit,
    onUndo: () -> Unit,
) {
    val response = state.response
    val extra = state.extra.takeIf { response == null }
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val shadows = LocalGraphicsContext.current.shadowContext
    val hasReply = !response?.display.isNullOrBlank()
    val status = when {
        hasReply || typing || extra != null -> null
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
    // What is being written shows its end. A question shows its beginning, because the options mean nothing without it.
    val asks = cards.any { it is Card.Choices }
    val scroll = rememberSaveable(asks, saver = ScrollState.Saver) { ScrollState(0) }
    val reply = response?.display?.takeIf { it.isNotBlank() } ?: status
    // Undo belongs to an answer that is finished: not while Cardo asks for something or reports a failure.
    val undo = state.canUndo && response != null && state.phase != PanelPhase.Error
    val empty = state.transcript.isBlank() && reply == null && cards.isEmpty() && actions.isEmpty() && !undo && extra == null

    Column(
        Modifier
            .padding(horizontal = SheetMargin)
            .widthIn(max = SheetMaxWidth)
            .heightIn(max = maxHeight)
            .testTag(PanelTags.CONTENT)
            .then(if (empty) Modifier else Modifier.shadowAround(shadows))
            .clip(SheetShape)
            .background(if (empty) Color.Transparent else sheet)
            // Over a dark app the fill alone has no edge.
            .then(if (empty) Modifier else Modifier.border(1.dp, SheetRim, SheetShape))
            // The sheet grows upwards out of the bloom as its content arrives, on the bloom's spring. What it holds
            // keeps to its top edge, so the words already there ride up with it and the rest comes into view below.
            // Compose keeps a drawn shadow for every size it has had, and this window lives as long as the app does.
            .animateContentSize(if (reduced) snap() else SheetSizeSpring, Alignment.TopCenter) { _, _ -> shadows.clearCache() }
            // Taps on the sheet are not taps "outside": keep them from dismissing.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        InLanguage(response?.lang ?: extra?.lang) {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .fadeTopWhenScrolled(scroll, fromTop = asks)
                    .verticalScroll(scroll, reverseScrolling = !asks)
                    .padding(horizontal = SheetPadding),
            ) {
                if (state.transcript.isNotBlank()) TranscriptText(state.transcript, Modifier.padding(top = Space.L))
                if (reply != null) {
                    ResponseText(reply, Modifier.padding(top = if (state.transcript.isNotBlank()) Space.XS else Space.L), status = !hasReply)
                }
                extra?.Content(Modifier.padding(top = if (state.transcript.isNotBlank()) Space.M else Space.L))
                // Said nothing yet: something to say, word for word. Not announced, the microphone is open.
                val silent = !typing && response == null && extra == null && state.phase == PanelPhase.Listening && state.transcript.isBlank()
                Arriving(silent, EXAMPLE_AFTER_MS, reduced, density, "example") {
                    val examples = stringArrayResource(R.array.try_saying)
                    val example = remember { examples[exampleTurn++ % examples.size] }
                    Text(stringResource(R.string.quoted, example), Modifier.padding(top = Space.XS), PanelPalette.Reply, style = CardoTextStyles.Reply)
                }
                CardSlot(cards, reduced, onAction)
                if (!empty) Spacer(Modifier.height(Space.L))
            }
            // The buttons come last, after the cards they act on.
            val after = if (reduced) 0L else (cards.size + 1) * ARRIVAL_STAGGER_MS
            Arriving(actions.isNotEmpty(), after, reduced, density, "actions") {
                // Keep the last buttons on screen while they leave.
                val last = remember { mutableStateOf(actions) }
                if (actions.isNotEmpty()) last.value = actions
                ActionButtons(last.value, response?.card, onAction, Modifier.padding(horizontal = SheetPadding).padding(bottom = SheetPadding))
            }
            Arriving(undo, after, reduced, density, "undo") {
                UndoButton(onUndo, Modifier.padding(horizontal = SheetPadding).padding(bottom = SheetPadding))
            }
        }
    }
}

/** Waits [ms] on the frame clock, as the animations around it do. */
private suspend fun awaitFrames(ms: Long) {
    if (ms <= 0) return
    val start = withFrameMillis { it }
    do {
        val now = withFrameMillis { it }
    } while (now - start < ms)
}

/** Shows [content] while [visible], springing up like a card, [afterMs] after it was asked for. Leaving is not held back. */
@Composable
private fun ColumnScope.Arriving(visible: Boolean, afterMs: Long, reduced: Boolean, density: Density, label: String, content: @Composable () -> Unit) {
    var arrived by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) awaitFrames(afterMs)
        arrived = visible
    }
    AnimatedVisibility(visible && arrived, enter = cardEnter(reduced, density), exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)), label = label) { content() }
}

/**
 * The cards, each springing up from 24 dp below a moment after the one above it, so an answer is read from the top
 * (crossfading together under reduced motion).
 */
@Composable
private fun CardSlot(cards: List<Card>, reduced: Boolean, onAction: (UiAction) -> Unit) {
    val density = LocalDensity.current
    AnimatedContent(
        targetState = cards,
        // The sheet animates its own size, so the slot takes its new one at once.
        transitionSpec = { ContentTransform(fadeIn(tween(CROSSFADE_MS)), fadeOut(spring(stiffness = Spring.StiffnessMedium)), sizeTransform = null) },
        label = "cards",
    ) { shown ->
        Column {
            shown.forEachIndexed { i, card ->
                Spacer(Modifier.height(SheetPadding))
                val rise = remember { Animatable(if (reduced) 1f else 0f) }
                LaunchedEffect(Unit) {
                    if (rise.value < 1f) {
                        awaitFrames((i + 1) * ARRIVAL_STAGGER_MS)
                        rise.animateTo(1f, Motion.cardSpring)
                    }
                }
                CardHost(
                    card,
                    Modifier.graphicsLayer {
                        alpha = rise.value.coerceIn(0f, 1f)
                        translationY = (1f - rise.value) * CardRise.toPx()
                    },
                    onUiAction = onAction,
                )
            }
        }
    }
}

private val CardRise = 24.dp

@Composable
private fun BottomControls(
    typing: Boolean,
    shown: () -> Float,
    enabled: Boolean,
    dock: Dp,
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
                modifier = Modifier.navigationBarsPadding().imePadding().padding(horizontal = SheetMargin, vertical = Space.M),
            )
        } else {
            // The space the bloom floats in; the sheet above ends a little inside it, over the glow.
            Box(Modifier.fillMaxWidth().navigationBarsPadding().height(dock - SheetOverlap)) {
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = SheetMargin)
                        .padding(bottom = ControlBottomMargin),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleButton(CardoIcons.Keyboard, stringResource(R.string.panel_type_to_cardo), onType, size = CornerControlSize, enabled = enabled)
                    Spacer(Modifier.weight(1f))
                    CircleButton(CardoIcons.Close, stringResource(R.string.panel_close), onDismiss, size = CornerControlSize, enabled = enabled)
                }
            }
        }
    }
}

/**
 * A haze of thistle where the bloom floats, all that sits between it and the app underneath. It is faint and fades out
 * well beyond the bloom's box along an eased curve, so it has no edge: on a white screen it reads as the bloom's own
 * light, on a dark one it is not seen.
 */
private fun Modifier.bloomShade(strength: () -> Float): Modifier = drawWithCache {
    val radius = size.minDimension * 0.78f
    val brush = Brush.radialGradient(
        0f to ShadeTint.copy(alpha = 0.20f),
        0.30f to ShadeTint.copy(alpha = 0.145f),
        0.50f to ShadeTint.copy(alpha = 0.085f),
        0.70f to ShadeTint.copy(alpha = 0.035f),
        0.86f to ShadeTint.copy(alpha = 0.009f),
        1f to ShadeTint.copy(alpha = 0f),
        center = size.center,
        radius = radius,
    )
    onDrawBehind {
        val a = strength()
        if (a > 0f) drawCircle(brush, radius, size.center, alpha = a.coerceAtMost(1f))
    }
}

private val ShadeTint = CardoColors.Thistle

/**
 * Opacity of the sheet, which every line of panel text sits on. `PanelContrastTest` checks all panel text
 * colours against it composited over white. The round controls and the type field have opaque fills of their own.
 */
internal object SheetTint {
    /** Without a blur behind, what is seen through it must not compete with the text. */
    const val SOLID = 0.9f

    /** With a real blur behind: lighter, yet the status line keeps 4.5:1 even if the blur were missing. */
    const val BLUR = 0.8f
}

/** Text that goes on above the top edge fades out under it instead of being cut. */
private fun Modifier.fadeTopWhenScrolled(scroll: ScrollState, fromTop: Boolean): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val fade = Space.Section.toPx()
            val mask = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = fade)
            onDrawWithContent {
                drawContent()
                // With reverseScrolling 0 shows the bottom, and anything below maxValue has more above.
                val more = if (fromTop) scroll.value > 0 else scroll.value < scroll.maxValue
                if (more) drawRect(mask, blendMode = BlendMode.DstIn)
            }
        }

/** Cards spring up from 24 dp below on [Motion.cardSpring]; reduced motion fades only. */
private fun cardEnter(reduced: Boolean, density: Density): EnterTransition {
    if (reduced) return fadeIn(tween(CROSSFADE_MS))
    val rise = with(density) { CardRise.roundToPx() }
    return fadeIn(Motion.cardSpring) + slideInVertically(CardOffsetSpring) { rise }
}

/** The sheet and the controls come up out of the bloom, from a little smaller, on the bloom's spring. */
private fun panelEnter(reduced: Boolean, density: Density): EnterTransition {
    if (reduced) return fadeIn(tween(CROSSFADE_MS))
    val rise = with(density) { Space.XXL.roundToPx() }
    return fadeIn(Motion.panelSpring) + slideInVertically(BloomOffsetSpring) { rise } +
        scaleIn(Motion.bloomSpring, initialScale = 0.9f, transformOrigin = TransformOrigin(0.5f, 1f))
}

private fun panelExit(reduced: Boolean, density: Density): ExitTransition {
    if (reduced) return fadeOut(tween(CROSSFADE_MS))
    val drop = with(density) { Space.M.roundToPx() }
    return fadeOut(spring(stiffness = Spring.StiffnessMedium)) + slideOutVertically(PanelOffsetSpring) { drop }
}

/** [Motion.cardSpring] for offsets. */
private val CardOffsetSpring: FiniteAnimationSpec<IntOffset> =
    spring(Motion.cardSpring.dampingRatio, Motion.cardSpring.stiffness, IntOffset.VisibilityThreshold)

/** [Motion.bloomSpring] for offsets and sizes. */
private val BloomOffsetSpring: FiniteAnimationSpec<IntOffset> =
    spring(Motion.bloomSpring.dampingRatio, Motion.bloomSpring.stiffness, IntOffset.VisibilityThreshold)
private val SheetSizeSpring: FiniteAnimationSpec<IntSize> =
    spring(Motion.bloomSpring.dampingRatio, Motion.bloomSpring.stiffness, IntSize.VisibilityThreshold)

/** [Motion.panelSpring] for offsets. */
private val PanelOffsetSpring: FiniteAnimationSpec<IntOffset> =
    spring(Motion.panelSpring.dampingRatio, Motion.panelSpring.stiffness, IntOffset.VisibilityThreshold)
