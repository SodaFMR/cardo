package io.github.sodafmr.cardo.ui.flower

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.PanelTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Golden frames of the flower. Every [FlowerState] is pinned at progress 0.5 and 1.0 through [FlowerFrame] on a
 * Night background in a 240 dp box; two framings show how the panel and the home hero place it.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class FlowerScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun hidden() = states(FlowerState.Hidden)
    @Test fun appear() = states(FlowerState.Appear)
    @Test fun listening() = states(FlowerState.Listening)
    @Test fun thinking() = states(FlowerState.Thinking)
    @Test fun speaking() = states(FlowerState.Speaking)
    @Test fun success() = states(FlowerState.Success)
    @Test fun error() = states(FlowerState.Error)
    @Test fun dismiss() = states(FlowerState.Dismiss)

    /**
     * Reduced motion: each state still reads through a static tint. Listening is the natural crown, Thinking cool
     * periwinkle, Speaking warm rose with the strongest glow, Success brighter, Error greyed with its glow nearly out.
     */
    @Test
    fun reducedMotionTints() {
        val states = listOf(
            FlowerState.Listening, FlowerState.Thinking, FlowerState.Speaking, FlowerState.Success, FlowerState.Error,
        )
        var current by mutableStateOf(FlowerState.Listening)
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) { FlowerBox(FlowerFrame(current, 0.5f, 0.6f)) }
        }
        states.forEach { state ->
            current = state
            rule.waitForIdle()
            rule.onNodeWithTag(TAG).captureRoboImage(screenshotPath("flower", "CardoFlower", "reduced_" + state.name.lowercase()))
        }
    }

    /** The panel framing: a phone-width dark scrim with the flower growing out of the bottom edge. */
    @Test
    fun panelBottomEdge() {
        rule.setContent {
            PanelTheme {
                Box(
                    Modifier
                        .testTag(TAG)
                        .size(411.dp, 520.dp)
                        .background(AppBehind)
                        .background(Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color.Transparent, 1f to CardoColors.Night.copy(alpha = 0.92f))),
                ) {
                    Text(
                        "Set a timer for ten minutes",
                        style = MaterialTheme.typography.headlineMedium,
                        color = CardoColors.PetalWhite,
                        modifier = Modifier.align(Alignment.TopStart).padding(24.dp),
                    )
                    CardoFlower(
                        state = FlowerState.Listening,
                        level = { 0.4f },
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(220.dp),
                        frameOverride = FlowerFrame(FlowerState.Listening, progress = 0.3f, level = 0.4f),
                    )
                }
            }
        }
        rule.onNodeWithTag(TAG).captureRoboImage(screenshotPath("flower", "CardoFlower", "panel_bottom_edge"))
    }

    /** The home hero: the resting bloom fully visible in its own box, above the status line. */
    @Test
    fun homeHero() = hero(dark = true, variant = "home_hero")

    /** App screens follow the system theme, so the hero must also hold up on Petal White. */
    @Test
    fun homeHeroLight() = hero(dark = false, variant = "home_hero_light")

    private fun hero(dark: Boolean, variant: String) {
        rule.setContent {
            CardoTheme(darkTheme = dark) {
                Column(
                    Modifier.testTag(TAG).size(411.dp, 420.dp).background(MaterialTheme.colorScheme.background),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(24.dp))
                    CardoFlower(
                        state = FlowerState.Success,
                        level = { 0f },
                        modifier = Modifier.size(280.dp),
                        frameOverride = FlowerFrame(FlowerState.Success, progress = 1f, level = 0f),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("Listening for “Cardo”", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
        rule.onNodeWithTag(TAG).captureRoboImage(screenshotPath("flower", "CardoFlower", variant))
    }

    private fun states(state: FlowerState) {
        var progress by mutableFloatStateOf(0.5f)
        rule.setContent { FlowerBox(FlowerFrame(state, progress, level = 0.6f)) }
        listOf(0.5f, 1f).forEach { p ->
            progress = p
            rule.waitForIdle()
            val variant = state.name.lowercase() + "_" + if (p == 1f) "100" else "050"
            rule.onNodeWithTag(TAG).captureRoboImage(screenshotPath("flower", "CardoFlower", variant))
        }
    }

    @Composable
    private fun FlowerBox(frame: FlowerFrame) {
        Box(Modifier.testTag(TAG).size(240.dp).background(CardoColors.Night)) {
            CardoFlower(state = frame.state, level = { frame.level }, modifier = Modifier.fillMaxSize(), frameOverride = frame)
        }
    }

    private companion object {
        const val TAG = "flower"

        /** Stand-in for whatever app is under the panel: a muted dark-slate screen. */
        val AppBehind = Color(0xFF3A3F4B)
    }
}
