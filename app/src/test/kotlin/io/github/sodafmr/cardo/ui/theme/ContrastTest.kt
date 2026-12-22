package io.github.sodafmr.cardo.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.ui.components.DangerTone
import io.github.sodafmr.cardo.ui.components.PlainOnDark
import io.github.sodafmr.cardo.ui.components.PlainOnLight
import io.github.sodafmr.cardo.ui.components.ThistleOnDark
import io.github.sodafmr.cardo.ui.components.ThistleOnLight
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContrastTest {
    /** WCAG 2.x relative luminance. */
    private fun luminance(c: Color): Double {
        fun lin(v: Float): Double = v.toDouble().let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun assertText(name: String, fg: Color, bg: Color) {
        val ratio = contrast(fg, bg)
        assertTrue("$name contrast %.2f:1 is below 4.5:1".format(ratio), ratio >= 4.5)
    }

    private fun textPairs(s: ColorScheme) = mapOf(
        "onSurface/surface" to (s.onSurface to s.surface),
        "onBackground/background" to (s.onBackground to s.background),
        "onPrimary/primary" to (s.onPrimary to s.primary),
        "onSecondary/secondary" to (s.onSecondary to s.secondary),
        "onTertiary/tertiary" to (s.onTertiary to s.tertiary),
        "onError/error" to (s.onError to s.error),
        "onPrimaryContainer/primaryContainer" to (s.onPrimaryContainer to s.primaryContainer),
        "onSecondaryContainer/secondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
        "onTertiaryContainer/tertiaryContainer" to (s.onTertiaryContainer to s.tertiaryContainer),
        "onErrorContainer/errorContainer" to (s.onErrorContainer to s.errorContainer),
        "onSurfaceVariant/surfaceVariant" to (s.onSurfaceVariant to s.surfaceVariant),
        "onSurface/surfaceContainerHighest" to (s.onSurface to s.surfaceContainerHighest),
        "onSurfaceVariant/surfaceContainer" to (s.onSurfaceVariant to s.surfaceContainer),
        "inverseOnSurface/inverseSurface" to (s.inverseOnSurface to s.inverseSurface),
        "primary/surface" to (s.primary to s.surface),
    )

    /** The button faces, at rest and pressed in, each with what is written on it. */
    @Test
    fun wordsOnRaisedFacesPass() = listOf(ThistleOnLight, ThistleOnDark, PlainOnLight, PlainOnDark, DangerTone).forEachIndexed { i, tone ->
        assertText("face $i", tone.content, tone.face)
        assertText("sunk face $i", tone.content, tone.sunkFace)
    }

    /** The brand colour is the hue of the bloom's petals, a purple nearer to pink than to blue. */
    @Test
    fun thistleHasTheHueOfTheBloom() {
        for (c in listOf(CardoColors.Thistle, CardoColors.ThistleLit, CardoColors.ThistlePale)) {
            val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(c.toArgb(), it) }
            assertTrue("hue ${hsv[0]}", hsv[0] in 288f..298f)
        }
    }

    /** Everything around it is grey. */
    @Test
    fun thePageIsNeutral() {
        for (c in listOf(CardoLightColorScheme.background, CardoLightColorScheme.surfaceContainerLowest, CardoDarkColorScheme.background, CardoDarkColorScheme.surfaceContainer)) {
            val channels = listOf(c.red, c.green, c.blue)
            assertTrue("$c", channels.max() - channels.min() < 0.03f)
        }
    }

    @Test
    fun lightSchemeTextPairsPass() = textPairs(CardoLightColorScheme).forEach { (n, p) -> assertText("light $n", p.first, p.second) }

    @Test
    fun darkSchemeTextPairsPass() = textPairs(CardoDarkColorScheme).forEach { (n, p) -> assertText("dark $n", p.first, p.second) }

    @Test
    fun outlinesMeetNonTextContrast() {
        for ((n, s) in listOf("light" to CardoLightColorScheme, "dark" to CardoDarkColorScheme)) {
            val ratio = contrast(s.outline, s.surface)
            assertTrue("$n outline contrast %.2f:1 is below 3:1".format(ratio), ratio >= 3.0)
        }
    }
}
