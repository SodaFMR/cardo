package io.github.sodafmr.cardo.ai

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.MainActivity
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.actions.AppScreens
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.runUntil
import io.github.sodafmr.cardo.testing.step
import io.github.sodafmr.cardo.testing.text
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep
import io.github.sodafmr.cardo.ui.onboarding.OnboardingTags
import io.github.sodafmr.cardo.ui.settings.SettingsPage
import io.github.sodafmr.cardo.ui.settings.SettingsTags
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The ways to the account screen, and that choosing the mode without an account does not switch it on. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class WayToYourAiTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val app: CardoApp get() = ApplicationProvider.getApplicationContext()

    private fun open(prefs: CardoPrefs, page: String? = null) {
        runBlocking { app.settings.update { prefs } }
        val limit = System.currentTimeMillis() + 10_000
        while (app.prefs.value != prefs) {
            check(System.currentTimeMillis() < limit) { "the settings were not read" }
            Thread.sleep(10)
        }
        rule.mainClock.autoAdvance = false
        val request = if (page == null) android.content.Intent(app, MainActivity::class.java) else AppScreens.intent(app, AppScreens.SHOW_SETTINGS).putExtra(AppScreens.EXTRA_PAGE, page)
        ActivityScenario.launch<MainActivity>(request)
        rule.step()
    }

    private fun shows(tag: String) = rule.runUntil { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun theButtonOfThePanelOpensTheAccount() {
        open(CardoPrefs(onboardingDone = true), CardoAi.screen(app).getStringExtra(AppScreens.EXTRA_PAGE))
        shows(YourAiTags.PLAN)
    }

    @Test
    fun choosingTheModeInTheSettingsAsksForAnAccountFirst() {
        open(CardoPrefs(onboardingDone = true), SettingsPage.MODE.name)
        val mode = OnboardingTags.mode(NetMode.YOUR_AI)
        shows(mode)
        rule.onNodeWithTag(mode).performScrollTo().performClick()
        shows(YourAiTags.PLAN)
        assertNotEquals(NetMode.YOUR_AI, app.choices.mode)
    }

    @Test
    fun choosingTheModeDuringTheSetupDoesTheSameAndBackLeadsToTheSetup() {
        open(CardoPrefs(onboardingStep = OnboardingStep.MODE.name))
        val mode = OnboardingTags.mode(NetMode.YOUR_AI)
        shows(mode)
        rule.onNodeWithTag(mode).performScrollTo().performClick()
        shows(YourAiTags.PLAN)
        assertNotEquals(NetMode.YOUR_AI, app.choices.mode)
        rule.onNodeWithContentDescription(text(R.string.nav_back)).performClick()
        shows(mode)
    }
}
