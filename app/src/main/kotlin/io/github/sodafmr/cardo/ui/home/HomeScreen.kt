package io.github.sodafmr.cardo.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.ui.components.HeroFlower
import io.github.sodafmr.cardo.ui.components.NoInternetBadge
import io.github.sodafmr.cardo.ui.components.cardoCardColor
import io.github.sodafmr.cardo.ui.components.isLightTheme
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion

/**
 * What Home shows. P7 builds it from the settings and the wake-word service.
 *
 * @param listening the user's listening switch (on unless the listening mode is Off).
 * @param listeningMode when Cardo listens while the switch is on; anything but Always is spelled out under the status.
 * @param pausedReason why listening is paused right now although the switch is on ("During a call"), already
 *   localized; null while Cardo is really listening.
 * @param isDefaultAssistant false shows a banner that leads to the digital-assistant setting.
 * @param upcomingReminders how many reminders are still to come (shown on the Reminders tile).
 */
@Immutable
data class HomeUiState(
    val listening: Boolean,
    val listeningMode: ListeningMode,
    val pausedReason: String?,
    val isDefaultAssistant: Boolean,
    val upcomingReminders: Int,
)

/** The pieces of Home that other screens can share an element with (navigation attaches the transitions). */
enum class HomeElement { Hero, Reminders, Notes, Settings }

internal object HomeTags {
    const val LISTENING = "home_listening"
    const val ASSISTANT_BANNER = "home_assistant_banner"
    const val TRY_SAYING = "home_try_saying"
    const val PRIVACY = "home_privacy"
    const val HERO = "home_hero"
    const val TILE_REMINDERS = "home_tile_reminders"
    const val TILE_NOTES = "home_tile_notes"
    const val TILE_SETTINGS = "home_tile_settings"
}

/**
 * Where users land every time they open Cardo. Stateless: [state] says what to show and every tap goes to a callback.
 * Host it inside [io.github.sodafmr.cardo.ui.theme.CardoTheme]; it follows light/dark.
 *
 * Top to bottom, in one scrolling column (so long Spanish and 200% text never clip):
 * - "Cardo" and the "No internet permission" badge (opens the privacy settings);
 * - the flower: alive and swaying while Cardo is listening (its crown follows [level]), greyed and still-ish while
 *   listening is off or paused;
 * - the listening status, which is also the switch: "Listening for “Cardo”" with the mode or the pause reason under it;
 * - a calm banner while Cardo is not the default assistant;
 * - the "Try saying…" carousel;
 * - shortcuts to Reminders (with the count), Notes and Settings.
 *
 * @param level live microphone level 0..1 for the flower, read every frame.
 * @param sharedElement a modifier for each [HomeElement] container, so navigation can attach shared-element
 *   transitions from a tile (or the flower) to its screen.
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    level: () -> Float,
    onToggleListening: (Boolean) -> Unit,
    onOpenReminders: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onFixAssistant: () -> Unit,
    modifier: Modifier = Modifier,
    sharedElement: @Composable (HomeElement) -> Modifier = { Modifier },
) = HomeScreenContent(
    state, level, onToggleListening, onOpenReminders, onOpenNotes, onOpenSettings, onOpenPrivacy, onFixAssistant,
    modifier, sharedElement, flowerFrame = null,
)

/** [HomeScreen] with the flower pinned to [flowerFrame] (screenshots); null animates it. */
@Composable
internal fun HomeScreenContent(
    state: HomeUiState,
    level: () -> Float,
    onToggleListening: (Boolean) -> Unit,
    onOpenReminders: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onFixAssistant: () -> Unit,
    modifier: Modifier = Modifier,
    sharedElement: @Composable (HomeElement) -> Modifier = { Modifier },
    flowerFrame: FlowerFrame? = null,
) {
    val awake = state.listening && state.pausedReason == null
    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = MaxContentWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = Margin, end = Margin, top = 8.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TopBar(onOpenPrivacy)
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Hero(awake, level, flowerFrame, heroSize(maxWidth, LocalDensity.current.fontScale), sharedElement(HomeElement.Hero).testTag(HomeTags.HERO))
            }
            ListeningCard(state, onToggleListening)
            AssistantBanner(visible = !state.isDefaultAssistant, onFix = onFixAssistant)
            Spacer(Modifier.height(SectionGap))
            TrySaying()
            Spacer(Modifier.height(SectionGap))
            Shortcuts(state.upcomingReminders, onOpenReminders, onOpenNotes, onOpenSettings, sharedElement)
        }
    }
}

