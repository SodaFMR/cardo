package io.github.sodafmr.cardo.ui.panel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.UiAction
import io.github.sodafmr.cardo.ui.components.KeyButton
import io.github.sodafmr.cardo.ui.components.PillButton
import io.github.sodafmr.cardo.ui.components.PillLook
import io.github.sodafmr.cardo.ui.components.Tone
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelType
import io.github.sodafmr.cardo.ui.theme.Space

/** Size of the round controls inside the type bar. */
internal val ControlSize = 56.dp

/** Size of the keyboard and close buttons in the bottom corners: as small as a touch target may be. */
internal val CornerControlSize = 48.dp

/** A raised key (keyboard, close, send): 56 dp by default, never under the 48 dp touch target. */
@Composable
internal fun CircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = ControlSize,
    filled: Boolean = false,
    enabled: Boolean = true,
) = KeyButton(icon, contentDescription, onClick, modifier, size, if (filled) Tone.Primary else Tone.Plain, enabled)

/**
 * The response's buttons as one row of equal pills, or stacked full-width when a label would not fit on one line in
 * its share of the row (long Spanish labels, large fonts). Confirm, Grant and Unlock are thistle; Cancel and Type
 * are plain. [UiAction.Pick]s are not buttons: they render as choice rows (see
 * [io.github.sodafmr.cardo.ui.panel.cards.ChoicesCard]).
 */
@Composable
internal fun ActionButtons(actions: List<UiAction>, card: Card?, onAction: (UiAction) -> Unit, modifier: Modifier = Modifier) {
    val shown = actions.filter { it !is UiAction.Pick }
    if (shown.isEmpty()) return
    val labels = shown.map { actionLabel(it, card) }
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gap = 12.dp
        val share = (maxWidth - gap * (shown.size - 1)) / shown.size
        val density = LocalDensity.current
        val fits = labels.all { (label, icon) ->
            val text = with(density) { measurer.measure(label, PanelType.Button).size.width.toDp() }
            text + ButtonPadding * 2 + (if (icon != null) IconAllowance else 0.dp) <= share
        }
        if (fits) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                shown.forEachIndexed { i, action -> ActionButton(action, labels[i], Modifier.weight(1f).fillMaxHeight()) { onAction(action) } }
            }
        } else {
            // Stacked, the main action goes on top, nearest the content it acts on.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.M)) {
                shown.indices.sortedBy { if (isFilled(shown[it])) 0 else 1 }.forEach { i ->
                    ActionButton(shown[i], labels[i], Modifier.fillMaxWidth()) { onAction(shown[i]) }
                }
            }
        }
    }
}

private val ButtonPadding = 16.dp
private val IconAllowance = 28.dp

private fun isFilled(action: UiAction) = action == UiAction.Confirm || action is UiAction.Grant || action == UiAction.Unlock

@Composable
private fun actionLabel(action: UiAction, card: Card?): Pair<String, ImageVector?> = when (action) {
    UiAction.Confirm -> when (card) {
        is Card.Message -> stringResource(R.string.action_send) to CardoIcons.Send
        is Card.Contact -> stringResource(R.string.action_call) to CardoIcons.Call
        else -> stringResource(R.string.action_yes) to null
    }
    UiAction.CancelAction -> stringResource(R.string.action_cancel) to null
    is UiAction.Grant -> stringResource(R.string.action_allow_in_settings) to CardoIcons.Settings
    UiAction.Unlock -> stringResource(R.string.action_unlock) to CardoIcons.Lock
    UiAction.Type -> stringResource(R.string.action_type) to CardoIcons.Keyboard
    is UiAction.Pick -> action.choice.label to null
}

@Composable
private fun ActionButton(action: UiAction, labelAndIcon: Pair<String, ImageVector?>, modifier: Modifier, onClick: () -> Unit) {
    val (label, icon) = labelAndIcon
    PillButton(label, onClick, modifier, if (isFilled(action)) PillLook.Filled else PillLook.Tonal, icon)
}

/** Takes back what was just done: a plain pill at the end of the sheet, never as loud as a confirmation. */
@Composable
internal fun UndoButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        PillButton(stringResource(R.string.action_undo), onClick, Modifier.testTag(PanelTags.UNDO), PillLook.Tonal, CardoIcons.Undo, compact = true)
    }
}

/** Gap between the sheet (and the corner buttons) and the sides of the screen. */
internal val SheetMargin = 12.dp

/** Padding inside the sheet. */
internal val SheetPadding = 20.dp

/** Bottom inset of the round controls above the navigation bar. */
internal val ControlBottomMargin = 20.dp
