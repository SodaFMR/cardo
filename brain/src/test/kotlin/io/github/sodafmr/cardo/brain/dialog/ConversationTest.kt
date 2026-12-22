package io.github.sodafmr.cardo.brain.dialog

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.firstWording
import io.github.sodafmr.cardo.brain.alarmSet
import io.github.sodafmr.cardo.brain.nlu.CommandBuilder
import io.github.sodafmr.cardo.brain.nlu.KeywordUnderstanding
import io.github.sodafmr.cardo.brain.respond.Phrasebook
import io.github.sodafmr.cardo.brain.respond.ResponseWriter
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.brain.timerSet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** What happens around a request: the window after an answer, short follow-ups, undo, corrections and a ringing phone. */
class ConversationTest {
    private val zone = ZoneId.of("Europe/Madrid")

    private class SettableClock(var now: Instant, private val zone: ZoneId) : Clock() {
        override fun getZone() = zone

        override fun withZone(zone: ZoneId) = SettableClock(now, zone)

        override fun instant() = now
    }

    private val clock = SettableClock(LocalDateTime.of(2026, 11, 4, 10, 15).atZone(zone).toInstant(), zone)
    private val oneOff = Recurrence(emptySet())
    private val today = LocalDate.of(2026, 11, 4)
    private val tomorrow = today.plusDays(1)

    private fun dialog(lang: Lang = Lang.EN, ringing: Ringing? = null, locked: Boolean = false) =
        CardoDialog(KeywordUnderstanding(CommandBuilder(clock) { "EUR" }), ResponseWriter(clock, firstWording), clock) { throw it }
            .also { it.start(SessionInfo(wokenByVoice = false, locked = locked, lang = lang, ringing = ringing)) }

    private fun day(date: LocalDate) = DateRange(date, date)

    private fun Turn.reply() = this as Turn.Reply

    private fun Turn.speech() = reply().response.speech

    /** A dialog that has just answered [request] with [outcome]. */
    private fun answered(request: String, outcome: Outcome, lang: Lang = Lang.EN): Pair<CardoDialog, Turn.Reply> {
        val d = dialog(lang)
        assertTrue(d.onUtterance(request) is Turn.Run, request)
        return d to d.onResult(ActionResult.Done(outcome)).reply()
    }

    private val forecast = DayForecast(today, Sky.CLEAR, 8, 18, 0, 10, LocalTime.of(7, 30), LocalTime.of(18, 5))
    private val weatherToday = Outcome.WeatherIs("Seville", 15, 15, Sky.CLEAR, listOf(forecast), WeatherAspect.GENERAL)

    // ---- the window after an answer --------------------------------------------------------------------------------

    @Test
    fun `after an answer it listens for the next request without a wake phrase`() {
        val (d, answer) = answered("set a timer for 5 minutes", timerSet(Duration.ofMinutes(5), null))
        assertTrue(answer.listen && answer.followUp)
        assertEquals(Turn.Run(SetTimer(Duration.ofMinutes(10), null)), d.onUtterance("set a timer for 10 minutes"))
    }

    @Test
    fun `the window closes in silence for silence and for anything unclear`() {
        for (heard in listOf("", "and the winner tonight is", "banana", "yes", "no", "that's all", "um so i want to call ana right now")) {
            val (d, _) = answered("set a timer for 5 minutes", timerSet(Duration.ofMinutes(5), null))
            assertEquals(Turn.Close, d.onUtterance(heard), heard)
            assertEquals(Turn.Close, d.onUtterance("set a timer for 5 minutes"), "after $heard")
        }
    }

    @Test
    fun `there is no window after a call, an app opening or music`() {
        val call = Outcome.CallStarted("Ana", "612345678", null)
        val cases = listOf(
            "call ana" to call,
            "open spotify" to Outcome.AppOpened("Spotify"),
            "search for shoes" to Outcome.HandedOff("Chrome", "shoes"),
            "play some music" to Outcome.HandedOff("Spotify", null),
            "next song" to Outcome.MediaDone(MediaAction.NEXT),
            "hang up" to Outcome.CallControlled(CallAction.HANG_UP, null),
            "show my notes" to Outcome.Screen,
            "turn on bluetooth" to Outcome.PanelOpened(SettingPanel.BLUETOOTH),
        )
        for ((request, outcome) in cases) {
            val (_, answer) = answered(request, outcome)
            assertFalse(answer.listen || answer.followUp, request)
        }
    }

