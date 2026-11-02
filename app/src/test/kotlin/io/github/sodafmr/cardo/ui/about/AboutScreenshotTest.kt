package io.github.sodafmr.cardo.ui.about

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.ui.home.HOME_ES
import io.github.sodafmr.cardo.ui.home.HOME_PHONE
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
@Config(qualifiers = HOME_PHONE)
class AboutScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun aboutEnLight() = about("about_en_light")
    @Test fun aboutEnDark() = about("about_en_dark", dark = true)
    @Config(qualifiers = HOME_ES) @Test fun aboutEsLight() = about("about_es_light")
    @Config(qualifiers = HOME_ES) @Test fun aboutEsDark() = about("about_es_dark", dark = true)
    @Config(qualifiers = HOME_PHONE, fontScale = 2f) @Test fun aboutFont200En() = about("about_font200_en")
    @Config(qualifiers = HOME_ES, fontScale = 2f) @Test fun aboutFont200EsBottom() = about("about_font200_es_bottom", dark = true, scrollTo = AboutTags.LICENSES)

    @Test fun licensesEnLight() = licenses("licenses_en_light")
    @Test fun licensesEnDark() = licenses("licenses_en_dark", dark = true)
    @Config(qualifiers = HOME_ES) @Test fun licensesEsLight() = licenses("licenses_es_light")
    @Config(qualifiers = HOME_ES) @Test fun licensesEsDark() = licenses("licenses_es_dark", dark = true)
    @Test fun licensesOpenEnLight() = licenses("licenses_open_en_light", open = setOf("sherpa-onnx"))
    @Config(qualifiers = HOME_ES) @Test fun licensesOpenEsDark() = licenses("licenses_open_es_dark", dark = true, open = setOf("ONNX Runtime"))
    @Config(qualifiers = HOME_PHONE, fontScale = 2f) @Test fun licensesFont200En() = licenses("licenses_font200_en", open = setOf("Figtree"))

    private fun about(variant: String, dark: Boolean = false, scrollTo: String? = null) {
        rule.setContent {
            CardoTheme(darkTheme = dark) { AboutScreen("0.1.0", onOpenLink = {}, onOpenLicenses = {}, onBack = {}) }
        }
        rule.mainClock.advanceTimeBy(1_000)
        if (scrollTo != null) rule.onNodeWithTag(scrollTo).performScrollTo()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(screenshotPath("about", "About", variant))
    }

    private fun licenses(variant: String, dark: Boolean = false, open: Set<String> = emptySet()) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.setContent {
            CardoTheme(darkTheme = dark) {
                LicensesContent(
                    load = { parseLicenseIndex(context.assets.open(LICENSES_INDEX).bufferedReader().use { it.readText() }) },
                    readText = { context.assets.readLicenseText(it) },
                    onBack = {},
                    initiallyOpen = open,
                )
            }
        }
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(screenshotPath("about", "Licenses", variant))
    }
}
