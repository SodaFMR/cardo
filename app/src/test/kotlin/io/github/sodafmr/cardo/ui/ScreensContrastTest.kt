package io.github.sodafmr.cardo.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.sodafmr.cardo.ui.components.FieldOnDark
import io.github.sodafmr.cardo.ui.components.FieldOnLight
import io.github.sodafmr.cardo.ui.components.SheetOnDark
import io.github.sodafmr.cardo.ui.components.SheetOnLight
import io.github.sodafmr.cardo.ui.components.cardoDialogColor
import io.github.sodafmr.cardo.ui.theme.CardoDarkColorScheme
import io.github.sodafmr.cardo.ui.theme.CardoLightColorScheme
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Every text colour the secondary screens (Settings, Reminders, Notes, Privacy, About, Licenses) put on a surface,
 * in both themes: at least 4.5:1 for text.
 */
class ScreensContrastTest {
    private fun contrast(a: Color, b: Color): Double {
        fun lin(v: Float) = v.toDouble().let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
        val (hi, lo) = listOf(lum(a) + 0.05, lum(b) + 0.05).sortedDescending()
        return hi / lo
    }

    private fun pairs(s: ColorScheme): Map<String, Pair<Color, Color>> {
        val card = (if (s.background.luminance() > 0.5f) SheetOnLight else SheetOnDark).face
        val dialog = cardoDialogColor(s)
        val field = if (s.background.luminance() > 0.5f) FieldOnLight else FieldOnDark
        return mapOf(
            "chosen row and Granted: primary on card" to (s.primary to card),
            "section header: onBackground on background" to (s.onBackground to s.background),
            "typed text and segments: onSurface on the field" to (s.onSurface to field),
            "hint: onSurfaceVariant on the field" to (s.onSurfaceVariant to field),
            "tile title: onSurface on card" to (s.onSurface to card),
            "tile detail: onSurfaceVariant on card" to (s.onSurfaceVariant to card),
            "section note: onSurfaceVariant on background" to (s.onSurfaceVariant to s.background),
            "destructive chip and swipe delete: onErrorContainer on errorContainer" to (s.onErrorContainer to s.errorContainer),
            "swipe done: onTertiaryContainer on tertiaryContainer" to (s.onTertiaryContainer to s.tertiaryContainer),
            "dialog text: onSurface on the dialog" to (s.onSurface to dialog),
            "dialog detail: onSurfaceVariant on the dialog" to (s.onSurfaceVariant to dialog),
            "Clear data confirm: error on the dialog" to (s.error to dialog),
            "snackbar text: inverseOnSurface on inverseSurface" to (s.inverseOnSurface to s.inverseSurface),
            "snackbar Undo: inversePrimary on inverseSurface" to (s.inversePrimary to s.inverseSurface),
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
