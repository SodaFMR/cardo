package io.github.sodafmr.cardo.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.sodafmr.cardo.R

/** Between semibold and bold, the weight of every heading. */
private val Heading = FontWeight(650)

/**
 * Plus Jakarta Sans (SIL OFL 1.1), one bundled variable font; each weight pins the `wght` axis explicitly. Its ascent and
 * descent (hhea and OS/2 typo) were changed from 1038/-222 to 1002/-258, so that capitals stand in the middle of a line
 * and a label in the middle of its button.
 */
val CardoFont: FontFamily = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, Heading, FontWeight.Bold).map { weight ->
        Font(
            resId = R.font.plus_jakarta_sans,
            weight = weight,
            variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
        )
    },
)

/** Spare line height goes half above and half below, on every line. */
private val Centred = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/** [tracking] is a share of the size: large text is set tighter. */
private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0, tabular: Boolean = false) = TextStyle(
    fontFamily = CardoFont,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    lineHeightStyle = Centred,
    letterSpacing = tracking.em,
    fontFeatureSettings = if (tabular) "tnum" else null,
)

/**
 * The one type scale of the app, the panel and the ringing screen: nine sizes, 12 to 56 sp. Numerals that change
 * while on screen (countdowns, clocks) use tabular figures so they do not jitter.
 */
object CardoType {
    /** Clock faces and countdowns. */
    val Display = style(56, 60, Heading, -0.04, tabular = true)

    /** A result or a value that is the answer. */
    val Numeral = style(44, 50, Heading, -0.035, tabular = true)

    /** The opening line of a first-run step. */
    val Headline = style(36, 40, Heading, -0.035)

    /** The title of a step or of a ringing alarm. */
    val Title = style(28, 33, Heading, -0.03)

    /** Screen titles and the main line of a card. */
    val Subtitle = style(22, 27, Heading, -0.02)

    /** What Cardo answers. */
    val Reply = style(18, 26, FontWeight.Medium, -0.01)
    val Body = style(16, 24, FontWeight.Normal)

    /** Row titles and buttons. */
    val BodyStrong = style(16, 22, FontWeight.Bold, -0.005)

    /** What the user said. */
    val Transcript = style(16, 22, FontWeight.Medium)
    val Small = style(14, 20, FontWeight.Normal)

    /** Section titles, chips and small buttons. */
    val Label = style(14, 20, FontWeight.Bold)
    val Caption = style(12, 16, FontWeight.Medium)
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
