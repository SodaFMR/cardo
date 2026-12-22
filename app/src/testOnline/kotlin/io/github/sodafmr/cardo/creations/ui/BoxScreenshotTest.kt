package io.github.sodafmr.cardo.creations.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.record
import io.github.sodafmr.cardo.testing.themed
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Goldens of the window of a creation: Cardo's bar, and what there is when the page cannot run. The page itself is recorded on an emulator. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class BoxScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private fun shot(variant: String, name: String, trouble: Trouble?, before: Int? = null, dark: Boolean = false) {
        rule.themed(dark) { BoxScreen(name, true, trouble, before, {}, {}, {}) { Box(it) } }
        rule.record("creations", "CreationWindow", variant)
    }

    @Test fun barEnLight() = shot("bar_en_light", "Cleaning rota", null)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun barEsDark() = shot("bar_es_dark", "Medicinas de la abuela y sus horarios", null, dark = true)
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun barFont200() = shot("bar_font200_es_light", "Turnos de limpieza", null)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun openingEsLight() {
        rule.mainClock.autoAdvance = false
        rule.themed { BoxScreen("Dados", false, null, null, {}, {}, {}) { Box(it) } }
        rule.mainClock.advanceTimeBy(1_500)
        rule.record("creations", "CreationWindow", "opening_es_light")
    }

    @Test fun stuckEnLight() = shot("stuck_en_light", "Cleaning rota", Trouble.STUCK, before = 3)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun stuckEsDark() = shot("stuck_es_dark", "Turnos de limpieza", Trouble.STUCK, before = 3, dark = true)
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun stuckFont200() = shot("stuck_font200_es_light", "Medicinas de la abuela", Trouble.STUCK, before = 3)
    @Config(qualifiers = Devices.LANDSCAPE) @Test fun stuckLandscape() = shot("stuck_landscape_en_dark", "Cleaning rota", Trouble.STUCK, before = 3, dark = true)
    @Test fun stoppedEnDark() = shot("stopped_en_dark", "Dice", Trouble.STOPPED, dark = true)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun stoppedEsLight() = shot("stopped_es_light", "Dados", Trouble.STOPPED)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun goneEsLight() = shot("gone_es_light", "Dados", Trouble.GONE)
    @Config(qualifiers = Devices.TABLET) @Test fun engineTablet() = shot("engine_tablet_en_light", "Dice", Trouble.ENGINE)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun phoneEsDark() = shot("phone_es_dark", "Dados", Trouble.PHONE, dark = true)
}
