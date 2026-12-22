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
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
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
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.ui.components.ActionTile
import io.github.sodafmr.cardo.ui.components.CardShape
import io.github.sodafmr.cardo.ui.components.HeroFlower
import io.github.sodafmr.cardo.ui.components.ModeBadge
import io.github.sodafmr.cardo.ui.components.ScreenMargin
import io.github.sodafmr.cardo.ui.components.TileGap
import io.github.sodafmr.cardo.ui.components.cardoCardColor
import io.github.sodafmr.cardo.ui.components.cardoTileBorder
import io.github.sodafmr.cardo.ui.components.tileShape
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space

/**
 * What Home shows. Its host builds it from the settings, the permissions and the wake listener.
 *
 * @param status what listening is really doing, see [homeStatus].
 * @param listeningMode when Cardo listens; anything but Always is spelled out under the status.
 * @param bareWakeWord the wake phrase is "Cardo" alone.
 * @param modes what this app can offer; with only [NetMode.OFFLINE] the badge says it has no internet permission.
 * @param mode what the user chose to let out of the phone, null while undecided.
 * @param isDefaultAssistant false shows a banner that leads to the digital-assistant setting.
 * @param upcomingReminders how many reminders are still to come (shown on the Reminders tile).
 * @param nextAlarm when the next alarm rings ("tomorrow, 7:30"), already written out; null when none is set.
 * @param runningTimers how many timers are counting down.
 */
@Immutable
data class HomeUiState(
    val status: HomeStatus,
    val listeningMode: ListeningMode = ListeningMode.ALWAYS,
    val bareWakeWord: Boolean = false,
    val modes: Set<NetMode> = setOf(NetMode.OFFLINE, NetMode.ONLINE_ANSWERS),
    val mode: NetMode? = null,
    val isDefaultAssistant: Boolean = true,
    val upcomingReminders: Int = 0,
    val nextAlarm: String? = null,
    val runningTimers: Int = 0,
)

/** What Home asks of its host. */
interface HomeCallbacks {
    /** The listening switch. */
    fun setListening(on: Boolean)

    /** Ask for the microphone, which listening needs. */
    fun allowMicrophone()

    /** The bloom was tapped: open the assistant. */
    fun talk()

    fun openClock()

    fun openReminders()

    fun openNotes()

    fun openSettings()

    /** The badge: what Cardo sends and to whom. */
    fun openPrivacy()

    /** The banner: choose Cardo as the digital assistant. */
    fun fixAssistant()
}

/** The pieces of Home that other screens can share an element with (navigation attaches the transitions). */
enum class HomeElement { Hero, Clock, Reminders, Notes, Settings }

internal object HomeTags {
    const val LISTENING = "home_listening"
    const val ALLOW_MIC = "home_allow_mic"
    const val ASSISTANT_BANNER = "home_assistant_banner"
    const val TRY_SAYING = "home_try_saying"
    const val BADGE = "home_badge"
    const val HERO = "home_hero"
    const val TILE_CLOCK = "home_tile_clock"
    const val TILE_REMINDERS = "home_tile_reminders"
    const val TILE_NOTES = "home_tile_notes"
    const val TILE_SETTINGS = "home_tile_settings"
}

