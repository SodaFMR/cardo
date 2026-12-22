package io.github.sodafmr.cardo.ai

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.ComposeEmail
import io.github.sodafmr.cardo.brain.schema.CreateEvent
import io.github.sodafmr.cardo.brain.schema.CreateNote
import io.github.sodafmr.cardo.brain.schema.CreateReminder
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.Recipient
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.SendMessage
import io.github.sodafmr.cardo.brain.schema.SetAlarm
import io.github.sodafmr.cardo.brain.schema.SetTimer
import io.github.sodafmr.cardo.net.ai.AiFailure
import io.github.sodafmr.cardo.net.ai.Provider
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.testing.text
import io.github.sodafmr.cardo.ui.panel.AppBehind
import io.github.sodafmr.cardo.ui.panel.AssistantPanelContent
import io.github.sodafmr.cardo.ui.panel.PanelPhase
import io.github.sodafmr.cardo.ui.panel.PanelSamples
import io.github.sodafmr.cardo.ui.panel.PanelUiState
import io.github.sodafmr.cardo.ui.panel.cards.LocalPanelClock
import io.github.sodafmr.cardo.ui.panel.frameFor
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

private class RecordingButtons : AnswerButtons {
    val pressed = mutableListOf<String>()

    override fun accept(view: AnswerView) { pressed += "accept" }
    override fun refuse(view: AnswerView) { pressed += "refuse" }
    override fun undo(view: AnswerView) { pressed += "undo" }
    override fun allow(permission: CardoPermission) { pressed += "allow $permission" }
    override fun searchTheWeb(view: AnswerView) { pressed += "search" }
    override fun again(view: AnswerView) { pressed += "again" }
    override fun openAccount() { pressed += "account" }
    override fun openUsage(provider: Provider) { pressed += "usage $provider" }
    override fun openLink(url: String) { pressed += url }
    override fun stopWork() { pressed += "stop" }
}

