package io.github.sodafmr.cardo.ui.clock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.actions.clock.AlarmRow
import io.github.sodafmr.cardo.actions.clock.ClockBoard
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.TimerAction
import io.github.sodafmr.cardo.brain.schema.TimerItem
import io.github.sodafmr.cardo.ui.components.ActionTile
import io.github.sodafmr.cardo.ui.components.CardShape
import io.github.sodafmr.cardo.ui.components.CardoScreen
import io.github.sodafmr.cardo.ui.components.MaxContentWidth
import io.github.sodafmr.cardo.ui.components.PillButton
import io.github.sodafmr.cardo.ui.components.PillLook
import io.github.sodafmr.cardo.ui.components.ScreenMargin
import io.github.sodafmr.cardo.ui.components.SectionHeader
import io.github.sodafmr.cardo.ui.components.SectionNote
import io.github.sodafmr.cardo.ui.components.TileGap
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.components.tileShape
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.LocalPanelClock
import io.github.sodafmr.cardo.ui.panel.cards.PanelFormats
import io.github.sodafmr.cardo.ui.panel.cards.TimerRing
import io.github.sodafmr.cardo.ui.panel.cards.alarmSchedule
import io.github.sodafmr.cardo.ui.panel.cards.clockText
import io.github.sodafmr.cardo.ui.panel.cards.rememberPanelFormats
import io.github.sodafmr.cardo.ui.panel.cards.rememberSecondTicks
import io.github.sodafmr.cardo.ui.panel.cards.secondsLeft
import io.github.sodafmr.cardo.ui.panel.cards.timerFraction
import io.github.sodafmr.cardo.ui.panel.cards.timerStatus
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Space
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime

/** What the screen asks for. The caller carries each change out and reports the permission it lacked, if any. */
interface ClockCallbacks {
    /** A new alarm, or with [id] another time, days and name for that one. */
    fun saveAlarm(id: Long?, time: LocalTime, days: Set<DayOfWeek>, label: String?)

    fun switchAlarm(id: Long, on: Boolean)

    fun deleteAlarm(id: Long)

    fun startTimer(length: Duration, label: String?)

    /** Pause, resume, one more minute ([TimerAction.ADD]) or cancel. */
    fun changeTimer(id: Long, action: TimerAction)

    fun grant(permission: CardoPermission)
}

internal object ClockTags {
    const val SCROLLER = "clock_scroller"
    const val NEEDS = "clock_needs"
    const val ALLOW = "clock_allow"
    const val OTHER = "clock_timer_other"
    const val NEW_ALARM = "clock_alarm_new"

    fun preset(minutes: Long) = "clock_preset_$minutes"

    fun timer(id: Long) = "clock_timer_$id"

    fun timerAction(id: Long, action: TimerAction) = "clock_timer_${id}_${action.name.lowercase()}"

    fun alarm(id: Long) = "clock_alarm_$id"

    fun alarmSwitch(id: Long) = "clock_alarm_switch_$id"
}

/** The timers one tap starts, in minutes. Any other length, or a timer with a name, goes through "Other". */
internal val TimerPresets = listOf(1L, 5L, 10L, 15L, 30L, 60L)

/** From this width on, timers and alarms sit side by side. */
private val TwoColumnWidth = 840.dp

/**
 * Cardo's own alarms and timers, the ones the voice sets. Timers come first because they are the ones that are
 * running now: each counts down with pause, one more minute and cancel, and a row of lengths starts a new one in one
 * tap. Alarms are listed by time of day with their switch; tapping one edits it. Stateless: [board] is the truth and
 * every change goes to [callbacks]. [missing] is the permission the last change lacked, shown with a way to allow it.
 *
 * A wide window (a tablet, an open foldable in landscape) puts timers and alarms side by side.
 *
 * @param clock what "now" is for the countdowns and "in 2 h" (tests and screenshots pin it).
 */