/**
 * Where users land every time they open Cardo. Stateless: [state] says what to show and every tap goes to
 * [callbacks]. Host it inside [io.github.sodafmr.cardo.ui.theme.CardoTheme]; it follows light and dark.
 *
 * - "Cardo" and the badge of what may leave the phone (opens what Cardo sends);
 * - the bloom: alive while Cardo is listening (its florets follow [level]), greyed and nearly still while it is
 *   not; tapping it opens the assistant;
 * - the listening status, which is also the switch, and says what is really happening: listening and for what
 *   phrase, paused and why, off, or without the microphone (with the button that asks for it);
 * - a calm banner while Cardo is not the default assistant;
 * - the "Try saying" carousel;
 * - shortcuts to alarms and timers, reminders, notes and settings.
 *
 * A narrow window is one scrolling column, so long text and 200 % sizes never clip. A wide one (a phone on its side,
 * an open foldable, a tablet) has two columns: the bloom and the status, and beside them the examples and shortcuts.
 *
 * @param level live microphone level 0..1 for the bloom, read every frame.
 * @param sharedElement a modifier for each [HomeElement] container, so navigation can attach shared-element
 *   transitions from a tile (or the bloom) to its screen.
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    level: () -> Float,
    callbacks: HomeCallbacks,
    modifier: Modifier = Modifier,
    sharedElement: @Composable (HomeElement) -> Modifier = { Modifier },
) = HomeScreenContent(state, level, callbacks, modifier, sharedElement, flowerFrame = null)

/** [HomeScreen] with the bloom pinned to [flowerFrame] (screenshots); null animates it. */
@Composable
internal fun HomeScreenContent(
    state: HomeUiState,
    level: () -> Float,
    callbacks: HomeCallbacks,
    modifier: Modifier = Modifier,
    sharedElement: @Composable (HomeElement) -> Modifier = { Modifier },
    flowerFrame: FlowerFrame? = null,
) {
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        val fontScale = LocalDensity.current.fontScale
        val hero: @Composable (Dp) -> Unit = { size ->
            Hero(state.status.listening, level, flowerFrame, size, sharedElement(HomeElement.Hero).testTag(HomeTags.HERO), callbacks::talk)
        }
        if (maxWidth >= TwoColumnWidth) {
            val heroSize = heroSize(maxWidth / 2, maxHeight, fontScale, cap = if (maxHeight >= TallWindow) 340.dp else 248.dp)
            Column(
                Modifier.widthIn(max = TwoColumnMax).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = Space.XXL, end = Space.XXL, top = Space.S, bottom = Space.Section),
            ) {
                TopBar(state, callbacks::openPrivacy)
                // A window taller than the content (a tablet) holds the two columns in its middle, not under the title.
                Row(
                    Modifier.heightIn(min = (this@BoxWithConstraints.maxHeight - HeaderAllowance * 2).coerceAtLeast(0.dp)),
                    horizontalArrangement = Arrangement.spacedBy(Space.Page),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        hero(heroSize)
                        ListeningCard(state, callbacks)
                        AssistantBanner(visible = !state.isDefaultAssistant, onFix = callbacks::fixAssistant)
                    }
                    Column(Modifier.weight(1f).padding(top = Space.L)) {
                        TrySaying()
                        Spacer(Modifier.height(Space.XXL))
                        Shortcuts(state, callbacks, sharedElement)
                    }
                }
            }
        } else {
            val heroSize = heroSize(maxWidth - ScreenMargin * 2, maxHeight, fontScale)
            Column(
                Modifier
                    .widthIn(max = OneColumnMax)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = ScreenMargin, end = ScreenMargin, top = Space.S, bottom = Space.Section),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TopBar(state, callbacks::openPrivacy)
                hero(heroSize)
                ListeningCard(state, callbacks)
                AssistantBanner(visible = !state.isDefaultAssistant, onFix = callbacks::fixAssistant)
                Spacer(Modifier.height(Space.XXL))
                TrySaying()
                Spacer(Modifier.height(Space.XXL))
                Shortcuts(state, callbacks, sharedElement)
            }
        }
    }
}

private val TwoColumnWidth = 720.dp
private val TwoColumnMax = 1040.dp
private val OneColumnMax = 560.dp

/** From this height on a two-column window has room for a larger bloom. */
private val TallWindow = 600.dp

/** About the height of the title row, taken off twice so the columns sit in the optical middle of the window. */
private val HeaderAllowance = 72.dp

// --- top bar -----------------------------------------------------------------------------------------

/** The wordmark and the badge; at large text sizes the badge wraps under the wordmark. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopBar(state: HomeUiState, onOpenPrivacy: () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(bottom = Space.XS),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(Space.XS),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.app_name),
            style = CardoType.Subtitle,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(end = Space.L).semantics { heading() },
        )
        ModeBadge(state.modes, state.mode, Modifier.testTag(HomeTags.BADGE), onClickLabel = stringResource(R.string.badge_open), onClick = onOpenPrivacy)
    }
}

// --- the flower --------------------------------------------------------------------------------------

/**
 * The hero flower. While Cardo listens it is the live listening bloom (idle flow, florets following the microphone).
 * While listening is off or paused it goes dormant: it keeps its gentle flow (a plant at rest, not a frozen image),
 * stops reacting to sound, loses most of its colour and settles a little smaller, on a slow spring (a fade under
 * reduced motion), so "not listening" reads at a glance without words. Tapping it opens the assistant.
 */
