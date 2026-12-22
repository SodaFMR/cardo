package io.github.sodafmr.cardo.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.sodafmr.cardo.R

/** Figtree (SIL OFL 1.1), one bundled variable font; each weight pins the `wght` axis explicitly. */
val Figtree: FontFamily = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(
            resId = R.font.figtree,
            weight = weight,
            variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
        )
    },
)

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0, tabular: Boolean = false) = TextStyle(
    fontFamily = Figtree,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
    fontFeatureSettings = if (tabular) "tnum" else null,
)

/**
 * The one type scale of the app, the panel and the ringing screen: nine sizes, 12 to 56 sp. Numerals that change
 * while on screen (countdowns, clocks) use tabular figures so they do not jitter.
 */
object CardoType {
    /** Clock faces and countdowns. */
    val Display = style(56, 60, FontWeight.SemiBold, -1.0, tabular = true)

    /** A result or a value that is the answer. */
    val Numeral = style(44, 50, FontWeight.SemiBold, -0.5, tabular = true)

    /** The opening line of a first-run step. */
    val Headline = style(36, 42, FontWeight.SemiBold, -0.25)

    /** The title of a step or of a ringing alarm. */
    val Title = style(28, 34, FontWeight.SemiBold)

    /** Screen titles and the main line of a card. */
    val Subtitle = style(22, 28, FontWeight.SemiBold)

    /** What Cardo answers. */
    val Reply = style(18, 26, FontWeight.Medium)
    val Body = style(16, 24, FontWeight.Normal, 0.15)

    /** Row titles and buttons. */
    val BodyStrong = style(16, 22, FontWeight.SemiBold, 0.1)

    /** What the user said. */
    val Transcript = style(16, 22, FontWeight.Medium, 0.1)
    val Small = style(14, 20, FontWeight.Normal, 0.2)

    /** Section titles, chips and small buttons. */
    val Label = style(14, 20, FontWeight.SemiBold, 0.1)
    val Caption = style(12, 16, FontWeight.Medium, 0.3)
}

/** The Material slots, each one a step of [CardoType]. */
val CardoTypography = Typography(
    displayLarge = CardoType.Display,
    displayMedium = CardoType.Numeral,
    displaySmall = CardoType.Headline,
    headlineLarge = CardoType.Headline,
    headlineMedium = CardoType.Title,
    headlineSmall = CardoType.Subtitle,
    titleLarge = CardoType.Subtitle,
    titleMedium = CardoType.BodyStrong,
    titleSmall = CardoType.Label,
    bodyLarge = CardoType.Body,
    bodyMedium = CardoType.Small,
    bodySmall = CardoType.Caption,
    labelLarge = CardoType.Label,
    labelMedium = CardoType.Caption,
    labelSmall = CardoType.Caption,
)

/** Panel text: what the user said (small, above the bloom) and what Cardo answers. */
object CardoTextStyles {
    val Transcript: TextStyle = CardoType.Transcript
    val Reply: TextStyle = CardoType.Reply
}
