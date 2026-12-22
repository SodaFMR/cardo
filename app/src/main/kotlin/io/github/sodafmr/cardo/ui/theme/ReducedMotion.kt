package io.github.sodafmr.cardo.ui.theme

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/** True when the user asked the system to reduce motion; screens fall back to crossfades and a static flower. */
val LocalReducedMotion: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

/**
 * Reduced motion is on when the system animation scale is 0.
 *
 * Settings > Accessibility > "Remove animations" (Color and motion) writes 0 to `animator_duration_scale`,
 * `transition_animation_scale` and `window_animation_scale` together, and the same three keys are what Developer
 * options edit one by one. There is no dedicated public
 * accessibility API for it (`AccessibilityManager` only exposes timeouts and services), so the supported check is the
 * global animation scales. We read the animator and transition scales: either at 0 means the user does not want
 * motion. A missing key defaults to 1f (animations on).
 */
fun Context.isReducedMotion(): Boolean {
    val resolver = contentResolver
    return Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f ||
        Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f
}

/** Reads [isReducedMotion] and keeps it live while the composition is active (the user can flip it mid-session). */
@Composable
internal fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    var reduced by remember(context) { mutableStateOf(context.isReducedMotion()) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                reduced = context.isReducedMotion()
            }
        }
        val resolver = context.contentResolver
        listOf(Settings.Global.ANIMATOR_DURATION_SCALE, Settings.Global.TRANSITION_ANIMATION_SCALE).forEach {
            resolver.registerContentObserver(Settings.Global.getUriFor(it), false, observer)
        }
        reduced = context.isReducedMotion()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return reduced
}
