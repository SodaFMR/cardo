package io.github.sodafmr.cardo.ui.clock

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.actions.clock.ClockDesk
import io.github.sodafmr.cardo.brain.schema.AlarmItem
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.ui.components.CardoSheet
import io.github.sodafmr.cardo.ui.components.PillButton
import io.github.sodafmr.cardo.ui.components.PillLook
import io.github.sodafmr.cardo.ui.components.SheetColumn
import io.github.sodafmr.cardo.ui.components.SheetDelete
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.panel.cards.rememberPanelFormats
import io.github.sodafmr.cardo.ui.panel.cards.repeatSummary
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Corners
import io.github.sodafmr.cardo.ui.theme.Space
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.launch

internal object ClockSheetTags {
    const val NAME = "clock_sheet_name"
    const val SAVE = "clock_sheet_save"
    const val DELETE = "clock_sheet_delete"
    const val REPEAT = "clock_sheet_repeat"

    fun day(day: DayOfWeek) = "clock_sheet_day_${day.name.lowercase()}"
}

/** The time a new alarm starts at, and the length a new timer starts at. */
private val NewAlarmTime: LocalTime = LocalTime.of(7, 0)
private const val NEW_TIMER_MINUTES = 10

/** A timer of any length, with a name if wanted. Leaving the sheet any other way than Start starts nothing. */
@Composable
internal fun TimerSheet(onStart: (Duration, String?) -> Unit, onDismiss: () -> Unit) {
    CardoSheet(onDismiss) { close ->
        TimerEditorContent(onStart = { length, name -> onStart(length, name); close() })
    }
}

/** A new alarm, or [alarm] to change or delete. Leaving the sheet any other way than Save changes nothing. */
@Composable
internal fun AlarmSheet(alarm: AlarmItem?, onSave: (LocalTime, Set<DayOfWeek>, String?) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    CardoSheet(onDismiss) { close ->
        AlarmEditorContent(
            alarm,
            onSave = { time, days, name -> onSave(time, days, name); close() },
            onDelete = onDelete?.let { delete -> { delete(); close() } },
        )
    }
}