@Composable
fun ClockScreen(
    board: ClockBoard,
    missing: CardoPermission?,
    callbacks: ClockCallbacks,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.systemDefaultZone(),
) {
    var timerSheet by rememberSaveable { mutableStateOf(false) }
    var alarmSheet by rememberSaveable { mutableStateOf(false) }
    // The alarm being edited; null with the sheet open means a new one.
    var alarmId by rememberSaveable { mutableStateOf<Long?>(null) }
    CompositionLocalProvider(LocalPanelClock provides clock) {
        val formats = rememberPanelFormats(ticking = true)
        val now = rememberSecondTicks(running = board.timers.any { it.endsAt != null })
        val timers: @Composable ColumnScope.() -> Unit = { Timers(board, now, formats, callbacks, onOther = { timerSheet = true }) }
        val alarms: @Composable ColumnScope.() -> Unit = {
            Alarms(board.alarms, formats, callbacks, onEdit = { alarmId = it; alarmSheet = true })
        }
        BoxWithConstraints(modifier.fillMaxSize()) {
            val wide = maxWidth >= TwoColumnWidth
            CardoScreen(stringResource(R.string.home_clock), onBack, maxContentWidth = if (wide) MaxContentWidth * 2 else MaxContentWidth) {
                Column(Modifier.fillMaxSize()) {
                    if (missing != null) Needs(missing, onAllow = { callbacks.grant(missing) })
                    if (wide) {
                        Row(Modifier.fillMaxSize().padding(horizontal = ScreenMargin), horizontalArrangement = Arrangement.spacedBy(Space.Section)) {
                            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = Space.Page).testTag(ClockTags.SCROLLER), content = timers)
                            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = Space.Page), content = alarms)
                        }
                    } else {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ScreenMargin, end = ScreenMargin, bottom = Space.Page).testTag(ClockTags.SCROLLER)) {
                            timers()
                            alarms()
                        }
                    }
                }
            }
        }
        if (timerSheet) TimerSheet(onStart = callbacks::startTimer, onDismiss = { timerSheet = false })
        if (alarmSheet) {
            val alarm = board.alarms.firstOrNull { it.item.id == alarmId }?.item
            if (alarmId != null && alarm == null) {
                // The alarm was deleted, by voice or after ringing once, while its sheet was open.
                alarmSheet = false
            } else {
                AlarmSheet(
                    alarm,
                    onSave = { time, days, label -> callbacks.saveAlarm(alarm?.id, time, days, label) },
                    onDelete = alarm?.let { { callbacks.deleteAlarm(it.id) } },
                    onDismiss = { alarmSheet = false },
                )
            }
        }
    }
}

/** The permission the last change lacked, in one sentence, with the button that asks for it. */
@Composable
private fun Needs(permission: CardoPermission, onAllow: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val text = stringResource(if (permission == CardoPermission.EXACT_ALARMS) R.string.clock_needs_exact else R.string.clock_needs_notifications)
    Column(
        Modifier
            .padding(start = ScreenMargin, end = ScreenMargin, top = Space.S)
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.primaryContainer)
            .testTag(ClockTags.NEEDS)
            .padding(start = Space.XL, end = Space.XL, top = Space.L, bottom = Space.S),
    ) {
        Text(text, style = CardoType.Body, color = colors.onPrimaryContainer)
        Box(
            Modifier
                .align(Alignment.End)
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onAllow)
                .testTag(ClockTags.ALLOW)
                .padding(horizontal = Space.L),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.onboarding_permission_allow), style = CardoType.BodyStrong, color = colors.primary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Timers(board: ClockBoard, now: Instant, formats: PanelFormats, callbacks: ClockCallbacks, onOther: () -> Unit) {
    SectionHeader(stringResource(R.string.card_timers), icon = CardoIcons.Timer)
    if (board.timers.isEmpty()) SectionNote(stringResource(R.string.clock_no_timers))
    board.timers.forEach { timer ->
        key(timer.id) {
            TimerTile(timer, now, ringing = timer.id in board.ringing, formats) { callbacks.changeTimer(timer.id, it) }
            Spacer(Modifier.height(Space.M))
        }
    }
    // Under running timers the lengths need a name, or they read as buttons of the timer above.
    if (board.timers.isNotEmpty()) {
        Text(
            stringResource(R.string.clock_timer_new),
            style = CardoType.Small,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Space.L, top = Space.XS, bottom = Space.S),
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.S), verticalArrangement = Arrangement.spacedBy(Space.S)) {
        TimerPresets.forEach { minutes ->
            val length = formats.duration(Duration.ofMinutes(minutes))
            Chip(length, stringResource(R.string.clock_timer_start_description, length), Modifier.testTag(ClockTags.preset(minutes))) {
                callbacks.startTimer(Duration.ofMinutes(minutes), null)
            }
        }
        Chip(stringResource(R.string.clock_timer_other), stringResource(R.string.clock_timer_new), Modifier.testTag(ClockTags.OTHER), CardoIcons.Add, onOther)
    }
}

