package io.github.sodafmr.cardo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/** App theme: follows the system light/dark setting. Provides [LocalReducedMotion] from the system animation scale. */
@Composable
fun CardoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalReducedMotion provides rememberReducedMotion()) {
        MaterialTheme(
            colorScheme = if (darkTheme) CardoDarkColorScheme else CardoLightColorScheme,
            typography = CardoTypography,
            shapes = CardoShapes,
            content = content,
        )
    }
}

/** The assistant panel overlay: always dark, whatever the system theme is. */
@Composable
fun PanelTheme(content: @Composable () -> Unit) {
    CardoTheme(darkTheme = true, content = content)
}