    @Test
    fun `small talk keeps listening, thanks does not`() {
        for (text in listOf("hello", "tell me a joke", "who are you", "what can you do")) assertTrue(dialog().onUtterance(text).reply().followUp, text)
        assertFalse(dialog().onUtterance("thanks").reply().listen)
    }

    @Test
    fun `another one tells a different joke and again flips the coin again`() {
        val d = dialog()
        val first = d.onUtterance("tell me a joke").speech()
        val second = d.onUtterance("another one").speech()
        assertNotEquals(first, second)
        assertEquals(second, d.onUtterance("repeat that").speech())
        val (coin, _) = answered("flip a coin", Outcome.RandomPicked(RandomKind.COIN, 1))
        assertEquals(Turn.Run(PickRandom(RandomKind.COIN, null)), coin.onUtterance("again"))
        val es = dialog(Lang.ES)
        es.onUtterance("cuéntame un chiste")
        assertTrue(es.onUtterance("otro").speech() in Phrasebook.variants("joke", Lang.ES).map { it.speakable(Lang.ES) })
    }

    private fun String.speakable(lang: Lang) = io.github.sodafmr.cardo.brain.respond.Formats.speakable(this, lang)

    // ---- short follow-ups ------------------------------------------------------------------------------------------

    @Test
    fun `and tomorrow or and in Cadiz repeats the weather question with the new day or place`() {
        val weather = Weather("seville", null, WeatherAspect.RAIN)
        for ((text, want) in listOf(
            "and tomorrow?" to weather.copy(range = day(tomorrow)),
            "what about this weekend" to weather.copy(range = DateRange(LocalDate.of(2026, 11, 7), LocalDate.of(2026, 11, 8))),
            "and in Cádiz?" to weather.copy(place = "cádiz"),
            "how about London" to weather.copy(place = "london"),
            "and in London tomorrow" to weather.copy(place = "london", range = day(tomorrow)),
            "and tomorrow in London" to weather.copy(place = "london", range = day(tomorrow)),
        )) assertEquals(Turn.Run(want), answered("will it rain in seville", weatherToday).first.onUtterance(text), text)

        val sevilla = Weather("sevilla", null, WeatherAspect.GENERAL)
        for ((text, want) in listOf(
            "¿Y mañana?" to sevilla.copy(range = day(tomorrow)),
            "¿y en Cádiz?" to sevilla.copy(place = "cádiz"),
            "y el viernes en Cádiz" to sevilla.copy(place = "cádiz", range = day(LocalDate.of(2026, 11, 6))),
            "y el fin de semana" to sevilla.copy(range = DateRange(LocalDate.of(2026, 11, 7), LocalDate.of(2026, 11, 8))),
        )) assertEquals(Turn.Run(want), answered("qué tiempo hace en sevilla", weatherToday, Lang.ES).first.onUtterance(text), text)
    }

    @Test
    fun `follow-ups work for the calendar and the time and chain`() {
        val (d, _) = answered("what do i have today", Outcome.EventsListed(day(today), emptyList()))
        assertEquals(Turn.Run(QueryCalendar(day(tomorrow), nextOnly = false)), d.onUtterance("and tomorrow"))
        d.onResult(ActionResult.Done(Outcome.EventsListed(day(tomorrow), emptyList())))
        assertEquals(Turn.Run(QueryCalendar(day(LocalDate.of(2026, 11, 6)), nextOnly = false)), d.onUtterance("and on friday"))
        val (time, _) = answered("qué hora es en tokio", Outcome.TimeIs(clock.now.atZone(ZoneId.of("Asia/Tokyo")), "Tokio"), Lang.ES)
        assertEquals(Turn.Run(TellTime("nueva york")), time.onUtterance("¿y en Nueva York?"))
    }

    @Test
    fun `a follow-up needs something to follow`() {
        val (timer, _) = answered("set a timer for 5 minutes", timerSet(Duration.ofMinutes(5), null))
        assertEquals(Turn.Close, timer.onUtterance("and tomorrow"))
        val (weather, _) = answered("what's the weather", weatherToday)
        assertEquals(Turn.Close, weather.onUtterance("and then he said goodbye"))
    }

