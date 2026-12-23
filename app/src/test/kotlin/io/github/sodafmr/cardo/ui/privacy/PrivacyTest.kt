package io.github.sodafmr.cardo.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.text
import io.github.sodafmr.cardo.testing.themed
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class PrivacyTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private val online = setOf(NetMode.OFFLINE, NetMode.ONLINE_ANSWERS)
    private val listed = CardoPermission.entries - CardoPermission.ONLINE

    private fun show(modes: Set<NetMode> = online, mode: NetMode? = NetMode.ONLINE_ANSWERS, status: Map<CardoPermission, Boolean> = ScreenSamples.someMissing, googleVoice: Boolean = false) {
        rule.themed { PrivacyScreen(modes, mode, googleVoice, status, { calls += "grant:$it" }, { calls += "mode" }, { calls += "back" }) }
        rule.waitForIdle()
    }

    private fun within(tag: String, id: Int) = rule.onNode(hasText(text(id)) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)

    @Test
    fun itSaysWhatStaysOnThePhone() {
        show()
        for (fact in listOf(R.string.privacy_local_voice, R.string.privacy_local_voiceprint, R.string.privacy_local_history)) within(PrivacyTags.LOCAL, fact).assertExists()
    }

    @Test
    fun itSaysWhenAnAppOfGoogleReceivesTheAnswers() {
        show(googleVoice = true)
        within(PrivacyTags.LOCAL, R.string.privacy_google_voice).assertExists()
    }

    @Test
    fun anAppWithoutInternetPermissionSaysSoAndListsNoModes() {
        show(modes = setOf(NetMode.OFFLINE), mode = null)
        rule.onNodeWithText(text(R.string.badge_no_internet)).assertIsDisplayed()
        within(PrivacyTags.NO_INTERNET, R.string.privacy_sends_none_app).assertExists()
        for (mode in NetMode.entries) rule.onNodeWithTag(PrivacyTags.mode(mode)).assertDoesNotExist()
        rule.onNodeWithTag(PrivacyTags.CHANGE_MODE).assertDoesNotExist()
    }

    @Test
    fun eachModeSaysWhatItSendsAndToWhom() {
        show()
        val onlineTag = PrivacyTags.mode(NetMode.ONLINE_ANSWERS)
        within(onlineTag, R.string.privacy_online_weather).assert(hasText("Open-Meteo", substring = true))
        within(onlineTag, R.string.privacy_online_facts).assert(hasText("Wikipedia", substring = true)).assert(hasText("Wikidata", substring = true))
        within(onlineTag, R.string.privacy_online_rates).assert(hasText("European Central Bank", substring = true))
        within(onlineTag, R.string.privacy_online_address).assertExists()
        within(onlineTag, R.string.privacy_online_never).assertExists()
        within(PrivacyTags.mode(NetMode.OFFLINE), R.string.privacy_offline_search).assertExists()
        rule.onNodeWithTag(PrivacyTags.mode(NetMode.YOUR_AI)).assertDoesNotExist()
    }

    @Test
    fun anAppThatOffersYourAiSaysWhatGoesToIt() {
        show(modes = NetMode.entries.toSet(), mode = NetMode.YOUR_AI)
        within(PrivacyTags.mode(NetMode.YOUR_AI), R.string.privacy_your_ai).assertExists()
        within(PrivacyTags.mode(NetMode.YOUR_AI), R.string.privacy_sends_chosen).assertExists()
    }

    @Test
    fun theModeInUseIsMarkedAndOnlyThatOne() {
        show(mode = NetMode.OFFLINE)
        within(PrivacyTags.mode(NetMode.OFFLINE), R.string.privacy_sends_chosen).assertExists()
        within(PrivacyTags.mode(NetMode.ONLINE_ANSWERS), R.string.privacy_sends_chosen).assertDoesNotExist()
        rule.onNodeWithTag(PrivacyTags.UNDECIDED).assertDoesNotExist()
    }

    @Test
    fun untilAModeIsChosenItSaysThatNothingLeaves() {
        show(mode = null)
        rule.onNodeWithTag(PrivacyTags.UNDECIDED).assertExists()
        for (mode in online) within(PrivacyTags.mode(mode), R.string.privacy_sends_chosen).assertDoesNotExist()
        // The badge and the name of the Offline mode.
        rule.onAllNodesWithText(text(R.string.badge_offline)).assertCountEquals(2)
    }

    @Test
    fun theModeIsChangedInSettings() {
        show()
        rule.onNodeWithTag(PrivacyTags.CHANGE_MODE).performScrollTo().performClick()
        assertEquals(listOf("mode"), calls)
    }

    @Test
    fun everyPermissionIsListedWithItsReasonAndItsLiveStatus() {
        show()
        val missing = ScreenSamples.someMissing.filterValues { !it }.keys
        val granted = text(R.string.privacy_granted)
        val notGranted = text(R.string.privacy_not_granted)
        for (permission in listed) {
            val tile = rule.onNodeWithTag(PrivacyTags.permission(permission)).performScrollTo().assertIsDisplayed()
            if (permission in missing) {
                tile.assert(hasText(notGranted, substring = true))
            } else {
                tile.assert(SemanticsMatcher("says $granted") { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == granted } })
            }
        }
        rule.onNodeWithTag(PrivacyTags.permission(CardoPermission.MICROPHONE)).assert(hasText(text(R.string.permission_microphone_why), substring = true))
        // The decision about the internet is a mode, not a permission of the phone.
        rule.onNodeWithTag(PrivacyTags.permission(CardoPermission.ONLINE)).assertDoesNotExist()
    }

    @Test
    fun aMissingEntryCountsAsNotGranted() {
        show(status = emptyMap())
        rule.onNodeWithTag(PrivacyTags.permission(CardoPermission.MICROPHONE)).performScrollTo().assert(hasText(text(R.string.privacy_not_granted), substring = true))
    }

    @Test
    fun tappingAPermissionThatIsNotGrantedAsksForIt() {
        show()
        val allow = text(R.string.privacy_grant_action)
        rule.onNodeWithTag(PrivacyTags.permission(CardoPermission.NOTIFICATION_ACCESS)).performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher("click label $allow") { it.config.getOrNull(SemanticsActions.OnClick)?.label == allow })
            .performClick()
        assertEquals(listOf("grant:NOTIFICATION_ACCESS"), calls)
    }

    @Test
    fun aGrantedPermissionIsNotAButton() {
        show(status = ScreenSamples.permissions())
        for (permission in listed) rule.onNodeWithTag(PrivacyTags.permission(permission)).performScrollTo().assertHasNoClickAction()
    }

    @Test
    fun backGoesBack() {
        show()
        rule.onNodeWithContentDescription(text(R.string.nav_back)).performClick()
        assertEquals(listOf("back"), calls)
    }

    @Test
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f)
    fun everythingIsReachableInSpanishWithLargeText() {
        show()
        within(PrivacyTags.mode(NetMode.ONLINE_ANSWERS), R.string.privacy_online_never).performScrollTo().assertIsDisplayed()
        for (permission in listed) rule.onNodeWithTag(PrivacyTags.permission(permission)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(PrivacyTags.permission(CardoPermission.EXACT_ALARMS)).performClick()
        assertEquals(listOf("grant:EXACT_ALARMS"), calls)
    }
}
