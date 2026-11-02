package io.github.sodafmr.cardo.ui.panel

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.CardoColors
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.pow

/**
 * Every colour the panel writes text in, against the worst background it can land on: the scrim at its text-side
 * opacity over a white app, in both scrim modes (with blurBehind the blur is assumed missing, the worst case), and
 * the cards and buttons composited over that.
 */
class PanelContrastTest {
    private val white = Color.White

    private fun scrim(blur: Boolean) = CardoColors.Night.copy(alpha = if (blur) ScrimTint.BLUR_PEAK else ScrimTint.PEAK).compositeOver(white)

    private fun card(blur: Boolean) = PanelPalette.CardFill.compositeOver(scrim(blur))

    @Test
    fun textOnTheScrim() = bothModes { blur ->
        val bg = scrim(blur)
        listOf(
            "transcript" to PanelPalette.Transcript,
            "reply" to PanelPalette.Reply,
            "status line" to PanelPalette.Hint,
        ).forEach { (name, fg) -> assertText("$name on scrim (blur=$blur)", fg, bg) }
    }

    @Test
    fun textOnCards() = bothModes { blur ->
        val bg = card(blur)
        listOf(
            "card text" to PanelPalette.Text,
            "card secondary" to PanelPalette.Secondary,
            "card accent" to PanelPalette.Accent,
            "missed call" to PanelPalette.Missed,
            "message preview" to PanelPalette.Reply,
        ).forEach { (name, fg) -> assertText("$name on card (blur=$blur)", fg, bg) }
        assertText("choice number on its badge (blur=$blur)", PanelPalette.Accent, PanelPalette.AccentContainer.compositeOver(bg))
    }

    @Test
    fun textOnButtonsAndBubbles() = bothModes { blur ->
        val bg = scrim(blur)
        // The primary gradient's two ends; anything between is darker than the lighter end.
        listOf(PanelPalette.Primary, Color(0xFF9A3FA6)).forEach { assertText("white on primary $it", PanelPalette.OnPrimary, it) }
        assertText("tonal button (blur=$blur)", PanelPalette.Text, PanelPalette.Tonal.compositeOver(bg))
        assertText("round control icon (blur=$blur)", PanelPalette.Text, PanelPalette.ControlFill.compositeOver(bg))
    }

    private fun bothModes(block: (Boolean) -> Unit) {
        block(false)
        block(true)
    }

    private fun luminance(c: Color): Double {
        fun lin(v: Float): Double = v.toDouble().let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    }

    private fun assertText(name: String, fg: Color, bg: Color) {
        val (hi, lo) = listOf(luminance(fg.compositeOver(bg)), luminance(bg)).sortedDescending()
        val ratio = (hi + 0.05) / (lo + 0.05)
        assertTrue(String.format(Locale.ROOT, "%s contrast %.2f:1 is below 4.5:1", name, ratio), ratio >= 4.5)
    }
}
