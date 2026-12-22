package io.github.sodafmr.cardo.creations.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.components.ChoiceMark
import io.github.sodafmr.cardo.ui.components.RowGlyph
import io.github.sodafmr.cardo.ui.components.TileText
import io.github.sodafmr.cardo.ui.components.focusRing
import io.github.sodafmr.cardo.ui.components.hollowFill
import io.github.sodafmr.cardo.ui.components.rememberSink
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.Space

/** Something to do with a creation. It lies on the sheet itself: a card there would be white on white. */
@Composable
internal fun SheetRow(icon: ImageVector, title: String, body: String?, onClick: () -> Unit, modifier: Modifier = Modifier, destructive: Boolean = false, opens: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val ink = if (destructive) colors.error else colors.onSurface
    Pressable(modifier, { clickable(it, indication = null, role = Role.Button, onClick = onClick) }) {
        RowGlyph(icon, tint = ink)
        Spacer(Modifier.width(Space.L))
        TileText(title, body, Modifier.weight(1f), titleColor = ink)
        if (opens) Icon(CardoIcons.ChevronForward, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

/** One of several, of which one is in use. */
@Composable
internal fun SheetChoice(title: String, body: String, chosen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) =
    Pressable(modifier, { selectable(chosen, it, indication = null, role = Role.RadioButton, onClick = onClick) }) {
        ChoiceMark(chosen)
        Spacer(Modifier.width(Space.L))
        TileText(title, body, Modifier.weight(1f))
    }

/** What is in the row stands level with the title of the sheet, and the oval of a pressed one reaches a little further out. */
@Composable
private fun Pressable(modifier: Modifier, press: Modifier.(MutableInteractionSource) -> Modifier, content: @Composable RowScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    val sunk = rememberSink(source)
    val fill = hollowFill()
    Row(
        modifier
            .layout { row, room ->
                val out = Space.M.roundToPx()
                val placed = row.measure(room.copy(minWidth = room.maxWidth + 2 * out, maxWidth = room.maxWidth + 2 * out))
                layout(placed.width - 2 * out, placed.height) { placed.place(-out, 0) }
            }
            .drawBehind { drawOutline(Oval.createOutline(size, layoutDirection, this), fill, alpha = sunk()) }
            .focusRing(source, Oval)
            .press(source)
            .semantics(mergeDescendants = true) {}
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = Space.M, vertical = Space.S),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

private val Oval = RoundedCornerShape(28.dp)