@Composable
private fun Hero(awake: Boolean, level: () -> Float, frame: FlowerFrame?, size: Dp, modifier: Modifier, onTalk: () -> Unit) {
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
        // The whole bloom opens the assistant; it has no ripple, the panel rising from it is the answer.
        modifier = modifier.clip(CircleShape).clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClickLabel = stringResource(R.string.home_talk),
            role = Role.Button,
            onClick = onTalk,
        ),
        haloStrength = { 1f - DORMANT_HALO_FADE * dormancy },
        flowerModifier = Modifier
            .graphicsLayer {
                val d = dormancy
                alpha = 1f - DORMANT_FADE * d
                scaleX = 1f - DORMANT_SHRINK * d
                scaleY = scaleX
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
private fun heroSize(width: Dp, height: Dp, fontScale: Float, cap: Dp = 248.dp): Dp =
    if (fontScale >= LARGE_TEXT_SCALE) min(width * 0.5f, 176.dp) else min(min(width * 0.7f, height * 0.6f), cap)

private const val LARGE_TEXT_SCALE = 1.5f

// --- listening status --------------------------------------------------------------------------------

/**
 * The status is the switch: one row, one TalkBack stop ("Listening for Hey Cardo, Only while the phone is charging,
 * switch, on"). It says what is really happening: the phrase Cardo listens for and when, why it is paused, that it is
 * off, or that nothing is listening. Without the microphone permission the row asks for it and has no switch.
 * Changes are announced politely, so an automatic pause during a call is heard too.
 */
@Composable
private fun ListeningCard(state: HomeUiState, callbacks: HomeCallbacks) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val status = state.status
    val wakePhrase = stringResource(if (state.bareWakeWord) R.string.wake_word_bare else R.string.wake_phrase)
    val title = when (status) {
        HomeStatus.LISTENING -> stringResource(R.string.home_listening_title, wakePhrase)
        HomeStatus.OFF -> stringResource(R.string.home_off_title)
        HomeStatus.NEEDS_MICROPHONE -> stringResource(R.string.home_needs_mic_title)
        HomeStatus.NOT_RUNNING -> stringResource(R.string.home_not_running_title)
        else -> stringResource(R.string.home_paused_title)
    }
    val detail = stringResource(
        when (status) {
            HomeStatus.LISTENING -> when (state.listeningMode) {
                ListeningMode.SCREEN_ON_OR_CHARGING -> R.string.home_listening_screen_on_or_charging
                ListeningMode.CHARGING_ONLY -> R.string.home_listening_charging_only
                ListeningMode.ALWAYS, ListeningMode.OFF -> R.string.home_listening_always
            }
            HomeStatus.PAUSED_CHARGER -> R.string.home_paused_charger
            HomeStatus.PAUSED_SCREEN -> R.string.home_paused_screen
            HomeStatus.PAUSED_BATTERY -> R.string.home_paused_battery
            HomeStatus.PAUSED_CALL -> R.string.home_paused_call
            HomeStatus.PAUSED_BUSY -> R.string.home_paused_busy
            HomeStatus.OFF -> R.string.home_off_body
            HomeStatus.NEEDS_MICROPHONE -> R.string.home_needs_mic_body
            HomeStatus.NOT_RUNNING -> R.string.home_not_running_body
        },
    )
    val colorSpec: FiniteAnimationSpec<Color> = if (reduced) tween(REDUCED_FADE_MS) else spring(stiffness = Spring.StiffnessMediumLow)
    val border by animateColorAsState(if (status.listening) colors.primary.copy(alpha = 0.45f) else cardoTileBorder(), colorSpec, label = "listeningBorder")
    val needsMic = status == HomeStatus.NEEDS_MICROPHONE
    val action = stringResource(R.string.home_needs_mic_action)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(cardoCardColor(colors))
            .border(1.dp, border, CardShape)
            .then(
                if (needsMic) Modifier.clickable(onClickLabel = action, role = Role.Button, onClick = callbacks::allowMicrophone).testTag(HomeTags.ALLOW_MIC)
                else Modifier.toggleable(value = status.wanted, role = Role.Switch, onValueChange = callbacks::setListening).testTag(HomeTags.LISTENING),
            )
            .semantics { liveRegion = LiveRegionMode.Polite }
            .heightIn(min = 72.dp)
            .padding(start = Space.L, end = Space.XL, top = Space.M, bottom = Space.M),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MicMedallion(status.listening)
        Spacer(Modifier.width(Space.L))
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
                Text(t, style = CardoType.BodyStrong.copy(lineBreak = LineBreak.Heading), color = colors.onSurface)
                Spacer(Modifier.height(Space.Hair))
                Text(d, style = CardoType.Small, color = colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(Space.M))
        if (needsMic) {
            Icon(CardoIcons.ChevronForward, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(24.dp))
        } else {
            // The row is the toggle; the switch only shows its state.
            Switch(checked = status.wanted, onCheckedChange = null)
        }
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
        Row(
            Modifier
                .padding(top = Space.M)
                .fillMaxWidth()
                .clip(CardShape)
                .background(cardoCardColor(colors))
                .border(1.dp, cardoTileBorder(), CardShape)
                .clickable(role = Role.Button, onClick = onFix)
                .semantics(mergeDescendants = true) {}
                .testTag(HomeTags.ASSISTANT_BANNER)
                .padding(start = Space.L, end = Space.XL, top = Space.L, bottom = Space.L),
            verticalAlignment = Alignment.Top,
        ) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(PanelPalette.PrimaryGradient), contentAlignment = Alignment.Center) {
                Icon(CardoIcons.Assistant, contentDescription = null, tint = PanelPalette.OnPrimary, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(Space.L))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_assistant_banner_title), style = CardoType.BodyStrong.copy(lineBreak = LineBreak.Heading), color = colors.onSurface)
                Spacer(Modifier.height(Space.XS))
                Text(stringResource(R.string.home_assistant_banner_body), style = CardoType.Small, color = colors.onSurfaceVariant)
                Spacer(Modifier.height(Space.M))
                // Looks like a button; the whole card is the click target.
                Box(
                    Modifier.heightIn(min = 40.dp).clip(CircleShape).background(PanelPalette.PrimaryGradient).padding(horizontal = Space.XL, vertical = Space.S),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.home_assistant_banner_action), style = CardoType.Label, color = PanelPalette.OnPrimary)
                }
            }
        }
    }
}

