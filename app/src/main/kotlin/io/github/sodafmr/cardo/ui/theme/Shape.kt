package io.github.sodafmr.cardo.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * The one corner scale: 8 dp between the tiles of a group, 16 dp for small surfaces, 24 dp for cards and 32 dp for
 * sheets and dialogs. Buttons and chips are pills.
 */
object Corners {
    val Tight = 8.dp
    val Small = 16.dp
    val Card = 24.dp
    val Sheet = 32.dp
}

/**
 * The one spacing scale, on a 4 dp grid. [Hair] only separates two lines of one text block.
 */
object Space {
    val Hair = 2.dp
    val XS = 4.dp
    val S = 8.dp
    val M = 12.dp
    val L = 16.dp
    val XL = 20.dp
    val XXL = 24.dp
    val Section = 32.dp
    val Page = 48.dp
}

val CardoShapes = Shapes(
    extraSmall = RoundedCornerShape(Corners.Tight),
    small = RoundedCornerShape(Corners.Small),
    medium = RoundedCornerShape(Corners.Card),
    large = RoundedCornerShape(Corners.Sheet),
    extraLarge = RoundedCornerShape(Corners.Sheet),
)
