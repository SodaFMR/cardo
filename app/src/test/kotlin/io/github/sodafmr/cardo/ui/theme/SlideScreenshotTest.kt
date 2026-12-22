package io.github.sodafmr.cardo.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.components.CardoSwitch
import io.github.sodafmr.cardo.ui.components.Segmented
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** On its way the capsule covers the place it leaves and the one it goes to; when it arrives it has its shape again. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class SlideScreenshotTest {
    @get:Rule val rule = createComposeRule()
    private var chosen by mutableIntStateOf(0)

    @Test
    fun light() = halfway(dark = false)

    @Test
    fun dark() = halfway(dark = true)

    private fun halfway(dark: Boolean) {
        rule.mainClock.autoAdvance = false
        rule.themed(dark) {
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(24.dp),
                Arrangement.spacedBy(16.dp),
                Alignment.CenterHorizontally,
            ) {
                Segmented(listOf(0 to "Low", 1 to "Normal", 2 to "High"), chosen, {})
                CardoSwitch(chosen > 0, {})
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.runOnIdle { chosen = 2 }
        rule.waitForIdle()
        rule.mainClock.advanceTimeByFrame()
        if (System.getenv("SLIDE_FRAMES") != null) return frames(dark)
        rule.mainClock.advanceTimeBy(140)
        rule.onRoot().captureRoboImage(screenshotPath("theme", "Slide", if (dark) "dark" else "light"))
    }

    private fun frames(dark: Boolean) = repeat(34) {
        rule.onRoot().captureRoboImage("${System.getenv("SLIDE_FRAMES")}/$dark-%02d.png".format(it))
        rule.mainClock.advanceTimeByFrame()
    }
}