    // ---- undo ------------------------------------------------------------------------------------------------------

    @Test
    fun `undo deletes what was just created`() {
        val alarm = alarmSet(LocalTime.of(7, 0), tomorrow, oneOff, "gym")
        val timer = timerSet(Duration.ofMinutes(5), "pasta")
        val start = LocalDateTime.of(2026, 11, 5, 17, 0)
        val cases = listOf(
            Triple("set an alarm for 7 am", alarm, Turn.Run(ControlAlarm(AlarmAction.DELETE, null, null, null, null, false), Choice(alarm.alarm.id.toString(), "gym", null), true)),
            Triple("set a timer for 5 minutes", timer, Turn.Run(ControlTimer(TimerAction.CANCEL, null, null, false), Choice(timer.timer.id.toString(), "pasta", null), true)),
            Triple("remind me to buy milk", Outcome.ReminderCreated(31, "buy milk", null, oneOff), Turn.Run(CancelReminder(null), Choice("31", "buy milk", null), true)),
            Triple("note buy a lamp", Outcome.NoteCreated(41, "buy a lamp"), Turn.Run(Cancel, Choice("41", "buy a lamp", null), true)),
            Triple(
                "add dentist tomorrow at 5 pm to my calendar", Outcome.EventCreated(51, "dentist", start, start.plusHours(1), "Home"),
                Turn.Run(ControlEvent(EventAction.DELETE, null, null, null, null, null), Choice("51", "dentist", null), true),
            ),
        )
        for ((request, outcome, undo) in cases) for (words in listOf("undo that", "cancel that")) assertEquals(undo, answered(request, outcome).first.onUtterance(words), "$request, $words")
        assertEquals(cases[0].third, answered("pon una alarma a las 7", alarm, Lang.ES).first.onUtterance("deshazlo"))
        // The button on the answer does the same.
        for ((request, outcome, undo) in cases) {
            val (d, reply) = answered(request, outcome)
            assertTrue(reply.canUndo, request)
            assertEquals(undo, d.onUndo(), request)
        }
        assertEquals(Turn.Close, dialog().onUndo())
    }

    @Test
    fun `undo puts back what was just deleted`() {
        val deleted = listOf(
            "delete my 7 am alarm" to Outcome.AlarmChanged(AlarmAction.DELETE, listOf(alarmSet(LocalTime.of(7, 0), tomorrow, oneOff, null).alarm)),
            "cancel the timer" to Outcome.TimerChanged(TimerAction.CANCEL, listOf(timerSet(Duration.ofMinutes(5), null).timer)),
            "delete the reminder to buy milk" to Outcome.ReminderCancelled("buy milk", done = false),
        )
        for ((request, outcome) in deleted) {
            val (d, reply) = answered(request, outcome)
            assertTrue(reply.canUndo, request)
            assertEquals(Turn.Run(Restore, confirmed = true), d.onUtterance("undo that"), request)
            assertEquals("It's back.", d.onResult(ActionResult.Done(Outcome.Restored)).speech())
        }
    }

    @Test
    fun `closing words never undo`() {
        for (words in listOf("never mind", "that's all", "nothing", "no thanks")) {
            assertEquals(Turn.Close, answered("set a timer for 5 minutes", timerSet(Duration.ofMinutes(5), null)).first.onUtterance(words), words)
        }
        for (words in listOf("nada", "ya está", "déjalo", "no gracias")) {
            assertEquals(Turn.Close, answered("pon un temporizador de 5 minutos", timerSet(Duration.ofMinutes(5), null), Lang.ES).first.onUtterance(words), words)
        }
    }

    @Test
    fun `undo with nothing to undo says so`() {
        for ((words, lang) in listOf("undo that" to Lang.EN, "deshazlo" to Lang.ES)) assertEquals(Phrasebook.get("undo.none", lang), dialog(lang).onUtterance(words).speech())
        val (d, _) = answered("what's the weather", weatherToday)
        assertEquals(Phrasebook.get("undo.none", Lang.EN), d.onUtterance("undo that").speech())
    }

