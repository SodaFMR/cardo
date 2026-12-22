package io.github.sodafmr.cardo.creations.ui

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.RecordingHome
import io.github.sodafmr.cardo.testing.record
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.home.HomeScreenContent
import io.github.sodafmr.cardo.ui.home.HomeStatus
import io.github.sodafmr.cardo.ui.home.HomeTags
import io.github.sodafmr.cardo.ui.home.HomeUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Goldens of Home in the app that has creations, whatever its mode: five keys instead of four. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class HomeWithCreationsScreenshotTest {
    @get:Rule
    val rule = createComposeRule()
    private val home = RecordingHome()

    private fun shot(variant: String, dark: Boolean = false, scroll: Boolean = false) {
        val state = HomeUiState(HomeStatus.LISTENING, mode = NetMode.OFFLINE, upcomingReminders = 3, runningTimers = 2, creations = true)
        rule.themed(dark) { HomeScreenContent(state, { 0.3f }, home, flowerFrame = FlowerFrame(FlowerState.Listening, 0.35f, 0.3f)) }
        rule.mainClock.advanceTimeBy(2_000)
        if (scroll) rule.onNodeWithTag(HomeTags.TILE_SETTINGS).performScrollTo()
        rule.record("creations", "HomeWithCreations", variant)
        rule.onNodeWithTag(HomeTags.TILE_CREATIONS).performScrollTo().performClick()
        assertEquals(1, home.calls.size)
    }

    @Test fun enLight() = shot("en_light")
    @Config(qualifiers = Devices.PHONE_ES) @Test fun esDark() = shot("es_dark", dark = true)
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200() = shot("font200_es_light", scroll = true)
    @Config(qualifiers = Devices.LANDSCAPE) @Test fun landscape() = shot("landscape_en_dark", dark = true)
    @Config(qualifiers = Devices.FOLDABLE_ES) @Test fun foldable() = shot("foldable_es_light")
    @Config(qualifiers = Devices.TABLET) @Test fun tablet() = shot("tablet_en_light")
}