// --- top bar -----------------------------------------------------------------------------------------

/** The wordmark and the privacy badge; at large text sizes the badge wraps under the wordmark. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopBar(onOpenPrivacy: () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(end = 16.dp).semantics { heading() },
        )
        NoInternetBadge(
            Modifier.testTag(HomeTags.PRIVACY),
            onClickLabel = stringResource(R.string.home_privacy_open),
            onClick = onOpenPrivacy,
        )
    }
}

// --- the flower --------------------------------------------------------------------------------------

/**
 * The hero flower. While Cardo listens it is the live listening bloom (idle sway, crown following the microphone).
 * While listening is off or paused it goes dormant: it keeps its gentle sway (a plant at rest, not a frozen image),
 * stops reacting to sound, loses most of its colour and settles a little smaller, on a slow spring (a fade under
 * reduced motion), so "not listening" reads at a glance without words.
 */
@Composable
private fun Hero(awake: Boolean, level: () -> Float, frame: FlowerFrame?, size: Dp, modifier: Modifier) {
    val reduced = LocalReducedMotion.current
    val dormancy by animateFloatAsState(
        if (awake) 0f else 1f,
        if (reduced) tween(REDUCED_FADE_MS) else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessVeryLow),
        label = "dormancy",
    )
    HeroFlower(
        state = FlowerState.Listening,
        level = if (awake) level else Silent,
        frame = frame,
        size = size,
        modifier = modifier,
        haloStrength = { 1f - DORMANT_HALO_FADE * dormancy },
        flowerModifier = Modifier
            .graphicsLayer {
                val d = dormancy
                alpha = 1f - DORMANT_FADE * d
                scaleX = 1f - DORMANT_SHRINK * d
                scaleY = scaleX
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .drawWithCache {
                val paint = Paint()
                // The glow spills past the flower's bounds, so the layer does too.
                val bounds = Rect(0f, 0f, this.size.width, this.size.height).inflate(this.size.width * 0.25f)
                onDrawWithContent {
                    val step = (dormancy * (DormantFilters.size - 1) + 0.5f).toInt()
                    if (step == 0) {
                        drawContent()
                    } else {
                        paint.colorFilter = DormantFilters[step]
                        drawIntoCanvas { canvas ->
                            canvas.saveLayer(bounds, paint)
                            drawContent()
                            canvas.restore()
                        }
                    }
                }
            },
    )
}

private val Silent: () -> Float = { 0f }

/** Dormant flower: keeps this much of its colour, fades this much, and shrinks this much. */
private const val DORMANT_SATURATION = 0.2f
private const val DORMANT_FADE = 0.35f
private const val DORMANT_SHRINK = 0.06f
private const val DORMANT_HALO_FADE = 0.75f
private const val REDUCED_FADE_MS = 300

/** Saturation filters from full colour (index 0, unused) to dormant, built once: nothing is allocated while drawing. */
private val DormantFilters: Array<ColorFilter> = Array(21) { i ->
    val saturation = 1f - (1f - DORMANT_SATURATION) * i / 20f
    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) })
}

/**
 * The hero takes most of the width, but stays short enough that the status and examples sit close below it. With
 * large text the words matter more than the picture, so the flower steps back.
 */
private fun heroSize(width: Dp, fontScale: Float): Dp =
    if (fontScale >= LARGE_TEXT_SCALE) min(width * 0.5f, 176.dp) else min(width * 0.7f, 248.dp)

private const val LARGE_TEXT_SCALE = 1.5f

// --- listening status --------------------------------------------------------------------------------

