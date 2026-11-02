package io.github.sodafmr.cardo.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.ui.home.HOME_ES
import io.github.sodafmr.cardo.ui.home.HOME_PHONE
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = HOME_PHONE)
class PrivacyTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()

    private fun show(status: Map<CardoPermission, Boolean> = ScreenSamples.someMissing) {
        rule.setContent {
            CardoTheme(darkTheme = false) {
                PrivacyScreen(status, onGrant = { calls += "grant:$it" }, onBack = { calls += "back" })
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun thePromiseIsStatedInPlainWords() {
        show()
        rule.onNodeWithText("Your voice stays here").assertIsDisplayed()
        rule.onNodeWithText("No internet permission").assertIsDisplayed()
        rule.onNodeWithText("Cardo has no internet permission. Android itself would block it from sending anything off this phone.", substring = false).assertIsDisplayed()
        rule.onNodeWithText("Hearing, understanding and answering all happen on this phone.").assertIsDisplayed()
        rule.onNodeWithText("Audio is never saved, and history is off unless you turn it on.").assertIsDisplayed()
    }

    @Test
    fun everyPermissionIsListedWithItsReasonAndItsLiveStatus() {
        show()
        val missing = setOf(CardoPermission.CALL_LOG, CardoPermission.NOTIFICATION_ACCESS, CardoPermission.DND_ACCESS, CardoPermission.WRITE_SETTINGS, CardoPermission.EXACT_ALARMS)
        CardoPermission.entries.forEach { permission ->
            val tile = rule.onNodeWithTag(PrivacyTags.permission(permission)).performScrollTo().assertIsDisplayed()
            tile.assert(hasText(if (permission in missing) "Not granted" else "Granted", substring = true))
            // "Not granted" contains "granted": make sure the granted ones do not say it.
            if (permission !in missing) tile.assert(SemanticsMatcher("does not say Not granted") { n ->
                n.config.getOrNull(SemanticsProperties.Text).orEmpty().none { it.text.contains("Not granted") }
            })
        }
        rule.onNodeWithTag(PrivacyTags.permission(CardoPermission.MICROPHONE))
            .assert(hasText("To hear “Cardo” and what you say. Audio is never saved.", substring = true))
        assertEquals(11, CardoPermission.entries.size)
    }

    @Test
    fun aMissingEntryCountsAsNotGranted() {
        show(emptyMap())
        rule.onNodeWithTag(PrivacyTags.permission(CardoPermission.MICROPHONE)).assert(hasText("Not granted", substring = true))
    }

    @Test
    fun tappingAPermissionThatIsNotGrantedGrantsIt() {
        show()
        val tile = rule.onNodeWithTag(PrivacyTags.permission(CardoPermission.NOTIFICATION_ACCESS)).performScrollTo()
        tile.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher("click label Allow") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Allow" })
        tile.performClick()
        assertEquals(listOf("grant:NOTIFICATION_ACCESS"), calls)
    }

    @Test
    fun aGrantedPermissionIsNotAButton() {
        show()
        rule.onNodeWithTag(PrivacyTags.permission(CardoPermission.MICROPHONE)).performScrollTo().assertHasNoClickAction()
    }

    @Test
    fun statusFollowsTheLiveMap() {
        show(ScreenSamples.permissions())
        CardoPermission.entries.forEach {
            rule.onNodeWithTag(PrivacyTags.permission(it)).performScrollTo()
                .assertHasNoClickAction()
        }
    }

    @Test
    fun backButtonCallsBack() {
        show()
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("back"), calls)
    }

    @Test
    @Config(qualifiers = HOME_ES)
    fun spanishScreen() {
        show()
        rule.onNodeWithText("Tu voz se queda aquí").assertIsDisplayed()
        rule.onNodeWithText("Sin permiso de internet").assertIsDisplayed()
        rule.onNodeWithTag(PrivacyTags.permission(CardoPermission.CALL_LOG)).performScrollTo()
            .assert(hasText("Sin conceder", substring = true))
            .assert(hasText("Para contarte las llamadas perdidas y recientes.", substring = true))
        rule.onNodeWithTag(PrivacyTags.permission(CardoPermission.MICROPHONE)).performScrollTo()
            .assert(hasText("Concedido", substring = true))
    }

    @Test
    @Config(qualifiers = HOME_ES, fontScale = 2f)
    fun everyPermissionIsReachableAtFontScale200() {
        show()
        CardoPermission.entries.forEach { rule.onNodeWithTag(PrivacyTags.permission(it)).performScrollTo().assertIsDisplayed() }
        rule.onNodeWithTag(PrivacyTags.permission(CardoPermission.EXACT_ALARMS)).performClick()
        assertEquals(listOf("grant:EXACT_ALARMS"), calls)
    }
}
