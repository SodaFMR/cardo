package io.github.sodafmr.cardo.ui.panel

import android.graphics.Canvas
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.collection.ScatterMap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.shadow.ShadowContext
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.ai.PanelExtra
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.ui.panel.cards.LocalPanelClock
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.Response
import io.github.sodafmr.cardo.brain.schema.UiAction
import io.github.sodafmr.cardo.ui.flower.FlowerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class AssistantPanelTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val actions = mutableListOf<UiAction>()
    private val typed = mutableListOf<String>()
    private var dismissed = 0
    private var undone = 0
    private lateinit var shadows: ShadowContext
    private var interrupted = 0
    private val felt = mutableListOf<HapticFeedbackType>()
    private var shown by mutableStateOf(PanelUiState(PanelPhase.Hidden))

    /** With [live] the bloom is the view of the app, which takes part in touches, and not a drawing. */
    private fun setPanel(state: PanelUiState, clock: Clock = PanelSamples.clock, live: Boolean = false) {
        shown = state
        val haptics = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                felt += hapticFeedbackType
            }
        }
        rule.setContent {
            shadows = LocalGraphicsContext.current.shadowContext
            CompositionLocalProvider(LocalPanelClock provides clock, LocalHapticFeedback provides haptics) {
                Box(Modifier.fillMaxSize()) {
                    AssistantPanelContent(
                        state = shown,
                        level = { 0f },
                        onUiAction = { actions += it },
                        onTyped = { typed += it },
                        onDismiss = { dismissed++ },
                        onUndo = { undone++ },
                        onBloomTap = { interrupted++ },
                        flowerFrame = if (live) null else ::frameFor,
                    )
                }
            }
        }
    }

    /** Moves the panel on to [state], as the voice session does. */
    private fun moveTo(state: PanelUiState) {
        rule.runOnIdle { shown = state }
        rule.waitForIdle()
    }

    private fun result(name: String, lang: Lang = Lang.EN): PanelUiState {
        val sample = PanelSamples.samples(lang).getValue(name)
        return PanelUiState(PanelPhase.Result, sample.transcript, PanelSamples.response(lang, sample))
    }

    @Test
    fun shadowsOfPastSizesAreLetGo() {
        setPanel(PanelUiState(PanelPhase.Listening, "What"))
        val page = Canvas(createBitmap(822, 1782))
        rule.mainClock.autoAdvance = false
        for (name in listOf("Message", "Contact", "Message")) {
            rule.runOnUiThread { shown = result(name) }
            repeat(90) {
                rule.mainClock.advanceTimeByFrame()
                rule.runOnUiThread { rule.activity.window.decorView.draw(page) }
            }
        }
        val kept = shadows.javaClass.getDeclaredField("dropShadowCache").apply { isAccessible = true }.get(shadows) as ScatterMap<*, *>?
        assertTrue("${kept?.size} shadows", (kept?.size ?: 0) < 20)
    }

    // --- actions -----------------------------------------------------------------------------------

    @Test
    fun confirmOnMessageIsSendAndEmitsConfirm() {
        setPanel(result("Message"))
        rule.onNodeWithText("Send").performClick()
        assertEquals(listOf<UiAction>(UiAction.Confirm), actions)
    }

    @Test
    fun confirmOnContactIsCall() {
        setPanel(result("Contact"))
        rule.onNodeWithText("Call").performClick()
        assertEquals(listOf<UiAction>(UiAction.Confirm), actions)
    }

    @Test
    fun confirmWithoutContextIsYes() {
        setPanel(PanelUiState(PanelPhase.Result, "Delete all my reminders", Response("Delete all 3 reminders?", "", Lang.EN, buttons = listOf(UiAction.CancelAction, UiAction.Confirm))))
        rule.onNodeWithText("Yes").performClick()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), actions)
    }

    @Test
    @Config(qualifiers = "es-rES-w411dp-h891dp-xhdpi")
    fun spanishConfirmLabels() {
        setPanel(result("Message", Lang.ES))
        rule.onNodeWithText("Enviar").assertIsDisplayed()
        rule.onNodeWithText("Cancelar").assertIsDisplayed()
    }

    /** The response is shown in its own language even when the phone is set to another one. */
    @Test
    fun responseFollowsItsLanguage() {
        setPanel(result("Contact", Lang.ES))
        rule.onNodeWithText("Llamar").assertIsDisplayed()
    }

    @Test
    fun tappingAChoiceEmitsPick() {
        val state = result("Choices")
        setPanel(state)
        val choice = (state.response!!.card as Card.Choices).options[1]
        rule.onNodeWithContentDescription("Option 2: Ana García, Work, +34 915 550 123").performClick()
        assertEquals(listOf<UiAction>(UiAction.Pick(choice)), actions)
    }

    /** The window is what the keyboard leaves of a small phone. */
    @Test
    @Config(qualifiers = "w360dp-h330dp-xhdpi")
    fun aQuestionWithOptionsShowsItsBeginningOverTheKeyboard() {
        setPanel(result("Choices").copy(typing = true))
        val sheet = rule.onNodeWithTag(PanelTags.CONTENT).getUnclippedBoundsInRoot()
        val question = rule.onNodeWithText("Which Ana?").getUnclippedBoundsInRoot()
        val lastOption = rule.onNodeWithContentDescription("Option 3", substring = true).getUnclippedBoundsInRoot()
        assertTrue("the options at $lastOption must not fit in $sheet", lastOption.bottom > sheet.bottom)
        assertTrue("$question must be inside $sheet", question.top >= sheet.top && question.bottom <= sheet.bottom)
    }

    /** The phone is in English and Cardo in Spanish. */
    @Test
    fun beforeTheAnswerThePanelIsAlreadyInCardosLanguage() {
        setPanel(PanelUiState(PanelPhase.Listening, lang = Lang.ES))
        rule.onNodeWithText("Te escucho…").assertIsDisplayed()
        rule.onNodeWithContentDescription("Escribir a Cardo").assertIsDisplayed()
    }

    /** An error always says so, even when the response has no text: reduced motion has no folding bloom to show it. */
    @Test
    fun errorWithBlankReplyStillSaysSo() {
        setPanel(PanelUiState(PanelPhase.Error, "Call Pedro", Response("", "", Lang.EN)))
        rule.onNodeWithText("Something went wrong. Try again?").assertIsDisplayed()
    }

    // --- undo ---------------------------------------------------------------------------------------

    @Test
    fun undoIsOfferedWhenTheAnswerCanBeTakenBack() {
        setPanel(result("Note").copy(canUndo = true))
        rule.onNodeWithTag(PanelTags.UNDO).assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, undone)
        assertEquals(0, dismissed)
    }

    @Test
    fun undoIsNotOfferedOtherwise() {
        setPanel(result("Note"))
        rule.onNodeWithTag(PanelTags.UNDO).assertDoesNotExist()
        moveTo(PanelUiState(PanelPhase.Listening, canUndo = true))
        rule.onNodeWithTag(PanelTags.UNDO).assertDoesNotExist()
        moveTo(PanelUiState(PanelPhase.Error, "Call Pedro", Response("", "", Lang.EN), canUndo = true))
        rule.onNodeWithTag(PanelTags.UNDO).assertDoesNotExist()
    }

    // --- haptics ------------------------------------------------------------------------------------

    @Test
    fun thePhoneClicksWhenCardoListensAndWhenItAnswers() {
        setPanel(PanelUiState(PanelPhase.Listening))
        rule.waitForIdle()
        assertEquals(listOf(HapticFeedbackType.ContextClick), felt)
        moveTo(PanelUiState(PanelPhase.Thinking, "Take a note"))
        moveTo(result("Note"))
        assertEquals(listOf(HapticFeedbackType.ContextClick, HapticFeedbackType.Confirm), felt)
        moveTo(PanelUiState(PanelPhase.Listening))
        moveTo(PanelUiState(PanelPhase.Error, "Call Pedro", Response("", "", Lang.EN)))
        assertEquals(listOf(HapticFeedbackType.ContextClick, HapticFeedbackType.Confirm, HapticFeedbackType.ContextClick, HapticFeedbackType.Reject), felt)
    }

    @Test
    fun withHapticsOffThePhoneStaysStill() {
        setPanel(PanelUiState(PanelPhase.Listening, haptics = false))
        moveTo(result("Note").copy(haptics = false))
        assertEquals(emptyList<HapticFeedbackType>(), felt)
    }

    // --- type bar ----------------------------------------------------------------------------------

    @Test
    fun keyboardButtonOpensTypeBarAndSubmitsText() {
        setPanel(PanelUiState(PanelPhase.Listening))
        rule.onNodeWithTag(PanelTags.TYPE_BAR).assertDoesNotExist()
        rule.onNodeWithContentDescription("Type to Cardo").performClick()
        rule.onNodeWithTag(PanelTags.TYPE_BAR).assertIsDisplayed()
        assertEquals(listOf<UiAction>(UiAction.Type), actions)
        rule.onNodeWithTag(PanelTags.TYPE_FIELD).performTextInput("hola")
        rule.onNodeWithContentDescription("Send to Cardo").performClick()
        assertEquals(listOf("hola"), typed)
        rule.onNodeWithTag(PanelTags.TYPE_BAR).assertDoesNotExist()
    }

    @Test
    fun imeSendSubmitsTrimmedText() {
        setPanel(PanelUiState(PanelPhase.Listening, typing = true))
        rule.onNodeWithTag(PanelTags.TYPE_FIELD).performTextInput("  hola  ")
        rule.onNodeWithTag(PanelTags.TYPE_FIELD).performImeAction()
        assertEquals(listOf("hola"), typed)
    }

    /** A keyboard with real keys has no Send. */
    @Test
    fun enterSubmitsAndShiftEnterBeginsALine() {
        setPanel(PanelUiState(PanelPhase.Listening, typing = true))
        val field = rule.onNodeWithTag(PanelTags.TYPE_FIELD)
        field.performTextInput("hola")
        field.performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) } }
        assertTrue(typed.isEmpty())
        field.performTextInput("Cardo")
        field.performKeyInput { pressKey(Key.Enter) }
        assertEquals(listOf("hola\nCardo"), typed)
    }

    @Test
    fun blankTextIsNotSubmitted() {
        setPanel(PanelUiState(PanelPhase.Listening, typing = true))
        rule.onNodeWithTag(PanelTags.TYPE_FIELD).performTextInput("   ")
        rule.onNodeWithContentDescription("Send to Cardo").performClick()
        assertTrue(typed.isEmpty())
    }

    // --- dismissal ---------------------------------------------------------------------------------

    @Test
    fun tappingOutsideDismisses() {
        setPanel(result("Timer"))
        rule.onNodeWithTag(PanelTags.OUTSIDE).performTouchInput { click(Offset(centerX, 120f)) }
        assertEquals(1, dismissed)
    }

    @Test
    fun tappingTheBloomDoesNotDismiss() {
        setPanel(result("Timer"))
        rule.onNodeWithTag(PanelTags.FLOWER).performClick()
        assertEquals(0, dismissed)
    }

    @Test
    fun aTapReachesTheBloomThroughTheViewItIsDrawnIn() {
        rule.mainClock.autoAdvance = false
        setPanel(result("Timer"), live = true)
        rule.mainClock.advanceTimeBy(3_000)
        assertTrue("the bloom has its own view", hasFlowerView(rule.activity.window.decorView))
        rule.onNodeWithTag(PanelTags.FLOWER).performTouchInput { click() }
        rule.mainClock.advanceTimeBy(500)
        assertEquals(1, interrupted)
        assertEquals(0, dismissed)
    }

    private fun hasFlowerView(view: View): Boolean =
        view is TextureView || view is ViewGroup && (0 until view.childCount).any { hasFlowerView(view.getChildAt(it)) }

    @Test
    fun tappingTheBloomStopsAnAnswerThatIsStillBeingWritten() {
        setPanel(PanelUiState(PanelPhase.Thinking, "Why is the sky blue"))
        rule.onNodeWithTag(PanelTags.FLOWER).performClick()
        assertEquals(0, interrupted)
        val answer = object : PanelExtra {
            override val lang = Lang.EN
            override val waits = false

            @Composable
            override fun Content(modifier: Modifier) = Text("Sunlight has every", modifier)
        }
        moveTo(PanelUiState(PanelPhase.Thinking, "Why is the sky blue", extra = answer))
        rule.onNodeWithTag(PanelTags.FLOWER).performClick()
        assertEquals(1, interrupted)
        assertEquals(0, dismissed)
    }

    @Test
    fun tappingTheCardDoesNotDismiss() {
        setPanel(result("Note"))
        rule.onNodeWithText("Saved to your notes.").performClick()
        assertEquals(0, dismissed)
    }

    @Test
    fun closeButtonDismisses() {
        setPanel(result("Timer"))
        rule.onNodeWithContentDescription("Close").performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun backPressDismisses() {
        setPanel(result("Timer"))
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(1, dismissed)
    }

    @Test
    fun backPressWhileTypingClosesTheTypeBarFirst() {
        setPanel(PanelUiState(PanelPhase.Listening))
        rule.onNodeWithContentDescription("Type to Cardo").performClick()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithTag(PanelTags.TYPE_BAR).assertDoesNotExist()
        assertEquals(0, dismissed)
    }

    // --- cards -------------------------------------------------------------------------------------

    @Test
    fun eventsShowFiveAndCountTheRest() {
        setPanel(
            PanelUiState(
                PanelPhase.Result, "What do I have this week?",
                Response("Twelve events.", "", Lang.EN, Card.Events(DateRange(PanelSamples.today, PanelSamples.today.plusDays(2)), PanelSamples.events(12, es = false))),
            ),
        )
        rule.onNodeWithText("+7 more").assertExists()
    }

    @Test
    fun timerCountsDownFromWhenTheCardAppears() {
        val clock = MutableClock(PanelSamples.clock.instant(), PanelSamples.zone)
        setPanel(PanelUiState(PanelPhase.Result, "Set a timer", Response("Ten minutes.", "", Lang.EN, Card.Timers(listOf(PanelSamples.timer(1, 10, Duration.ofMinutes(10), null))))), clock)
        rule.onNodeWithText("10:00").assertExists()
        clock.now = clock.now.plusSeconds(65)
        rule.mainClock.advanceTimeBy(1_100)
        rule.onNodeWithText("08:55").assertExists()
        clock.now = clock.now.plusSeconds(600)
        rule.mainClock.advanceTimeBy(1_100)
        rule.onNodeWithText("00:00").assertExists()
    }

    @Test
    fun longMessageClampsAndExpands() {
        setPanel(PanelUiState(PanelPhase.Result, "Text Ana", Response("Ready?", "", Lang.EN, Card.Message("Ana", LONG_BODY, io.github.sodafmr.cardo.brain.schema.MessagingApp.SMS))))
        rule.onNodeWithText("Show more").assertExists()
        rule.onNodeWithContentDescription("Show the whole message").performClick()
        rule.onNodeWithText("Show less").assertExists()
    }

    // --- layout safety ------------------------------------------------------------------------------

    /** The bloom is drawn over everything else, so it must not lie over anything that is tapped. */
    @Test
    @Config(qualifiers = "w280dp-h653dp-xhdpi")
    fun onANarrowWindowTheBloomLeavesTheCornerButtonsAndTheSheetFree() {
        setPanel(result("Message").copy(canUndo = true))
        val bloom = rule.onNodeWithTag(PanelTags.FLOWER).getUnclippedBoundsInRoot()
        val keyboard = rule.onNodeWithContentDescription("Type to Cardo").getUnclippedBoundsInRoot()
        val close = rule.onNodeWithContentDescription("Close").getUnclippedBoundsInRoot()
        assertTrue("$keyboard must end before $bloom", keyboard.right <= bloom.left)
        assertTrue("$close must start after $bloom", close.left >= bloom.right)
        for (button in listOf(rule.onNodeWithText("Send"), rule.onNodeWithTag(PanelTags.UNDO))) {
            val bounds = button.getUnclippedBoundsInRoot()
            assertTrue("$bounds must end above $bloom", bounds.bottom <= bloom.top)
        }
    }


    @Test
    @Config(qualifiers = "w411dp-h891dp-xhdpi", fontScale = 2f)
    fun hugeContentAtDoubleFontKeepsControlsOnScreen() {
        setPanel(
            PanelUiState(
                PanelPhase.Result,
                transcript = "Remind me tomorrow morning before I leave for work to pick up the dry cleaning, buy oat milk and bread, call the plumber about the kitchen tap that keeps dripping",
                response = Response(
                    "You have twelve events over the next three days.", "", Lang.EN,
                    Card.Events(DateRange(PanelSamples.today, PanelSamples.today.plusDays(2)), PanelSamples.events(12, es = false)),
                    listOf(UiAction.CancelAction, UiAction.Confirm),
                ),
            ),
        )
        val screen = rule.onRoot().getUnclippedBoundsInRoot().height
        listOf(
            rule.onNodeWithContentDescription("Close"),
            rule.onNodeWithContentDescription("Type to Cardo"),
            rule.onNodeWithText("Yes"),
            rule.onNodeWithTag(PanelTags.FLOWER),
        ).forEach { node ->
            node.assertIsDisplayed()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue("$bounds must be inside the screen", bounds.top >= androidx.compose.ui.unit.Dp(0f) && bounds.bottom <= screen)
        }
        val content = rule.onNodeWithTag(PanelTags.CONTENT).getUnclippedBoundsInRoot()
        // One pixel of rounding either way (75% of 891 dp is 1336.5 px at xhdpi).
        assertTrue("content ${content.height} must not exceed 75% of $screen", content.height <= screen * 0.75f + 1.dp)
    }

    /** A phone on its side gets a smaller bloom, a tablet or an unfolded foldable a larger one. */
    @Test
    fun theBloomFitsTheWindow() {
        assertEquals(220.dp, dockSize(411.dp, 891.dp))
        assertEquals(150.dp, dockSize(891.dp, 411.dp))
        assertEquals(260.dp, dockSize(673.dp, 841.dp))
        assertEquals(260.dp, dockSize(1280.dp, 800.dp))
    }

    // --- flower --------------------------------------------------------------------------------------

    @Test
    fun phasesMapToFlowerStates() {
        assertEquals(FlowerState.Dismiss, PanelPhase.Hidden.toFlower())
        assertEquals(FlowerState.Listening, PanelPhase.Listening.toFlower())
        assertEquals(FlowerState.Thinking, PanelPhase.Thinking.toFlower())
        assertEquals(FlowerState.Speaking, PanelPhase.Speaking.toFlower())
        assertEquals(FlowerState.Appear, PanelPhase.Result.toFlower())
        assertEquals(FlowerState.Error, PanelPhase.Error.toFlower())
    }

    /** Each successPulse increment plays Success once, then the flower settles back to the phase's own state. */
    @Test
    fun successPulsePlaysSuccessThenSettles() {
        var pulse by mutableIntStateOf(0)
        var phase by mutableStateOf(PanelPhase.Thinking)
        val seen = mutableListOf<FlowerState>()
        rule.setContent {
            val flower = rememberPanelFlowerState(phase, pulse, typing = false)
            SideEffect { if (seen.lastOrNull() != flower) seen += flower }
        }
        rule.runOnIdle {
            phase = PanelPhase.Result
            pulse = 1
        }
        rule.waitForIdle()
        assertEquals(FlowerState.Success, seen.last())
        rule.mainClock.advanceTimeBy(SUCCESS_HOLD_MS + 100)
        assertEquals(FlowerState.Appear, seen.last())
        // A second pulse plays it again.
        rule.runOnIdle { pulse = 2 }
        rule.waitForIdle()
        assertEquals(FlowerState.Success, seen.last())
        rule.mainClock.advanceTimeBy(SUCCESS_HOLD_MS + 100)
        assertEquals(listOf(FlowerState.Thinking, FlowerState.Success, FlowerState.Appear, FlowerState.Success, FlowerState.Appear), seen)
    }

    /** A pulse while Success is still playing restarts it: one frame of the base state, then Success again. */
    @Test
    fun aPulseDuringSuccessReplaysIt() {
        var pulse by mutableIntStateOf(0)
        val seen = mutableListOf<FlowerState>()
        rule.setContent {
            val flower = rememberPanelFlowerState(PanelPhase.Result, pulse, typing = false)
            SideEffect { if (seen.lastOrNull() != flower) seen += flower }
        }
        rule.runOnIdle { pulse = 1 }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(300)
        rule.runOnIdle { pulse = 2 }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(100)
        assertEquals(listOf(FlowerState.Appear, FlowerState.Success, FlowerState.Appear, FlowerState.Success), seen)
        rule.mainClock.advanceTimeBy(SUCCESS_HOLD_MS)
        assertEquals(FlowerState.Appear, seen.last())
    }

    @Test
    fun aPulseAlreadyCountedWhenThePanelOpensDoesNotReplay() {
        val seen = mutableListOf<FlowerState>()
        rule.setContent {
            val flower = rememberPanelFlowerState(PanelPhase.Result, successPulse = 4, typing = false)
            SideEffect { if (seen.lastOrNull() != flower) seen += flower }
        }
        rule.waitForIdle()
        assertEquals(listOf(FlowerState.Appear), seen)
    }

    @Test
    fun typingLowersTheFlower() {
        val seen = mutableListOf<FlowerState>()
        rule.setContent {
            val flower = rememberPanelFlowerState(PanelPhase.Listening, successPulse = 0, typing = true)
            SideEffect { seen += flower }
        }
        rule.waitForIdle()
        assertEquals(FlowerState.Dismiss, seen.last())
    }
}

private class MutableClock(var now: Instant, private val zone: ZoneId) : Clock() {
    override fun getZone(): ZoneId = zone
    override fun withZone(zone: ZoneId): Clock = MutableClock(now, zone)
    override fun instant(): Instant = now
}
