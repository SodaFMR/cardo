package io.github.sodafmr.cardo.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.components.CardoSwitch
import io.github.sodafmr.cardo.ui.components.ChoiceMark
import io.github.sodafmr.cardo.ui.components.Height
import io.github.sodafmr.cardo.ui.components.PillFace
import io.github.sodafmr.cardo.ui.components.Segmented
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.icons.ink
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * What is seen stands in the middle of what holds it. This looks at the pixels, because a layout can be centred and its
 * drawing not: a glyph brings empty margins, a face has a lip along its foot and a shadow pulls a piece to one side.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class CentringTest {
    @get:Rule val rule = createComposeRule()

    /** Where the pixels of [ink] lie in [content], and the whole of it, in dp. */
    private fun find(width: Int? = null, dark: Boolean = false, ink: (Color) -> Boolean, content: @Composable () -> Unit): Pair<Rect, Rect> {
        rule.themed(dark) {
            Box(Modifier.background(MaterialTheme.colorScheme.background).padding(24.dp)) {
                Box(Modifier.testTag("it").then(if (width != null) Modifier.width(width.dp) else Modifier)) { content() }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        val px = rule.onNodeWithTag("it").captureToImage().toPixelMap()
        val all = (0 until px.width).flatMap { x -> (0 until px.height).filter { y -> ink(px[x, y]) }.map { y -> x to y } }
        val d = rule.density.density
        return Rect(all.minOf { it.first } / d, all.minOf { it.second } / d, (all.maxOf { it.first } + 1) / d, (all.maxOf { it.second } + 1) / d) to
            Rect(0f, 0f, px.width / d, px.height / d)
    }

    private val white: (Color) -> Boolean = { minOf(it.red, it.green, it.blue) > 0.8f }
    private val thistle: (Color) -> Boolean = { it.red - it.green > 0.15f && it.blue - it.green > 0.15f }

    private fun pill(label: String, icon: ImageVector?) {
        val (ink, whole) = find(160, dark = true, ink = white) { PillFace(label, { 0f }, Modifier.width(160.dp), icon = icon) }
        assertEquals("$label, across", whole.center.x, ink.center.x, 0.75f)
        assertEquals("$label, down", whole.center.y - Height.Key.lip.value / 2, ink.center.y, 0.75f)
    }

    @Test fun aWordAlone() = pill("Continuar", null)

    @Test fun pauseAndItsWord() = pill("Pausar", CardoIcons.Pause)

    @Test fun playAndItsWord() = pill("Reanudar", CardoIcons.PlayArrow)

    private fun capsule(chosen: Int) {
        val (piece, track) = find(300, ink = thistle) { Segmented(listOf(0 to "Low", 1 to "Normal", 2 to "High"), chosen, {}) }
        assertEquals("the room above and below", piece.top, track.bottom - piece.bottom, 0.5f)
        if (chosen == 0) assertEquals("the room on the left", piece.top, piece.left, 0.5f)
        if (chosen == 1) assertEquals("across", track.center.x, piece.center.x, 0.5f)
        if (chosen == 2) assertEquals("the room on the right", piece.top, track.right - piece.right, 0.5f)
    }

    @Test fun theFirstOption() = capsule(0)

    @Test fun theMiddleOption() = capsule(1)

    @Test fun theLastOption() = capsule(2)

    @Test
    fun theKnobOfASwitch() {
        val (knob, groove) = find(dark = true, ink = white) { CardoSwitch(true, null) }
        assertEquals("above and below", knob.top, groove.bottom - knob.bottom, 0.75f)
        assertEquals("the end", knob.top, groove.right - knob.right, 0.75f)
    }

    @Test
    fun theBeadOfAChoice() {
        val (bead, ring) = find(ink = thistle) { ChoiceMark(true) }
        assertEquals(ring.center.x, bead.center.x, 0.5f)
        assertEquals(ring.center.y, bead.center.y, 0.5f)
    }

    /** An icon alone in a round key is centred by its square, so its drawing has to be in the middle of it. A triangle is the exception. */
    @Test
    fun everyGlyphIsInTheMiddleOfItsSquare() {
        val off = CardoIcons::class.java.methods.filter { it.returnType == ImageVector::class.java }.filter { it.name != "getPlayArrow" }.mapNotNull { getter ->
            val (x, y) = (getter.invoke(CardoIcons) as ImageVector).ink().center.let { it.x * 24 - 12 to it.y * 24 - 12 }
            if (maxOf(abs(x), abs(y)) > 0.5f) "${getter.name.removePrefix("get")} %+.2f %+.2f".format(x, y) else null
        }.sorted()
        assertEquals(emptyList<String>(), off)
    }
}