/** A length that starts a timer: a quiet pill, 48 dp tall. */
@Composable
private fun Chip(label: String, description: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .heightIn(min = 48.dp)
            .cardoTile(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = description }
            .padding(horizontal = Space.L, vertical = Space.S),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Space.XS))
        }
        Text(label, style = CardoType.Label, color = colors.primary, maxLines = 1)
    }
}

/**
 * One timer: its name, the time left in large numerals, when it ends, the ring of what is left, and its buttons.
 * A timer that is sounding only offers to stop it.
 */
@Composable
private fun TimerTile(timer: TimerItem, now: Instant, ringing: Boolean, formats: PanelFormats, onChange: (TimerAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val seconds = secondsLeft(timer, now)
    val over = ringing || seconds == 0L
    val paused = timer.endsAt == null && !over
    val name = timer.label ?: formats.duration(timer.total)
    val status = timerStatus(timer, if (over) 0 else seconds, formats)
    val spoken = stringResource(R.string.card_timer_row_description, name, formats.duration(Duration.ofSeconds(seconds))) + ", " + status
    Column(Modifier.fillMaxWidth().cardoTile(CardShape).testTag(ClockTags.timer(timer.id)).padding(Space.XL)) {
        Row(Modifier.clearAndSetSemantics { contentDescription = spoken }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = CardoType.Label, color = colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(clockText(seconds), style = CardoType.Numeral, color = colors.onSurface, maxLines = 1)
                Text(status, style = CardoType.Small, color = colors.onSurfaceVariant)
            }
            Spacer(Modifier.width(Space.L))
            TimerRing(
                if (over) 0f else timerFraction(timer, now), 64.dp, if (paused) CardoIcons.Pause else CardoIcons.Timer,
                track = colors.outlineVariant.copy(alpha = 0.6f), tint = colors.primary,
            )
        }
        Spacer(Modifier.height(Space.L))
        val button: @Composable (Modifier, TimerAction, Int, ImageVector?, PillLook) -> Unit = { place, action, label, icon, look ->
            PillButton(stringResource(label), { onChange(action) }, place.testTag(ClockTags.timerAction(timer.id, action)), look, icon)
        }
        if (over) {
            button(Modifier, TimerAction.CANCEL, R.string.clock_timer_stop, CardoIcons.Stop, PillLook.Filled)
        } else {
            val toggle = if (paused) TimerAction.RESUME else TimerAction.PAUSE
            val toggleLabel = if (paused) R.string.clock_timer_resume else R.string.clock_timer_pause
            val toggleIcon = if (paused) CardoIcons.PlayArrow else CardoIcons.Pause
            val cancel = stringResource(R.string.clock_timer_cancel)
            val close: @Composable (Modifier) -> Unit = { place ->
                Box(
                    place
                        .size(56.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { onChange(TimerAction.CANCEL) }
                        .semantics { contentDescription = cancel }
                        .testTag(ClockTags.timerAction(timer.id, TimerAction.CANCEL)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(CardoIcons.Close, contentDescription = null, tint = colors.onSurfaceVariant)
                }
            }
            // "+1 min" is read out as what it does.
            val addMinute = stringResource(R.string.clock_timer_add_minute_description)
            val add: @Composable (Modifier) -> Unit = { place ->
                button(place.semantics { contentDescription = addMinute }, TimerAction.ADD, R.string.clock_timer_add_minute, null, PillLook.Tonal)
            }
            // With large text the two buttons side by side would break their words, so the first takes a row.
            if (LocalDensity.current.fontScale >= 1.3f) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.S)) {
                    button(Modifier, toggle, toggleLabel, toggleIcon, PillLook.Filled)
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.S), verticalAlignment = Alignment.CenterVertically) {
                        add(Modifier.weight(1f))
                        close(Modifier)
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.S), verticalAlignment = Alignment.CenterVertically) {
                    button(Modifier.weight(1.4f), toggle, toggleLabel, toggleIcon, PillLook.Filled)
                    add(Modifier.weight(1f))
                    close(Modifier)
                }
            }
        }
    }
}