    // ---- change it -------------------------------------------------------------------------------------------------

    @Test
    fun `change it asks for the message again and keeps the recipient`() {
        val message = SendMessage(Recipient.Contact("ana"), "i'm late", MessagingApp.WHATSAPP)
        val ana = Choice("21", "Ana López", null)
        fun confirming(lang: Lang = Lang.EN) = dialog(lang).also {
            it.onUtterance(if (lang == Lang.EN) "text ana i'm late" else "dile a ana que llego tarde")
            it.onResult(ActionResult.NeedsChoice("contact", listOf(ana, ana.copy(id = "22"))))
            it.onUiAction(UiAction.Pick(ana))
            it.onResult(ActionResult.NeedsConfirmation(message, Outcome.MessageSent("Ana López", MessagingApp.WHATSAPP)))
        }
        val d = confirming()
        assertTrue(d.onUtterance("change it").reply().listen)
        assertEquals(Turn.Run(message.copy(body = "on my way"), ana), d.onUtterance("on my way"))
        assertEquals(Turn.Run(message.copy(body = "see you at 8"), ana), confirming().onUtterance("change it to see you at 8"))
        val es = confirming(Lang.ES)
        assertTrue(es.onUtterance("cámbialo").reply().listen)
        assertEquals(Turn.Run(message.copy(body = "ya llego"), ana), es.onUtterance("ya llego"))
        // The text is still optional to change: cancel drops the message.
        val dropped = confirming()
        dropped.onUtterance("change it")
        assertFalse(dropped.onUtterance("cancel").reply().listen)
    }

    // ---- values only the executor misses ---------------------------------------------------------------------------

    @Test
    fun `a value the executor asks for is filled in and marked as an answer`() {
        for ((lang, question, answer) in listOf(Triple(Lang.EN, "what's the weather", "I'm in Cádiz"), Triple(Lang.ES, "qué tiempo hace", "En Cádiz"))) {
            val d = dialog(lang)
            val weather = (d.onUtterance(question) as Turn.Run).command as Weather
            assertTrue(d.onResult(ActionResult.NeedsSlot("place")).reply().listen)
            assertEquals(Turn.Run(weather.copy(place = "cádiz"), Choice("place", "cádiz", null)), d.onUtterance(answer))
        }
        val switched = dialog()
        switched.onUtterance("what's the weather")
        switched.onResult(ActionResult.NeedsSlot("place"))
        assertEquals(Turn.Run(SetTimer(Duration.ofMinutes(5), null)), switched.onUtterance("set a timer for 5 minutes"))
    }

    // ---- what must be asked first ----------------------------------------------------------------------------------

    @Test
    fun `a day without a time is asked for, and any time is nine in the morning`() {
        for ((lang, request, answer) in listOf(Triple(Lang.EN, "remind me tomorrow to call pedro", "at 5"), Triple(Lang.ES, "recuérdame mañana llamar a pedro", "a las 5"))) {
            val task = if (lang == Lang.EN) "call pedro" else "llamar a pedro"
            val d = dialog(lang)
            assertTrue(d.onUtterance(request).reply().listen)
            assertEquals(Turn.Run(CreateReminder(task, tomorrow.atTime(17, 0), oneOff)), d.onUtterance(answer))
            val whenever = dialog(lang)
            whenever.onUtterance(request)
            assertEquals(Turn.Run(CreateReminder(task, tomorrow.atTime(9, 0), oneOff)), whenever.onUtterance(if (lang == Lang.EN) "whenever" else "da igual"))
        }
    }

