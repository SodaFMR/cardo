package io.github.sodafmr.cardo.brain.respond

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.alarmSet
import io.github.sodafmr.cardo.brain.firstWording
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.brain.timerSet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random
import kotlin.reflect.KClass

class ResponseWriterTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 11, 4, 10, 15).atZone(zone).toInstant(), zone)
    private val today = LocalDate.of(2026, 11, 4)
    /** A new one each time, because a writer does not repeat its wording. */
    private val writer get() = ResponseWriter(clock, firstWording) { "ES" }
    private val langs = Lang.entries

    private val ana = Choice("1", "Ana", null, NumberLabel.MOBILE)
    private val anaWork = Choice("2", "Ana", null, NumberLabel.WORK)
    private val anaHome = Choice("3", "Ana", null, NumberLabel.HOME)
    private val luis = Choice("4", "Luis", "Madrid")
    private val tomorrow9 = LocalDateTime.of(2026, 11, 5, 9, 0)
    private val msg = IncomingMessage("k1", MessagingApp.WHATSAPP, "WhatsApp", UntrustedText("Ana"), UntrustedText("running late 😀 50%"), tomorrow9, true)

    private val gymAlarm = AlarmItem(1, LocalTime.of(7, 0), today.plusDays(1), Recurrence(emptySet()), "gym", true)
    private val pastaTimer = TimerItem(1, Duration.ofMinutes(10), Duration.ofSeconds(200), clock.instant().plusSeconds(200), "pasta")
    private val dentist = EventItem(1, "Dentist", tomorrow9, tomorrow9.plusHours(1), false, null)
    private val url = "https://en.wikipedia.org/wiki/X"

    private fun day(date: LocalDate, sky: Sky = Sky.RAIN) = DayForecast(date, sky, 8, 15, 80, 25, LocalTime.of(7, 21), LocalTime.of(18, 4))

    private val everyOutcome: List<Outcome> =
        listOf(
            Outcome.CallStarted("Ana", "612345678", NumberLabel.MOBILE),
            Outcome.CallStarted(null, "+34612345678", null),
            Outcome.CallHistoryListed(listOf(CallEntry("Ana", "612345678", tomorrow9.minusDays(1), true), CallEntry(null, "600111222", tomorrow9, false))),
            Outcome.CallHistoryListed(emptyList()),
            Outcome.MessageSent("Ana", MessagingApp.WHATSAPP),
            Outcome.MessageSent(null, MessagingApp.SMS),
            Outcome.MessagesRead(listOf(msg, msg.copy(sender = UntrustedText("Luis"), text = UntrustedText("ok")))),
            Outcome.MessagesRead(emptyList()),
            alarmSet(LocalTime.of(7, 0), today.plusDays(1), Recurrence(emptySet()), "gym"),
            alarmSet(LocalTime.of(7, 0), null, Recurrence(DayOfWeek.entries.toSet()), null),
            Outcome.NextAlarmIs(tomorrow9),
            Outcome.NextAlarmIs(null),
            timerSet(Duration.ofMinutes(10), "pasta"),
            Outcome.StopwatchStarted(Instant.EPOCH),
            Outcome.StopwatchStopped(Duration.ofSeconds(65)),
            Outcome.ReminderCreated(1, "call mum", tomorrow9, Recurrence(emptySet())),
            Outcome.RemindersListed(listOf(ReminderItem(1, "call mum", tomorrow9, Recurrence(emptySet())))),
            Outcome.RemindersListed(emptyList()),
            Outcome.ReminderCancelled("call mum"),
            Outcome.NoteCreated(1, "buy milk"),
            Outcome.EventCreated(1, "Dentist", tomorrow9, tomorrow9.plusHours(1), "Personal"),
            Outcome.EventsListed(DateRange(today, today), listOf(EventItem(1, "Dentist", tomorrow9, tomorrow9.plusHours(1), false, null), EventItem(1, "Holiday", today.atStartOfDay(), today.atTime(23, 59), true, "Beach"))),
            Outcome.EventsListed(DateRange(today, today.plusDays(6)), listOf(EventItem(1, "Dentist", tomorrow9, tomorrow9.plusHours(1), false, null))),
            Outcome.EventsListed(DateRange(today, today), emptyList()),
            Outcome.AppOpened("Spotify"),
            Outcome.DeviceChanged(DeviceSetting.FLASHLIGHT, on = true),
            Outcome.DeviceChanged(DeviceSetting.FLASHLIGHT, on = false),
            Outcome.DeviceChanged(DeviceSetting.VOLUME, percent = 50),
            Outcome.DeviceChanged(DeviceSetting.VOLUME, on = false),
            Outcome.DeviceChanged(DeviceSetting.VOLUME, on = true),
            Outcome.DeviceChanged(DeviceSetting.RINGER, ringer = RingerMode.SILENT),
            Outcome.DeviceChanged(DeviceSetting.RINGER, ringer = RingerMode.VIBRATE),
            Outcome.DeviceChanged(DeviceSetting.RINGER, ringer = RingerMode.NORMAL),
            Outcome.DeviceChanged(DeviceSetting.DND, on = true),
            Outcome.DeviceChanged(DeviceSetting.DND, on = false),
            Outcome.DeviceChanged(DeviceSetting.BRIGHTNESS, percent = 70),
            Outcome.DeviceChanged(DeviceSetting.BRIGHTNESS),
            Outcome.PanelOpened(SettingPanel.WIFI),
            Outcome.Battery(80, true),
            Outcome.Battery(15, false),
            Outcome.MediaDone(MediaAction.PAUSE),
            Outcome.TimeIs(ZonedDateTime.of(2026, 11, 4, 19, 30, 0, 0, zone), null),
            Outcome.TimeIs(ZonedDateTime.of(2026, 11, 4, 19, 30, 0, 0, zone), "Tokyo"),
            Outcome.DateIs(today),
            Outcome.DateIs(today.plusDays(1)),
            Outcome.DateIs(today.minusDays(1)),
            Outcome.DateIs(LocalDate.of(2027, 3, 7)),
            Outcome.Computed("15% of 80", 12.0),
            Outcome.Converted(5.0, "km", 3.1069, "mi"),
            Outcome.HandedOff("Maps", "Sagrada Familia"),
            Outcome.HandedOff("Spotify", null),
            Outcome.Screen,
            Outcome.CallControlled(CallAction.ANSWER, "Ana"),
            Outcome.CallControlled(CallAction.REJECT, null),
            Outcome.CallControlled(CallAction.HANG_UP, null),
            Outcome.AlarmsListed(emptyList()),
            Outcome.AlarmsListed(listOf(gymAlarm)),
            Outcome.AlarmsListed(listOf(gymAlarm, gymAlarm.copy(id = 2, date = null, repeat = Recurrence(DayOfWeek.entries.toSet()), label = null), gymAlarm.copy(id = 3, enabled = false))),
            Outcome.TimersListed(emptyList()),
            Outcome.TimersListed(listOf(pastaTimer)),
            Outcome.TimersListed(listOf(pastaTimer, pastaTimer.copy(id = 2, label = null, endsAt = null))),
            Outcome.NoteDeleted,
            Outcome.Restored,
            Outcome.ReminderCreated(1, "milk", null, Recurrence(emptySet()), list = "shopping"),
            Outcome.ReminderCreated(1, "milk", null, Recurrence(emptySet()), trigger = ReminderTrigger.ARRIVE_HOME),
            Outcome.ReminderCancelled("milk", done = true),
            Outcome.EventChanged(EventAction.MOVE, dentist),
            Outcome.EventChanged(EventAction.DELETE, dentist),
            Outcome.ContactIs("Ana", ContactField.PHONE, listOf("612345678", "915555555")),
            Outcome.ContactIs("Ana", ContactField.EMAIL, listOf("ana@example.com")),
            Outcome.ContactIs("Ana", ContactField.ADDRESS, listOf("Calle Mayor 1, Madrid")),
            Outcome.ContactIs("Ana", ContactField.BIRTHDAY, listOf("--05-12")),
            Outcome.ContactIs("Ana", ContactField.BIRTHDAY, emptyList()),
            Outcome.NowPlayingIs("Bohemian Rhapsody", "Queen", "Spotify"),
            Outcome.NowPlayingIs("Podcast 12", null, "Spotify"),
            Outcome.DaysUntil(LocalDate.of(2026, 12, 25), 51),
            Outcome.DaysUntil(today, 0),
            Outcome.DaysUntil(today.minusDays(3), -3),
            Outcome.MoneyConverted(20.0, "USD", 17.123, "EUR", today),
            Outcome.FactIs("Australia", FactAspect.CAPITAL, "Canberra", null, null, null, url),
            Outcome.FactIs("Rainbow", FactAspect.SUMMARY, "A rainbow is an optical phenomenon.", null, null, null, url),
            Outcome.FactIs("Everest", FactAspect.HEIGHT, null, null, 8848.86, "meter", url),
            Outcome.FactIs("Marie Curie", FactAspect.BORN, null, LocalDate.of(1867, 11, 7), null, null, url),
            Outcome.RandomPicked(RandomKind.COIN, 1),
            Outcome.RandomPicked(RandomKind.DICE, 6),
            Outcome.RandomPicked(RandomKind.NUMBER, 42),
            Outcome.HandedOff("Chrome", "weather", HandoffReason.OFFLINE),
            Outcome.HandedOff("Chrome", "weather", HandoffReason.ONLINE_OFF),
            Outcome.HandedOff("Chrome", null, HandoffReason.NO_ANSWER),
        ) + AlarmAction.entries.map { Outcome.AlarmChanged(it, listOf(gymAlarm)) } +
            Outcome.AlarmChanged(AlarmAction.DELETE, listOf(gymAlarm, gymAlarm)) +
            TimerAction.entries.map { Outcome.TimerChanged(it, listOf(pastaTimer)) } +
            Outcome.TimerChanged(TimerAction.CANCEL, listOf(pastaTimer, pastaTimer)) +
            WeatherAspect.entries.flatMap { listOf(Outcome.WeatherIs("Madrid", 12, 10, Sky.CLEAR, listOf(day(today)), it), Outcome.WeatherIs("Madrid", null, null, null, listOf(day(today.plusDays(1))), it), Outcome.WeatherIs("Madrid", null, null, null, listOf(day(today), day(today.plusDays(1))), it)) }

    /** User-supplied text with emoji, variation selectors, ZWJ sequences, keycaps and stray combining marks. */
    private val userTexts =
        listOf(
            "A rainbow is an optical phenomenon.",
            "love you ❤️.",
            "family 👨‍👩‍👧‍👦 ok",
            "press 1️⃣ now",
            "stray \u0301 mark and cafe\u0301",
            "flag 🇪🇸 and \u200Bzero\u200Dwidth",
        )

    private fun allResponses(lang: Lang): List<Response> {
        val out = mutableListOf<Response>()
        everyOutcome.forEach { out += writer.done(it, lang) }
        val commands: List<Command> =
            listOf(
                SendMessage(Recipient.Contact("Ana"), "llego tarde 100%", MessagingApp.WHATSAPP),
                SendMessage(Recipient.Number("612345678"), "hola", MessagingApp.SMS),
                SendMessage(null, null, MessagingApp.ANY),
                ReplyMessage("vale"),
                CallNumber("612345678", false),
                CallNumber(null, false),
                CreateEvent("Dentist", tomorrow9, Duration.ofHours(1), false, null),
                CreateEvent(null, null, null, false, null),
                CallContact("Ana", null, false),
                SetTimer(null, null),
                Help,
            )
        for (c in commands) {
            out += writer.confirm(c, null, lang)
            out += writer.confirm(c, Outcome.MessageSent("Ana", MessagingApp.TELEGRAM), lang)
            IntentCatalog.slotTypes.forEach { out += writer.ask(it, c, lang) }
        }
        IntentCatalog.ids.forEach { out += writer.askIntent(it, "out_of_scope", lang); out += writer.askIntent(it, "alarm.set", lang) }
        for (text in userTexts) {
            out += writer.done(Outcome.MessagesRead(listOf(msg.copy(sender = UntrustedText(text), text = UntrustedText(text)))), lang)
            out += writer.done(timerSet(Duration.ofMinutes(1), text), lang)
            out += writer.confirm(SendMessage(Recipient.Contact(text), text, MessagingApp.SMS), null, lang)
            out += writer.failed(FailReason.NOT_FOUND_CONTACT, text, lang, text)
        }
        out += writer.ask("some_new_slot", Help, lang)
        out += writer.askChoice("phone_number", listOf(ana, anaWork, anaHome), lang)
        out += writer.askChoice("contact", listOf(ana, luis), lang)
        out += writer.askChoice("contact", listOf(ana, anaWork, anaHome, luis), lang)
        out += writer.askChoice("contact", listOf(luis, luis), lang)
        CardoPermission.entries.forEach { out += writer.permission(it, lang) }
        out += writer.unlock(lang)
        FailReason.entries.forEach {
            out += writer.failed(it, null, lang)
            out += writer.failed(it, "Ana 100%", lang)
            out += writer.failed(it, "maps", lang, "Anna")
        }
        out += writer.outOfScope(lang)
        out += writer.notHeard(1, lang)
        out += writer.notHeard(2, lang)
        out += writer.noMicrophone(lang)
        out += writer.help(lang)
        out += writer.cancelled(lang)
        val w = ResponseWriter(clock, firstWording)
        repeat(40) { listOf(Greeting, Thanks, Identity, Joke).forEach { c -> out += w.canned(c, lang) } }
        return out
    }

    // ---- coverage -------------------------------------------------------------------------------------------------

    @Test
    fun `the sample outcomes cover every Outcome subtype`() {
        val covered: Set<KClass<*>> = everyOutcome.map { it::class }.toSet()
        assertEquals(Outcome::class.sealedSubclasses.toSet(), covered)
    }

    @Test
    fun `every outcome gives non-empty text in both languages`() {
        for (lang in langs) for (o in everyOutcome) {
            val r = writer.done(o, lang)
            assertTrue(r.display.isNotBlank(), "$lang display for $o")
            assertTrue(r.speech.isNotBlank(), "$lang speech for $o")
            assertEquals(lang, r.lang)
        }
    }

    @Test
    fun `speech never contains emoji, symbols or markdown`() {
        val forbidden = "%°*#/«»\"“”()[]{}<>\\|~`^_=+&@$€¿¡\n".toSet()
        for (lang in langs) for (r in allResponses(lang)) {
            val bad = r.speech.filter { it in forbidden || Character.getType(it) == Character.SURROGATE.toInt() || Character.getType(it) == Character.OTHER_SYMBOL.toInt() }
            assertEquals("", bad, "forbidden characters in $lang speech: ${r.speech}")
            assertTrue(r.speech.isNotBlank())
            var prev = ' '
            for (c in r.speech) {
                val type = Character.getType(c)
                assertNotEquals(Character.FORMAT.toInt(), type, "format char U+%04X in $lang speech: ${r.speech}".format(c.code))
                assertFalse(c.code in 0xFE00..0xFE0F, "variation selector in $lang speech: ${r.speech}")
                if (type == Character.NON_SPACING_MARK.toInt() || type == Character.ENCLOSING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt()) {
                    assertTrue(prev.isLetterOrDigit() || Character.getType(prev) == Character.NON_SPACING_MARK.toInt(), "orphan mark U+%04X in $lang speech: ${r.speech}".format(c.code))
                }
                prev = c
            }
            assertEquals(r.speech.trim().replace(Regex("\\s+"), " "), r.speech, "speech whitespace: ${r.speech}")
        }
    }

    @Test
    fun `responses carry the language they were written in`() {
        for (lang in langs) for (r in allResponses(lang)) assertEquals(lang, r.lang)
    }

    @Test
    fun `English and Spanish copy actually differ`() {
        val en = allResponses(Lang.EN)
        val es = allResponses(Lang.ES)
        assertEquals(en.size, es.size)
        // a proper name or a bare digit string can be identical; sentences must not be
        val same = en.indices.filter { en[it].display == es[it].display && en[it].display.length > 12 && userTexts.none { u -> UntrustedText(u).shown in en[it].display || u in en[it].display } }
        assertTrue(same.isEmpty(), "untranslated: ${same.map { en[it].display }}")
    }

    @Test
    fun `Spanish questions are properly punctuated and accented`() {
        for (r in allResponses(Lang.ES)) {
            for (line in r.display.lines()) {
                val trimmed = line.trim()
                if (trimmed.endsWith("?") && '¿' !in trimmed) {
                    // answers like "Querías decir X?" must still open the question
                    assertTrue(trimmed.contains('¿'), "missing ¿ in: $trimmed")
                }
            }
        }
        assertEquals("¿A quién llamo?", writer.ask("contact", CallContact(null, null, false), Lang.ES).display)
    }

    // ---- done: specific copy and cards ----------------------------------------------------------------------------

    @Test
    fun `panel copy uses the right Spanish contraction for every setting`() {
        val es = mapOf(
            SettingPanel.WIFI to "Abriendo los ajustes del Wi-Fi.",
            SettingPanel.BLUETOOTH to "Abriendo los ajustes del Bluetooth.",
            SettingPanel.MOBILE_DATA to "Abriendo los ajustes de los datos móviles.",
            SettingPanel.AIRPLANE to "Abriendo los ajustes del modo avión.",
            SettingPanel.DARK_MODE to "Abriendo los ajustes del modo oscuro.",
            SettingPanel.BATTERY_SAVER to "Abriendo los ajustes del ahorro de batería.",
            SettingPanel.LOCATION to "Abriendo los ajustes de la ubicación.",
            SettingPanel.NFC to "Abriendo los ajustes del NFC.",
            SettingPanel.HOTSPOT to "Abriendo los ajustes del punto de acceso.",
        )
        assertEquals(SettingPanel.entries.toSet(), es.keys)
        for ((setting, speech) in es) assertEquals(speech, writer.done(Outcome.PanelOpened(setting), Lang.ES).speech)
        assertEquals("Opening airplane mode settings.", writer.done(Outcome.PanelOpened(SettingPanel.AIRPLANE), Lang.EN).speech)
        assertEquals("Opening Wi-Fi settings.", writer.done(Outcome.PanelOpened(SettingPanel.WIFI), Lang.EN).speech)
    }

    @Test
    fun `a setting Cardo could switch says its new state instead of opening settings`() {
        val command = OpenPanel(SettingPanel.AIRPLANE, Toggle.ON)
        assertEquals("Airplane mode is on.", writer.done(Outcome.PanelOpened(SettingPanel.AIRPLANE, switched = true), Lang.EN, command).speech)
        assertEquals("Ahorro de batería desactivado.", writer.done(Outcome.PanelOpened(SettingPanel.BATTERY_SAVER, switched = false), Lang.ES).speech)
        assertEquals("I can't switch that myself, so here are the airplane mode settings.", writer.done(Outcome.PanelOpened(SettingPanel.AIRPLANE), Lang.EN, command).speech)
    }

    @Test
    fun `an alarm nobody would hear says so`() {
        val o = alarmSet(LocalTime.of(7, 0), today.plusDays(1), Recurrence(emptySet()), null).copy(silent = true)
        assertEquals("Alarm set for tomorrow at 7:00 AM. Your alarm volume is at zero, so you won't hear it.", writer.done(o, Lang.EN).speech)
        assertEquals("Alarma puesta para mañana a las 7:00. Tienes el volumen de las alarmas a cero, así que no la vas a oír.", writer.done(o, Lang.ES).speech)
    }

    @Test
    fun `timer set copy and card`() {
        val r = writer.done(timerSet(Duration.ofMinutes(10), null), Lang.ES)
        assertEquals("Temporizador de 10 minutos en marcha.", r.speech)
        assertEquals(Card.Timers(listOf(timerSet(Duration.ofMinutes(10), null).timer)), r.card)
        assertEquals("Timer set for 10 minutes.", writer.done(timerSet(Duration.ofMinutes(10), null), Lang.EN).speech)
        assertTrue(writer.done(timerSet(Duration.ofMinutes(10), "pasta"), Lang.EN).speech.contains("pasta"))
        assertEquals(Card.Timers(listOf(timerSet(Duration.ofMinutes(10), "pasta").timer)), writer.done(timerSet(Duration.ofMinutes(10), "pasta"), Lang.EN).card)
    }

    @Test
    fun `alarm set shows the time in the language format and carries its date`() {
        val o = alarmSet(LocalTime.of(7, 0), today.plusDays(1), Recurrence(emptySet()), null)
        val en = writer.done(o, Lang.EN)
        assertTrue(en.display.contains("7:00 AM"), en.display)
        assertEquals("Alarm set for tomorrow at 7:00 AM.", en.speech)
        assertEquals(Card.Alarm(LocalTime.of(7, 0), today.plusDays(1), Recurrence(emptySet()), null), en.card)
        val es = writer.done(o, Lang.ES)
        assertEquals("Alarma puesta para mañana a las 7:00.", es.speech)
        val daily = writer.done(alarmSet(LocalTime.of(19, 30), null, Recurrence(DayOfWeek.entries.toSet()), null), Lang.ES)
        assertEquals("Alarma puesta a las 19:30 todos los días.", daily.speech)
        val weekdays = Recurrence(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY))
        assertEquals("Alarm set for 7:00 AM on weekdays.", writer.done(alarmSet(LocalTime.of(7, 0), null, weekdays, null), Lang.EN).speech)
        val mw = Recurrence(setOf(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY))
        assertEquals("Alarm set for 7:00 AM every Monday and Wednesday.", writer.done(alarmSet(LocalTime.of(7, 0), null, mw, null), Lang.EN).speech)
        assertEquals("Alarma puesta a las 7:00 todos los lunes y miércoles.", writer.done(alarmSet(LocalTime.of(7, 0), null, mw, null), Lang.ES).speech)
        assertEquals("Alarma puesta a las 7:00 los fines de semana.", writer.done(alarmSet(LocalTime.of(7, 0), null, Recurrence(setOf(DayOfWeek.SUNDAY, DayOfWeek.SATURDAY)), null), Lang.ES).speech)
    }

    @Test
    fun `next alarm gives an Alarm card only when one is set`() {
        val set = writer.done(Outcome.NextAlarmIs(tomorrow9), Lang.EN)
        assertEquals(Card.Alarm(LocalTime.of(9, 0), today.plusDays(1), Recurrence(emptySet()), null), set.card)
        assertEquals("Your next alarm is tomorrow at 9:00 AM.", set.speech)
        assertNull(writer.done(Outcome.NextAlarmIs(null), Lang.EN).card)
        assertEquals("No tienes ninguna alarma puesta.", writer.done(Outcome.NextAlarmIs(null), Lang.ES).speech)
    }

    @Test
    fun `computed result drops a trailing zero and speaks the expression`() {
        val es = writer.done(Outcome.Computed("15% of 80", 12.0), Lang.ES)
        assertTrue(es.display.contains("12"), es.display)
        assertFalse(es.display.contains("12,0") || es.display.contains("12.0"), es.display)
        assertEquals(Card.Calc("15% of 80", "12"), es.card)
        assertEquals("15 percent of 80 is 12.", writer.done(Outcome.Computed("15% of 80", 12.0), Lang.EN).speech)
        assertEquals("15 por ciento de 80 es 12.", writer.done(Outcome.Computed("15% de 80", 12.0), Lang.ES).speech)
        assertEquals("1,5", (writer.done(Outcome.Computed("3 / 2", 1.5), Lang.ES).card as Card.Calc).result)
    }

    @Test
    fun `conversion uses the decimal comma in Spanish and a point in English`() {
        val o = Outcome.Converted(5.0, "km", 3.1069, "mi")
        val es = writer.done(o, Lang.ES)
        assertTrue(es.display.contains("3,1069"), es.display)
        assertEquals("5 kilómetros son 3,11 millas.", es.speech)
        assertEquals(Card.Calc("5 kilómetros a millas", "3,1069 millas"), es.card)
        val en = writer.done(o, Lang.EN)
        assertTrue(en.display.contains("3.1069"), en.display)
        assertEquals(Card.Calc("5 kilometers to miles", "3.1069 miles"), en.card)
    }

    @Test
    fun `cards follow the mapping`() {
        fun card(o: Outcome) = writer.done(o, Lang.EN).card
        assertEquals(Card.Contact("Ana", "612345678", NumberLabel.MOBILE), card(Outcome.CallStarted("Ana", "612345678", NumberLabel.MOBILE)))
        assertEquals(Card.Contact("612 345 678", "612345678", null), card(Outcome.CallStarted(null, "612345678", null)))
        val calls = listOf(CallEntry("Ana", "612345678", tomorrow9, true))
        assertEquals(Card.Calls(calls), card(Outcome.CallHistoryListed(calls)))
        assertEquals(Card.Messages(listOf(msg)), card(Outcome.MessagesRead(listOf(msg))))
        val range = DateRange(today, today)
        val events = listOf(EventItem(1, "Dentist", tomorrow9, tomorrow9.plusHours(1), false, null))
        assertEquals(Card.Events(range, events), card(Outcome.EventsListed(range, events)))
        val reminders = listOf(ReminderItem(1, "call mum", tomorrow9, Recurrence(emptySet())))
        assertEquals(Card.Reminders(reminders), card(Outcome.RemindersListed(reminders)))
        assertEquals(Card.Reminder("call mum", tomorrow9), card(Outcome.ReminderCreated(1, "call mum", tomorrow9, Recurrence(emptySet()))))
        assertEquals(Card.Note("buy milk"), card(Outcome.NoteCreated(1, "buy milk")))
        assertEquals(Card.Handoff("Maps", "Sagrada Familia"), card(Outcome.HandedOff("Maps", "Sagrada Familia")))
        assertTrue(card(Outcome.Battery(80, true)) is Card.Info)
        assertTrue(card(Outcome.DateIs(today)) is Card.Info)
        assertTrue(card(Outcome.TimeIs(ZonedDateTime.of(2026, 11, 4, 19, 30, 0, 0, zone), null)) is Card.Info)
    }

    @Test
    fun `outcomes without a card have none`() {
        val none =
            listOf(
                Outcome.MessageSent("Ana", MessagingApp.SMS),
                Outcome.StopwatchStarted(Instant.EPOCH),
                Outcome.StopwatchStopped(Duration.ofSeconds(5)),
                Outcome.ReminderCancelled("x"),
                Outcome.EventCreated(1, "a", tomorrow9, tomorrow9, "c"),
                Outcome.AppOpened("Spotify"),
                Outcome.DeviceChanged(DeviceSetting.DND, on = true),
                Outcome.PanelOpened(SettingPanel.WIFI),
                Outcome.MediaDone(MediaAction.NEXT),
                Outcome.Screen,
                Outcome.NextAlarmIs(null),
            )
        for (o in none) assertNull(writer.done(o, Lang.ES).card, o.toString())
    }

    @Test
    fun `no buttons on a plain answer`() {
        for (o in everyOutcome) assertEquals(emptyList<UiAction>(), writer.done(o, Lang.EN).buttons)
    }

    @Test
    fun `call started copy`() {
        assertEquals("Calling Ana's mobile.", writer.done(Outcome.CallStarted("Ana", "612345678", NumberLabel.MOBILE), Lang.EN).speech)
        assertEquals("Llamando a Ana al móvil.", writer.done(Outcome.CallStarted("Ana", "612345678", NumberLabel.MOBILE), Lang.ES).speech)
        assertEquals("Llamando a Ana.", writer.done(Outcome.CallStarted("Ana", "612345678", null), Lang.ES).speech)
        assertEquals("Calling 6 1 2, 3 4 5, 6 7 8.", writer.done(Outcome.CallStarted(null, "612345678", null), Lang.EN).speech)
        assertEquals("Calling 612 345 678.", writer.done(Outcome.CallStarted(null, "612345678", null), Lang.EN).display)
    }

    @Test
    fun `messages are read aloud with a cap`() {
        val many = (1..5).map { msg.copy(key = "k$it", sender = UntrustedText("S$it"), text = UntrustedText("t$it")) }
        val r = writer.done(Outcome.MessagesRead(many), Lang.EN)
        assertTrue(r.speech.startsWith("You have 5 messages."), r.speech)
        assertTrue(r.speech.contains("S3 on WhatsApp says: t3"), r.speech)
        assertFalse(r.speech.contains("S4"), r.speech)
        assertTrue(r.speech.contains("2 more"), r.speech)
        assertTrue(r.display.contains("S5"), r.display)
        val one = writer.done(Outcome.MessagesRead(listOf(msg.copy(text = UntrustedText("see you at 6")))), Lang.ES)
        assertEquals("Ana, por WhatsApp, dice: see you at 6.", one.speech)
    }

    @Test
    fun `events are listed`() {
        val r = writer.done(Outcome.EventsListed(DateRange(today, today), listOf(EventItem(1, "Dentist", today.atTime(15, 0), today.atTime(16, 0), false, null), EventItem(1, "Holiday", today.atStartOfDay(), today.atTime(23, 59), true, null))), Lang.EN)
        assertEquals("You have 2 events today: Dentist at 3:00 PM and Holiday all day.", r.speech)
        assertEquals("Mañana no tienes nada en el calendario.", writer.done(Outcome.EventsListed(DateRange(today.plusDays(1), today.plusDays(1)), emptyList()), Lang.ES).speech)
    }

    @Test
    fun `reminders are listed with their day`() {
        val items = listOf(ReminderItem(1, "call mum", LocalDateTime.of(2026, 11, 6, 9, 0), Recurrence(emptySet())), ReminderItem(2, "gym", tomorrow9, Recurrence(setOf(DayOfWeek.MONDAY))))
        val en = writer.done(Outcome.RemindersListed(items), Lang.EN)
        assertEquals("You have 2 reminders: call mum on Friday at 9:00 AM and gym at 9:00 AM every Monday.", en.speech)
        assertEquals("Tienes 2 recordatorios: call mum el viernes a las 9:00 y gym a las 9:00 todos los lunes.", writer.done(Outcome.RemindersListed(items), Lang.ES).speech)
        assertEquals("You have one reminder: call mum on Friday at 9:00 AM.", writer.done(Outcome.RemindersListed(items.take(1)), Lang.EN).speech)
    }

    @Test
    fun `date and time answers`() {
        assertEquals("Today is Wednesday, November 4.", writer.done(Outcome.DateIs(today), Lang.EN).speech)
        assertEquals("Hoy es miércoles, 4 de noviembre.", writer.done(Outcome.DateIs(today), Lang.ES).speech)
        assertEquals("It's 7:30 PM in Tokyo.", writer.done(Outcome.TimeIs(ZonedDateTime.of(2026, 11, 4, 19, 30, 0, 0, zone), "Tokyo"), Lang.EN).speech)
        assertEquals("Son las 19:30 en Tokio.", writer.done(Outcome.TimeIs(ZonedDateTime.of(2026, 11, 4, 19, 30, 0, 0, zone), "Tokio"), Lang.ES).speech)
        assertEquals("Es la 1:05.", writer.done(Outcome.TimeIs(ZonedDateTime.of(2026, 11, 4, 1, 5, 0, 0, zone), null), Lang.ES).speech)
    }

    @Test
    fun `battery speech says percent in words`() {
        assertEquals("Battery is at 80 percent and charging.", writer.done(Outcome.Battery(80, true), Lang.EN).speech)
        assertEquals("La batería está al 80 por ciento.", writer.done(Outcome.Battery(80, false), Lang.ES).speech)
        assertTrue(writer.done(Outcome.Battery(80, false), Lang.ES).display.contains("80%"))
    }

    // ---- ask / askChoice ------------------------------------------------------------------------------------------

    @Test
    fun `ask phrases`() {
        assertEquals("Who should I call?", writer.ask("contact", CallContact(null, null, false), Lang.EN).display)
        assertEquals("¿A quién llamo?", writer.ask("contact", CallContact(null, null, false), Lang.ES).display)
        assertEquals("What time?", writer.ask("datetime", SetAlarm(null, null, Recurrence(emptySet()), null), Lang.EN).display)
        assertEquals("¿A qué hora?", writer.ask("datetime", SetAlarm(null, null, Recurrence(emptySet()), null), Lang.ES).display)
        assertEquals("¿A quién le escribo?", writer.ask("contact", SendMessage(null, null, MessagingApp.ANY), Lang.ES).display)
        assertEquals("What should I say?", writer.ask("message_body", SendMessage(null, null, MessagingApp.ANY), Lang.EN).display)
        assertEquals("What should I search for?", writer.ask("search_query", Help, Lang.EN).display)
        assertEquals("What some new slot?", writer.ask("some_new_slot", Help, Lang.EN).display)
        assertEquals("¿Qué some new slot?", writer.ask("some_new_slot", Help, Lang.ES).display)
        assertEquals(writer.ask("contact", CallContact(null, null, false), Lang.ES), writer.ask("contact", "call.contact", Lang.ES))
        assertEquals("Which app?", writer.ask("app_name", "app.open", Lang.EN).display)
    }

    @Test
    fun `listening prompt after a bare wake word`() {
        assertEquals(Response("Yes?", "Yes?", Lang.EN), writer.listening(Lang.EN))
        assertEquals(Response("¿Sí?", "Sí?", Lang.ES), writer.listening(Lang.ES)) // speech drops the opening ¿ like every reply
    }

    @Test
    fun `every slot type that an intent requires has a question in both languages`() {
        for (intent in IntentCatalog.ids) for (slot in IntentCatalog.requiredSlots(intent)) for (lang in langs) {
            val command: Command = commandFor(intent)
            val r = writer.ask(slot, command, lang)
            assertTrue(r.display.endsWith("?"), "$lang $intent/$slot: ${r.display}")
            assertFalse(r.display.contains("_"), r.display)
            assertTrue(r.buttons.isEmpty())
            assertNull(r.card)
        }
        for (slot in IntentCatalog.slotTypes) for (lang in langs) {
            assertTrue(Phrasebook.find("ask.$slot", lang) != null, "no question for $slot in $lang")
        }
    }

    private fun commandFor(intent: String): Command =
        when (intent) {
            "call.contact" -> CallContact(null, null, false)
            "message.send" -> SendMessage(null, null, MessagingApp.ANY)
            "alarm.set" -> SetAlarm(null, null, Recurrence(emptySet()), null)
            else -> Help
        }

    @Test
    fun `askChoice offers cards and pick buttons`() {
        val r = writer.askChoice("phone_number", listOf(ana, anaWork), Lang.EN)
        assertEquals(Card.Choices(listOf(ana, anaWork)), r.card)
        assertEquals(listOf(UiAction.Pick(ana), UiAction.Pick(anaWork)), r.buttons)
        assertEquals("Ana's mobile or work?", r.speech)
        assertEquals("¿El móvil o el de trabajo de Ana?", writer.askChoice("phone_number", listOf(ana, anaWork), Lang.ES).display)
        assertEquals("Ana's mobile, home or work?", writer.askChoice("phone_number", listOf(ana, anaHome, anaWork), Lang.EN).speech)
        assertEquals("Ana or Luis?", writer.askChoice("contact", listOf(Choice("1", "Ana", null), luis), Lang.EN).speech)
        assertEquals("¿Ana o Luis?", writer.askChoice("contact", listOf(Choice("1", "Ana", null), luis), Lang.ES).display)
        assertEquals("Ana o Luis?", writer.askChoice("contact", listOf(Choice("1", "Ana", null), luis), Lang.ES).speech)
    }

    @Test
    fun `askChoice with many options stays short`() {
        val many = (1..5).map { Choice("$it", "Contact $it", null) }
        val r = writer.askChoice("contact", many, Lang.EN)
        assertEquals("Which one? I found 5.", r.speech)
        assertEquals(5, r.buttons.size)
        assertEquals("¿Cuál? He encontrado 5.", writer.askChoice("contact", many, Lang.ES).display)
        assertEquals("Which one? I found 2.", writer.askChoice("contact", listOf(luis, luis), Lang.EN).speech)
    }

    // ---- confirm --------------------------------------------------------------------------------------------------

    @Test
    fun `confirm a message reads back body and recipient with exactly two buttons`() {
        val cmd = SendMessage(Recipient.Contact("Ana"), "running late", MessagingApp.SMS)
        val en = writer.confirm(cmd, null, Lang.EN)
        assertEquals("Send “running late” to Ana by text?", en.display)
        assertEquals("Send running late to Ana by text?", en.speech)
        assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), en.buttons)
        assertEquals(Card.Message("Ana", "running late", MessagingApp.SMS), en.card)
        val es = writer.confirm(SendMessage(Recipient.Contact("Ana"), "llego tarde", MessagingApp.SMS), null, Lang.ES)
        assertEquals("¿Envío “llego tarde” a Ana por SMS?", es.display)
        assertEquals("Envío llego tarde a Ana por SMS?", es.speech)
        assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), es.buttons)
    }

    @Test
    fun `confirm takes the recipient from the preview when present`() {
        val cmd = SendMessage(Recipient.Contact("ana"), "hi", MessagingApp.WHATSAPP)
        val r = writer.confirm(cmd, Outcome.MessageSent("Ana García", MessagingApp.WHATSAPP), Lang.EN)
        assertEquals("Send “hi” to Ana García on WhatsApp?", r.display)
        assertEquals("¿Envío “hi” a Ana García por WhatsApp?", writer.confirm(cmd, Outcome.MessageSent("Ana García", MessagingApp.WHATSAPP), Lang.ES).display)
    }

    @Test
    fun `confirm a message to a number speaks the digits`() {
        val cmd = SendMessage(Recipient.Number("612345678"), "hi", MessagingApp.SMS)
        val r = writer.confirm(cmd, null, Lang.EN)
        assertEquals("Send “hi” to 612 345 678 by text?", r.display)
        assertEquals("Send hi to 6 1 2, 3 4 5, 6 7 8 by text?", r.speech)
        assertEquals(Card.Message("612 345 678", "hi", MessagingApp.SMS), r.card)
    }

    @Test
    fun `confirm a reply`() {
        val r = writer.confirm(ReplyMessage("ok", "k1"), Outcome.MessageSent("Ana", MessagingApp.WHATSAPP), Lang.EN)
        assertEquals("Reply “ok” to Ana on WhatsApp?", r.display)
        assertEquals("¿Respondo “ok”?", writer.confirm(ReplyMessage("ok"), null, Lang.ES).display)
        val other = Outcome.MessageSent("Mum", MessagingApp.ANY, "Flashlight")
        assertEquals("Reply “ok” to Mum in the app Flashlight?", writer.confirm(ReplyMessage("ok"), other, Lang.EN).display)
        assertEquals("¿Respondo “ok” a Mum en la aplicación Flashlight?", writer.confirm(ReplyMessage("ok"), other, Lang.ES).display)
        val long = Outcome.MessageSent("Ana", MessagingApp.SMS, parts = 2)
        assertEquals("Reply “ok” to Ana by text? It goes as 2 texts.", writer.confirm(ReplyMessage("ok"), long, Lang.EN).display)
        assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), r.buttons)
    }

    @Test
    fun `confirm a call to a number`() {
        val r = writer.confirm(CallNumber("612345678", false), null, Lang.EN)
        assertEquals("Call 612 345 678?", r.display)
        assertEquals("Call 6 1 2, 3 4 5, 6 7 8?", r.speech)
        assertEquals("¿Llamo al 612 345 678?", writer.confirm(CallNumber("612345678", false), null, Lang.ES).display)
        assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), r.buttons)
        assertNull(r.card)
    }

    @Test
    fun `calling back says who or what number it is, and what a premium number is`() {
        val back = CallLast(CallLastKind.CALL_BACK, "612345678")
        assertEquals("Call Ana?", writer.confirm(back, Outcome.CallStarted("Ana", "612345678", null), Lang.EN).display)
        assertEquals("¿Llamo a Ana?", writer.confirm(back, Outcome.CallStarted("Ana", "612345678", null), Lang.ES).display)
        assertEquals("Call 6 1 2, 3 4 5, 6 7 8?", writer.confirm(back, Outcome.CallStarted(null, "612345678", null), Lang.EN).speech)
        val premium = Outcome.CallStarted(null, "806123123", null, premium = true)
        assertEquals("Call 806 123 123? It's a premium-rate number.", writer.confirm(back, premium, Lang.EN).display)
        assertEquals("¿Llamo al 806 123 123? Es un número de tarificación especial.", writer.confirm(CallNumber("806123123", false), premium, Lang.ES).display)
    }

    @Test
    fun `confirm an event with an inferred time reads back title day and time`() {
        val cmd = CreateEvent("Dentist", LocalDateTime.of(2026, 11, 5, 15, 0), Duration.ofHours(1), false, null)
        assertEquals("Add “Dentist” tomorrow at 3:00 PM?", writer.confirm(cmd, null, Lang.EN).display)
        assertEquals("¿Añado “Dentist” mañana a las 15:00?", writer.confirm(cmd, null, Lang.ES).display)
        val friday = cmd.copy(start = LocalDateTime.of(2026, 11, 6, 15, 0))
        assertEquals("Add “Dentist” on Friday at 3:00 PM?", writer.confirm(friday, null, Lang.EN).display)
        assertEquals("¿Añado “Dentist” el viernes a las 15:00?", writer.confirm(friday, null, Lang.ES).display)
    }

    @Test
    fun `confirm any other command is a generic readback`() {
        val r = writer.confirm(SetTimer(Duration.ofMinutes(5), null), null, Lang.EN)
        assertEquals("Do you want to set a timer?", r.display)
        assertEquals("¿Quieres poner un temporizador?", writer.confirm(SetTimer(Duration.ofMinutes(5), null), null, Lang.ES).display)
        assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), r.buttons)
    }

    @Test
    fun `confirm a question Cardo cannot answer offline names the app it would open`() {
        val r = writer.confirm(AskFact("Marie Curie", FactAspect.entries.first(), "who was Marie Curie"), Outcome.HandedOff("Firefox", "Marie Curie"), Lang.EN)
        assertEquals("I can't answer that without a connection. Should I open Firefox?", r.display)
        assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), r.buttons)
    }

    // ---- askIntent ------------------------------------------------------------------------------------------------

    @Test
    fun `every intent has a phrase in both languages`() {
        for (id in IntentCatalog.ids) for (lang in langs) {
            val p = Phrasebook.find("intent.$id", lang)
            assertTrue(!p.isNullOrBlank(), "no phrase for $id in $lang")
        }
    }

    @Test
    fun `askIntent with out_of_scope is a yes no question`() {
        val en = writer.askIntent("timer.set", "out_of_scope", Lang.EN)
        assertEquals("Did you want to set a timer?", en.display)
        assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), en.buttons)
        assertNull(en.card)
        assertEquals("¿Querías poner un temporizador?", writer.askIntent("timer.set", "out_of_scope", Lang.ES).display)
    }

    @Test
    fun `askIntent between two intents offers two choices`() {
        val r = writer.askIntent("alarm.set", "timer.set", Lang.EN)
        assertEquals("Do you want to set an alarm or set a timer?", r.display)
        val choices = listOf(Choice("alarm.set", "set an alarm", null), Choice("timer.set", "set a timer", null))
        assertEquals(Card.Choices(choices), r.card)
        assertEquals(choices.map { UiAction.Pick(it) }, r.buttons)
        val es = writer.askIntent("alarm.set", "timer.set", Lang.ES)
        assertEquals("¿Quieres poner una alarma o poner un temporizador?", es.display)
        assertEquals("poner una alarma", (es.card as Card.Choices).options[0].label)
    }

    // ---- permission, unlock, failed, out of scope, not heard, help, cancelled, canned -----------------------------

    @Test
    fun `permission explains why and offers Grant`() {
        for (p in CardoPermission.entries) for (lang in langs) {
            val r = writer.permission(p, lang)
            assertEquals(if (p == CardoPermission.ONLINE) listOf(UiAction.Confirm, UiAction.CancelAction) else listOf(UiAction.Grant(p)), r.buttons)
            assertTrue(r.display.isNotBlank())
        }
        assertEquals("Necesito el micrófono para oírte.", writer.permission(CardoPermission.MICROPHONE, Lang.ES).speech)
        assertEquals(15, CardoPermission.entries.size)
    }

    @Test
    fun `unlock offers the Unlock button`() {
        for (lang in langs) assertEquals(listOf<UiAction>(UiAction.Unlock), writer.unlock(lang).buttons)
    }

    @Test
    fun `failure copy`() {
        assertEquals("You don't have a maps app installed.", writer.failed(FailReason.NO_HANDLER_APP, "maps", Lang.EN).display)
        assertEquals("No tienes ninguna aplicación de mapas instalada.", writer.failed(FailReason.NO_HANDLER_APP, "maps", Lang.ES).display)
        assertEquals("You don't have an email app installed.", writer.failed(FailReason.NO_HANDLER_APP, "email", Lang.EN).display)
        assertEquals("No tienes ninguna aplicación de correo instalada.", writer.failed(FailReason.NO_HANDLER_APP, "email", Lang.ES).display)
        assertEquals("You don't have a Spotify app installed.", writer.failed(FailReason.NO_HANDLER_APP, "Spotify", Lang.EN).display)
        assertEquals("I couldn't find Ana in your contacts.", writer.failed(FailReason.NOT_FOUND_CONTACT, "Ana", Lang.EN).display)
        assertEquals("No encuentro a Ana en tus contactos.", writer.failed(FailReason.NOT_FOUND_CONTACT, "Ana", Lang.ES).display)
        assertEquals("Sorry, that didn't work.", writer.failed(FailReason.ERROR, null, Lang.EN).display)
        assertEquals("Lo siento, no ha funcionado.", writer.failed(FailReason.ERROR, null, Lang.ES).display)
        assertEquals("I couldn't find that contact.", writer.failed(FailReason.NOT_FOUND_CONTACT, null, Lang.EN).display)
        assertEquals(emptyList<UiAction>(), writer.failed(FailReason.ERROR, null, Lang.EN).buttons)
    }

    @Test
    fun `failure with a suggestion asks did you mean and offers confirm and cancel`() {
        val en = writer.failed(FailReason.NOT_FOUND_CONTACT, "Anna", Lang.EN, "Ana")
        assertEquals("I couldn't find Anna in your contacts. Did you mean Ana?", en.display)
        assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), en.buttons)
        val es = writer.failed(FailReason.NOT_FOUND_CONTACT, "Anna", Lang.ES, "Ana")
        assertEquals("No encuentro a Anna en tus contactos. ¿Querías decir Ana?", es.display)
        assertEquals("No encuentro a Anna en tus contactos. Querías decir Ana?", es.speech.replace("¿", ""))
    }

    @Test
    fun `every failure reason has distinct copy`() {
        for (lang in langs) {
            val texts = FailReason.entries.map { writer.failed(it, null, lang).display }
            assertEquals(texts.size, texts.toSet().size, "$lang: $texts")
        }
    }

    @Test
    fun `out of scope offers a web search`() {
        val en = writer.outOfScope(Lang.EN)
        assertEquals("I can't help with that one. Want me to search the web?", en.display)
        assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), en.buttons)
        assertEquals("Con eso no puedo ayudarte. ¿Lo busco en internet?", writer.outOfScope(Lang.ES).display)
    }

    @Test
    fun `not heard adds a type button on the second attempt`() {
        val first = writer.notHeard(1, Lang.EN)
        assertEquals("Sorry, I didn't catch that.", first.display)
        assertTrue(first.buttons.isEmpty())
        assertEquals("Perdona, no te he entendido.", writer.notHeard(1, Lang.ES).display)
        val second = writer.notHeard(2, Lang.EN)
        assertTrue(second.buttons.contains(UiAction.Type))
        assertNotEquals(first.display, second.display)
        assertTrue(writer.notHeard(5, Lang.ES).buttons.contains(UiAction.Type))
        assertTrue(writer.notHeard(0, Lang.EN).buttons.isEmpty())
    }

    @Test
    fun `help lists a few examples and cancelled acknowledges`() {
        for (lang in langs) {
            val h = writer.help(lang)
            assertTrue(h.display.length > 40)
            assertTrue(h.buttons.isEmpty())
        }
        assertEquals("Okay.", writer.cancelled(Lang.EN).display)
        assertEquals("Vale.", writer.cancelled(Lang.ES).display)
    }

    @Test
    fun `canned replies have at least four variants per language and are deterministic with a seed`() {
        for (lang in langs) for (c in listOf(Greeting, Thanks, Identity)) {
            val seen = mutableSetOf<String>()
            val w = ResponseWriter(clock, Random(1))
            repeat(200) { seen += w.canned(c, lang).display }
            assertTrue(seen.size >= 4, "$lang ${c.intent}: only ${seen.size} variants")
            val a = ResponseWriter(clock, Random(42))
            val b = ResponseWriter(clock, Random(42))
            repeat(20) { assertEquals(a.canned(c, lang), b.canned(c, lang)) }
        }
    }

    @Test
    fun `canned for any other command falls back to help`() {
        assertEquals(writer.help(Lang.EN), ResponseWriter(clock, Random(1)).canned(SetTimer(null, null), Lang.EN))
        assertEquals(writer.help(Lang.ES), ResponseWriter(clock, Random(1)).canned(Help, Lang.ES))
    }

    @Test
    fun `identity says the name and makes no claim about the network`() {
        val seen = (1..100).map { ResponseWriter(clock, Random(it)).canned(Identity, Lang.EN).display }
        assertTrue(seen.all { it.contains("Cardo") && "offline" !in it })
    }

    @Test
    fun `phrasebook has the same keys in both languages`() {
        assertEquals(Phrasebook.keys(Lang.EN), Phrasebook.keys(Lang.ES))
    }

    @Test
    fun `every confirm preview type is tolerated`() {
        for (o in everyOutcome) for (lang in langs) {
            assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), writer.confirm(SendMessage(Recipient.Contact("Ana"), "hi", MessagingApp.SMS), o, lang).buttons)
        }
    }
}
