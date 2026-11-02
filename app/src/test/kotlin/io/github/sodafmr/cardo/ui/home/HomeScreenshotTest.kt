package io.github.sodafmr.cardo.ui.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Goldens of Home on a 411 × 891 dp phone:
 * - listening (Always), EN/ES × light/dark;
 * - the not-default-assistant banner, EN/ES × light/dark;
 * - paused with a reason, listening off, a non-Always mode, no reminders;
 * - reduced motion (the dormant flower is still told apart from the live one);
 * - Review Focus 2: font scale 2.0, top and scrolled to the last tile, EN and ES.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = HOME_PHONE)
class HomeScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun listeningEnLight() = shot("en_light")
    @Test fun listeningEnDark() = shot("en_dark", dark = true)
    @Config(qualifiers = HOME_ES) @Test fun listeningEsLight() = shot("es_light")
    @Config(qualifiers = HOME_ES) @Test fun listeningEsDark() = shot("es_dark", dark = true)

    @Test fun bannerEnLight() = shot("banner_en_light") { copy(isDefaultAssistant = false) }
    @Test fun bannerEnDark() = shot("banner_en_dark", dark = true) { copy(isDefaultAssistant = false) }
    @Config(qualifiers = HOME_ES) @Test fun bannerEsLight() = shot("banner_es_light") { copy(isDefaultAssistant = false) }
    @Config(qualifiers = HOME_ES) @Test fun bannerEsDark() = shot("banner_es_dark", dark = true) { copy(isDefaultAssistant = false) }

    @Test fun pausedEnLight() = shot("paused_en_light") { copy(pausedReason = "During a call. Back on its own afterwards.") }
    @Config(qualifiers = HOME_ES) @Test fun pausedEsDark() =
        shot("paused_es_dark", dark = true) { copy(pausedReason = "Durante una llamada. Volverá a escuchar al colgar.") }
    @Test fun offEnDark() = shot("off_en_dark", dark = true) { copy(listening = false, listeningMode = ListeningMode.OFF, upcomingReminders = 0) }
    @Config(qualifiers = HOME_ES) @Test fun offEsLight() = shot("off_es_light") { copy(listening = false, listeningMode = ListeningMode.OFF) }
    @Test fun chargingOnlyEnLight() = shot("charging_only_en_light") { copy(listeningMode = ListeningMode.CHARGING_ONLY, upcomingReminders = 1) }
    @Config(qualifiers = HOME_ES) @Test fun screenOnEsLight() =
        shot("screen_on_es_light") { copy(listeningMode = ListeningMode.SCREEN_ON_OR_CHARGING, upcomingReminders = 0) }

    @Test fun reducedMotionOffEnLight() = shot("reduced_off_en_light", reduced = true) { copy(listening = false) }

    // --- Review Focus 2: font scale 2.0 ---------------------------------------------------------------

    @Config(qualifiers = HOME_PHONE, fontScale = 2f) @Test fun font200En() = shot("font200_en") { copy(isDefaultAssistant = false) }
    @Config(qualifiers = HOME_PHONE, fontScale = 2f) @Test fun font200EnBottom() =
        shot("font200_en_bottom", scrollTo = HomeTags.TILE_SETTINGS) { copy(isDefaultAssistant = false) }
    @Config(qualifiers = HOME_ES, fontScale = 2f) @Test fun font200Es() = shot("font200_es", dark = true) { copy(isDefaultAssistant = false) }
    @Config(qualifiers = HOME_ES, fontScale = 2f) @Test fun font200EsBottom() =
        shot("font200_es_bottom", dark = true, scrollTo = HomeTags.TILE_SETTINGS) { copy(isDefaultAssistant = false) }

    private fun shot(
        variant: String,
        dark: Boolean = false,
        reduced: Boolean = false,
        scrollTo: String? = null,
        edit: HomeUiState.() -> HomeUiState = { this },
    ) {
        val state = ListeningHome.edit()
        rule.setContent {
            CardoTheme(darkTheme = dark) {
                CompositionLocalProvider(LocalReducedMotion provides reduced) {
                    HomeScreenContent(
                        state, level = { 0.3f }, onToggleListening = {}, onOpenReminders = {}, onOpenNotes = {},
                        onOpenSettings = {}, onOpenPrivacy = {}, onFixAssistant = {}, flowerFrame = HomeFlowerFrame,
                    )
                }
            }
        }
        // Long enough for every spring to settle, short of the first carousel advance.
        rule.mainClock.advanceTimeBy(2_000)
        if (scrollTo != null) rule.onNodeWithTag(scrollTo).performScrollTo()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(screenshotPath("home", "Home", variant))
    }
}
