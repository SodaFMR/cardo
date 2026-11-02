package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/*
 * The grouped-list look shared by Settings, Reminders, Notes, Privacy and About, and the same as Home's shortcuts:
 * separate tiles 3 dp apart, large outer corners and tight inner ones, white on Petal White (light) or a lifted
 * night violet (dark), with a hairline border.
 */

internal val ScreenMargin = 20.dp
internal val MaxContentWidth = 560.dp
private val OuterCorner = 24.dp
private val InnerCorner = 8.dp
private val TileGap = 3.dp

/** A lone tile or a card: all four corners large. */
internal val CardShape: Shape = RoundedCornerShape(OuterCorner)

/** The shape of tile [index] in a group of [count]: large corners on the outside of the group, tight ones between tiles. */
internal fun tileShape(index: Int, count: Int): Shape = when {
    count <= 1 -> CardShape
    index == 0 -> RoundedCornerShape(OuterCorner, OuterCorner, InnerCorner, InnerCorner)
    index == count - 1 -> RoundedCornerShape(InnerCorner, InnerCorner, OuterCorner, OuterCorner)
    else -> RoundedCornerShape(InnerCorner)
}

@Composable
internal fun cardoTileBorder(): Color =
    MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isLightTheme) 0.6f else 0.5f)

/** The tile surface: clipped to [shape], card fill, hairline border. Add click and padding after it. */
@Composable
internal fun Modifier.cardoTile(shape: Shape): Modifier =
    this.clip(shape).background(cardoCardColor(MaterialTheme.colorScheme)).border(1.dp, cardoTileBorder(), shape)

/** Collects the tiles of a [TileGroup]; each gets the shape that fits its place in the group. */
internal class TileGroupScope {
    internal val tiles = mutableListOf<@Composable (Shape) -> Unit>()

    fun tile(content: @Composable (shape: Shape) -> Unit) {
        tiles += content
    }
}

/** Tiles stacked 3 dp apart as one segmented group (the shape of every tile follows its place). */
@Composable
internal fun TileGroup(modifier: Modifier = Modifier, content: TileGroupScope.() -> Unit) {
    val tiles = TileGroupScope().apply(content).tiles
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TileGap)) {
        tiles.forEachIndexed { i, tile -> tile(tileShape(i, tiles.size)) }
    }
}

/** A section title above a group: small, violet, optionally with the section's glyph. */
@Composable
internal fun SectionHeader(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
    }
}

/** A quiet line of explanation under a section header. */
@Composable
internal fun SectionNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
    )
}