    @Test
    fun `changes ask for the value they lack`() {
        fun asks(text: String, answer: String, want: Command, lang: Lang = Lang.EN) {
            val d = dialog(lang)
            assertTrue(d.onUtterance(text).reply().listen, text)
            assertEquals(Turn.Run(want), d.onUtterance(answer), text)
        }
        val seven = LocalTime.of(7, 0)
        asks("translate good morning", "french", Translate("good morning", "french"))
        asks("traduce buenos días", "al francés", Translate("buenos días", "francés"), Lang.ES)
        asks("change my 7 am alarm", "to 8", ControlAlarm(AlarmAction.MOVE, seven, null, null, LocalTime.of(8, 0), false))
        asks("cambia la alarma de las 7", "a las 8", ControlAlarm(AlarmAction.MOVE, seven, null, null, LocalTime.of(8, 0), false), Lang.ES)
        asks("move my dentist appointment", "friday at 5", ControlEvent(EventAction.MOVE, "dentist", null, null, LocalDate.of(2026, 11, 6), LocalTime.of(17, 0)))
        asks("cambia la cita del dentista", "al viernes a las 5", ControlEvent(EventAction.MOVE, "dentista", null, null, LocalDate.of(2026, 11, 6), LocalTime.of(17, 0)), Lang.ES)
        asks("add time to the pasta timer", "5 minutes", ControlTimer(TimerAction.ADD, "pasta", Duration.ofMinutes(5), false))
        asks("cancel my appointment", "the dentist", ControlEvent(EventAction.DELETE, "the dentist", null, null, null, null))
    }

    @Test
    fun `translate this asks for the text and then the language`() {
        val d = dialog()
        d.onUtterance("translate this")
        assertTrue(d.onUtterance("where is the station").reply().listen)
        assertEquals(Turn.Run(Translate("where is the station", "german")), d.onUtterance("into german"))
    }

    // ---- ringing ---------------------------------------------------------------------------------------------------

    @Test
    fun `with an alarm ringing a bare stop is about the alarm`() {
        val stop = Turn.Run(ControlAlarm(AlarmAction.STOP, null, null, null, null, false))
        for (text in listOf("stop", "turn it off", "cancel", "okay", "stop the alarm", "enough")) assertEquals(stop, dialog(ringing = Ringing.ALARM).onUtterance(text), text)
        for (text in listOf("para", "apágala", "calla", "ya", "basta", "vale", "quita la alarma")) assertEquals(stop, dialog(Lang.ES, Ringing.ALARM).onUtterance(text), text)
        assertEquals(AlarmAction.SNOOZE, ((dialog(ringing = Ringing.ALARM).onUtterance("five more minutes") as Turn.Run).command as ControlAlarm).action)
        // Anything else is an ordinary request, and once stopped "stop" is about the music again.
        assertEquals(Turn.Run(TellTime(null)), dialog(ringing = Ringing.ALARM).onUtterance("what time is it"))
        val d = dialog(ringing = Ringing.ALARM)
        d.onUtterance("stop")
        val done = d.onResult(ActionResult.Done(Outcome.AlarmChanged(AlarmAction.STOP, emptyList()))).reply()
        assertFalse(done.listen)
        assertEquals(Turn.Run(ControlMedia(MediaAction.STOP)), d.onUtterance("stop"))
    }

    @Test
    fun `with a call ringing a yes answers and a no rejects`() {
        for ((lang, words) in mapOf(Lang.EN to listOf("answer", "yes", "pick up"), Lang.ES to listOf("contesta", "sí", "cógelo", "responde"))) for (text in words) {
            assertEquals(Turn.Run(ControlCall(CallAction.ANSWER)), dialog(lang, Ringing.CALL).onUtterance(text), text)
        }
        for ((lang, words) in mapOf(Lang.EN to listOf("no", "decline", "hang up", "ignore it", "stop"), Lang.ES to listOf("no", "rechaza la llamada", "cuelga", "no lo cojas"))) for (text in words) {
            assertEquals(Turn.Run(ControlCall(CallAction.REJECT)), dialog(lang, Ringing.CALL).onUtterance(text), text)
        }
    }

    // ---- unlock ----------------------------------------------------------------------------------------------------

    @Test
    fun `an unlock that comes too late does nothing`() {
        fun waiting() = dialog(locked = true).also {
            it.onUtterance("read my messages")
            it.onResult(ActionResult.NeedsUnlock(ReadMessages(null, MessagingApp.ANY)))
        }
        val inTime = waiting()
        clock.now += Duration.ofSeconds(29)
        assertEquals(Turn.Run(ReadMessages(null, MessagingApp.ANY)), inTime.onUiAction(UiAction.Unlock))
        val late = waiting()
        clock.now += Duration.ofSeconds(31)
        assertEquals(Turn.Close, late.onUiAction(UiAction.Unlock))
    }
}
