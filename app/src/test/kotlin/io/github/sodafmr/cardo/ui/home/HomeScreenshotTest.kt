package io.github.sodafmr.cardo.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.RecordingHome
import io.github.sodafmr.cardo.testing.record
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Goldens of Home: every listening status on a phone in English (light) and Spanish (dark), the banner, the three
 * badges, the bare wake word, reduced motion, and the layout in landscape, on an open foldable, on a tablet and at
 * 200 % text (top and scrolled to the last tile).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class HomeScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private var state by mutableStateOf(HomeUiState(HomeStatus.LISTENING))

    private val busyEn = HomeUiState(HomeStatus.LISTENING, mode = NetMode.ONLINE_ANSWERS, upcomingReminders = 3, nextAlarm = "Tomorrow, 7:30", runningTimers = 2)
    private val busyEs = busyEn.copy(nextAlarm = "Mañana, 7:30")
    private val quiet = HomeUiState(HomeStatus.LISTENING)

    private fun show(first: HomeUiState, dark: Boolean = false, reduced: Boolean = false) {
        state = first
        rule.themed(dark, reduced) { HomeScreenContent(state, { 0.3f }, RecordingHome(), flowerFrame = FlowerFrame(FlowerState.Listening, 0.35f, 0.3f)) }
    }

    private fun shot(variant: String, first: HomeUiState, dark: Boolean = false, reduced: Boolean = false, scrollTo: String? = null) {
        show(first, dark, reduced)
        rule.mainClock.advanceTimeBy(2_000)
        if (scrollTo != null) rule.onNodeWithTag(scrollTo).performScrollTo()
        rule.record("home", "Home", variant)
    }

    private fun statuses(suffix: String, base: HomeUiState, dark: Boolean) {
        show(base, dark)
        for (status in HomeStatus.entries) {
            state = base.copy(
                status = status,
                listeningMode = when (status) {
                    HomeStatus.OFF -> ListeningMode.OFF
                    HomeStatus.PAUSED_CHARGER -> ListeningMode.CHARGING_ONLY
                    HomeStatus.PAUSED_SCREEN -> ListeningMode.SCREEN_ON_OR_CHARGING
                    else -> ListeningMode.ALWAYS
                },
            )
            rule.record("home", "Home", "${status.name.lowercase()}_$suffix")
        }
    }

    @Test fun statusesEnLight() = statuses("en_light", busyEn, dark = false)

    @Config(qualifiers = Devices.PHONE_ES) @Test fun statusesEsDark() = statuses("es_dark", busyEs, dark = true)

    @Test fun quietEnDark() = shot("quiet_en_dark", quiet, dark = true)

    @Config(qualifiers = Devices.PHONE_ES) @Test fun quietEsLight() = shot("quiet_es_light", quiet)

    @Test fun bannerEnLight() = shot("banner_en_light", busyEn.copy(isDefaultAssistant = false))

    @Config(qualifiers = Devices.PHONE_ES) @Test fun bannerEsDark() = shot("banner_es_dark", busyEs.copy(isDefaultAssistant = false), dark = true)

    @Test fun offlineAppEnLight() = shot("offline_app_en_light", busyEn.copy(modes = setOf(NetMode.OFFLINE), mode = null))

    @Config(qualifiers = Devices.PHONE_ES) @Test fun offlineAppEsDark() = shot("offline_app_es_dark", busyEs.copy(modes = setOf(NetMode.OFFLINE), mode = null), dark = true)

    @Test fun yourAiBareWordEnLight() = shot("your_ai_bare_en_light", busyEn.copy(modes = NetMode.entries.toSet(), mode = NetMode.YOUR_AI, bareWakeWord = true))

    @Test fun reducedMotionOffEnLight() = shot("reduced_off_en_light", quiet.copy(status = HomeStatus.OFF, listeningMode = ListeningMode.OFF), reduced = true)

    @Config(qualifiers = Devices.LANDSCAPE) @Test fun landscapeEnLight() = shot("landscape_en_light", busyEn)

    @Config(qualifiers = Devices.LANDSCAPE_ES) @Test fun landscapeEsDark() = shot("landscape_es_dark", busyEs.copy(isDefaultAssistant = false), dark = true)

    @Config(qualifiers = Devices.FOLDABLE) @Test fun foldableEnDark() = shot("foldable_en_dark", busyEn, dark = true)

    @Config(qualifiers = Devices.FOLDABLE_ES) @Test fun foldableEsLight() = shot("foldable_es_light", busyEs.copy(isDefaultAssistant = false))

    @Config(qualifiers = Devices.TABLET) @Test fun tabletEnLight() = shot("tablet_en_light", busyEn)

    @Config(qualifiers = Devices.TABLET_ES) @Test fun tabletEsDark() = shot("tablet_es_dark", busyEs.copy(isDefaultAssistant = false), dark = true)

    @Config(qualifiers = Devices.PHONE, fontScale = 2f) @Test fun font200En() = shot("font200_en_light", busyEn.copy(isDefaultAssistant = false))

    @Config(qualifiers = Devices.PHONE, fontScale = 2f) @Test fun font200EnBottom() = shot("font200_en_light_bottom", busyEn.copy(isDefaultAssistant = false), scrollTo = HomeTags.TILE_SETTINGS)

    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200Es() = shot("font200_es_dark", busyEs, dark = true)

    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200EsBottom() = shot("font200_es_dark_bottom", busyEs, dark = true, scrollTo = HomeTags.TILE_SETTINGS)
}