/**
 * The status is the switch: one row, one TalkBack stop ("Listening for Cardo, Only while charging, switch, on").
 * - Listening: "Listening for “Cardo”" and, unless the mode is Always, when it listens ("Only while charging").
 * - Paused although the switch is on: "Listening paused" and the reason, which replaces the mode.
 * - Off: "Listening is off" and how to turn it back on.
 * Changes are announced politely, so an automatic pause during a call is heard too.
 */
@Composable
private fun ListeningCard(state: HomeUiState, onToggle: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val awake = state.listening && state.pausedReason == null
    val title = stringResource(
        when {
            !state.listening -> R.string.home_off_title
            state.pausedReason != null -> R.string.home_paused_title
            else -> R.string.home_listening_title
        },
    )
    val detail = when {
        !state.listening -> stringResource(R.string.home_off_body)
        state.pausedReason != null -> state.pausedReason
        else -> stringResource(
            when (state.listeningMode) {
                ListeningMode.SCREEN_ON_OR_CHARGING -> R.string.home_listening_screen_on_or_charging
                ListeningMode.CHARGING_ONLY -> R.string.home_listening_charging_only
                ListeningMode.ALWAYS, ListeningMode.OFF -> R.string.home_listening_always
            },
        )
    }
    val colorSpec: FiniteAnimationSpec<Color> = if (reduced) tween(REDUCED_FADE_MS) else spring(stiffness = Spring.StiffnessMediumLow)
    val border by animateColorAsState(
        if (awake) colors.primary.copy(alpha = 0.45f) else cardBorder(),
        colorSpec,
        label = "listeningBorder",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(cardoCardColor(colors))
            .border(1.dp, border, CardShape)
            .toggleable(value = state.listening, role = Role.Switch, onValueChange = onToggle)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(HomeTags.LISTENING)
            .heightIn(min = 72.dp)
            .padding(start = 16.dp, end = 20.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MicMedallion(awake)
        Spacer(Modifier.width(14.dp))
        AnimatedContent(
            targetState = title to detail,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                if (reduced) {
                    fadeIn(tween(REDUCED_FADE_MS)) togetherWith fadeOut(tween(REDUCED_FADE_MS))
                } else {
                    fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith fadeOut(spring(stiffness = Spring.StiffnessMedium))
                }
            },
            label = "status",
        ) { (t, d) ->
            Column {
                Text(t, style = MaterialTheme.typography.titleMedium.copy(lineBreak = LineBreak.Heading), color = colors.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(d, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        // The row is the toggle; the switch only shows its state.
        Switch(checked = state.listening, onCheckedChange = null)
    }
}

/** The microphone on the violet gradient while listening; a muted microphone on a quiet grey otherwise. */
@Composable
private fun MicMedallion(awake: Boolean) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val lit by animateFloatAsState(
        if (awake) 1f else 0f,
        if (reduced) tween(REDUCED_FADE_MS) else spring(stiffness = Spring.StiffnessMediumLow),
        label = "micLit",
    )
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(colors.surfaceVariant)
            .drawWithCache { onDrawBehind { drawRect(PanelPalette.PrimaryGradient, alpha = lit) } },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (awake) CardoIcons.Mic else CardoIcons.MicOff,
            contentDescription = null,
            tint = if (awake) PanelPalette.OnPrimary else colors.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

// --- not the default assistant -----------------------------------------------------------------------

/**
 * A calm nudge, not an alarm: a regular card with the assistant glyph on the violet gradient, one line on why, and a
 * "Set up" pill. The whole card is the button (one TalkBack stop that reads the text and the action). It folds away
 * on a spring once Cardo is the assistant.
 */
@Composable
private fun AssistantBanner(visible: Boolean, onFix: () -> Unit) {
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = if (reduced) fadeIn(tween(REDUCED_FADE_MS)) else fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + expandVertically(SizeSpring),
        exit = if (reduced) fadeOut(tween(REDUCED_FADE_MS)) else fadeOut(spring(stiffness = Spring.StiffnessMedium)) + shrinkVertically(SizeSpring),
    ) {
        val colors = MaterialTheme.colorScheme
        Column(
            Modifier
                .padding(top = 12.dp)
                .fillMaxWidth()
                .clip(CardShape)
                .background(cardoCardColor(colors))
                .border(1.dp, cardBorder(), CardShape)
                .clickable(role = Role.Button, onClick = onFix)
                .semantics(mergeDescendants = true) {}
                .testTag(HomeTags.ASSISTANT_BANNER)
                .padding(start = 16.dp, end = 20.dp, top = 16.dp, bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(PanelPalette.PrimaryGradient), contentAlignment = Alignment.Center) {
                    Icon(CardoIcons.Assistant, contentDescription = null, tint = PanelPalette.OnPrimary, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.home_assistant_banner_title),
                        style = MaterialTheme.typography.titleMedium.copy(lineBreak = LineBreak.Heading),
                        color = colors.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.home_assistant_banner_body), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    Spacer(Modifier.height(14.dp))
                    // Looks like a button; the whole card is the click target.
                    Box(
                        Modifier
                            .heightIn(min = 40.dp)
                            .clip(CircleShape)
                            .background(PanelPalette.PrimaryGradient)
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(R.string.home_assistant_banner_action), style = MaterialTheme.typography.labelLarge, color = PanelPalette.OnPrimary)
                    }
                }
            }
        }
    }
}

