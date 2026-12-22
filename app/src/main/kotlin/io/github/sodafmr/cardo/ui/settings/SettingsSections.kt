package io.github.sodafmr.cardo.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.settings.MAX_PLACE_LENGTH
import io.github.sodafmr.cardo.settings.cleanPlace
import io.github.sodafmr.cardo.ui.components.CardoSheet
import io.github.sodafmr.cardo.ui.components.PillButton
import io.github.sodafmr.cardo.ui.components.PillLook
import io.github.sodafmr.cardo.ui.components.SheetColumn
import io.github.sodafmr.cardo.ui.components.SheetDelete
import io.github.sodafmr.cardo.ui.components.TileText
import io.github.sodafmr.cardo.ui.components.cardoDialogColor
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.Corners
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space
import io.github.sodafmr.cardo.ui.components.TileGap

/*
 * The rows Settings is made of. All of them are tiles of a TileGroup (the caller passes the shape), at least 64 dp
 * tall, with a 48 dp minimum touch target, and merge into one TalkBack stop.
 *
 * Choosing among options: up to three short options sit in a segmented control inside the tile; longer lists (and
 * lists that grow, like voices and calendars) open a dialog of radio rows. That rule holds on the whole screen.
 */

private val TileInsets = Modifier.padding(horizontal = Space.L, vertical = Space.M)
private val TileMinHeight = 64.dp

private const val REDUCED_FADE_MS = 300

@Composable
private fun <T> selectionSpec(): AnimationSpec<T> =
    if (LocalReducedMotion.current) tween(REDUCED_FADE_MS) else spring(stiffness = Spring.StiffnessMediumLow)

/** A setting that is on or off. The whole tile toggles; the switch only shows the state. */
@Composable
internal fun SwitchTile(
    title: String,
    body: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier
            .fillMaxWidth()
            .cardoTile(shape)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = TileMinHeight)
            .then(TileInsets),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TileText(
            title,
            body,
            Modifier.weight(1f),
            titleColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        )
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A setting with one current value, changed in a dialog: title, the value in violet, a chevron. [quiet] greys the value when it is a hint for something not set yet. */
@Composable
internal fun ValueTile(
    title: String,
    value: String,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    quiet: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .cardoTile(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .heightIn(min = TileMinHeight)
            .then(TileInsets),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.bodyMedium, color = if (enabled && !quiet) colors.primary else colors.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Icon(CardoIcons.ChevronForward, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(24.dp))
    }
}

/** Something that needs a system permission: its state ("Allowed", "Not allowed") and, when missing, an "Allow" pill. */
@Composable
internal fun AccessTile(
    title: String,
    body: String,
    granted: Boolean,
    onAllow: () -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val allow = stringResource(R.string.settings_access_allow)
    Column(
        modifier
            .fillMaxWidth()
            .cardoTile(shape)
            .then(if (granted) Modifier else Modifier.clickable(onClickLabel = allow, role = Role.Button, onClick = onAllow))
            .semantics(mergeDescendants = true) {}
            .heightIn(min = TileMinHeight)
            .then(TileInsets),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            if (granted) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(CardoIcons.CheckCircle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Space.S))
                    Text(stringResource(R.string.settings_access_allowed), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                }
            } else {
                Text(stringResource(R.string.settings_access_not_allowed), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        if (!granted) {
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .heightIn(min = 40.dp)
                    .clip(CircleShape)
                    .background(PanelPalette.PrimaryGradient)
                    .padding(horizontal = Space.XXL, vertical = Space.S),
                contentAlignment = Alignment.Center,
            ) {
                Text(allow, style = MaterialTheme.typography.labelLarge, color = PanelPalette.OnPrimary)
            }
        }
    }
}

// --- segmented choice ----------------------------------------------------------------------------------

/** A choice among a few short options inside a tile: title, an optional line, then the segmented control. */
@Composable
internal fun <T> SegmentedTile(
    title: String,
    body: String?,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().cardoTile(shape).then(TileInsets)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.semantics { heading() })
        if (body != null) {
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        Segmented(options, selected, onSelect)
    }
}

/**
 * Equal segments on a quiet track, the chosen one lit in the violet gradient (it fades in on a spring). Behaves as a
 * radio group. If the labels do not fit side by side (Spanish at 200% text) the options stack, one per line, so a
 * word is never cut.
 */
@Composable
private fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val segmentWidth = (maxWidth - TrackPadding * 2 - SegmentGap * (options.size - 1)) / options.size
        val fits = options.all { (_, label) -> measuredWidth(measurer, label, style, density) <= segmentWidth - SegmentTextPadding * 2 }
        val track = Modifier
            .fillMaxWidth()
            .clip(TrackShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(TrackPadding)
            .selectableGroup()
        if (fits) {
            Row(track.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(SegmentGap)) {
                options.forEach { (value, label) -> Segment(label, value == selected, { onSelect(value) }, Modifier.weight(1f).fillMaxHeight()) }
            }
        } else {
            Column(track, verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
                options.forEach { (value, label) -> Segment(label, value == selected, { onSelect(value) }, Modifier.fillMaxWidth()) }
            }
        }
    }
}

private fun measuredWidth(measurer: TextMeasurer, text: String, style: androidx.compose.ui.text.TextStyle, density: androidx.compose.ui.unit.Density): Dp =
    with(density) { measurer.measure(text, style, softWrap = false, maxLines = 1).size.width.toDp() }

