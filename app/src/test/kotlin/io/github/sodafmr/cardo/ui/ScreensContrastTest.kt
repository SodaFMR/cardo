package io.github.sodafmr.cardo.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import io.github.sodafmr.cardo.ui.components.cardoCardColor
import io.github.sodafmr.cardo.ui.components.cardoDialogColor
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.CardoDarkColorScheme
import io.github.sodafmr.cardo.ui.theme.CardoLightColorScheme
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Every text colour the secondary screens (Settings, Reminders, Notes, Privacy, About, Licenses) put on a surface,
 * in both themes: at least 4.5:1 for text, the ends of the violet gradient included.
 */
class ScreensContrastTest {
    private fun contrast(a: Color, b: Color): Double {
        fun lin(v: Float) = v.toDouble().let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
        val (hi, lo) = listOf(lum(a) + 0.05, lum(b) + 0.05).sortedDescending()
        return hi / lo
    }

    private fun pairs(s: ColorScheme): Map<String, Pair<Color, Color>> {
        val card = cardoCardColor(s)
        val dialog = cardoDialogColor(s)
        val editorField = s.surfaceContainerHighest.copy(alpha = 0.6f).compositeOver(s.surfaceContainerLow)
        val gradientEnd = Color(0xFF9A3FA6)
        return mapOf(
            "section header and values: primary on background" to (s.primary to s.background),
            "tile values and links: primary on card" to (s.primary to card),
            "tile title: onSurface on card" to (s.onSurface to card),
            "tile detail: onSurfaceVariant on card" to (s.onSurfaceVariant to card),
            "section note: onSurfaceVariant on background" to (s.onSurfaceVariant to s.background),
            "segment text: onSurface on the track" to (s.onSurface to s.surfaceContainerHigh),
            "selected segment and Save and Allow: white on gradient start" to (PanelPalette.OnPrimary to CardoColors.ThistleViolet),
            "selected segment and Save and Allow: white on gradient end" to (PanelPalette.OnPrimary to gradientEnd),
            "Save disabled: onSurfaceVariant on surfaceVariant" to (s.onSurfaceVariant to s.surfaceVariant),
            "status Not granted: onSurfaceVariant on surfaceVariant" to (s.onSurfaceVariant to s.surfaceVariant),
            "status Granted and fact chips: onTertiaryContainer on tertiaryContainer" to (s.onTertiaryContainer to s.tertiaryContainer),
            "action glyph chip: onPrimaryContainer on primaryContainer" to (s.onPrimaryContainer to s.primaryContainer),
            "destructive chip and swipe delete: onErrorContainer on errorContainer" to (s.onErrorContainer to s.errorContainer),
            "swipe done: onTertiaryContainer on tertiaryContainer" to (s.onTertiaryContainer to s.tertiaryContainer),
            "New note button: onPrimary on primary" to (s.onPrimary to s.primary),
            "dialog text: onSurface on the dialog" to (s.onSurface to dialog),
            "dialog detail: onSurfaceVariant on the dialog" to (s.onSurfaceVariant to dialog),
            "dialog Cancel: primary on the dialog" to (s.primary to dialog),
            "Clear data confirm: error on the dialog" to (s.error to dialog),
            "snackbar text: inverseOnSurface on inverseSurface" to (s.inverseOnSurface to s.inverseSurface),
            "snackbar Undo: inversePrimary on inverseSurface" to (s.inversePrimary to s.inverseSurface),
            "note editor text: onSurface on the field" to (s.onSurface to editorField),
            "note editor hint: onSurfaceVariant on the field" to (s.onSurfaceVariant to editorField),
            "note editor title: onSurface on the sheet" to (s.onSurface to s.surfaceContainerLow),
            "note date: onSurfaceVariant on card" to (s.onSurfaceVariant to card),
        )
    }

    private fun check(scheme: String, s: ColorScheme) = pairs(s).forEach { (name, colors) ->
        val ratio = contrast(colors.first, colors.second)
        assertTrue("$scheme: $name is %.2f:1, below 4.5:1".format(ratio), ratio >= 4.5)
    }

    @Test fun lightTheme() = check("light", CardoLightColorScheme)

    @Test fun darkTheme() = check("dark", CardoDarkColorScheme)
}