@Composable
private fun Alarms(alarms: List<AlarmRow>, formats: PanelFormats, callbacks: ClockCallbacks, onEdit: (Long?) -> Unit) {
    SectionHeader(stringResource(R.string.card_alarms), icon = CardoIcons.Alarm)
    if (alarms.isEmpty()) SectionNote(stringResource(R.string.clock_no_alarms))
    Column(verticalArrangement = Arrangement.spacedBy(TileGap)) {
        alarms.forEachIndexed { i, row ->
            key(row.item.id) { AlarmTile(row, formats, tileShape(i, alarms.size + 1), { onEdit(row.item.id) }) { callbacks.switchAlarm(row.item.id, it) } }
        }
        ActionTile(
            CardoIcons.AlarmAdd, stringResource(R.string.clock_alarm_new), null, tileShape(alarms.size, alarms.size + 1), { onEdit(null) },
            Modifier.testTag(ClockTags.NEW_ALARM), trailing = null,
        )
    }
}

/**
 * One alarm: the time, its name, when it rings and its switch. An alarm that is off is greyed and says so in words.
 * Tapping the row edits it; the switch is a control of its own.
 */
@Composable
private fun AlarmTile(row: AlarmRow, formats: PanelFormats, shape: Shape, onEdit: () -> Unit, onSwitch: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val alarm = row.item
    val (face, period) = formats.clockFace(alarm.time)
    val schedule = alarmSchedule(alarm, formats)
    val off = stringResource(R.string.card_alarm_off)
    val line = when {
        alarm.enabled -> formats.joined(schedule, row.next?.let(formats::relative))
        alarm.repeat.days.isEmpty() -> off
        else -> formats.joined(schedule, off.lowercase(formats.locale))
    }
    val spoken = listOfNotNull(formats.time(alarm.time), alarm.label, line).joinToString(", ")
    Row(
        Modifier
            .fillMaxWidth()
            .cardoTile(shape)
            .clickable(onClickLabel = stringResource(R.string.clock_alarm_edit), role = Role.Button, onClick = onEdit)
            .testTag(ClockTags.alarm(alarm.id))
            .heightIn(min = 72.dp)
            .padding(start = Space.XL, end = Space.L, top = Space.M, bottom = Space.M),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken }) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(face, style = TabularTitle, color = if (alarm.enabled) colors.onSurface else colors.onSurfaceVariant, maxLines = 1, modifier = Modifier.alignByBaseline())
                if (period != null) {
                    Spacer(Modifier.width(Space.XS))
                    Text(period, style = CardoType.Small, color = colors.onSurfaceVariant, maxLines = 1, modifier = Modifier.alignByBaseline())
                }
            }
            alarm.label?.let { Text(it, style = CardoType.BodyStrong, color = if (alarm.enabled) colors.onSurface else colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Text(line, style = CardoType.Small, color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.width(Space.M))
        val name = stringResource(R.string.clock_alarm_switch, formats.time(alarm.time))
        Switch(alarm.enabled, onSwitch, Modifier.semantics { contentDescription = name }.testTag(ClockTags.alarmSwitch(alarm.id)))
    }
}

private val TabularTitle = CardoType.Title.copy(fontFeatureSettings = "tnum")