private val SizeSpring = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntSize.VisibilityThreshold)

// --- shortcuts ---------------------------------------------------------------------------------------

/**
 * Reminders, Notes and Settings as one segmented group: separate tiles (each its own button and shared-element
 * container) with large outer corners and tight inner ones, so they read as a set.
 */
@Composable
private fun Shortcuts(
    upcoming: Int,
    onOpenReminders: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenSettings: () -> Unit,
    sharedElement: @Composable (HomeElement) -> Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(TileGap)) {
        Tile(
            icon = CardoIcons.Notifications,
            title = stringResource(R.string.home_reminders),
            subtitle = if (upcoming > 0) pluralStringResource(R.plurals.home_reminders_upcoming, upcoming, upcoming) else stringResource(R.string.home_reminders_none),
            iconFill = colors.secondaryContainer,
            iconTint = colors.onSecondaryContainer,
            shape = TopTileShape,
            onClick = onOpenReminders,
            modifier = sharedElement(HomeElement.Reminders).testTag(HomeTags.TILE_REMINDERS),
        )
        Tile(
            icon = CardoIcons.StickyNote,
            title = stringResource(R.string.home_notes),
            subtitle = stringResource(R.string.home_notes_body),
            iconFill = colors.tertiaryContainer,
            iconTint = colors.onTertiaryContainer,
            shape = MiddleTileShape,
            onClick = onOpenNotes,
            modifier = sharedElement(HomeElement.Notes).testTag(HomeTags.TILE_NOTES),
        )
        Tile(
            icon = CardoIcons.Settings,
            title = stringResource(R.string.home_settings),
            subtitle = stringResource(R.string.home_settings_body),
            iconFill = colors.primaryContainer,
            iconTint = colors.onPrimaryContainer,
            shape = BottomTileShape,
            onClick = onOpenSettings,
            modifier = sharedElement(HomeElement.Settings).testTag(HomeTags.TILE_SETTINGS),
        )
    }
}

/** One shortcut: tinted glyph, title, a line of detail and a chevron. At least 72 dp tall; TalkBack reads it as one button. */
@Composable
private fun Tile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconFill: Color,
    iconTint: Color,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardoCardColor(colors))
            .border(1.dp, cardBorder(), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 72.dp)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(iconFill), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Icon(CardoIcons.ChevronForward, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(24.dp))
    }
}

// --- shared look -------------------------------------------------------------------------------------

@Composable
private fun cardBorder(): Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isLightTheme) 0.6f else 0.5f)

private val Margin = 20.dp
private val SectionGap = 24.dp
private val MaxContentWidth = 560.dp
private val CardShape = RoundedCornerShape(24.dp)
private val TileGap = 3.dp
private val TopTileShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 8.dp, bottomEnd = 8.dp)
private val MiddleTileShape = RoundedCornerShape(8.dp)
private val BottomTileShape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
