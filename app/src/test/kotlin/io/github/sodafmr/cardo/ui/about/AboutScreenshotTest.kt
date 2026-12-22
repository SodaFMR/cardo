package io.github.sodafmr.cardo.ui.about

import android.content.Context
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Goldens of About and of the licenses list (the real bundled `assets/licenses`) on a 411 × 891 dp phone,
 * EN/ES × light/dark, a licence opened, and font scale 2.0.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class AboutScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun aboutEnLight() = about("en_light")
    @Test fun aboutEnDark() = about("en_dark", dark = true)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun aboutEsLight() = about("es_light")
    @Config(qualifiers = Devices.PHONE_ES) @Test fun aboutEsDark() = about("es_dark", dark = true)
    @Config(qualifiers = Devices.PHONE, fontScale = 2f) @Test fun aboutFont200En() = about("font200_en")
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun aboutFont200EsBottom() = about("font200_es_bottom", dark = true, scrollTo = AboutTags.LICENSES)

    @Test fun licensesEnLight() = licenses("en_light")
    @Test fun licensesEnDark() = licenses("en_dark", dark = true)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun licensesEsLight() = licenses("es_light")
    @Config(qualifiers = Devices.PHONE_ES) @Test fun licensesEsDark() = licenses("es_dark", dark = true)
    @Test fun licensesSoftwareEnLight() = licenses("software_en_light", scrollTo = "Material Icons")
    @Config(qualifiers = Devices.PHONE_ES) @Test fun licensesSoftwareEsDark() = licenses("software_es_dark", dark = true, scrollTo = "Pocket TTS")
    @Test fun licensesOpenEnLight() = licenses("open_en_light", open = setOf("Parakeet TDT-CTC 110M"), scrollTo = "Parakeet TDT-CTC 110M")
    @Config(qualifiers = Devices.PHONE_ES) @Test fun licensesOpenEsDark() = licenses("open_es_dark", dark = true, open = setOf("ONNX Runtime"), scrollTo = "AndroidX and Jetpack Compose")
    @Test fun licensesOfflineAppEnDark() = licenses("offline_app_en_dark", dark = true, online = false)
    @Config(qualifiers = Devices.TABLET_ES) @Test fun licensesTabletEsLight() = licenses("tablet_es_light")
    @Config(qualifiers = Devices.PHONE, fontScale = 2f) @Test fun licensesFont200En() = licenses("font200_en")
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun licensesFont200EsOpen() = licenses("font200_es_open", dark = true, open = setOf("Plus Jakarta Sans"), scrollTo = "Plus Jakarta Sans")

    private fun about(variant: String, dark: Boolean = false, scrollTo: String? = null) {
        rule.setContent {
            CardoTheme(darkTheme = dark) { AboutScreen("0.1.0", onOpenLink = {}, onOpenLicenses = {}, onBack = {}) }
        }
        rule.mainClock.advanceTimeBy(1_000)
        if (scrollTo != null) rule.onNodeWithTag(scrollTo).performScrollTo()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(screenshotPath("about", "About", variant))
    }

    private fun licenses(variant: String, dark: Boolean = false, open: Set<String> = emptySet(), online: Boolean = true, scrollTo: String? = null) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.setContent {
            CardoTheme(darkTheme = dark) {
                LicensesContent(
                    online = online,
                    load = { parseLicenseIndex(context.assets.open(LICENSES_INDEX).bufferedReader().use { it.readText() }) },
                    readText = { context.assets.readLicenseText(it) },
                    onBack = {},
                    initiallyOpen = open,
                )
            }
        }
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        if (scrollTo != null) rule.onNodeWithTag(LicensesTags.LIST).performScrollToNode(hasTestTag(LicensesTags.entry(scrollTo)))
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(screenshotPath("about", "Licenses", variant))
    }
}
