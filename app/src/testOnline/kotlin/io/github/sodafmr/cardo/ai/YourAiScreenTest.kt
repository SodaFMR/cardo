package io.github.sodafmr.cardo.ai

import android.app.Application
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.net.ai.AiFailure
import io.github.sodafmr.cardo.net.ai.AiModel
import io.github.sodafmr.cardo.net.ai.Provider
import io.github.sodafmr.cardo.net.ai.SignIn
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.text
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.settings.CONFIRM_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE, application = Application::class)
class YourAiScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val ai = RecordingYourAi()
    private var state by mutableStateOf(YourAiState())

    private fun show(first: YourAiState = YourAiState()) {
        state = first
        rule.themed(reduced = true) { YourAiPage(state, ai) { ai.calls += "back" } }
    }

    private fun tap(tag: String) = rule.onNodeWithTag(tag).performScrollTo().performClick()

    private fun secure() = rule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    @Test
    fun beforeConnectingItSaysWhoPaysAndWhatIsSent() {
        show()
        rule.onNodeWithText(text(R.string.ai_who_pays)).assertExists()
        rule.onNodeWithText(text(R.string.ai_what_is_sent)).assertExists()
        rule.onNodeWithTag(YourAiTags.provider(Provider.CLAUDE)).assertDoesNotExist()
        assertEquals(emptyList<String>(), ai.calls)
        tap(YourAiTags.PLAN)
        assertEquals(listOf("sign in CHATGPT"), ai.calls)
    }

    @Test
    fun theOtherWaysAreFoldedAndEachSaysWhoCharges() {
        show()
        tap(YourAiTags.OTHERS)
        for (id in listOf(R.string.ai_openrouter_body, R.string.ai_openai_key_body, R.string.ai_claude_key_body)) rule.onNodeWithText(text(id), useUnmergedTree = true).assertExists()
        tap(YourAiTags.provider(Provider.OPENROUTER))
        assertEquals(listOf("sign in OPENROUTER"), ai.calls)
    }

    @Test
    fun aKeyIsHiddenKeptOutOfPicturesAndNeverSaved() {
        val restoring = StateRestorationTester(rule)
        restoring.setContent { YourAiPage(state, ai) {} }
        tap(YourAiTags.OTHERS)
        assertTrue(!secure())
        tap(YourAiTags.provider(Provider.OPENAI))
        rule.onNodeWithTag(YourAiTags.KEY_CONNECT).assertIsNotEnabled()
        rule.onNodeWithTag(YourAiTags.KEY).performTextInput("  made-up-key-for-tests ")
        assertTrue(secure())
        val shown = rule.onNodeWithTag(YourAiTags.KEY).fetchSemanticsNode().config
        assertTrue(SemanticsProperties.Password in shown || '•' in shown.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty())
        rule.onNodeWithTag(YourAiTags.KEY_CONNECT).assertIsEnabled().performClick()
        assertEquals("made-up-key-for-tests", ai.key?.reveal())
        restoring.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag(YourAiTags.KEY_CONNECT).assertIsNotEnabled()
        // Connected: the key screen is gone, and so is its flag.
        state = YourAiState(AiSamples.key)
        rule.onNodeWithTag(YourAiTags.KEY).assertDoesNotExist()
        rule.onNodeWithTag(YourAiTags.MODEL).assertExists()
        assertTrue(!secure())
    }

    @Test
    fun aRefusedKeySaysSoUntilItChanges() {
        show()
        tap(YourAiTags.OTHERS)
        tap(YourAiTags.provider(Provider.CLAUDE))
        state = YourAiState(connecting = Connecting.Failed(Provider.CLAUDE, SignIn.Failed(AiFailure.SIGN_IN_AGAIN)))
        rule.onNodeWithText(text(R.string.ai_failed_refused, "Claude")).assertIsDisplayed()
        rule.onNodeWithTag(YourAiTags.KEY).performTextReplacement("another-made-up-key-1")
        assertEquals(listOf("forget"), ai.calls)
    }

    @Test
    fun everyFailureHasWords() {
        val results = listOf(SignIn.NoPermission, SignIn.NotTrusted) + AiFailure.entries.map { SignIn.Failed(it) }
        show()
        for (result in results) {
            state = YourAiState(connecting = Connecting.Failed(Provider.CHATGPT, result))
            rule.onNodeWithTag(YourAiTags.TROUBLE).assertExists().assert(hasAnyText)
        }
    }

    private val hasAnyText = androidx.compose.ui.test.SemanticsMatcher("has words") { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.length > 10 } == true }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assert(matcher: androidx.compose.ui.test.SemanticsMatcher) = also { assertTrue(matcher.description, matcher.matches(fetchSemanticsNode())) }

    @Test
    fun whileTheBrowserIsOpenItCanBeCancelled() {
        show(YourAiState(connecting = Connecting.InBrowser(Provider.CHATGPT)))
        rule.onNodeWithTag(YourAiTags.PLAN).assertDoesNotExist()
        tap(YourAiTags.CANCEL)
        assertEquals(listOf("cancel"), ai.calls)
    }

    @Test
    fun anEndedConnectionAsksForANewOne() {
        show(YourAiState(AiSamples.plan.copy(ended = true)))
        rule.onNodeWithText(text(R.string.ai_connect_again)).performClick()
        assertEquals(listOf("sign in CHATGPT"), ai.calls)
    }

    @Test
    fun theFirstTimeItSaysThatThePlanPays() {
        show(YourAiState(AiSamples.plan, knowsWhoPays = false))
        rule.onNodeWithText(text(R.string.ai_using_plan_notice)).assertIsDisplayed()
        tap(YourAiTags.GOT_IT)
        assertEquals(listOf("got it"), ai.calls)
    }

    @Test
    fun aConnectedAccountShowsItsUseAndLeadsToThePageOfTheProvider() {
        show(YourAiState(AiSamples.plan))
        rule.onNode(hasText("alex@example.com", substring = true)).assertExists()
        rule.onNodeWithText(text(R.string.ai_use_today_value, 12, 100), useUnmergedTree = true).assertExists()
        rule.onNodeWithText(text(R.string.ai_use_month_value, "340", "412,800"), useUnmergedTree = true).assertExists()
        tap(YourAiTags.USAGE)
        assertEquals(listOf(Provider.CHATGPT.usagePage), ai.calls)
    }

    @Test
    fun theModelAndTheLimitCanBeChanged() {
        show(YourAiState(AiSamples.key))
        tap(YourAiTags.LIMIT)
        rule.onNodeWithText("25").performClick()
        tap(YourAiTags.MODEL)
        rule.waitForIdle()
        rule.onNodeWithText("Two").performClick()
        assertEquals(listOf("limit 25", "model two"), ai.calls)
    }

    @Test
    fun aLongListOfModelsCanBeSearched() {
        rule.themed(reduced = true) { ModelList(Provider.OPENROUTER, List(400) { AiModel("m$it", "Model $it") }, null) { ai.calls += it.id } }
        rule.onNodeWithTag(YourAiTags.MODEL_SEARCH).performTextInput("model 377")
        rule.onNodeWithText("Model 377").performClick()
        assertEquals(listOf("m377"), ai.calls)
    }

    @Test
    fun disconnectingAsksFirst() {
        show(YourAiState(AiSamples.plan))
        tap(YourAiTags.DISCONNECT)
        assertEquals(emptyList<String>(), ai.calls)
        rule.onNodeWithTag(CONFIRM_TAG).performClick()
        assertEquals(listOf("disconnect"), ai.calls)
    }

    @Test
    fun onlyTheAddressOfADotIsKept() {
        rule.themed(reduced = true) { DotEditor(null) { ai.calls += "dot $it" } }
        rule.onNodeWithTag(YourAiTags.DOT_FIELD).performTextInput("someone@example.com")
        rule.onNodeWithTag(YourAiTags.DOT_SAVE).performClick()
        rule.onNodeWithText(text(R.string.ai_dot_wrong)).assertExists()
        assertEquals(emptyList<String>(), ai.calls)
        rule.onNodeWithTag(YourAiTags.DOT_FIELD).performTextReplacement(" Mia@Dotmail.com ")
        rule.onNodeWithTag(YourAiTags.DOT_SAVE).performClick()
        assertEquals(listOf("dot mia@dotmail.com"), ai.calls)
        assertNull(dotAddressOf("a@dotmail.com, b@example.com"))
        assertNull(dotAddressOf("a@dotmail.com?cc=b@example.com"))
    }

    @Test
    fun anAccountThatIsNotInUseSaysSo() {
        show(YourAiState(AiSamples.key, inUse = false))
        tap(YourAiTags.USE_IT)
        assertEquals(listOf("use"), ai.calls)
    }
}
