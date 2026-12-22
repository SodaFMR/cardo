package io.github.sodafmr.cardo.ui.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.ui.panel.cards.LocalPanelClock
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.Response
import io.github.sodafmr.cardo.brain.schema.UiAction
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalTime

/**
 * Goldens of the assistant panel over a bright app (the worst case for text contrast), on a 411 × 891 dp phone.
 *
 * - every [PanelPhase], with the flower pinned to a representative frame of its state;
 * - every card type, in English and Spanish, with Cardo's reply and its action buttons;
 * - a 40-word transcript, a 300-character message, 12 events, a long Spanish choice list;
 * - font scale 2.0;
 * - a phone on its side, an unfolded foldable, a tablet and a very narrow window;
 * - the panel over a dark app, an answer that can be taken back, and an answer half way in.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = PHONE)
class AssistantPanelScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    // --- phases ------------------------------------------------------------------------------------

    @Test fun phaseHidden() = phase(PanelUiState(PanelPhase.Hidden), "hidden")

    @Test fun phaseListening() = phase(PanelUiState(PanelPhase.Listening, transcript = "Set a timer for ten"), "listening")

    /** Three seconds of silence: the sheet shows something to say. */
    @Test fun phaseListeningEmpty() {
        exampleTurn = 0
        phase(PanelUiState(PanelPhase.Listening), "listening_empty")
    }

    @Test fun phaseThinking() = phase(PanelUiState(PanelPhase.Thinking, transcript = "What's on my calendar today?"), "thinking")

    @Test
    fun phaseSpeaking() {
        val sample = PanelSamples.samples(Lang.EN).getValue("Events")
        phase(PanelUiState(PanelPhase.Speaking, sample.transcript, PanelSamples.response(Lang.EN, sample)), "speaking")
    }

    @Test
    fun phaseResult() {
        val sample = PanelSamples.samples(Lang.EN).getValue("Timer")
        phase(PanelUiState(PanelPhase.Result, sample.transcript, PanelSamples.response(Lang.EN, sample), successPulse = 1), "result")
    }

    @Test
    fun phaseError() = phase(
        PanelUiState(
            PanelPhase.Error,
            transcript = "Call Pedro Almodóvar",
            response = Response("I couldn't find Pedro Almodóvar in your contacts.", "", Lang.EN),
        ),
        "error",
    )

    @Test
    fun phaseErrorWithoutReply() = phase(PanelUiState(PanelPhase.Error, transcript = "Call Pedro"), "error_no_reply")

    /** blurBehind: the system blurs the app behind the window, and the sheet is smoked glass over it. */
    @Test
    fun blurBehind() {
        val sample = PanelSamples.samples(Lang.EN).getValue("Timer")
        phase(PanelUiState(PanelPhase.Result, sample.transcript, PanelSamples.response(Lang.EN, sample), blurBehind = true), "blur_behind")
    }

    // --- cards -------------------------------------------------------------------------------------

    @Test fun timerEn() = card("Timer", Lang.EN)
    @Test fun alarmEn() = card("Alarm", Lang.EN)
    @Test fun contactEn() = card("Contact", Lang.EN)
    @Test fun messageEn() = card("Message", Lang.EN)
    @Test fun messagesEn() = card("Messages", Lang.EN)
    @Test fun eventsEn() = card("Events", Lang.EN)
    @Test fun remindersEn() = card("Reminders", Lang.EN)
    @Test fun callsEn() = card("Calls", Lang.EN)
    @Test fun reminderEn() = card("Reminder", Lang.EN)
    @Test fun noteEn() = card("Note", Lang.EN)
    @Test fun calcEn() = card("Calc", Lang.EN)
    @Test fun infoEn() = card("Info", Lang.EN)
    @Test fun handoffEn() = card("Handoff", Lang.EN)
    @Test fun choicesEn() = card("Choices", Lang.EN)
    @Test fun timersEn() = card("Timers", Lang.EN)
    @Test fun alarmsEn() = card("Alarms", Lang.EN)
    @Test fun weatherEn() = card("Weather", Lang.EN)
    @Test fun factEn() = card("Fact", Lang.EN)
    @Test fun currencyEn() = card("Currency", Lang.EN)
    @Test fun playingEn() = card("Playing", Lang.EN)

    @Config(qualifiers = "es-rES-$PHONE") @Test fun timerEs() = card("Timer", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun alarmEs() = card("Alarm", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun contactEs() = card("Contact", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun messageEs() = card("Message", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun messagesEs() = card("Messages", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun eventsEs() = card("Events", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun remindersEs() = card("Reminders", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun callsEs() = card("Calls", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun reminderEs() = card("Reminder", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun noteEs() = card("Note", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun calcEs() = card("Calc", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun infoEs() = card("Info", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun handoffEs() = card("Handoff", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun choicesEs() = card("Choices", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun timersEs() = card("Timers", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun alarmsEs() = card("Alarms", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun weatherEs() = card("Weather", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun factEs() = card("Fact", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun currencyEs() = card("Currency", Lang.ES)
    @Config(qualifiers = "es-rES-$PHONE") @Test fun playingEs() = card("Playing", Lang.ES)

    /** A one-off alarm on a given date, labelled. */
    @Test
    fun alarmOnDate() = response(
        "Set an alarm for Saturday at nine",
        Response("Alarm set for Saturday at 9 AM.", "", Lang.EN, Card.Alarm(LocalTime.of(9, 0), PanelSamples.today.plusDays(4), Recurrence(emptySet()), null)),
        "Alarm", "date",
    )

    /** The other action buttons: Grant ("Allow in Settings"), Unlock, Type. */
    @Test
    fun grantAndType() = response(
        "Read my messages",
        Response(
            "I need notification access to read your messages.", "", Lang.EN,
            buttons = listOf(UiAction.Grant(CardoPermission.NOTIFICATION_ACCESS), UiAction.Type),
        ),
        "Actions", "grant",
    )

    @Test
    fun unlock() = response(
        "Send a message to Ana",
        Response("Unlock your phone first and I'll send it.", "", Lang.EN, buttons = listOf(UiAction.CancelAction, UiAction.Unlock)),
        "Actions", "unlock",
    )

    @Test
    fun emptyLists() = response(
        "What's on my calendar tomorrow?",
        Response("Nothing on your calendar tomorrow.", "", Lang.EN, Card.Events(DateRange(PanelSamples.today.plusDays(1), PanelSamples.today.plusDays(1)), emptyList())),
        "Events", "empty",
    )

    // --- long content -------------------------------------------------------------------------------

    @Test
    fun longTranscript() = phase(
        PanelUiState(
            PanelPhase.Listening,
            transcript = "Remind me tomorrow morning before I leave for work to pick up the dry cleaning, buy oat milk and " +
                "bread, call the plumber about the kitchen tap that keeps dripping, and book a table for four at the " +
                "Italian place near the station",
        ),
        "long_transcript",
    )

    @Test
    fun longMessage() = response(
        "Text Ana on WhatsApp",
        Response("Here's your message to Ana. Ready to send it?", "", Lang.EN, Card.Message("Ana García", LONG_BODY, MessagingApp.WHATSAPP), listOf(UiAction.CancelAction, UiAction.Confirm)),
        "Message", "long",
    )

    /** The message card's expand affordance, opened: the body grows and the panel scrolls; Send stays pinned. */
    @Test
    fun longMessageExpanded() {
        setPanel(
            PanelUiState(
                PanelPhase.Result, "Text Ana on WhatsApp",
                Response("Here's your message to Ana. Ready to send it?", "", Lang.EN, Card.Message("Ana García", LONG_BODY, MessagingApp.WHATSAPP), listOf(UiAction.CancelAction, UiAction.Confirm)),
            ),
        )
        rule.onNodeWithContentDescription("Show the whole message").performClick()
        capture("Message", "long_expanded")
    }

    @Test
    fun twelveEvents() = response(
        "What do I have this week?",
        Response(
            "You have twelve events over the next three days.", "", Lang.EN,
            Card.Events(DateRange(PanelSamples.today, PanelSamples.today.plusDays(2)), PanelSamples.events(12, es = false)),
        ),
        "Events", "twelve",
    )

    /** A long transcript, a long Spanish reply and a card at once: the content scrolls, the flower and buttons stay. */
    @Config(qualifiers = "es-rES-$PHONE")
    @Test
    fun longSpanish() = response(
        "Recuérdame que mañana por la mañana antes de salir de casa tengo que recoger la documentación del " +
            "ayuntamiento y llamar a la gestoría para confirmar la cita de la declaración trimestral",
        Response(
            "De acuerdo, te lo recordaré mañana a las 8:00, antes de que salgas de casa. También he anotado la " +
                "llamada a la gestoría para confirmar la cita de la declaración trimestral.",
            "", Lang.ES,
            Card.Reminder("Recoger la documentación del ayuntamiento y llamar a la gestoría para confirmar la cita de la declaración trimestral", PanelSamples.today.plusDays(1).atTime(8, 0)),
            listOf(UiAction.CancelAction, UiAction.Grant(CardoPermission.EXACT_ALARMS)),
        ),
        "Reminder", "long_es",
    )

    // --- font scale 2.0 -----------------------------------------------------------------------------

    @Config(qualifiers = PHONE, fontScale = 2f)
    @Test
    fun messageFont200() = card("Message", Lang.EN, "font200")

    @Config(qualifiers = PHONE, fontScale = 2f)
    @Test
    fun eventsFont200() = card("Events", Lang.EN, "font200")

    @Config(qualifiers = "es-rES-$PHONE", fontScale = 2f)
    @Test
    fun choicesFont200() = card("Choices", Lang.ES, "font200_es")

    @Config(qualifiers = PHONE, fontScale = 2f)
    @Test
    fun listeningFont200() = phase(PanelUiState(PanelPhase.Listening, transcript = "Set a timer for ten minutes and call Ana"), "listening_font200")

    // --- window sizes ------------------------------------------------------------------------------

    /** A phone on its side: the bloom steps down so the sheet keeps its room. */
    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    @Test
    fun landscape() = card("Timer", Lang.EN, "landscape")

    @Config(qualifiers = "w673dp-h841dp-xhdpi")
    @Test
    fun foldable() = card("Message", Lang.EN, "foldable")

    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    @Test
    fun tablet() = card("Events", Lang.EN, "tablet")

    @Config(qualifiers = "w280dp-h653dp-xhdpi")
    @Test
    fun narrow() = card("Message", Lang.EN, "narrow")

    // --- over a dark app, undo, arriving ------------------------------------------------------------

    @Test
    fun overADarkApp() {
        val sample = PanelSamples.samples(Lang.EN).getValue("Weather")
        setPanel(PanelUiState(PanelPhase.Result, sample.transcript, PanelSamples.response(Lang.EN, sample)), darkApp = true)
        capture("Panel", "over_dark")
    }

    @Test
    fun listeningOverADarkApp() {
        exampleTurn = 1
        setPanel(PanelUiState(PanelPhase.Listening), darkApp = true)
        capture("Panel", "listening_over_dark")
    }

    @Config(qualifiers = "es-rES-$PHONE")
    @Test
    fun undo() {
        val sample = PanelSamples.samples(Lang.ES).getValue("Note")
        phase(PanelUiState(PanelPhase.Result, sample.transcript, PanelSamples.response(Lang.ES, sample), canUndo = true), "undo_es")
    }

    /** A fifth of a second after the answer came: the reply is being said, the card is on its way, the buttons are not there yet. */
    @Test
    fun arriving() {
        val sample = PanelSamples.samples(Lang.EN).getValue("Message")
        var state by mutableStateOf(PanelUiState(PanelPhase.Thinking, sample.transcript))
        show { state }
        rule.mainClock.advanceTimeBy(1_000)
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { state = PanelUiState(PanelPhase.Result, sample.transcript, PanelSamples.response(Lang.EN, sample)) }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(200)
        rule.onRoot().captureRoboImage(screenshotPath("panel", "Panel", "arriving"))
    }

    // --- typing ------------------------------------------------------------------------------------

    @Test
    fun typeBar() {
        setPanel(PanelUiState(PanelPhase.Listening))
        rule.onNodeWithContentDescription("Type to Cardo").performClick()
        capture("Panel", "typing")
    }

    // --- helpers -----------------------------------------------------------------------------------

    private fun phase(state: PanelUiState, variant: String) {
        setPanel(state)
        capture("Panel", variant)
    }

    private fun card(name: String, lang: Lang, variant: String = lang.name.lowercase()) {
        val sample = PanelSamples.samples(lang).getValue(name)
        response(sample.transcript, PanelSamples.response(lang, sample), name, variant)
    }

    private fun response(transcript: String, response: Response, subject: String, variant: String) {
        setPanel(PanelUiState(PanelPhase.Result, transcript, response))
        capture(subject + "Card", variant)
    }

    private fun setPanel(state: PanelUiState, darkApp: Boolean = false) = show(darkApp) { state }

    private fun show(darkApp: Boolean = false, state: () -> PanelUiState) {
        rule.setContent {
            CompositionLocalProvider(LocalPanelClock provides PanelSamples.clock) {
                Box(Modifier.fillMaxSize()) {
                    Box(if (state().blurBehind) Modifier.blur(24.dp) else Modifier) { AppBehind(darkApp) }
                    AssistantPanelContent(
                        state = state(),
                        level = { 0.5f },
                        onUiAction = {},
                        onTyped = {},
                        onDismiss = {},
                        flowerFrame = ::frameFor,
                    )
                }
            }
        }
    }

    private fun capture(subject: String, variant: String) {
        rule.mainClock.advanceTimeBy(3_000)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(screenshotPath("panel", subject, variant))
    }
}

private const val PHONE = "w411dp-h891dp-xhdpi"

internal val LONG_BODY =
    "Hi Ana! Quick update: the train is stuck outside Atocha because of a signal problem, so I'm running about " +
        "twenty minutes late. Please start without me and order the croquetas for the table. If it gets any worse " +
        "I'll grab a taxi from Méndez Álvaro. Sorry again, see you very soon, and save me a seat by the window!"

/** A representative frame of each flower state: listening mid-word, thinking mid-swirl, success with its seeds up. */
internal fun frameFor(state: FlowerState): FlowerFrame = when (state) {
    FlowerState.Listening -> FlowerFrame(state, progress = 0.35f, level = 0.55f)
    FlowerState.Thinking -> FlowerFrame(state, progress = 0.4f, level = 0f)
    FlowerState.Speaking -> FlowerFrame(state, progress = 0.3f, level = 0.6f)
    FlowerState.Success -> FlowerFrame(state, progress = 0.45f, level = 0f)
    FlowerState.Error -> FlowerFrame(state, progress = 1f, level = 0f)
    else -> FlowerFrame(state, progress = 1f, level = 0f)
}

/**
 * Stand-in for the app under the panel: a light feed with images (the hardest case for text contrast), or the same
 * feed in a dark app.
 */
@Composable
internal fun AppBehind(dark: Boolean) {
    val ink = if (dark) Color(0xFFE7E9EE) else Color(0xFF2B2F38)
    val soft = if (dark) Color(0xFF3A3F4B) else Color(0xFFB8BECB)
    Column(
        Modifier.fillMaxSize().background(if (dark) Color(0xFF101114) else Color(0xFFF4F5F8)).padding(horizontal = 16.dp, vertical = 40.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(14.dp)).background(if (dark) Color(0xFF23262E) else Color(0xFFDDE1E9)))
        repeat(4) { i ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.weight(1f).aspectRatio(1.4f).clip(RoundedCornerShape(16.dp)).background(
                        Brush.linearGradient(if (i % 2 == 0) listOf(Color(0xFFFFC58A), Color(0xFFFF7E79)) else listOf(Color(0xFF8ED1FF), Color(0xFF6C8CFF))),
                    ),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(ink))
                    Box(Modifier.fillMaxWidth(0.8f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(soft))
                    Box(Modifier.fillMaxWidth(0.6f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(soft))
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}