/** What the panel shows of an answer of the user's AI: its goldens, and what each button does. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE, application = Application::class)
class AnswerSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private val buttons = RecordingButtons()
    private val once = Recurrence(emptySet())
    private val today = PanelSamples.today

    private fun view(words: String, answer: String = "", lang: Lang = Lang.EN, progress: Progress = Progress.DONE, provider: Provider? = Provider.CHATGPT, more: AnswerView.() -> Unit = {}) =
        AnswerView(lang, provider, words, buttons).apply {
            text = answer
            this.progress = progress
            sentTo = provider
            more()
        }

    private fun show(view: AnswerView, phase: PanelPhase = PanelPhase.Result, dark: Boolean = false) {
        rule.setContent {
            CompositionLocalProvider(LocalPanelClock provides PanelSamples.clock) {
                Box(Modifier.fillMaxSize()) {
                    AppBehind(dark)
                    AssistantPanelContent(PanelUiState(phase, view.words, extra = view), { 0.5f }, onUiAction = {}, onTyped = {}, onDismiss = {}, flowerFrame = ::frameFor)
                }
            }
        }
        rule.mainClock.advanceTimeBy(3_000)
        rule.waitForIdle()
    }

    private fun shot(variant: String, view: AnswerView, phase: PanelPhase = PanelPhase.Result, dark: Boolean = false, scrollTo: String? = null) {
        show(view, phase, dark)
        if (scrollTo != null) rule.onNodeWithTag(scrollTo).performScrollTo()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onRoot().captureRoboImage(screenshotPath("ai", "Answer", variant))
    }

    // ---- goldens ---------------------------------------------------------------------------------------------------

    private val sky = "Sunlight has every colour in it. Air scatters the blue part far more than the red one, so blue light reaches you from the whole sky."
    private val cielo = "La luz del sol lleva todos los colores. El aire dispersa mucho más la parte azul que la roja, así que el azul te llega desde todo el cielo."

    @Test fun waitingEn() = shot("waiting_en", view("Why is the sky blue?", progress = Progress.WAITING), PanelPhase.Thinking)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun slowEs() = shot("slow_es", view("¿Por qué el cielo es azul?", lang = Lang.ES, progress = Progress.SLOW), PanelPhase.Thinking, dark = true)
    @Test fun textEn() = shot("text_en", view("Why is the sky blue?", sky), PanelPhase.Speaking)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun textEs() = shot("text_es", view("¿Por qué el cielo es azul?", cielo, Lang.ES), PanelPhase.Speaking, dark = true)

    private fun sourced(lang: Lang) = view(if (lang == Lang.ES) "¿Quién ganó ayer?" else "Who won last night?", if (lang == Lang.ES) "Ganó el equipo de casa por tres a uno." else "The home team won three to one.", lang) {
        sources += AnswerView.Source("Match report: three goals in the second half", "https://www.example.com/sport/report")
        sources += AnswerView.Source("Results of the day", "https://results.example.org/today")
        sources += AnswerView.Source("", "https://example.net/a")
        sources += AnswerView.Source("Table after this week", "https://example.org/table")
    }

    @Test fun sourcesEn() = shot("sources_en", sourced(Lang.EN))

    private fun plan(es: Boolean) = Offer.Plan(
        listOf(
            StepRow(CreateEvent(if (es) "Cena con Marta" else "Dinner with Marta", today.plusDays(3).atTime(21, 0), Duration.ofHours(2), false, if (es) "Casa Paco" else "The Old Mill")),
            StepRow(CreateReminder(if (es) "Comprar vino" else "Buy wine", today.plusDays(3).atTime(18, 0), once)),
            StepRow(SetAlarm(LocalTime.of(7, 30), null, Recurrence(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)), null)),
            StepRow(CreateNote(if (es) "Marta no come marisco" else "Marta does not eat seafood")).apply { wanted = false },
        ),
    )

    private val planWords = "Dinner with Marta on Friday at nine, remind me to buy wine and wake me at half past seven on Mondays and Fridays"
    private val planPalabras = "Cena con Marta el viernes a las nueve, recuérdame comprar vino y despiértame a las siete y media los lunes y los viernes"

    @Test fun planEn() = shot("plan_en", view(planWords, "Here is what I would add.") { offer = plan(false) })
    @Config(qualifiers = Devices.PHONE_ES) @Test fun planEs() = shot("plan_es", view(planPalabras, "Esto es lo que añadiría.", Lang.ES) { offer = plan(true) }, dark = true, scrollTo = AnswerTags.ACCEPT)

    @Test
    fun planDoneEn() = shot(
        "plan_done_en",
        view("Dinner with Marta on Friday at nine and wake me at half past seven", "") {
            offer = plan(false).apply {
                finished = true
                canUndo = true
                rows[0].state = StepState.FAILED
                rows[1].state = StepState.DONE
                rows[2].state = StepState.DONE
            }
            note = "I did 2 of 3."
        },
    )

    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f)
    @Test
    fun planFont200Es() = shot("plan_font200_es", view(planPalabras, "", Lang.ES) { offer = plan(true) }, scrollTo = AnswerTags.ACCEPT)

    @Test
    fun messageEn() = shot("message_en", view("Tell Ana I am running late", "I wrote this for Ana.") { offer = Offer.Alone(SendMessage(Recipient.Contact("Ana"), "I am running ten minutes late. Order without me!", MessagingApp.ANY, drafted = true)) })

    @Config(qualifiers = Devices.PHONE_ES)
    @Test
    fun dotEs() = shot("dot_es", view("Dile a mi dot que reserve mesa para dos el viernes", "", Lang.ES, provider = null) {
        note = "Aquí tienes el correo para tu dot. Lo envías tú desde tu aplicación de correo."
        offer = Offer.Alone(ComposeEmail("mia@dotmail.com", "Reserve mesa para dos el viernes", "Reserve mesa para dos el viernes"))
    }, dark = true)

    private val picture: ByteArray by lazy {
        val bitmap = Bitmap.createBitmap(411, 891, Bitmap.Config.ARGB_8888)
        val paint = Paint()
        Canvas(bitmap).apply {
            drawColor(Color.WHITE)
            for (line in 0 until 14) {
                paint.color = if (line % 4 == 0) Color.DKGRAY else Color.LTGRAY
                drawRect(24f, 60f + line * 56, if (line % 3 == 2) 260f else 380f, 84f + line * 56, paint)
            }
        }
        CardoAi.jpeg(bitmap)
    }

    @Test fun screenEn() = shot("screen_en", view("What's on my screen?") { sentTo = null; offer = Offer.Screen(picture, words); note = "Check the picture before it goes to ChatGPT." }, scrollTo = AnswerTags.ACCEPT)

    @Config(qualifiers = Devices.PHONE_ES)
    @Test
    fun workEs() = shot("work_es", view("Hazme una calculadora de propinas", "La hago ahora.", Lang.ES) { work = Work("Calculadora de propinas", null, Lang.ES).apply { become(WorkState.Writing(6_500)) } }, PanelPhase.Thinking)

    @Test
    fun workMuteEn() = shot("work_mute_en", view("Build me a tip calculator", "I am starting on it.") { work = Work("Tip calculator", null, Lang.EN); mute = true }, PanelPhase.Thinking)

    @Test
    fun documentEn() = shot("document_en", view("Write me a packing list as a document", "Here is a list for a week.") {
        offer = Offer.Document("Packing list", (1..20).joinToString("\n") { "– Thing number $it" })
    })

    @Test fun limitEn() = shot("limit_en", view("Why is the sky blue?") { trouble = AiFailure.LIMIT_REACHED }, PanelPhase.Error)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun unreachableEs() = shot("unreachable_es", view("¿Por qué el cielo es azul?", lang = Lang.ES) { trouble = AiFailure.NO_CONNECTION }, PanelPhase.Error, dark = true)
    @Test fun brokenEn() = shot("broken_en", view("Tell me a story", "Once upon a time there was a thistle that", progress = Progress.INCOMPLETE))
    @Config(qualifiers = Devices.TABLET) @Test fun tabletEn() = shot("tablet_en", view(planWords, "Here is what I would add.") { offer = plan(false) })
    @Config(qualifiers = Devices.LANDSCAPE_ES) @Test fun landscapeEs() = shot("landscape_es", view("¿Por qué el cielo es azul?", cielo, Lang.ES))

    // ---- what it does ----------------------------------------------------------------------------------------------

    @Test
    fun theLabelIsAlwaysThereAndTheButtonsSayWhatIsLeft() {
        val view = view("x", "y") { offer = plan(false) }
        show(view)
        rule.onNodeWithTag(AnswerTags.SENT_TO).assertExists()
        rule.onNodeWithText(text(R.string.ai_plan_accept_many, 3)).assertExists()
        rule.onNodeWithTag(AnswerTags.step(0)).performScrollTo().assertIsOn().performClick()
        rule.onNodeWithTag(AnswerTags.step(0)).assertIsOff()
        rule.onNodeWithTag(AnswerTags.step(1)).performScrollTo().performClick()
        rule.onNodeWithText(text(R.string.ai_plan_accept_one)).performScrollTo().performClick()
        assertEquals(listOf("accept"), buttons.pressed)
        assertFalse((view.offer as Offer.Plan).rows[0].wanted)
        // With nothing left there is nothing to accept.
        rule.onNodeWithTag(AnswerTags.step(2)).performScrollTo().performClick()
        rule.onNodeWithTag(AnswerTags.ACCEPT).assertDoesNotExist()
        rule.onNodeWithTag(AnswerTags.REFUSE).performScrollTo().performClick()
        assertEquals(listOf("accept", "refuse"), buttons.pressed)
    }

    @Test
    fun aPictureThatWaitsForATapIsNotCalledSent() {
        val view = view("What's on my screen?") { sentTo = null; offer = Offer.Screen(picture, words) }
        show(view)
        rule.onNodeWithTag(AnswerTags.SENT_TO).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.ai_screen_body, "ChatGPT")).assertExists()
        rule.onNodeWithTag(AnswerTags.ACCEPT).performScrollTo().performClick()
        assertEquals(listOf("accept"), buttons.pressed)
    }

    @Test
    fun atALimitTheMainButtonLeadsToTheProviderAndTheWayOutIsThere() {
        show(view("x") { trouble = AiFailure.LIMIT_REACHED }, PanelPhase.Error)
        rule.onNodeWithTag(AnswerTags.ACCEPT).performClick()
        rule.onNodeWithTag(AnswerTags.SEARCH).assertIsDisplayed().performClick()
        assertEquals(listOf("usage CHATGPT", "search"), buttons.pressed)
    }

    @Test
    fun aSourceOpensItsPage() {
        show(sourced(Lang.EN))
        rule.onNodeWithText("Table after this week").assertDoesNotExist()
        rule.onNodeWithText(text(R.string.ai_more_sources)).performScrollTo().performClick()
        rule.onNodeWithText("Table after this week", useUnmergedTree = true).performScrollTo().performClick()
        assertEquals(listOf("https://example.org/table"), buttons.pressed)
    }

    @Test
    fun theWorkCanBeStoppedFromTheSheet() {
        show(view("x") { work = Work("Tips", null, Lang.EN) }, PanelPhase.Thinking)
        rule.onNodeWithTag(AnswerTags.STOP).performScrollTo().performClick()
        assertEquals(listOf("stop"), buttons.pressed)
    }

    @Test
    fun withoutNotificationsTheSheetOffersToAllowThem() {
        show(view("x") { work = Work("Tips", null, Lang.EN); mute = true }, PanelPhase.Thinking)
        rule.onNodeWithTag(AnswerTags.NOTIFY).performScrollTo().performClick()
        rule.onNodeWithTag(AnswerTags.STOP).performScrollTo().performClick()
        assertEquals(listOf("allow NOTIFICATIONS_POST", "stop"), buttons.pressed)
    }

    @Test
    fun aTimerIsShownToTheSecond() {
        show(view("x") { offer = Offer.Plan(listOf(StepRow(SetTimer(Duration.ofSeconds(3_905), "Oven")))) })
        rule.onNodeWithText("1\u00A0h 5\u00A0min 5\u00A0s", useUnmergedTree = true).assertExists()
    }
}
