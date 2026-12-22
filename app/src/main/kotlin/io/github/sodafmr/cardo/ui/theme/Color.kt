package io.github.sodafmr.cardo.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * One colour and a family of cool greys. [Thistle] is the colour of the bloom's petals, and it only marks what the
 * user can start or has chosen; everything else is ink on grey and white, so the bloom keeps the colour to itself.
 */
object CardoColors {
    val Thistle = Color(0xFF7F2C8C)

    /** Thistle where it is a button on a dark surface. */
    val ThistleLit = Color(0xFF9238A3)

    /** Thistle as text, a glyph or a line on a dark surface. */
    val ThistlePale = Color(0xFFE0A3EC)

    val Ink = Color(0xFF0B0B0C)
    val Graphite = Color(0xFF333E44)
    val Slate = Color(0xFF4C5B66)
    val Mist = Color(0xFFBDC9D7)
    val Frost = Color(0xFFDFE2E7)

    /** The page in the light theme. */
    val Fog = Color(0xFFECEDEF)

    /** The page in the dark theme, and the assistant's sheet. */
    val Coal = Color.Black

    /** Text on [Coal]. */
    val Chalk = Color(0xFFF4F5F6)
}

/** Ink on a light grey page, white surfaces. */
internal val CardoLightColorScheme: ColorScheme = lightColorScheme(
    primary = CardoColors.Thistle,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF1E3F4),
    onPrimaryContainer = Color(0xFF3D0F45),
    inversePrimary = CardoColors.ThistlePale,
    secondary = CardoColors.Graphite,
    onSecondary = Color.White,
    secondaryContainer = CardoColors.Frost,
    onSecondaryContainer = CardoColors.Ink,
    tertiary = CardoColors.Slate,
    onTertiary = Color.White,
    tertiaryContainer = CardoColors.Frost,
    onTertiaryContainer = CardoColors.Ink,
    background = CardoColors.Fog,
    onBackground = CardoColors.Ink,
    surface = CardoColors.Fog,
    onSurface = CardoColors.Ink,
    surfaceVariant = CardoColors.Frost,
    onSurfaceVariant = CardoColors.Slate,
    surfaceTint = CardoColors.Graphite,
    inverseSurface = Color(0xFF1B1D20),
    inverseOnSurface = CardoColors.Chalk,
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF6DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF6E7F8C),
    outlineVariant = Color(0xFFD3D8DE),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFD6DAE0),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF6F7F8),
    surfaceContainer = Color(0xFFE6E8EB),
    surfaceContainerHigh = CardoColors.Frost,
    surfaceContainerHighest = Color(0xFFD6DAE0),
)

/** Chalk on a black page, surfaces a step lighter. */
internal val CardoDarkColorScheme: ColorScheme = darkColorScheme(
    primary = CardoColors.ThistlePale,
    onPrimary = Color(0xFF3D0F45),
    primaryContainer = Color(0xFF55205F),
    onPrimaryContainer = Color(0xFFF6DDFB),
    inversePrimary = CardoColors.ThistlePale,
    secondary = CardoColors.Mist,
    onSecondary = CardoColors.Ink,
    secondaryContainer = Color(0xFF2F343A),
    onSecondaryContainer = CardoColors.Chalk,
    tertiary = CardoColors.Mist,
    onTertiary = CardoColors.Ink,
    tertiaryContainer = Color(0xFF2F343A),
    onTertiaryContainer = CardoColors.Chalk,
    background = CardoColors.Coal,
    onBackground = CardoColors.Chalk,
    surface = CardoColors.Coal,
    onSurface = CardoColors.Chalk,
    surfaceVariant = Color(0xFF2A2D31),
    onSurfaceVariant = Color(0xFFABB4BD),
    surfaceTint = CardoColors.Mist,
    // A notice at the foot of the screen is dark on both pages, so it is never the brightest thing on the black one.
    inverseSurface = Color(0xFF2A2D31),
    inverseOnSurface = CardoColors.Chalk,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF7E8993),
    outlineVariant = Color(0xFF33373C),
    scrim = Color.Black,
    surfaceBright = Color(0xFF33373C),
    surfaceDim = CardoColors.Coal,
    surfaceContainerLowest = CardoColors.Coal,
    surfaceContainerLow = Color(0xFF121315),
    surfaceContainer = Color(0xFF1A1C1F),
    surfaceContainerHigh = Color(0xFF212427),
    surfaceContainerHighest = Color(0xFF2A2D31),
)
