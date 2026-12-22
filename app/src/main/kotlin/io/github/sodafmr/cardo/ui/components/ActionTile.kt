package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.Space

/** Title and an optional line under it, the text block of every tile. */
@Composable
internal fun TileText(title: String, body: String?, modifier: Modifier = Modifier, titleColor: Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = titleColor)
        if (body != null) {
            Spacer(Modifier.height(Space.Hair))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The glyph at the head of a row: plain ink, no badge around it. */
@Composable
internal fun RowGlyph(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface) {
    Icon(icon, contentDescription = null, tint = tint, modifier = modifier.size(24.dp))
}

/** A navigation or action row: glyph, title, a line of detail, optional chevron. [selected] marks the row whose page is open beside it. */
@Composable
internal fun ActionTile(
    icon: ImageVector,
    title: String,
    body: String?,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    trailing: ImageVector? = CardoIcons.ChevronForward,
    selected: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val ink = when {
        destructive -> colors.error
        selected -> colors.primary
        else -> colors.onSurface
    }
    Row(
        modifier
            .fillMaxWidth()
            .pressableTile(shape) { clickable(it, indication = null, role = Role.Button, onClick = onClick) }
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 68.dp)
            .padding(start = Space.XL, end = Space.L, top = Space.M, bottom = Space.M),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowGlyph(icon, tint = ink)
        Spacer(Modifier.width(Space.L))
        TileText(title, body, Modifier.weight(1f), titleColor = ink)
        if (trailing != null) {
            Spacer(Modifier.width(Space.S))
            Icon(trailing, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}
