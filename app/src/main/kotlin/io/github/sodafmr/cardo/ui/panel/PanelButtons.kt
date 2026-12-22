package io.github.sodafmr.cardo.ui.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.UiAction
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.panel.cards.PanelType
import io.github.sodafmr.cardo.ui.theme.Space
import io.github.sodafmr.cardo.ui.theme.Corners

/** Size of the round controls inside the type bar. */
internal val ControlSize = 56.dp

/** Size of the keyboard and close buttons in the bottom corners: as small as a touch target may be. */
internal val CornerControlSize = 48.dp

/** A round control (keyboard, close, send) on an opaque fill: 56 dp by default, never under the 48 dp touch target. */
@Composable
internal fun CircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = ControlSize,
    filled: Boolean = false,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .then(
                if (filled) {
                    Modifier.background(PanelPalette.PrimaryGradient)
                } else {
                    Modifier.background(PanelPalette.ControlFill).border(1.dp, PanelPalette.ControlBorder, CircleShape)
                },
            )
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (filled) PanelPalette.OnPrimary else PanelPalette.Text,
            modifier = Modifier.size(24.dp),
        )
    }
}

/**
 * The response's buttons as one row of equal pills, or stacked full-width when a label would not fit on one line in
 * its share of the row (long Spanish labels, large fonts). Confirm, Grant and Unlock are filled violet; Cancel and Type
 * are tonal. [UiAction.Pick]s are not buttons: they render as choice rows (see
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
    val filled = isFilled(action)
    Row(
        modifier
            .heightIn(min = 52.dp)
            .clip(PillShape)
            .background(if (filled) PanelPalette.PrimaryGradient else TonalBrush)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = ButtonPadding, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (filled) PanelPalette.OnPrimary else PanelPalette.Text, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            label,
            style = PanelType.Button,
            color = if (filled) PanelPalette.OnPrimary else PanelPalette.Text,
            textAlign = TextAlign.Center,
        )
    }
}

/** Takes back what was just done: a quiet pill at the end of the sheet, 48 dp tall, never as loud as a confirmation. */
@Composable
internal fun UndoButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Row(
            Modifier
                .testTag(PanelTags.UNDO)
                .heightIn(min = 48.dp)
                .clip(PillShape)
                .background(TonalBrush)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = ButtonPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(CardoIcons.Undo, contentDescription = null, tint = PanelPalette.Text, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.action_undo), style = PanelType.Button, color = PanelPalette.Text)
        }
    }
}

/** A pill at the height of one line of text; with more lines it keeps the corner of a sheet. */
private val PillShape = RoundedCornerShape(Corners.Sheet)
private val TonalBrush = androidx.compose.ui.graphics.SolidColor(PanelPalette.Tonal)

/** Gap between the sheet (and the corner buttons) and the sides of the screen. */
internal val SheetMargin = 12.dp

/** Padding inside the sheet. */
internal val SheetPadding = 16.dp

/** Bottom inset of the round controls above the navigation bar. */
internal val ControlBottomMargin = 20.dp
