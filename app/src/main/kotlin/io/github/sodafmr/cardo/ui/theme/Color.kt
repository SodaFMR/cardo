package io.github.sodafmr.cardo.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** The six Cardo brand tokens, all taken from the bloom. Everything else in the theme is derived from these. */
object CardoColors {
    val ThistleViolet = Color(0xFF7B4BD1)
    val BloomMagenta = Color(0xFFC24BC9)
    val Lilac = Color(0xFFB9A2F0)
    val PetalRose = Color(0xFFE0689F)
    val Night = Color(0xFF0E0B14)
    val PetalWhite = Color(0xFFF6F2FB)
}

/**
 * Light scheme: surfaces sit on Petal White with a faint lilac cast, text is Night.
 *
 * - primary Thistle Violet with white content (5.6:1)
 * - secondary Bloom Magenta with Night content (4.8:1; white would only reach 4.1:1)
 * - tertiary a deep Petal Rose with white content (6.3:1)
 */
internal val CardoLightColorScheme: ColorScheme = lightColorScheme(
    primary = CardoColors.ThistleViolet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9DDFF),
    onPrimaryContainer = Color(0xFF25005A),
    inversePrimary = CardoColors.Lilac,
    secondary = CardoColors.BloomMagenta,
    onSecondary = CardoColors.Night,
    secondaryContainer = Color(0xFFFADBFC),
    onSecondaryContainer = Color(0xFF3B0040),
    tertiary = Color(0xFFA5336B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD8E6),
    onTertiaryContainer = Color(0xFF3E0421),
    background = CardoColors.PetalWhite,
    onBackground = CardoColors.Night,
    surface = CardoColors.PetalWhite,
    onSurface = CardoColors.Night,
    surfaceVariant = Color(0xFFE7E0F0),
    onSurfaceVariant = Color(0xFF4A4458),
    surfaceTint = CardoColors.ThistleViolet,
    inverseSurface = Color(0xFF2B2635),
    inverseOnSurface = CardoColors.PetalWhite,
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF7A7389),
    outlineVariant = Color(0xFFCBC3D8),
    scrim = Color.Black,
    surfaceBright = Color(0xFFFBF8FF),
    surfaceDim = Color(0xFFDDD6E7),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0EBF8),
    surfaceContainer = Color(0xFFEAE4F4),
    surfaceContainerHigh = Color(0xFFE3DCEF),
    surfaceContainerHighest = Color(0xFFDCD5EA),
)

/**
 * Dark scheme: surfaces sit just above Night, text is Petal White.
 *
 * - primary Lilac with a deep violet on-colour
 * - secondary a lightened Bloom Magenta (the raw token is too dark for text on Night)
 * - tertiary a pale Petal Rose with a deep rose on-colour
 */
internal val CardoDarkColorScheme: ColorScheme = darkColorScheme(
    primary = CardoColors.Lilac,
    onPrimary = Color(0xFF2A0F5E),
    primaryContainer = Color(0xFF5A34AC),
    onPrimaryContainer = Color(0xFFEADDFF),
    inversePrimary = CardoColors.ThistleViolet,
    secondary = Color(0xFFE39AE8),
    onSecondary = Color(0xFF3B0040),
    secondaryContainer = Color(0xFF7A2C80),
    onSecondaryContainer = Color(0xFFFADBFC),
    tertiary = Color(0xFFFFB0CF),
    onTertiary = Color(0xFF541035),
    tertiaryContainer = Color(0xFF6E2A4B),
    onTertiaryContainer = Color(0xFFFFD8E6),
    background = CardoColors.Night,
    onBackground = CardoColors.PetalWhite,
    surface = Color(0xFF131019),
    onSurface = CardoColors.PetalWhite,
    surfaceVariant = Color(0xFF302A3A),
    onSurfaceVariant = Color(0xFFCBC3D8),
    surfaceTint = CardoColors.Lilac,
    inverseSurface = CardoColors.PetalWhite,
    inverseOnSurface = Color(0xFF2B2635),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF958DA5),
    outlineVariant = Color(0xFF4A4458),
    scrim = Color.Black,
    surfaceBright = Color(0xFF3A3445),
    surfaceDim = CardoColors.Night,
    surfaceContainerLowest = Color(0xFF0A0810),
    surfaceContainerLow = Color(0xFF18141F),
    surfaceContainer = Color(0xFF1D1925),
    surfaceContainerHigh = Color(0xFF27222F),
    surfaceContainerHighest = Color(0xFF322C3B),
)