@Composable
private fun Segment(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val lit by animateFloatAsState(if (selected) 1f else 0f, selectionSpec(), label = "segmentLit")
    val textColor by animateColorAsState(if (selected) PanelPalette.OnPrimary else colors.onSurface, selectionSpec(), label = "segmentText")
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(SegmentShape)
            .drawWithCache { onDrawBehind { drawRect(PanelPalette.PrimaryGradient, alpha = lit) } }
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = SegmentTextPadding, vertical = Space.S),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = textColor, textAlign = TextAlign.Center)
    }
}

private val TrackPadding = TileGap
private val TrackShape = RoundedCornerShape(Corners.Small)

/** Concentric with the track around it. */
private val SegmentShape = RoundedCornerShape(Corners.Small - TrackPadding)
private val SegmentGap = 3.dp
private val SegmentTextPadding = 8.dp

// --- slider ----------------------------------------------------------------------------------------------

/**
 * A stepped slider with its value on the right and the ends named ("Slower", "Faster"). [onChangeFinished] reports the
 * value once the thumb is released, so dragging does not write the settings on every step.
 */
@Composable
internal fun SliderTile(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    startLabel: String,
    endLabel: String,
    onChangeFinished: (Float) -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
    tag: String = "",
) {
    val colors = MaterialTheme.colorScheme
    var dragging by remember(value) { mutableFloatStateOf(value) }
    Column(modifier.fillMaxWidth().cardoTile(shape).padding(start = Space.L, end = Space.L, top = Space.M, bottom = Space.S)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Text(valueLabel, style = MaterialTheme.typography.titleMedium, color = colors.primary)
        }
        Slider(
            value = dragging,
            onValueChange = { dragging = it },
            onValueChangeFinished = { onChangeFinished(dragging) },
            valueRange = range,
            steps = steps,
            modifier = Modifier.testTag(tag).semantics { stateDescription = valueLabel },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(startLabel, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(12.dp))
            Text(endLabel, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f, fill = false))
        }
    }
}

// --- dialogs ---------------------------------------------------------------------------------------------

internal class DialogOption<T>(val value: T, val label: String, val body: String? = null)

/** A short list of radio rows; choosing one applies it and closes the dialog. Scrolls when there are many (or the text is large). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> OptionDialog(
    title: String,
    options: List<DialogOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(Corners.Sheet), color = cardoDialogColor(colors), tonalElevation = 0.dp) {
            Column(Modifier.padding(top = 24.dp, bottom = 8.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp).semantics { heading() },
                )
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).selectableGroup()) {
                    options.forEach { option ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = option.value == selected,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(option.value) },
                                )
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 24.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option.value == selected, onClick = null)
                            Spacer(Modifier.width(16.dp))
                            Column {
                                Text(option.label, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
                                if (option.body != null) {
                                    Text(option.body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                }
            }
        }
    }
}

/** A yes/no question. When what it confirms cannot be undone ([destructive]), the confirming button is in the error colour. */
@Composable
internal fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Corners.Sheet),
        containerColor = cardoDialogColor(MaterialTheme.colorScheme),
        tonalElevation = 0.dp,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag(CONFIRM_TAG)) { Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** The confirming button of a [ConfirmDialog]. */
internal const val CONFIRM_TAG = "dialog_confirm"

internal object TextSheetTags {
    const val FIELD = "text_sheet_field"
    const val SAVE = "text_sheet_save"
    const val REMOVE = "text_sheet_remove"
}

/**
 * One line of text to keep (a city, an address), in a sheet. Save hands back the cleaned text, or null when nothing
 * is left; the delete button, shown while there is a stored value, hands back null. Either one closes the sheet.
 */
@Composable
internal fun TextSheet(title: String, value: String?, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    // What was stored when the sheet opened: saving changes [value] while the sheet is still sliding away.
    val stored = remember { value }
    CardoSheet(onDismiss) { close ->
        TextEditorContent(title, stored, onSave = { onSave(it); close() })
    }
}

/**
 * The inside of [TextSheet] (also what the screenshots show). Text over [MAX_PLACE_LENGTH] characters is refused
 * with a line that says so, and what is saved is cleaned by [cleanPlace].
 */
@Composable
internal fun TextEditorContent(title: String, value: String?, onSave: (String?) -> Unit, modifier: Modifier = Modifier) {
    var text by rememberSaveable(value) { mutableStateOf(value.orEmpty()) }
    val tooLong = text.length > MAX_PLACE_LENGTH
    val refusal = stringResource(R.string.settings_place_too_long, MAX_PLACE_LENGTH)
    val save = { if (!tooLong) onSave(cleanPlace(text)) }
    val focus = remember { FocusRequester() }
    // The one field is what the sheet is for, so the keyboard comes with it.
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val remove = if (value != null) SheetDelete(stringResource(R.string.settings_place_remove), TextSheetTags.REMOVE) { onSave(null) } else null
    SheetColumn(title, modifier, remove) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.replace("\n", " ") },
            singleLine = true,
            isError = tooLong,
            supportingText = if (tooLong) {
                { Text(refusal) }
            } else {
                null
            },
            shape = RoundedCornerShape(Corners.Small),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag(TextSheetTags.FIELD),
        )
        Spacer(Modifier.height(Space.XL))
        PillButton(
            stringResource(R.string.notes_save),
            save,
            Modifier.testTag(TextSheetTags.SAVE),
            look = if (tooLong) PillLook.Disabled else PillLook.Filled,
            disabledReason = refusal,
        )
    }
}
