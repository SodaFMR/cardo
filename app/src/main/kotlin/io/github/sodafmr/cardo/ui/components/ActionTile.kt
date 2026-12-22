package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/** A navigation or action row: tinted glyph, title, a line of detail, optional chevron. [iconFill] and [iconTint] replace the violet of the glyph. */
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
    iconFill: Color? = null,
    iconTint: Color? = null,
) {
    val colors = MaterialTheme.colorScheme
    val fill = iconFill ?: if (destructive) colors.errorContainer else colors.primaryContainer
    val tint = iconTint ?: if (destructive) colors.onErrorContainer else colors.onPrimaryContainer
    Row(
        modifier
            .fillMaxWidth()
            .cardoTile(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 72.dp)
            .padding(start = Space.L, end = Space.M, top = Space.M, bottom = Space.M),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(Space.L))
        TileText(title, body, Modifier.weight(1f))
        if (trailing != null) {
            Spacer(Modifier.width(Space.S))
            Icon(trailing, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(24.dp))
        }
    }
}