private val SizeSpring = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntSize.VisibilityThreshold)

// --- shortcuts ---------------------------------------------------------------------------------------

/**
 * Alarms and timers, reminders, notes and settings as one segmented group: separate tiles (each its own button and
 * shared-element container) with large outer corners and tight inner ones, so they read as a set. The first two say
 * what is coming up.
 */
@Composable
private fun Shortcuts(state: HomeUiState, callbacks: HomeCallbacks, sharedElement: @Composable (HomeElement) -> Modifier) {
    val colors = MaterialTheme.colorScheme
    val clock = listOfNotNull(
        state.nextAlarm?.let { stringResource(R.string.home_clock_next, it) },
        if (state.runningTimers > 0) pluralStringResource(R.plurals.home_clock_timers, state.runningTimers, state.runningTimers) else null,
    ).ifEmpty { listOf(stringResource(R.string.home_clock_none)) }.joinToString("\n")
    val reminders =
        if (state.upcomingReminders > 0) pluralStringResource(R.plurals.home_reminders_upcoming, state.upcomingReminders, state.upcomingReminders)
        else stringResource(R.string.home_reminders_none)
    Column(verticalArrangement = Arrangement.spacedBy(TileGap)) {
        ActionTile(
            CardoIcons.Alarm, stringResource(R.string.home_clock), clock, tileShape(0, 4), callbacks::openClock,
            sharedElement(HomeElement.Clock).testTag(HomeTags.TILE_CLOCK),
        )
        ActionTile(
            CardoIcons.Notifications, stringResource(R.string.home_reminders), reminders, tileShape(1, 4), callbacks::openReminders,
            sharedElement(HomeElement.Reminders).testTag(HomeTags.TILE_REMINDERS),
            iconFill = colors.secondaryContainer, iconTint = colors.onSecondaryContainer,
        )
        ActionTile(
            CardoIcons.StickyNote, stringResource(R.string.home_notes), stringResource(R.string.home_notes_body), tileShape(2, 4), callbacks::openNotes,
            sharedElement(HomeElement.Notes).testTag(HomeTags.TILE_NOTES),
            iconFill = colors.tertiaryContainer, iconTint = colors.onTertiaryContainer,
        )
        ActionTile(
            CardoIcons.Settings, stringResource(R.string.home_settings), stringResource(R.string.home_settings_body), tileShape(3, 4), callbacks::openSettings,
            sharedElement(HomeElement.Settings).testTag(HomeTags.TILE_SETTINGS),
            iconFill = colors.surfaceVariant, iconTint = colors.onSurfaceVariant,
        )
    }
}
