package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Corners
import io.github.sodafmr.cardo.ui.theme.Space

/*
 * The grouped list shared by Settings, Reminders, Notes, Privacy and About: one low white sheet (graphite in the dark
 * theme) whose rows are parted by a hairline of the page behind it. Every row has the light and the shade of the sheet
 * on its own edges, and one that can be pressed sinks on its own.
 */

internal val ScreenMargin = Space.XL
internal val MaxContentWidth = 560.dp
private val OuterCorner = Corners.Card
private val InnerCorner = 0.dp

/** The hairline between two rows of a group: the page showing through. */
internal val TileGap = 1.dp

/** A lone tile or a card: all four corners large. */
internal val CardShape: Shape = RoundedCornerShape(OuterCorner)

/** A row that is a button of its own: an oval while it has one or two lines. */
internal val OvalShape: Shape = RoundedCornerShape(Corners.Sheet)

/** The shape of tile [index] in a group of [count]: round on the outside of the group, square between rows. */
internal fun tileShape(index: Int, count: Int): Shape = when {
    count <= 1 -> CardShape
    index == 0 -> RoundedCornerShape(OuterCorner, OuterCorner, InnerCorner, InnerCorner)
    index == count - 1 -> RoundedCornerShape(InnerCorner, InnerCorner, OuterCorner, OuterCorner)
    else -> RoundedCornerShape(InnerCorner)
}

/** The surface of a row or a card, a low sheet clipped to [shape]. Add padding after it. */
@Composable
internal fun Modifier.cardoTile(shape: Shape, sunk: () -> Float = AtRest): Modifier =
    relief(if (isLightTheme) SheetOnLight else SheetOnDark, shape, sunk).clip(shape)

/** A row or a card that can be pressed as a whole, and sinks. [press] adds the click or the toggle on the source it gets. */
@Composable
internal fun Modifier.pressableTile(shape: Shape, press: Modifier.(MutableInteractionSource) -> Modifier): Modifier {
    val source = remember { MutableInteractionSource() }
    return cardoTile(shape, rememberSink(source)).focusRing(source, shape).press(source)
}

/** Collects the tiles of a [TileGroup]; each gets the shape that fits its place in the group. */
internal class TileGroupScope {
    internal val tiles = mutableListOf<@Composable (Shape) -> Unit>()

    fun tile(content: @Composable (shape: Shape) -> Unit) {
        tiles += content
    }
}

/** Rows stacked as one sheet (the shape of every row follows its place). */
@Composable
internal fun TileGroup(modifier: Modifier = Modifier, content: TileGroupScope.() -> Unit) {
    val tiles = TileGroupScope().apply(content).tiles
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TileGap)) {
        tiles.forEachIndexed { i, tile -> tile(tileShape(i, tiles.size)) }
    }
}

/** A section title above a group. */
@Composable
internal fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = CardoType.BodyStrong,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.fillMaxWidth().padding(start = Space.XS, end = Space.XS, top = Space.Section, bottom = Space.M).semantics { heading() },
    )
}

/** A quiet line of explanation under a section header. */
@Composable
internal fun SectionNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(start = Space.XS, end = Space.XS, bottom = Space.M),
    )
}
