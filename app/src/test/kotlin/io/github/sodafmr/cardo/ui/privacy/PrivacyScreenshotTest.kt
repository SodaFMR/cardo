package io.github.sodafmr.cardo.ui.privacy

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.ui.home.HOME_ES
import io.github.sodafmr.cardo.ui.home.HOME_PHONE
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Goldens of the privacy screen on a 411 × 891 dp phone: the promise at the top and the permission list
 * (some granted, some not) scrolled to, EN/ES × light/dark, and font scale 2.0.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = HOME_PHONE)
class PrivacyScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun topEnLight() = shot("top_en_light")
    @Test fun topEnDark() = shot("top_en_dark", dark = true)
    @Config(qualifiers = HOME_ES) @Test fun topEsLight() = shot("top_es_light")
    @Config(qualifiers = HOME_ES) @Test fun topEsDark() = shot("top_es_dark", dark = true)

    @Test fun permissionsEnLight() = shot("permissions_en_light", scrollTo = CardoPermission.CALL_LOG)
    @Test fun permissionsEnDark() = shot("permissions_en_dark", dark = true, scrollTo = CardoPermission.CALL_LOG)
    @Config(qualifiers = HOME_ES) @Test fun permissionsEsLight() = shot("permissions_es_light", scrollTo = CardoPermission.CALL_LOG)
    @Config(qualifiers = HOME_ES) @Test fun permissionsEsDark() = shot("permissions_es_dark", dark = true, scrollTo = CardoPermission.CALL_LOG)

    @Test fun bottomEnLight() = shot("bottom_en_light", scrollTo = CardoPermission.EXACT_ALARMS)
    @Test fun allGrantedEnDark() = shot("all_granted_en_dark", dark = true, status = ScreenSamples.permissions(), scrollTo = CardoPermission.SMS)

    @Config(qualifiers = HOME_PHONE, fontScale = 2f) @Test fun font200TopEn() = shot("font200_top_en")
    @Config(qualifiers = HOME_ES, fontScale = 2f) @Test fun font200PermissionsEs() = shot("font200_permissions_es", dark = true, scrollTo = CardoPermission.CALL_LOG)

    private fun shot(
        variant: String,
        dark: Boolean = false,
        status: Map<CardoPermission, Boolean> = ScreenSamples.someMissing,
        scrollTo: CardoPermission? = null,
    ) {
        rule.setContent {
            CardoTheme(darkTheme = dark) { PrivacyScreen(status, onGrant = {}, onBack = {}) }
        }
        rule.mainClock.advanceTimeBy(1_000)
        if (scrollTo != null) rule.onNodeWithTag(PrivacyTags.permission(scrollTo)).performScrollTo()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(screenshotPath("privacy", "Privacy", variant))
    }
}
