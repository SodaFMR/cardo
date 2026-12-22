package io.github.sodafmr.cardo.testing

import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.ui.components.cardoDialogColor
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import io.github.sodafmr.cardo.ui.theme.Corners
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space
import org.robolectric.Shadows.shadowOf

/**
 * Screenshot naming convention shared by every Roborazzi test in :app.
 *
 * Goldens are committed under `app/src/test/screenshots/<area>/<Subject>_<variant>.png`, where
 * - `area` is the UI package under test (`theme`, `panel`, `flower`, `settings`, ...),
 * - `Subject` is PascalCase, the composable or sheet shown (`DesignSheet`, `ResultCard`),
 * - `variant` is lowercase, underscore-separated (`light`, `dark`, `font200`, `long_text`, `es`).
 *
 * Paths are relative to the `:app` project directory, which is the working directory of unit tests.
 *
 * Record with `./gradlew :app:recordRoborazziOnlineDebug`, verify with `./gradlew :app:verifyRoborazziOnlineDebug`.
 */
fun screenshotPath(area: String, subject: String, variant: String): String =
    "src/test/screenshots/$area/${subject}_$variant.png"

/** The windows every screen is recorded in, as Robolectric qualifiers. */
internal object Devices {
    const val PHONE = "w411dp-h891dp-xhdpi"
    const val PHONE_ES = "es-rES-$PHONE"
    const val LANDSCAPE = "w891dp-h411dp-land-xhdpi"
    const val LANDSCAPE_ES = "es-rES-$LANDSCAPE"

    /** An open foldable: nearly square. */
    const val FOLDABLE = "w673dp-h841dp-xhdpi"
    const val FOLDABLE_ES = "es-rES-$FOLDABLE"
    const val TABLET = "w1280dp-h800dp-land-mdpi"
    const val TABLET_ES = "es-rES-$TABLET"
}

/** Shows [content] in the app's theme. */
internal fun ComposeContentTestRule.themed(dark: Boolean = false, reduced: Boolean = false, content: @Composable () -> Unit) {
    setContent {
        CardoTheme(darkTheme = dark) {
            CompositionLocalProvider(LocalReducedMotion provides reduced) { content() }
        }
    }
}

/** [content] as a bottom sheet holds it, over a dimmed screen. Sheets are recorded this way, without their window. */
@Composable
internal fun SheetFrame(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .clip(RoundedCornerShape(topStart = Corners.Sheet, topEnd = Corners.Sheet))
                .background(cardoDialogColor(MaterialTheme.colorScheme))
                .padding(top = Space.XXL),
        ) { content() }
    }
}

/** Lets every spring settle and records the window, or the dialog when [dialog] is set. */
internal fun ComposeContentTestRule.record(area: String, subject: String, variant: String, dialog: Boolean = false) {
    mainClock.advanceTimeBy(2_000)
    waitForIdle()
    val node: SemanticsNodeInteraction = if (dialog) onNode(isDialog()) else onRoot()
    node.captureRoboImage(screenshotPath(area, subject, variant))
}

/**
 * Moves a screen that never comes to rest (a focused text field blinks for ever, the live bloom never stops) forward
 * by hand, and from then on the clock only moves when the test says so. A tap that was just made is delivered first.
 * After that the looper is run directly, each time followed by frames, so that work posted by one frame is done
 * before the next.
 */
internal fun ComposeTestRule.step() {
    mainClock.autoAdvance = false
    mainClock.advanceTimeByFrame()
    waitForIdle()
    repeat(4) {
        mainClock.advanceTimeBy(300)
        shadowOf(Looper.getMainLooper()).idle()
    }
    mainClock.advanceTimeByFrame()
}

/** Runs the screen until [done]: time moves on, then the looper runs, so state written from a coroutine is seen. */
internal fun ComposeTestRule.runUntil(done: () -> Boolean) {
    repeat(120) {
        if (done()) return
        mainClock.advanceTimeBy(500)
        waitForIdle()
    }
    check(done()) { "still waiting after a minute of screen time" }
}

/** A string of the app in the language of the test's window. */
internal fun text(id: Int, vararg args: Any): String =
    androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(id, *args)
