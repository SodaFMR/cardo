package io.github.sodafmr.cardo.ui.panel

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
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
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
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

/**
 * The assistant panel: what users see every time they say "Cardo". Full-screen and transparent, so the app underneath
 * stays visible; P7 hosts it in the VoiceInteractionSession window. Stateless apart from animation and the text being
 * typed.
 *
 * Layout, bottom to top:
 * - the bloom, floating at the bottom centre over a soft local shade so it stands out on light and dark apps alike,
 *   with the keyboard (bottom-left) and close (bottom-right) buttons in the corners; while typing, the bloom sinks
 *   away and the type bar takes the bottom;
 * - one compact sheet just above the bloom, on its own near-opaque Night fill so its text meets contrast over any
 *   app: the transcript in small type (revealed word by word), Cardo's reply, the result card springing up from
 *   24 dp below, and the response buttons (Send/Call/Yes, Cancel, …) pinned at its foot so they never scroll away.
 *   With only a transcript or a status line it is no bigger than that line. It is never taller than 75% of the screen
 *   and scrolls (newest at the bottom, older text fading out at the top) when it would be.
 *
 * Nothing dims the rest of the screen. Tapping outside the sheet and the bloom, the close button or back calls
 * [onDismiss] (back first closes the type bar if open). The keyboard button and [UiAction.Type] open the type bar and
 * also report [UiAction.Type], so the mic can stop.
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

/** How far the sheet reaches down into the bloom's box, where there is only glow. */
private val SheetOverlap = 28.dp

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
    val shade by animateFloatAsState(if (visible && !typing) 1f else 0f, if (reduced) tween(CROSSFADE_MS) else Motion.panelSpring, label = "shade")
    val sheet = CardoColors.Night.copy(alpha = if (state.blurBehind) SheetTint.BLUR else SheetTint.SOLID)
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
        val dock = dockSize(maxWidth, maxHeight)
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
                // A tap on the bloom is not a tap "outside" either.
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            CardoFlower(
                state = flowerState,
                level = level,
                modifier = Modifier.fillMaxSize().testTag(PanelTags.FLOWER),
                frameOverride = flowerFrame?.invoke(flowerState),
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(top = 16.dp),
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
    }
}

/** The sheet never takes more than this share of the screen height (Review Focus 1). */
internal const val MAX_CONTENT_FRACTION = 0.75f
private const val CROSSFADE_MS = 250

/** On wide screens the sheet stays a readable column instead of stretching edge to edge. */
private val SheetMaxWidth = 560.dp
private val SheetShape = RoundedCornerShape(28.dp)

@Composable
private fun PanelContent(
    state: PanelUiState,
    typing: Boolean,
    maxHeight: Dp,
    sheet: Color,
    onUiAction: (UiAction) -> Unit,
    onType: () -> Unit,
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
    val reply = response?.display?.takeIf { it.isNotBlank() } ?: status
    val empty = state.transcript.isBlank() && reply == null && cards.isEmpty() && actions.isEmpty()

    Column(
        Modifier
            .padding(horizontal = SheetMargin)
            .widthIn(max = SheetMaxWidth)
            .heightIn(max = maxHeight)
            .testTag(PanelTags.CONTENT)
            .clip(SheetShape)
            .background(if (empty) Color.Transparent else sheet)
            // Taps on the sheet are not taps "outside": keep them from dismissing.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        InLanguage(response?.lang) {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .fadeTopWhenScrolled(scroll)
                    .verticalScroll(scroll, reverseScrolling = true)
                    .padding(horizontal = SheetPadding),
            ) {
                if (state.transcript.isNotBlank()) TranscriptText(state.transcript, Modifier.padding(top = SheetPadding - 4.dp))
                if (reply != null) {
                    ResponseText(reply, Modifier.padding(top = if (state.transcript.isNotBlank()) 6.dp else SheetPadding - 4.dp), status = !hasReply)
                }
                CardSlot(cards, reduced, onAction)
                if (!empty) Spacer(Modifier.height(SheetPadding - 4.dp))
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
                ActionButtons(last.value, response?.card, onAction, Modifier.padding(horizontal = SheetPadding).padding(bottom = SheetPadding))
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
                modifier = Modifier.navigationBarsPadding().imePadding().padding(horizontal = SheetMargin, vertical = 12.dp),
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
 * A soft shade behind the bloom, darkest at its heart and gone by the edge of its box. It is all that sits between
 * the bloom and the app underneath: enough for the florets to read on a white screen, invisible on a dark one.
 */
private fun Modifier.bloomShade(strength: () -> Float): Modifier = drawWithCache {
    val radius = size.minDimension * 0.5f
    val brush = Brush.radialGradient(
        0f to CardoColors.Night.copy(alpha = 0.50f),
        0.55f to CardoColors.Night.copy(alpha = 0.34f),
        0.8f to CardoColors.Night.copy(alpha = 0.12f),
        1f to CardoColors.Night.copy(alpha = 0f),
        center = size.center,
        radius = radius,
    )
    onDrawBehind {
        val a = strength()
        if (a > 0f) drawCircle(brush, radius, size.center, alpha = a.coerceAtMost(1f))
    }
}

/**
 * Night opacity of the sheet, which every line of panel text sits on. `PanelContrastTest` checks all panel text
 * colours against it composited over white. The round controls and the type field have opaque fills of their own.
 */
internal object SheetTint {
    const val SOLID = 0.92f

    /** With a real blur behind: lighter, yet the Lilac status line keeps 4.5:1 even if the blur were missing. */
    const val BLUR = 0.8f
}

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
