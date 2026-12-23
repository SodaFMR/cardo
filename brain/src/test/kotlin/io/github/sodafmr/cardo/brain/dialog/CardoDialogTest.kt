package io.github.sodafmr.cardo.brain.dialog

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.firstWording
import io.github.sodafmr.cardo.brain.alarmSet
import io.github.sodafmr.cardo.brain.nlu.CommandBuilder
import io.github.sodafmr.cardo.brain.nlu.Interpretation
import io.github.sodafmr.cardo.brain.nlu.KeywordUnderstanding
import io.github.sodafmr.cardo.brain.nlu.SlotSpan
import io.github.sodafmr.cardo.brain.nlu.Understanding
import io.github.sodafmr.cardo.brain.respond.ResponseWriter
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.brain.timerSet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

class CardoDialogTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 11, 4, 10, 15).atZone(zone).toInstant(), zone)
    private val keywords = KeywordUnderstanding(CommandBuilder(clock))

    /** A second writer for expected replies; it is only random for canned chitchat, which these tests do not compare. */
    /** What the dialog should say; a new writer each time, because one does not repeat its wording. */
    private val expect get() = ResponseWriter(clock, firstWording)

    private val oneOff = Recurrence(emptySet())
    private val tomorrow = LocalDate.of(2026, 11, 5)
    private val anaLopez = Choice("11", "Ana López", null)
    private val anaGarcia = Choice("12", "Ana García", null)
    private val anaMobile = Choice("21", "Ana López", "612 345 678", NumberLabel.MOBILE)
    private val anaHome = Choice("22", "Ana López", "915 555 555", NumberLabel.HOME)

    private fun dialog(
        voice: Boolean = false,
        lang: Lang = Lang.EN,
        understanding: Understanding = keywords,
    ): CardoDialog = CardoDialog(understanding, ResponseWriter(clock, firstWording), clock).also { it.start(SessionInfo(wokenByVoice = voice, locked = false, lang = lang)) }

    private fun reply(response: io.github.sodafmr.cardo.brain.schema.Response, listen: Boolean) = Turn.Reply(response, listen)

    /** An answer that leaves the short listening window open. */
    private fun followUp(response: io.github.sodafmr.cardo.brain.schema.Response, canUndo: Boolean = false) = Turn.Reply(response, listen = true, followUp = true, canUndo = canUndo)

    private fun run(command: Command, chosen: Choice? = null, confirmed: Boolean = false) = Turn.Run(command, chosen, confirmed)

    private fun minutes(n: Long) = Duration.ofMinutes(n)

    private val textMum = SendMessage(Recipient.Contact("mum"), "i'm late", MessagingApp.SMS)

    // ---- scripted conversations ------------------------------------------------------------------------

    @Test
    fun `a Spanish timer runs and its result is answered in Spanish`() {
        val d = dialog(lang = Lang.ES)
        assertEquals(run(SetTimer(minutes(10), null)), d.onUtterance("pon un temporizador de diez minutos"))
        val outcome = timerSet(minutes(10), null)
        assertEquals(followUp(expect.done(outcome, Lang.ES), canUndo = true), d.onResult(ActionResult.Done(outcome)))
    }

    @Test
    fun `call Ana, two contacts, the second one`() {
        val d = dialog()
        val call = CallContact("ana", null, false)
        assertEquals(run(call), d.onUtterance("call Ana"))
        val options = listOf(anaLopez, anaGarcia)
        assertEquals(reply(expect.askChoice("contact", options, Lang.EN), true), d.onResult(ActionResult.NeedsChoice("contact", options)))
        assertEquals(run(call, chosen = anaGarcia), d.onUtterance("the second one"))
    }

    @Test
    fun `a message is read back and a yes sends it confirmed`() {
        val d = dialog()
        assertEquals(run(textMum), d.onUtterance("text mum I'm late"))
        val preview = Outcome.MessageSent("Mamá", MessagingApp.SMS)
        assertEquals(reply(expect.confirm(textMum, preview, Lang.EN), true), d.onResult(ActionResult.NeedsConfirmation(textMum, preview)))
        assertEquals(run(textMum, confirmed = true), d.onUtterance("yes"))
    }

    @Test
    fun `a reminder without a time runs without one`() {
        assertEquals(run(CreateReminder("buy milk", null, oneOff)), dialog().onUtterance("remind me to buy milk"))
    }

    @Test
    fun `a new command while a slot is pending switches to it`() {
        val d = dialog()
        d.onUtterance("add dentist to my calendar")
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("set a timer for 5 minutes"))
        // The old question is gone: the timer's result is answered normally.
        val outcome = timerSet(minutes(5), null)
        assertEquals(followUp(expect.done(outcome, Lang.EN), canUndo = true), d.onResult(ActionResult.Done(outcome)))
    }

    @Test
    fun `hey cardo alone answers Yes and listens`() {
        assertEquals(reply(expect.listening(Lang.EN), true), dialog(voice = true).onUtterance("hey cardo"))
        assertEquals(reply(expect.listening(Lang.EN), true), dialog(voice = false).onUtterance("Hey Cardo"))
    }

    @Test
    fun `ricardo is not a wake word - out of scope in a gesture session, silent close in a voice session`() {
        val gesture = dialog(voice = false, lang = Lang.ES)
        assertEquals(reply(expect.outOfScope(Lang.ES), true), gesture.onUtterance("ricardo dice hola"))
        assertEquals(Turn.Close, dialog(voice = true, lang = Lang.ES).onUtterance("ricardo dice hola"))
    }

    @Test
    fun `two empty transcripts - the second offers typing`() {
        val d = dialog()
        assertEquals(reply(expect.notHeard(1, Lang.EN), true), d.onUtterance(""))
        val second = d.onUtterance("  ")
        assertEquals(reply(expect.notHeard(2, Lang.EN), true), second)
        assertTrue(UiAction.Type in (second as Turn.Reply).response.buttons)
        assertEquals(reply(expect.listening(Lang.EN), false), d.onUiAction(UiAction.Type))
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("set a timer for 5 minutes"))
    }

    @Test
    fun `a 0_7 intent asks between the top two and a pick runs it`() {
        val d = dialog(understanding = fixed("timer or alarm for 5 minutes", 0.7f, "timer.set", "alarm.set", SetTimer(minutes(5), null)))
        assertEquals(reply(expect.askIntent("timer.set", "alarm.set", Lang.EN), true), d.onUtterance("timer or alarm for 5 minutes"))
        assertEquals(run(SetTimer(minutes(5), null)), d.onUiAction(UiAction.Pick(Choice("timer.set", "set a timer", null))))
    }

    @Test
    fun `repeat replays the last reply identically`() {
        val d = dialog()
        val asked = d.onUtterance("add dentist to my calendar")
        assertSame(asked, d.onUtterance("repeat"))
        assertEquals(asked, d.onUtterance("say that again"))
        // The question is still pending after the repeat.
        assertEquals(run(CreateEvent("dentist", LocalDateTime.of(2026, 11, 4, 17, 0), null, false, null)), d.onUtterance("at 5 pm"))
    }

    @Test
    fun `never mind during a confirmation cancels, then everything closes until start`() {
        val d = dialog()
        d.onUtterance("text mum I'm late")
        d.onResult(ActionResult.NeedsConfirmation(textMum, null))
        assertEquals(reply(expect.cancelled(Lang.EN), false), d.onUtterance("never mind"))
        assertEquals(Turn.Close, d.onUtterance("yes"))
        assertEquals(Turn.Close, d.onUiAction(UiAction.Confirm))
        d.start(SessionInfo(wokenByVoice = false, locked = false, lang = Lang.EN))
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("set a timer for 5 minutes"))
    }

    // ---- wake words -----------------------------------------------------------------------------------------------

    @Test
    fun `repeated wake phrases are all stripped`() {
        assertEquals(reply(expect.listening(Lang.EN), true), dialog(voice = true).onUtterance("hey cardo hey cardo"))
        assertEquals(run(SetTimer(minutes(5), null)), dialog(voice = true).onUtterance("hey cardo, cardo, set a timer for 5 minutes"))
    }

    @Test
    fun `a voice session wakes only with the phrase of its language`() {
        assertEquals(reply(expect.listening(Lang.ES), true), dialog(voice = true, lang = Lang.ES).onUtterance("Oye Cardo"))
        assertEquals(Turn.Close, dialog(voice = true, lang = Lang.EN).onUtterance("Oye Cardo"))
        assertEquals(Turn.Close, dialog(voice = true, lang = Lang.ES).onUtterance("hey cardo"))
        for (lang in Lang.entries) for (text in listOf("cardo", "ricardo", "oye ricardo dice hola", "hey ricardo")) {
            assertEquals(Turn.Close, dialog(voice = true, lang = lang).onUtterance(text), "$lang $text")
        }
    }

    @Test
    fun `the bare name wakes a voice session only with the setting on`() {
        val d = CardoDialog(keywords, ResponseWriter(clock, firstWording), clock)
        d.start(SessionInfo(wokenByVoice = true, locked = false, lang = Lang.EN, bareWakeWord = true))
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("cardo set a timer for 5 minutes"))
        d.start(SessionInfo(wokenByVoice = true, locked = false, lang = Lang.EN, bareWakeWord = true))
        assertEquals(Turn.Close, d.onUtterance("ricardo set a timer for 5 minutes"))
    }

    @Test
    fun `an answer that starts with the plant's name keeps it`() {
        val d = dialog(lang = Lang.ES, understanding = fixed("busca", 0.9f, "web.search", "out_of_scope", WebSearch(null)))
        assertEquals(reply(expect.ask("search_query", WebSearch(null), Lang.ES), true), d.onUtterance("busca"))
        assertEquals(run(WebSearch("cardo mariano")), d.onUtterance("cardo mariano"))
    }

    @Test
    fun `a voice session needs the wake word on the first utterance only`() {
        assertEquals(Turn.Close, dialog(voice = true).onUtterance("set a timer for 5 minutes"))
        assertEquals(Turn.Close, dialog(voice = true).onUtterance(""))
        val d = dialog(voice = true)
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("hey cardo set a timer for 5 minutes"))
        d.onResult(ActionResult.Done(timerSet(minutes(5), null)))
        assertEquals(run(SetTimer(minutes(10), null)), d.onUtterance("set a timer for 10 minutes"))
    }

    @Test
    fun `a voice session answers a follow-up after the wake word alone`() {
        val d = dialog(voice = true)
        d.onUtterance("hey cardo")
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("set a timer for 5 minutes"))
    }

    @Test
    fun `a gesture session needs no wake word and still strips one`() {
        assertEquals(run(SetTimer(minutes(5), null)), dialog().onUtterance("set a timer for 5 minutes"))
        assertEquals(run(SetTimer(minutes(5), null)), dialog().onUtterance("cardo set a timer for 5 minutes"))
    }

    @Test
    fun `replies use the session language`() {
        assertEquals(reply(expect.notHeard(1, Lang.ES), true), dialog(lang = Lang.ES).onUtterance(""))
    }

    // ---- slots -----------------------------------------------------------------------------------------------------

    @Test
    fun `a stated date is kept when the time arrives`() {
        val d = dialog(lang = Lang.ES)
        val asked = d.onUtterance("añade dentista a mi calendario mañana")
        assertEquals(reply(expect.ask("datetime", CreateEvent("dentista", null, null, false, null), Lang.ES), true), asked)
        val event = CreateEvent("dentista", LocalDateTime.of(2026, 11, 5, 17, 0), null, false, null)
        assertEquals(reply(expect.confirm(event, null, Lang.ES), true), d.onUtterance("a las 5"))
        assertEquals(run(event, confirmed = true), d.onUtterance("sí"))
    }

    @Test
    fun `an event with a date but no time asks when`() {
        val d = dialog()
        val asked = d.onUtterance("add dentist to my calendar tomorrow")
        assertEquals(reply(expect.ask("datetime", CreateEvent("dentist", null, null, false, null), Lang.EN), true), asked)
        assertEquals(run(CreateEvent("dentist", LocalDateTime.of(2026, 11, 5, 10, 0), null, false, null)), d.onUtterance("at 10 am"))
    }

    @Test
    fun `a bare duration stays an answer to a duration question`() {
        val d = dialog()
        assertEquals(reply(expect.ask("duration", SetTimer(null, null), Lang.EN), true), d.onUtterance("set a timer"))
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("5 minutes"))
        val es = dialog(lang = Lang.ES)
        es.onUtterance("pon un temporizador")
        assertEquals(run(SetTimer(minutes(5), null)), es.onUtterance("cinco minutos"))
    }

    @Test
    fun `a free-text slot takes the raw answer`() {
        val d = dialog()
        val asked = d.onUtterance("text ana")
        assertEquals(reply(expect.ask("message_body", SendMessage(Recipient.Contact("ana"), null, MessagingApp.SMS), Lang.EN), true), asked)
        assertEquals(run(SendMessage(Recipient.Contact("ana"), "running late", MessagingApp.SMS)), d.onUtterance("running late"))
    }

    @Test
    fun `a command that lost its first sound is put right, and a message is not`() {
        val d = dialog()
        assertEquals("Set a reminder to call mom", d.heard("that a reminder to call mom"))
        d.onUtterance("text ana")
        assertEquals("That a reminder to call mom", d.heard("that a reminder to call mom"))
        assertEquals(run(SendMessage(Recipient.Contact("ana"), "that a reminder to call mom", MessagingApp.SMS)), d.onUtterance("that a reminder to call mom"))
    }

    @Test
    fun `a number given for the recipient is a phone number`() {
        val d = dialog()
        assertEquals(reply(expect.ask("contact", SendMessage(null, null, MessagingApp.SMS), Lang.EN), true), d.onUtterance("write a message"))
        assertEquals(reply(expect.ask("message_body", SendMessage(null, null, MessagingApp.SMS), Lang.EN), true), d.onUtterance("612 345 678"))
        assertEquals(run(SendMessage(Recipient.Number("612345678"), "on my way", MessagingApp.SMS)), d.onUtterance("on my way"))
    }

    @Test
    fun `missing slots are asked one at a time`() {
        val untitled = CreateEvent(null, null, null, false, null)
        val d = dialog(understanding = fixed("create an event", 0.9f, "calendar.create", "out_of_scope", untitled))
        assertEquals(reply(expect.ask("event_title", untitled, Lang.EN), true), d.onUtterance("create an event"))
        assertEquals(reply(expect.ask("datetime", CreateEvent("dinner", null, null, false, null), Lang.EN), true), d.onUtterance("dinner"))
        assertEquals(run(CreateEvent("dinner", LocalDateTime.of(2026, 11, 4, 21, 0), null, false, null)), d.onUtterance("at 9 pm"))
    }

    @Test
    fun `an alarm without a time asks for it`() {
        val d = dialog()
        assertEquals(reply(expect.ask("datetime", SetAlarm(null, null, oneOff, null), Lang.EN), true), d.onUtterance("set an alarm"))
        assertEquals(run(SetAlarm(LocalTime.of(19, 0), LocalDate.of(2026, 11, 4), oneOff, null)), d.onUtterance("at 7 pm"))
    }

    @Test
    fun `an answer that does not parse is asked once more, then offers typing and stays pending`() {
        val d = dialog()
        val asked = d.onUtterance("set a timer")
        assertEquals(asked, d.onUtterance("banana"))
        val typing = d.onUtterance("banana")
        assertEquals(reply(expect.notHeard(2, Lang.EN), true), typing)
        assertTrue(UiAction.Type in (typing as Turn.Reply).response.buttons)
        // The question is still pending: a duration is still the answer.
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("5 minutes"))
    }

    @Test
    fun `a third unusable answer gives up and ends the session`() {
        val d = dialog()
        d.onUtterance("set a timer")
        d.onUtterance("banana")
        d.onUtterance("banana")
        assertEquals(reply(expect.cancelled(Lang.EN), false), d.onUtterance("banana"))
        assertEquals(Turn.Close, d.onUtterance("5 minutes"))
    }

    @Test
    fun `typing after the not-heard offer still answers the pending question`() {
        val d = dialog()
        d.onUtterance("set a timer")
        d.onUtterance("banana")
        d.onUtterance("banana")
        assertEquals(reply(expect.listening(Lang.EN), false), d.onUiAction(UiAction.Type))
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("5 minutes"))
    }

    @Test
    fun `a full match with no command and a missing required slot asks for it`() {
        val d = dialog(understanding = fixed("open", 0.9f, "app.open", "out_of_scope", null))
        assertEquals(reply(expect.ask("app_name", OpenApp(null), Lang.EN), true), d.onUtterance("open"))
    }

    @Test
    fun `a full match with no command and nothing missing is not heard`() {
        val d = dialog(understanding = fixed("silence it", 0.9f, "device.ringer", "out_of_scope", null))
        assertEquals(reply(expect.notHeard(1, Lang.EN), true), d.onUtterance("silence it"))
    }

    @Test
    fun `an answer replaces what was heard for that value before`() {
        val span = SlotSpan("duration", "the pasta", 16, 25)
        val timer = dialog(understanding = fixed("set a timer for the pasta", 0.9f, "timer.set", "out_of_scope", SetTimer(null, null), listOf(span)))
        assertEquals(reply(expect.ask("duration", SetTimer(null, null), Lang.EN), true), timer.onUtterance("set a timer for the pasta"))
        assertEquals(run(SetTimer(minutes(10), null)), timer.onUtterance("10 minutes"))

        val alarm = dialog(lang = Lang.ES)
        assertEquals(reply(expect.ask("datetime", SetAlarm(null, null, oneOff, null), Lang.ES), true), alarm.onUtterance("pon una alarma para luego"))
        assertEquals(run(SetAlarm(LocalTime.of(7, 0), tomorrow, oneOff, null)), alarm.onUtterance("a las 7 de la mañana"))
    }

    @Test
    fun `a stated day stays unless the answer names another one`() {
        val d = dialog(lang = Lang.ES)
        d.onUtterance("añade dentista a mi calendario mañana")
        val friday = CreateEvent("dentista", LocalDateTime.of(2026, 11, 6, 17, 30), null, false, null)
        assertEquals(run(friday), d.onUtterance("el viernes a las 17:30"))
    }

    @Test
    fun `an event whose time was guessed is read back first`() {
        val guessed = CreateEvent("dentist", LocalDateTime.of(2026, 11, 5, 16, 0), null, false, null)
        fun asked() = dialog().also { assertEquals(reply(expect.confirm(guessed, null, Lang.EN), true), it.onUtterance("add dentist tomorrow afternoon to my calendar")) }
        assertEquals(run(guessed, confirmed = true), asked().onUtterance("yes"))
        assertEquals(run(guessed, confirmed = true), asked().onUiAction(UiAction.Confirm))
        assertEquals(reply(expect.cancelled(Lang.EN), false), asked().onUtterance("no"))
        assertEquals(run(guessed), dialog().onUtterance("add dentist tomorrow at 4 pm to my calendar"))
        // The same with a time that came as an answer.
        val answered = dialog()
        answered.onUtterance("add dentist to my calendar tomorrow")
        assertEquals(reply(expect.confirm(guessed.copy(start = LocalDateTime.of(2026, 11, 5, 17, 0)), null, Lang.EN), true), answered.onUtterance("at 5"))
        assertEquals(run(guessed.copy(start = LocalDateTime.of(2026, 11, 5, 17, 0)), confirmed = true), answered.onUtterance("yes"))
    }

    @Test
    fun `small talk does not drop a pending choice or confirmation`() {
        for (words in listOf("thanks", "hello", "who are you", "what can you do")) {
            val confirming = dialog()
            confirming.onUtterance("text mum I'm late")
            confirming.onResult(ActionResult.NeedsConfirmation(textMum, null))
            assertEquals(reply(expect.confirmAgain(textMum, null, Lang.EN), true), confirming.onUtterance(words), words)
            assertEquals(run(textMum, confirmed = true), confirming.onUtterance("yes"), words)

            val choosing = dialog()
            choosing.onUtterance("call Ana")
            val options = choosing.onResult(ActionResult.NeedsChoice("contact", listOf(anaLopez, anaGarcia)))
            assertEquals(options, choosing.onUtterance(words), words)
            assertEquals(run(CallContact("ana", null, false), chosen = anaGarcia), choosing.onUtterance("the second one"), words)
        }
    }

    @Test
    fun `an ordinal or a number label picks even when it sounds like a command`() {
        fun pending(text: String, lang: Lang, options: List<Choice>): CardoDialog =
            dialog(lang = lang, understanding = fixed(text, 0.95f, "app.open", "out_of_scope", OpenApp(text))).also {
                it.onUtterance(if (lang == Lang.EN) "call Ana" else "llama a Ana")
                it.onResult(ActionResult.NeedsChoice("contact", options))
            }
        val numbers = listOf(anaMobile, anaHome)
        val call = CallContact("ana", null, false)
        assertEquals(run(call, chosen = anaGarcia), pending("the second one", Lang.EN, listOf(anaLopez, anaGarcia)).onUtterance("the second one"))
        for (text in listOf("al de casa", "la de casa", "llama al de casa")) assertEquals(run(call, chosen = anaHome), pending(text, Lang.ES, numbers).onUtterance(text), text)
        assertEquals(run(call, chosen = anaHome), pending("call her at home", Lang.EN, numbers).onUtterance("call her at home"))
        // A label word inside another request is not a pick.
        assertEquals(run(Directions("home", TravelMode.DRIVING)), pending("x", Lang.EN, numbers).onUtterance("take me home"))
    }

    // ---- choices and confirmations ---------------------------------------------------------------------------------

    @Test
    fun `choices match ordinals, number labels, option labels and picks`() {
        fun pending(options: List<Choice>): CardoDialog = dialog().also {
            it.onUtterance("call Ana")
            it.onResult(ActionResult.NeedsChoice("contact", options))
        }
        val call = CallContact("ana", null, false)
        val two = listOf(anaLopez, anaGarcia)
        assertEquals(run(call, chosen = anaLopez), pending(two).onUtterance("the first one"))
        assertEquals(run(call, chosen = anaGarcia), pending(two).onUtterance("the last one"))
        assertEquals(run(call, chosen = anaGarcia), pending(two).onUtterance("2"))
        assertEquals(run(call, chosen = anaGarcia), pending(two).onUtterance("Ana García"))
        assertEquals(run(call, chosen = anaGarcia), pending(two).onUtterance("garcia"))
        assertEquals(run(call, chosen = anaLopez), pending(two).onUiAction(UiAction.Pick(anaLopez)))
        val numbers = listOf(anaMobile, anaHome)
        assertEquals(run(call, chosen = anaHome), pending(numbers).onUtterance("home"))
        assertEquals(run(call, chosen = anaMobile), pending(numbers).onUtterance("the mobile"))
        assertEquals(run(call, chosen = anaHome), pending(numbers).onUtterance("landline"))
    }

    @Test
    fun `an unmatched choice is asked once more, then offers typing and stays pending`() {
        val d = dialog()
        d.onUtterance("call Ana")
        val options = listOf(anaLopez, anaGarcia)
        val asked = d.onResult(ActionResult.NeedsChoice("contact", options))
        assertEquals(asked, d.onUtterance("the purple one"))
        assertEquals(reply(expect.notHeard(2, Lang.EN), true), d.onUtterance("the purple one"))
        assertEquals(run(CallContact("ana", null, false), chosen = anaGarcia), d.onUtterance("the second one"))
        val gaveUp = dialog()
        gaveUp.onUtterance("call Ana")
        gaveUp.onResult(ActionResult.NeedsChoice("contact", options))
        repeat(2) { gaveUp.onUtterance("the purple one") }
        assertEquals(reply(expect.cancelled(Lang.EN), false), gaveUp.onUtterance("the purple one"))
    }

    @Test
    fun `an unclear answer to a confirmation is asked once more, then it cancels`() {
        fun pending() = dialog().also {
            it.onUtterance("text mum I'm late")
            it.onResult(ActionResult.NeedsConfirmation(textMum, null))
            assertEquals(reply(expect.confirmAgain(textMum, null, Lang.EN), true), it.onUtterance("banana"))
        }
        assertEquals(run(textMum, confirmed = true), pending().onUtterance("yes"))
        assertEquals(reply(expect.cancelled(Lang.EN), false), pending().onUtterance("banana"))
    }

    @Test
    fun `only a sure yes confirms`() {
        for ((words, confidence) in listOf("yes" to 0.6f, "he said yes" to 0.99f)) {
            val d = dialog(understanding = fixed(words, confidence, "cardo.yes", "out_of_scope", null))
            d.onUtterance("text mum I'm late")
            d.onResult(ActionResult.NeedsConfirmation(textMum, null))
            assertEquals(reply(expect.confirmAgain(textMum, null, Lang.EN), true), d.onUtterance(words), words)
        }
    }

    @Test
    fun `a choice then a confirmation keeps the chosen option`() {
        val d = dialog()
        val send = SendMessage(Recipient.Contact("ana"), "hello", MessagingApp.SMS)
        assertEquals(run(send), d.onUtterance("text ana hello"))
        d.onResult(ActionResult.NeedsChoice("contact", listOf(anaLopez, anaGarcia)))
        assertEquals(run(send, chosen = anaLopez), d.onUtterance("the first one"))
        d.onResult(ActionResult.NeedsConfirmation(send, Outcome.MessageSent("Ana López", MessagingApp.SMS)))
        assertEquals(run(send, chosen = anaLopez, confirmed = true), d.onUtterance("yes"))
    }

    @Test
    fun `a confirmation is accepted by the Confirm button and refused by no or CancelAction`() {
        fun pending(): CardoDialog = dialog().also {
            it.onUtterance("text mum I'm late")
            it.onResult(ActionResult.NeedsConfirmation(textMum, null))
        }
        assertEquals(run(textMum, confirmed = true), pending().onUiAction(UiAction.Confirm))
        assertEquals(reply(expect.cancelled(Lang.EN), false), pending().onUtterance("no"))
        assertEquals(reply(expect.cancelled(Lang.EN), false), pending().onUiAction(UiAction.CancelAction))
        assertEquals(run(textMum, confirmed = true), pending().onUtterance("yes please"))
    }

    // ---- new requests while something is pending -------------------------------------------------------------------

    @Test
    fun `a new command replaces a pending choice`() {
        val d = dialog()
        d.onUtterance("call Ana")
        d.onResult(ActionResult.NeedsChoice("contact", listOf(anaMobile, anaHome)))
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("set a timer for 5 minutes"))
    }

    @Test
    fun `a new command replaces a pending confirmation`() {
        val d = dialog()
        d.onUtterance("text mum I'm late")
        d.onResult(ActionResult.NeedsConfirmation(textMum, null))
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("set a timer for 5 minutes"))
    }

    @Test
    fun `a free-text answer is always the slot value, even when it sounds like a command`() {
        val d = dialog()
        d.onUtterance("text ana")
        val body = SendMessage(Recipient.Contact("ana"), "call me later", MessagingApp.SMS)
        assertEquals(run(body), d.onUtterance("call me later"))
        d.onResult(ActionResult.NeedsConfirmation(body, null))
        assertEquals(run(body, confirmed = true), d.onUtterance("yes"))

        val timer = dialog()
        timer.onUtterance("text ana")
        assertEquals(run(SendMessage(Recipient.Contact("ana"), "set a timer for 5 minutes", MessagingApp.SMS)), timer.onUtterance("set a timer for 5 minutes"))

        val note = dialog()
        note.onUtterance("remind me")
        assertEquals(run(CreateReminder("call Ana", null, oneOff)), note.onUtterance("call Ana"))
    }

    @Test
    fun `a free-text answer like no worries stays the body`() {
        val d = dialog(understanding = fixed("no worries", 0.6f, "cardo.no", "out_of_scope", null))
        d.onUtterance("text ana")
        assertEquals(run(SendMessage(Recipient.Contact("ana"), "no worries", MessagingApp.SMS)), d.onUtterance("no worries"))
        val keywordsOnly = dialog()
        keywordsOnly.onUtterance("text ana")
        assertEquals(run(SendMessage(Recipient.Contact("ana"), "no worries", MessagingApp.SMS)), keywordsOnly.onUtterance("no worries"))
    }

    @Test
    fun `a free-text question still honours a full cancel, no or repeat`() {
        val cancel = dialog()
        cancel.onUtterance("text ana")
        assertEquals(reply(expect.cancelled(Lang.EN), false), cancel.onUtterance("cancel"))
        val no = dialog()
        no.onUtterance("text ana")
        assertEquals(reply(expect.cancelled(Lang.EN), false), no.onUtterance("no"))
        val again = dialog()
        val asked = again.onUtterance("text ana")
        assertSame(asked, again.onUtterance("repeat"))
    }

    @Test
    fun `a new command replaces a pending structured question`() {
        val d = dialog()
        assertEquals(reply(expect.ask("contact", SendMessage(null, null, MessagingApp.SMS), Lang.EN), true), d.onUtterance("write a message"))
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("set a timer for 5 minutes"))
    }

    @Test
    fun `cancel during a slot question cancels`() {
        val d = dialog()
        d.onUtterance("set a timer")
        assertEquals(reply(expect.cancelled(Lang.EN), false), d.onUtterance("forget it"))
        assertEquals(Turn.Close, d.onUtterance("5 minutes"))
    }

    // ---- confidence ------------------------------------------------------------------------------------------------

    @Test
    fun `a low-confidence pick of the second intent builds its command`() {
        val d = dialog(understanding = fixed("timer or alarm", 0.7f, "timer.set", "alarm.set", SetTimer(null, null)))
        d.onUtterance("timer or alarm")
        assertEquals(reply(expect.ask("datetime", SetAlarm(null, null, oneOff, null), Lang.EN), true), d.onUtterance("the second one"))
    }

    @Test
    fun `a low-confidence pick can be said as the intent phrase`() {
        val d = dialog(understanding = fixed("timer or alarm", 0.7f, "timer.set", "alarm.set", SetTimer(minutes(5), null)))
        d.onUtterance("timer or alarm")
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("a timer"))
    }

    @Test
    fun `a low-confidence intent against out of scope is a yes-no question`() {
        val d = dialog(understanding = fixed("maybe a timer", 0.6f, "timer.set", "out_of_scope", SetTimer(minutes(5), null)))
        assertEquals(reply(expect.askIntent("timer.set", "out_of_scope", Lang.EN), true), d.onUtterance("maybe a timer"))
        assertEquals(run(SetTimer(minutes(5), null)), d.onUtterance("yes"))
    }

    @Test
    fun `out of scope accepted runs a web search for the user's text`() {
        val d = dialog()
        assertEquals(reply(expect.outOfScope(Lang.EN), true), d.onUtterance("Ricardo dice hola"))
        assertEquals(run(WebSearch("Ricardo dice hola")), d.onUtterance("yes"))
        val viaButton = dialog()
        viaButton.onUtterance("the purple elephant")
        assertEquals(run(WebSearch("the purple elephant")), viaButton.onUiAction(UiAction.Confirm))
        val wake = dialog(voice = true)
        wake.onUtterance("Hey Cardo, the purple elephant")
        assertEquals(run(WebSearch("the purple elephant")), wake.onUiAction(UiAction.Confirm))
        val refused = dialog()
        refused.onUtterance("the purple elephant")
        assertEquals(reply(expect.cancelled(Lang.EN), false), refused.onUtterance("no"))
    }

    // ---- results (onResult) ----------------------------------------------------------------------------------------

    @Test
    fun `a failure with a suggestion asks and a yes re-runs with the suggested name`() {
        val d = dialog()
        assertEquals(run(CallContact("anna", null, false)), d.onUtterance("call anna"))
        val failed = ActionResult.Failed(FailReason.NOT_FOUND_CONTACT, "anna", "Ana López")
        assertEquals(reply(expect.failed(FailReason.NOT_FOUND_CONTACT, "anna", Lang.EN, "Ana López"), true), d.onResult(failed))
        assertEquals(run(CallContact("Ana López", null, false)), d.onUtterance("yes"))

        val app = dialog()
        app.onUtterance("open whatsap")
        app.onResult(ActionResult.Failed(FailReason.NOT_FOUND_APP, "whatsap", "WhatsApp"))
        assertEquals(run(OpenApp("WhatsApp")), app.onUiAction(UiAction.Confirm))

        val message = dialog()
        message.onUtterance("text anna hello")
        message.onResult(ActionResult.Failed(FailReason.NOT_FOUND_CONTACT, "anna", "Ana López"))
        assertEquals(run(SendMessage(Recipient.Contact("Ana López"), "hello", MessagingApp.SMS)), message.onUtterance("yes"))

        val refused = dialog()
        refused.onUtterance("call anna")
        refused.onResult(failed)
        assertEquals(reply(expect.cancelled(Lang.EN), false), refused.onUtterance("no"))
    }

    @Test
    fun `a failure without a suggestion ends the turn`() {
        val d = dialog()
        d.onUtterance("call anna")
        assertEquals(reply(expect.failed(FailReason.NOT_FOUND_CONTACT, "anna", Lang.EN), false), d.onResult(ActionResult.Failed(FailReason.NOT_FOUND_CONTACT, "anna")))
    }

    @Test
    fun `a reply after reading messages targets the last message read`() {
        val d = dialog()
        assertEquals(run(ReadMessages(null, MessagingApp.ANY)), d.onUtterance("read my messages"))
        val at = LocalDateTime.of(2026, 11, 4, 10, 0)
        val messages = listOf(
            IncomingMessage("k1", MessagingApp.WHATSAPP, "WhatsApp", UntrustedText("Luis"), UntrustedText("hi"), at, true),
            IncomingMessage("k2", MessagingApp.WHATSAPP, "WhatsApp", UntrustedText("Ana"), UntrustedText("dinner?"), at, true),
        )
        val outcome = Outcome.MessagesRead(messages)
        assertEquals(followUp(expect.done(outcome, Lang.EN)), d.onResult(ActionResult.Done(outcome)))
        assertEquals(run(ReplyMessage("ok see you", target = "k2")), d.onUtterance("reply ok see you"))
        // Without a read first, the target stays null (the executor picks the latest).
        assertEquals(run(ReplyMessage("ok see you")), dialog().onUtterance("reply ok see you"))
    }

    @Test
    fun `an unlock request re-runs the pending command as it was`() {
        val d = dialog()
        d.onUtterance("text mum I'm late")
        d.onResult(ActionResult.NeedsConfirmation(textMum, null))
        assertEquals(run(textMum, confirmed = true), d.onUtterance("yes"))
        assertEquals(reply(expect.unlock(Lang.EN), false), d.onResult(ActionResult.NeedsUnlock(textMum)))
        assertEquals(run(textMum, confirmed = true), d.onUiAction(UiAction.Unlock))
        assertEquals(Turn.Close, dialog().onUiAction(UiAction.Unlock))
    }

    @Test
    fun `a missing permission explains and ends, and Grant closes`() {
        val d = dialog()
        d.onUtterance("call Ana")
        assertEquals(reply(expect.permission(CardoPermission.CONTACTS, Lang.EN), false), d.onResult(ActionResult.NeedsPermission(CardoPermission.CONTACTS)))
        assertEquals(Turn.Close, d.onUiAction(UiAction.Grant(CardoPermission.CONTACTS)))
    }

    @Test
    fun `going online is asked by voice or button, and both answers run the command again`() {
        val weather = Weather("paris", null, WeatherAspect.GENERAL)
        fun asked(locked: Boolean = false): CardoDialog {
            val d = CardoDialog(keywords, ResponseWriter(clock, firstWording), clock)
            d.start(SessionInfo(wokenByVoice = false, locked = locked, lang = Lang.EN))
            assertEquals(run(weather), d.onUtterance("what's the weather in paris"))
            return d
        }
        val needs = ActionResult.NeedsPermission(CardoPermission.ONLINE)
        val question = reply(expect.permission(CardoPermission.ONLINE, Lang.EN), true)
        for ((granted, answer) in listOf<Pair<Boolean, (CardoDialog) -> Turn>>(
            true to { it.onUtterance("yes") }, true to { it.onUiAction(UiAction.Confirm) },
            false to { it.onUtterance("no") }, false to { it.onUiAction(UiAction.CancelAction) },
        )) {
            val d = asked()
            assertEquals(question, d.onResult(needs))
            assertEquals(Turn.Run(weather, consent = granted), answer(d))
        }
        val cancelled = asked()
        cancelled.onResult(needs)
        assertEquals(reply(expect.cancelled(Lang.EN), false), cancelled.onUtterance("cancel"))
        // A locked phone is unlocked first; then the question comes.
        val locked = asked(locked = true)
        assertEquals(reply(expect.unlock(Lang.EN), false), locked.onResult(needs))
        assertEquals(run(weather), locked.onUiAction(UiAction.Unlock))
        assertEquals(question, locked.onResult(needs))
        // It can be locked again in the middle of the conversation.
        val lockedMeanwhile = asked().apply { this.locked = true }
        assertEquals(reply(expect.unlock(Lang.EN), false), lockedMeanwhile.onResult(needs))
    }

    @Test
    fun `unexpected calls close`() {
        val d = dialog()
        assertEquals(Turn.Close, d.onResult(ActionResult.Done(Outcome.Screen)))
        assertEquals(Turn.Close, d.onUiAction(UiAction.Pick(anaLopez)))
        assertEquals(Turn.Close, d.onUiAction(UiAction.Confirm))
        assertEquals(Turn.Close, d.onUiAction(UiAction.CancelAction))
    }

    // ---- dialog intents --------------------------------------------------------------------------------------------

    @Test
    fun `dialog words with nothing pending`() {
        assertEquals(reply(expect.cancelled(Lang.EN), false), dialog().onUtterance("yes"))
        assertEquals(reply(expect.cancelled(Lang.EN), false), dialog().onUtterance("no"))
        assertEquals(reply(expect.cancelled(Lang.EN), false), dialog().onUtterance("cancel"))
        assertEquals(followUp(expect.help(Lang.EN)), dialog().onUtterance("what can you do"))
        assertEquals(reply(expect.notHeard(1, Lang.EN), true), dialog().onUtterance("repeat"))
        val hello = dialog().onUtterance("hello") as Turn.Reply
        assertTrue(hello.followUp)
        assertEquals(Lang.EN, hello.response.lang)
    }

    @Test
    fun `cancel ends the session`() {
        val d = dialog()
        assertEquals(reply(expect.cancelled(Lang.EN), false), d.onUtterance("cancel"))
        assertEquals(Turn.Close, d.onUtterance("set a timer for 5 minutes"))
    }

    // ---- robustness ------------------------------------------------------------------------------------------------

    @Test
    fun `never throws for any ordering of calls`() {
        val utterances = listOf(
            "", "cardo", "hey cardo", "ricardo", "yes", "no", "cancel", "repeat", "the second one", "at 5", "5 minutes",
            "call Ana", "text mum I'm late", "remind me", "set a timer", "pon una alarma", "banana", "home", "🤖", "reply ok",
        )
        val actions = listOf(
            UiAction.Confirm, UiAction.CancelAction, UiAction.Pick(anaLopez), UiAction.Pick(Choice("x", "", null)),
            UiAction.Grant(CardoPermission.SMS), UiAction.Unlock, UiAction.Type,
        )
        val results = listOf(
            ActionResult.Done(Outcome.Screen),
            ActionResult.Done(Outcome.MessagesRead(emptyList())),
            ActionResult.NeedsChoice("contact", emptyList()),
            ActionResult.NeedsChoice("contact", listOf(anaLopez, anaGarcia)),
            ActionResult.NeedsConfirmation(textMum, null),
            ActionResult.NeedsPermission(CardoPermission.SMS),
            ActionResult.NeedsUnlock(textMum),
            ActionResult.Failed(FailReason.ERROR),
            ActionResult.Failed(FailReason.NOT_FOUND_CONTACT, "x", "y"),
        )
        val random = Random(42)
        val faults = mutableListOf<RuntimeException>()
        repeat(300) { round ->
            val d = CardoDialog(keywords, ResponseWriter(clock, Random(round)), clock, onFault = { faults += it })
            if (random.nextBoolean()) d.start(SessionInfo(random.nextBoolean(), random.nextBoolean(), Lang.entries.random(random)))
            repeat(12) {
                when (random.nextInt(3)) {
                    0 -> d.onUtterance(utterances.random(random))
                    1 -> d.onUiAction(actions.random(random))
                    else -> d.onResult(results.random(random))
                }
            }
        }
        assertEquals(emptyList<RuntimeException>(), faults, "the guard caught faults")
    }

    @Test
    fun `a fault is reported to the hook and closes instead of throwing`() {
        val faults = mutableListOf<RuntimeException>()
        val broken = object : Understanding {
            override fun interpret(text: String, lang: Lang): Interpretation = throw IllegalStateException("model exploded")
        }
        val d = CardoDialog(broken, ResponseWriter(clock, firstWording), clock, onFault = { faults += it })
        d.start(SessionInfo(wokenByVoice = false, locked = false, lang = Lang.EN))
        assertEquals(Turn.Close, d.onUtterance("set a timer for 5 minutes"))
        assertEquals(listOf("model exploded"), faults.map { it.message })
        // The default hook ignores faults.
        assertEquals(Turn.Close, CardoDialog(broken, ResponseWriter(clock, firstWording), clock).onUtterance("hello"))
    }

    /** An [Understanding] that answers [text] with a fixed interpretation and delegates everything else to the keywords. */
    private fun fixed(text: String, confidence: Float, top: String, second: String, command: Command?, slots: List<SlotSpan> = emptyList()): Understanding =
        FixedUnderstanding(text, Interpretation(top, confidence, listOf(top to confidence, second to confidence - 0.1f), slots, command), keywords)

    private class FixedUnderstanding(private val text: String, private val answer: Interpretation, private val others: Understanding) : Understanding {
        override fun interpret(text: String, lang: Lang): Interpretation =
            if (text.equals(this.text, ignoreCase = true)) answer else others.interpret(text, lang)
    }
}