/** The inside of the timer sheet (also what the screenshots show): hours and minutes, a name and Start. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimerEditorContent(onStart: (Duration, String?) -> Unit, modifier: Modifier = Modifier) {
    // The same two fields as an alarm, read as a length: 0:10 is ten minutes.
    val length = rememberTimePickerState(0, NEW_TIMER_MINUTES, is24Hour = true)
    var name by rememberSaveable { mutableStateOf("") }
    val empty = length.hour == 0 && length.minute == 0
    val description = stringResource(R.string.clock_timer_length)
    SheetColumn(stringResource(R.string.clock_timer_new), modifier) {
        TimeFields(length, Modifier.semantics { contentDescription = description })
        Spacer(Modifier.height(Space.L))
        NameField(name) { name = it }
        Spacer(Modifier.height(Space.XL))
        PillButton(
            stringResource(R.string.clock_timer_start),
            { onStart(Duration.ofHours(length.hour.toLong()).plusMinutes(length.minute.toLong()), name) },
            Modifier.testTag(ClockSheetTags.SAVE),
            look = if (empty) PillLook.Disabled else PillLook.Filled,
            disabledReason = stringResource(R.string.clock_timer_empty),
        )
    }
}

/** The inside of the alarm sheet (also what the screenshots show): the time, the days it repeats, a name and Save. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AlarmEditorContent(
    alarm: AlarmItem?,
    onSave: (LocalTime, Set<DayOfWeek>, String?) -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val formats = rememberPanelFormats()
    val start = alarm?.time ?: NewAlarmTime
    val time = rememberTimePickerState(start.hour, start.minute, formats.is24Hour)
    // The days as bits, Monday first, so they survive a rotation.
    var mask by rememberSaveable { mutableIntStateOf(alarm?.repeat?.days.orEmpty().fold(0) { bits, day -> bits or (1 shl day.ordinal) }) }
    var name by rememberSaveable { mutableStateOf(alarm?.label.orEmpty()) }
    val days = DayOfWeek.entries.filter { mask and (1 shl it.ordinal) != 0 }.toSet()
    val delete = onDelete?.let { SheetDelete(stringResource(R.string.clock_alarm_delete), ClockSheetTags.DELETE, it) }
    SheetColumn(stringResource(if (alarm == null) R.string.clock_alarm_new else R.string.clock_alarm_edit), modifier, delete) {
        TimeFields(time)
        Spacer(Modifier.height(Space.L))
        Text(stringResource(R.string.clock_alarm_repeat), style = CardoType.Label, color = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.Start).semantics { heading() })
        Spacer(Modifier.height(Space.S))
        DayToggles(days, formats.locale) { mask = mask xor (1 shl it.ordinal) }
        Spacer(Modifier.height(Space.S))
        Text(
            if (days.isEmpty()) stringResource(R.string.clock_alarm_once) else repeatSummary(Recurrence(days), formats.locale),
            style = CardoType.Small,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.Start).testTag(ClockSheetTags.REPEAT),
        )
        Spacer(Modifier.height(Space.L))
        NameField(name) { name = it }
        Spacer(Modifier.height(Space.XL))
        PillButton(stringResource(R.string.notes_save), { onSave(LocalTime.of(time.hour, time.minute), days, name) }, Modifier.testTag(ClockSheetTags.SAVE))
    }
}

/** Two typed fields, hours and minutes (and AM or PM in 12-hour time), in the app's colours and corners. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeFields(state: TimePickerState, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    // The fields take their corners from the theme's small shape.
    MaterialTheme(shapes = MaterialTheme.shapes.copy(small = RoundedCornerShape(Corners.Small))) { TimeInput(
        state,
        modifier,
        colors = TimePickerDefaults.colors(
            timeSelectorSelectedContainerColor = colors.primaryContainer,
            timeSelectorSelectedContentColor = colors.onPrimaryContainer,
            timeSelectorUnselectedContainerColor = colors.surfaceContainerHighest,
            timeSelectorUnselectedContentColor = colors.onSurface,
            periodSelectorSelectedContainerColor = colors.primaryContainer,
            periodSelectorSelectedContentColor = colors.onPrimaryContainer,
            periodSelectorUnselectedContainerColor = Color.Transparent,
            periodSelectorUnselectedContentColor = colors.onSurfaceVariant,
            periodSelectorBorderColor = colors.outlineVariant,
        ),
    ) }
}

/** The seven days as round toggles, starting on the first day of the week of [locale]. Each says its full name. */
@Composable
private fun DayToggles(days: Set<DayOfWeek>, locale: Locale, onToggle: (DayOfWeek) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val first = WeekFields.of(locale).firstDayOfWeek
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        List(7) { first.plus(it.toLong()) }.forEach { day ->
            val on = day in days
            val name = day.getDisplayName(TextStyle.FULL, locale)
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .toggleable(on, role = Role.Checkbox) { onToggle(day) }
                    .semantics { contentDescription = name }
                    .testTag(ClockSheetTags.day(day)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .padding(horizontal = Space.Hair)
                        .widthIn(max = 44.dp)
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(CircleShape)
                        .then(if (on) Modifier.background(PanelPalette.PrimaryGradient) else Modifier.border(1.dp, colors.outlineVariant, CircleShape)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        day.getDisplayName(TextStyle.NARROW, locale).uppercase(locale),
                        style = CardoType.Label,
                        color = if (on) PanelPalette.OnPrimary else colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** The name of an alarm or a timer: one line, no longer than Cardo keeps. */
@Composable
private fun NameField(name: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = name,
        onValueChange = { onChange(it.replace("\n", " ").take(ClockDesk.MAX_LABEL)) },
        label = { Text(stringResource(R.string.clock_name)) },
        placeholder = { Text(stringResource(R.string.clock_name_hint)) },
        singleLine = true,
        shape = RoundedCornerShape(Corners.Small),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth().testTag(ClockSheetTags.NAME),
    )
}
