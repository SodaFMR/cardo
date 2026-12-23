package io.github.sodafmr.cardo.ui.privacy

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.record
import io.github.sodafmr.cardo.testing.themed
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Goldens of the privacy screen: what stays on the phone, what each mode sends (with each mode chosen, with none
 * chosen, and in the app without internet permission) and the permissions, in English and Spanish, light and dark,
 * on a phone, on a tablet and at 200 % text.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class PrivacyScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private val online = setOf(NetMode.OFFLINE, NetMode.ONLINE_ANSWERS)
    private val offlineApp = setOf(NetMode.OFFLINE)
    private val sends = PrivacyTags.mode(NetMode.ONLINE_ANSWERS)
    private val permissions = PrivacyTags.permission(CardoPermission.CALL_LOG)

    private fun shot(
        variant: String,
        modes: Set<NetMode> = online,
        mode: NetMode? = NetMode.ONLINE_ANSWERS,
        dark: Boolean = false,
        status: Map<CardoPermission, Boolean> = ScreenSamples.someMissing,
        scrollTo: String? = null,
        googleVoice: Boolean = false,
    ) {
        rule.themed(dark) { PrivacyScreen(modes, mode, googleVoice, status, {}, {}, {}) }
        rule.mainClock.advanceTimeBy(1_000)
        if (scrollTo != null) rule.onNodeWithTag(scrollTo).performScrollTo()
        rule.record("privacy", "Privacy", variant)
    }

    @Test fun topEnLight() = shot("top_en_light")
    @Config(qualifiers = Devices.PHONE_ES) @Test fun topEsDark() = shot("top_es_dark", dark = true, googleVoice = true)
    @Test fun sendsEnLight() = shot("sends_en_light", scrollTo = sends)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun sendsEsDark() = shot("sends_es_dark", dark = true, scrollTo = sends)
    @Test fun undecidedEnDark() = shot("undecided_en_dark", mode = null, dark = true, scrollTo = PrivacyTags.mode(NetMode.OFFLINE))
    @Config(qualifiers = Devices.PHONE_ES) @Test fun offlineModeEsLight() = shot("offline_mode_es_light", mode = NetMode.OFFLINE, scrollTo = PrivacyTags.mode(NetMode.OFFLINE))
    @Test fun yourAiEnLight() = shot("your_ai_en_light", modes = NetMode.entries.toSet(), mode = NetMode.YOUR_AI, scrollTo = PrivacyTags.mode(NetMode.YOUR_AI))
    @Test fun offlineAppEnLight() = shot("offline_app_en_light", modes = offlineApp, mode = null)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun offlineAppEsDark() = shot("offline_app_es_dark", modes = offlineApp, mode = null, dark = true)
    @Test fun permissionsEnLight() = shot("permissions_en_light", scrollTo = permissions)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun permissionsEsDark() = shot("permissions_es_dark", dark = true, scrollTo = permissions)
    @Test fun allGrantedEnDark() = shot("all_granted_en_dark", dark = true, status = ScreenSamples.permissions(), scrollTo = PrivacyTags.permission(CardoPermission.SMS))
    @Config(qualifiers = Devices.TABLET) @Test fun tabletEnLight() = shot("tablet_en_light", scrollTo = sends)
    @Config(qualifiers = Devices.FOLDABLE_ES) @Test fun foldableEsDark() = shot("foldable_es_dark", dark = true)
    @Config(qualifiers = Devices.PHONE, fontScale = 2f) @Test fun font200EnLight() = shot("font200_en_light", scrollTo = sends)
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200EsDark() = shot("font200_es_dark", dark = true, scrollTo = permissions)
}
