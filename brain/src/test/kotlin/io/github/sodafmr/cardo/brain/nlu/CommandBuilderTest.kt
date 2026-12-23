package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.BatteryLevel
import io.github.sodafmr.cardo.brain.schema.Brightness
import io.github.sodafmr.cardo.brain.schema.Calculate
import io.github.sodafmr.cardo.brain.schema.CallContact
import io.github.sodafmr.cardo.brain.schema.CallHistory
import io.github.sodafmr.cardo.brain.schema.CallLast
import io.github.sodafmr.cardo.brain.schema.CallLastKind
import io.github.sodafmr.cardo.brain.schema.CallNumber
import io.github.sodafmr.cardo.brain.schema.CameraMode
import io.github.sodafmr.cardo.brain.schema.Cancel
import io.github.sodafmr.cardo.brain.schema.CancelReminder
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.ComposeEmail
import io.github.sodafmr.cardo.brain.schema.ControlMedia
import io.github.sodafmr.cardo.brain.schema.ConvertUnits
import io.github.sodafmr.cardo.brain.schema.CreateEvent
import io.github.sodafmr.cardo.brain.schema.CreateNote
import io.github.sodafmr.cardo.brain.schema.CreateReminder
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.Directions
import io.github.sodafmr.cardo.brain.schema.DoNotDisturb
import io.github.sodafmr.cardo.brain.schema.Flashlight
import io.github.sodafmr.cardo.brain.schema.Greeting
import io.github.sodafmr.cardo.brain.schema.Help
import io.github.sodafmr.cardo.brain.schema.Identity
import io.github.sodafmr.cardo.brain.schema.IntentCatalog
import io.github.sodafmr.cardo.brain.schema.LevelAction
import io.github.sodafmr.cardo.brain.schema.ListReminders
import io.github.sodafmr.cardo.brain.schema.MapsSearch
import io.github.sodafmr.cardo.brain.schema.MediaAction
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.NextAlarm
import io.github.sodafmr.cardo.brain.schema.No
import io.github.sodafmr.cardo.brain.schema.NumberLabel
import io.github.sodafmr.cardo.brain.schema.OpenApp
import io.github.sodafmr.cardo.brain.schema.OpenCamera
import io.github.sodafmr.cardo.brain.schema.OpenPanel
import io.github.sodafmr.cardo.brain.schema.OutOfScope
import io.github.sodafmr.cardo.brain.schema.PlayMedia
import io.github.sodafmr.cardo.brain.schema.QueryCalendar
import io.github.sodafmr.cardo.brain.schema.ReadMessages
import io.github.sodafmr.cardo.brain.schema.Recipient
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.Repeat
import io.github.sodafmr.cardo.brain.schema.ReplyMessage
import io.github.sodafmr.cardo.brain.schema.Ringer
import io.github.sodafmr.cardo.brain.schema.RingerMode
import io.github.sodafmr.cardo.brain.schema.SendMessage
import io.github.sodafmr.cardo.brain.schema.SetAlarm
import io.github.sodafmr.cardo.brain.schema.SetTimer
import io.github.sodafmr.cardo.brain.schema.SettingPanel
import io.github.sodafmr.cardo.brain.schema.ShowAlarms
import io.github.sodafmr.cardo.brain.schema.ShowNotes
import io.github.sodafmr.cardo.brain.schema.ShowTimers
import io.github.sodafmr.cardo.brain.schema.StartStopwatch
import io.github.sodafmr.cardo.brain.schema.StopStopwatch
import io.github.sodafmr.cardo.brain.schema.TellDate
import io.github.sodafmr.cardo.brain.schema.TellTime
import io.github.sodafmr.cardo.brain.schema.Thanks
import io.github.sodafmr.cardo.brain.schema.Toggle
import io.github.sodafmr.cardo.brain.schema.TravelMode
import io.github.sodafmr.cardo.brain.schema.Volume
import io.github.sodafmr.cardo.brain.schema.VolumeAction
import io.github.sodafmr.cardo.brain.schema.VolumeStream
import io.github.sodafmr.cardo.brain.schema.Weather
import io.github.sodafmr.cardo.brain.schema.WeatherAspect
import io.github.sodafmr.cardo.brain.schema.WebSearch
import io.github.sodafmr.cardo.brain.schema.AlarmAction
import io.github.sodafmr.cardo.brain.schema.ControlAlarm
import io.github.sodafmr.cardo.brain.schema.ControlTimer
import io.github.sodafmr.cardo.brain.schema.ReminderTrigger
import io.github.sodafmr.cardo.brain.schema.ShowContact
import io.github.sodafmr.cardo.brain.schema.TimerAction
import io.github.sodafmr.cardo.brain.schema.ControlEvent
import io.github.sodafmr.cardo.brain.schema.EventAction
import io.github.sodafmr.cardo.brain.schema.ContactField
import io.github.sodafmr.cardo.brain.schema.Yes
import io.github.sodafmr.cardo.brain.text.TextNormalizer
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CommandBuilderTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 11, 4, 10, 15).atZone(zone).toInstant(), zone)
    private val builder = CommandBuilder(clock)
    private val today = LocalDate.of(2026, 11, 4)
    private val tomorrow = today.plusDays(1)
    private val oneOff = Recurrence(emptySet())

    /** Builds from `type=value` slots whose offsets are located in the normalized [text]. */
    private fun build(intent: String, text: String, lang: Lang, vararg slots: Pair<String, String>): Command? {
        val normalized = TextNormalizer.normalize(text)
        val spans = slots.map { (type, value) ->
            val at = normalized.indexOf(value)
            require(at >= 0) { "'$value' not in '$normalized'" }
            SlotSpan(type, value, at, at + value.length)
        }
        return builder.build(intent, spans, lang, normalized)
    }

    // ---- one case per intent ------------------------------------------------------------------

    @Test
    fun briefTimerExample() {
        assertEquals(
            SetTimer(Duration.ofMinutes(10), null),
            builder.build("timer.set", listOf(SlotSpan("duration", "diez minutos", 25, 37)), Lang.ES, "pon un temporizador de diez minutos"),
        )
    }

    @Test
    fun calls() {
        assertEquals(
            CallContact("mamá", NumberLabel.MOBILE, true),
            build("call.contact", "llama a mamá al móvil con el altavoz", Lang.ES, "contact" to "mamá", "number_label" to "móvil"),
        )
        assertEquals(CallNumber("612345678", false), build("call.number", "call 612 345 678", Lang.EN, "phone_number" to "612 345 678"))
        assertEquals(CallLast(CallLastKind.REDIAL), build("call.last", "redial", Lang.EN))
        assertEquals(CallHistory(true), build("call.history", "show my missed calls", Lang.EN))
    }

    @Test
    fun messages() {
        assertEquals(
            SendMessage(Recipient.Contact("mum"), "i'm late", MessagingApp.SMS),
            build("message.send", "text mum I'm late", Lang.EN, "contact" to "mum", "message_body" to "i'm late"),
        )
        assertEquals(
            ReadMessages("ana", MessagingApp.WHATSAPP),
            build("message.read", "read my whatsapp messages from ana", Lang.EN, "messaging_app" to "whatsapp", "contact" to "ana"),
        )
        assertEquals(ReplyMessage("ok see you"), build("message.reply", "reply ok see you", Lang.EN, "message_body" to "ok see you"))
        assertEquals(
            ComposeEmail("ana", "the budget", "it's ready"),
            build(
                "email.compose", "email ana about the budget saying it's ready", Lang.EN,
                "contact" to "ana", "email_subject" to "the budget", "message_body" to "it's ready",
            ),
        )
    }

    @Test
    fun alarmsTimersStopwatch() {
        assertEquals(
            SetAlarm(LocalTime.of(7, 0), tomorrow, oneOff, "gym"),
            build("alarm.set", "set an alarm tomorrow at 7 called gym", Lang.EN, "datetime" to "tomorrow at 7", "label" to "gym"),
        )
        assertEquals(ShowAlarms, build("alarm.show", "show my alarms", Lang.EN))
        assertEquals(NextAlarm, build("alarm.next", "when is my next alarm", Lang.EN))
        assertEquals(ShowTimers(), build("timer.show", "how much time is left", Lang.EN))
        assertEquals(StartStopwatch, build("stopwatch.start", "start the stopwatch", Lang.EN))
        assertEquals(StopStopwatch, build("stopwatch.stop", "para el cronómetro", Lang.ES))
    }

    @Test
    fun remindersAndNotes() {
        assertEquals(
            CreateReminder("buy milk", LocalDateTime.of(2026, 11, 5, 17, 0), oneOff),
            build("reminder.create", "remind me to buy milk tomorrow at 5", Lang.EN, "task" to "buy milk", "datetime" to "tomorrow at 5"),
        )
        assertEquals(
            ListReminders(DateRange(tomorrow, tomorrow)),
            build("reminder.list", "show my reminders for tomorrow", Lang.EN, "datetime" to "for tomorrow"),
        )
        assertEquals(CancelReminder("dentist"), build("reminder.cancel", "cancel the reminder about dentist", Lang.EN, "task" to "dentist"))
        assertEquals(CreateNote("buy eggs"), build("note.create", "take a note buy eggs", Lang.EN, "note_text" to "buy eggs"))
        assertEquals(ShowNotes(), build("note.show", "muéstrame mis notas", Lang.ES))
    }

    @Test
    fun calendar() {
        assertEquals(
            CreateEvent("lunch with ana", LocalDateTime.of(2026, 11, 6, 14, 0), Duration.ofHours(1), false, "the cafe"),
            build(
                "calendar.create", "schedule lunch with ana friday at 2 for an hour at the cafe", Lang.EN,
                "event_title" to "lunch with ana", "datetime" to "friday at 2", "duration" to "an hour", "location" to "the cafe",
            ),
        )
        assertEquals(
            QueryCalendar(DateRange(LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 15)), false),
            build("calendar.query", "what's on my calendar next week", Lang.EN, "datetime" to "next week"),
        )
    }

    @Test
    fun appsAndDevice() {
        assertEquals(OpenApp("spotify"), build("app.open", "open spotify", Lang.EN, "app_name" to "spotify"))
        assertEquals(OpenCamera(CameraMode.SELFIE), build("camera.open", "take a selfie", Lang.EN, "camera_mode" to "selfie"))
        assertEquals(Flashlight(Toggle.ON), build("device.flashlight", "turn on the flashlight", Lang.EN, "on_off" to "on"))
        assertEquals(
            Volume(VolumeStream.ALARM, VolumeAction.SET, 50),
            build("device.volume", "set the alarm volume to 50%", Lang.EN, "volume_stream" to "alarm", "level" to "50%"),
        )
        assertEquals(Ringer(RingerMode.SILENT), build("device.ringer", "pon el móvil en silencio", Lang.ES, "ringer_mode" to "silencio"))
        assertEquals(
            DoNotDisturb(Toggle.ON, Duration.ofHours(1)),
            build("device.dnd", "turn on do not disturb for an hour", Lang.EN, "on_off" to "on", "duration" to "an hour"),
        )
        assertEquals(Brightness(LevelAction.UP, null), build("device.brightness", "turn the brightness up", Lang.EN))
        assertEquals(
            OpenPanel(SettingPanel.WIFI, Toggle.OFF),
            build("device.panel", "apaga el wifi", Lang.ES, "on_off" to "apaga", "setting" to "wifi"),
        )
        assertEquals(BatteryLevel, build("device.battery", "how much battery do i have", Lang.EN))
    }

    @Test
    fun mediaAndInfo() {
        assertEquals(ControlMedia(MediaAction.PAUSE), build("media.control", "pause the music", Lang.EN, "media_action" to "pause"))
        assertEquals(
            PlayMedia("despacito", "spotify"),
            build("media.play", "play despacito on spotify", Lang.EN, "media_query" to "despacito", "app_name" to "spotify"),
        )
        assertEquals(TellTime("tokyo"), build("info.time", "what time is it in tokyo", Lang.EN, "place" to "tokyo"))
        assertEquals(TellDate(tomorrow), build("info.date", "what's the date tomorrow", Lang.EN, "datetime" to "tomorrow"))
        assertEquals(Calculate("5 plus 3"), build("calc.evaluate", "what's 5 plus 3", Lang.EN, "expression" to "5 plus 3"))
        assertEquals(
            ConvertUnits(5.0, "km", "miles"),
            build("convert.units", "convert 5 km to miles", Lang.EN, "quantity" to "5", "unit_from" to "km", "unit_to" to "miles"),
        )
        assertEquals(WebSearch("the eiffel tower"), build("web.search", "search for the eiffel tower", Lang.EN, "search_query" to "the eiffel tower"))
        assertEquals(
            Weather("paris", DateRange(tomorrow, tomorrow), WeatherAspect.GENERAL),
            build("weather.query", "what's the weather in paris tomorrow", Lang.EN, "place" to "paris", "datetime" to "tomorrow"),
        )
        assertEquals(MapsSearch("pharmacy"), build("maps.search", "find a pharmacy near me", Lang.EN, "search_query" to "pharmacy"))
        assertEquals(
            Directions("the airport", TravelMode.WALKING),
            build("maps.directions", "directions to the airport on foot", Lang.EN, "destination" to "the airport", "travel_mode" to "on foot"),
        )
    }

    @Test
    fun dialogAndChitchat() {
        assertEquals(Help, build("cardo.help", "what can you do", Lang.EN))
        assertEquals(Cancel, build("cardo.cancel", "déjalo", Lang.ES))
        assertEquals(Yes, build("cardo.yes", "sí", Lang.ES))
        assertEquals(No, build("cardo.no", "no", Lang.EN))
        assertEquals(Repeat, build("cardo.repeat", "repite", Lang.ES))
        assertEquals(Greeting, build("chitchat.greeting", "hola", Lang.ES))
        assertEquals(Thanks, build("chitchat.thanks", "thank you", Lang.EN))
        assertEquals(Identity, build("chitchat.identity", "who are you", Lang.EN))
        assertEquals(OutOfScope("el perro come pienso"), build("out_of_scope", "El perro come pienso", Lang.ES))
    }

    @Test
    fun everyCatalogIntentBuildsWithoutSlotsOrIsNullByRule() {
        // Intents whose non-nullable field has no sensible default return null; every other one builds.
        val nullWithoutSlots = setOf("device.ringer", "device.panel", "media.control", "device.volume", "device.brightness", "call.control", "alarm.control", "timer.control", "calendar.control")
        for (intent in IntentCatalog.ids) {
            val command = builder.build(intent, emptyList(), Lang.EN, "xyzzy")
            if (intent in nullWithoutSlots) assertNull(command, intent) else assertEquals(intent, command?.intent, intent)
        }
    }

    // ---- defaults and null rules ---------------------------------------------------------------

    @Test
    fun unknownIntentIsNull() {
        assertNull(builder.build("pizza.order", emptyList(), Lang.EN, "order a pizza"))
    }

    @Test
    fun unparseableSlotsLeaveFieldsNull() {
        assertEquals(SetTimer(null, null), build("timer.set", "set a timer for pasta", Lang.EN, "duration" to "pasta"))
        assertEquals(CallNumber(null, false), build("call.number", "call twelve", Lang.EN, "phone_number" to "twelve"))
        assertEquals(ConvertUnits(null, "km", "miles"), build("convert.units", "convert lots km to miles", Lang.EN, "quantity" to "lots", "unit_from" to "km", "unit_to" to "miles"))
        assertEquals(
            SetAlarm(null, null, oneOff, null),
            build("alarm.set", "set an alarm for my dentist", Lang.EN, "datetime" to "for my dentist"),
        )
    }

    @Test
    fun neverThrowsOnBrokenSpans() {
        val spans = listOf(SlotSpan("datetime", "tomorrow", -4, 99), SlotSpan("contact", "", 3, 1), SlotSpan("nonsense", "x", 0, 1))
        for (intent in IntentCatalog.ids + "nope") for (lang in Lang.entries) builder.build(intent, spans, lang, "abc")
    }

    @Test
    fun callDefaults() {
        assertEquals(CallLast(CallLastKind.CALL_BACK), build("call.last", "call them back", Lang.EN))
        assertEquals(CallLast(CallLastKind.REDIAL), build("call.last", "vuelve a llamar al último número", Lang.ES))
        assertEquals(CallHistory(false), build("call.history", "historial de llamadas", Lang.ES))
        assertEquals(CallHistory(true), build("call.history", "¿tengo llamadas perdidas?", Lang.ES))
        assertEquals(CallContact("mum", null, true), build("call.contact", "call mum on speaker", Lang.EN, "contact" to "mum"))
        assertEquals(CallContact("ana", NumberLabel.WORK, false), build("call.contact", "call ana at work", Lang.EN, "contact" to "ana"))
        // a label word inside the contact name is not a number label
        assertEquals(CallContact("casa pepe", null, false), build("call.contact", "llama a casa pepe", Lang.ES, "contact" to "casa pepe"))
    }

    @Test
    fun messageDefaults() {
        assertEquals(
            SendMessage(Recipient.Number("612345678"), "hola", MessagingApp.SMS),
            build("message.send", "manda un mensaje al 612 345 678 que diga hola", Lang.ES, "phone_number" to "612 345 678", "message_body" to "hola"),
        )
        assertEquals(
            SendMessage(Recipient.Contact("ana"), null, MessagingApp.WHATSAPP),
            build("message.send", "send a whatsapp to ana", Lang.EN, "contact" to "ana"),
        )
        // the app word inside the body does not pick the app
        assertEquals(
            SendMessage(Recipient.Contact("ana"), "check telegram", MessagingApp.SMS),
            build("message.send", "text ana check telegram", Lang.EN, "contact" to "ana", "message_body" to "check telegram"),
        )
        assertEquals(ReadMessages(null, MessagingApp.ANY), build("message.read", "lee mis mensajes", Lang.ES))
        assertEquals(ReplyMessage(null), build("message.reply", "reply", Lang.EN))
    }

    @Test
    fun timeBearingCommands() {
        // only a date: the reminder stays without a time; the dialog recovers the date from the span
        assertEquals(
            CreateReminder("llamar a pedro", null, oneOff),
            build("reminder.create", "recuérdame mañana llamar a pedro", Lang.ES, "datetime" to "mañana", "task" to "llamar a pedro"),
        )
        // two datetime spans are read together
        assertEquals(
            CreateReminder("comprar pan", LocalDateTime.of(2026, 11, 5, 17, 0), oneOff),
            build(
                "reminder.create", "recuérdame mañana comprar pan a las 5", Lang.ES,
                "datetime" to "mañana", "task" to "comprar pan", "datetime" to "a las 5",
            ),
        )
        // a recurring reminder starts at the next matching day
        assertEquals(
            CreateReminder("take the pills", LocalDateTime.of(2026, 11, 9, 9, 0), Recurrence(setOf(DayOfWeek.MONDAY))),
            build("reminder.create", "remind me to take the pills every monday at 9", Lang.EN, "task" to "take the pills", "datetime" to "every monday at 9"),
        )
        // a separate recurrence slot is merged into the alarm
        assertEquals(
            SetAlarm(LocalTime.of(6, 45), null, Recurrence(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)), null),
            build("alarm.set", "set an alarm at 6:45 every weekday", Lang.EN, "datetime" to "at 6:45", "recurrence" to "every weekday"),
        )
        // relative alarm
        assertEquals(
            SetAlarm(LocalTime.of(10, 45), today, oneOff, null),
            build("alarm.set", "wake me up in 30 minutes", Lang.EN, "datetime" to "in 30 minutes"),
        )
        // all-day event
        assertEquals(
            CreateEvent("vacation", LocalDateTime.of(2026, 11, 5, 0, 0), null, true, null),
            build("calendar.create", "add vacation tomorrow all day", Lang.EN, "event_title" to "vacation", "datetime" to "tomorrow all day"),
        )
        assertEquals(
            CreateEvent("cumpleaños de ana", LocalDateTime.of(2026, 11, 7, 0, 0), null, true, null),
            build("calendar.create", "pon cumpleaños de ana el sábado todo el día", Lang.ES, "event_title" to "cumpleaños de ana", "datetime" to "el sábado"),
        )
        // date only: no start
        assertEquals(
            CreateEvent("dentist", null, null, false, null),
            build("calendar.create", "schedule dentist on friday", Lang.EN, "event_title" to "dentist", "datetime" to "on friday"),
        )
        assertEquals(QueryCalendar(null, true), build("calendar.query", "what's my next meeting", Lang.EN))
        assertEquals(
            QueryCalendar(DateRange(today, today), true),
            build("calendar.query", "cuál es mi próxima reunión hoy", Lang.ES, "datetime" to "hoy"),
        )
        assertEquals(TellDate(null), build("info.date", "what's the date", Lang.EN))
        assertEquals(Weather(null, null, WeatherAspect.GENERAL), build("weather.query", "weather", Lang.EN))
        assertEquals(Weather(null, DateRange(LocalDate.of(2026, 11, 7), LocalDate.of(2026, 11, 8)), WeatherAspect.GENERAL), build("weather.query", "weather this weekend", Lang.EN, "datetime" to "this weekend"))
    }

    @Test
    fun `a day the model passed over still counts`() {
        fun weather(place: String?, day: LocalDate?) = Weather(place, day?.let { DateRange(it, it) }, WeatherAspect.GENERAL)
        assertEquals(weather("madrid", tomorrow), build("weather.query", "qué tiempo hará mañana en Madrid", Lang.ES, "place" to "madrid"))
        assertEquals(weather("london", tomorrow), build("weather.query", "what will the weather be tomorrow in London", Lang.EN, "place" to "london"))
        assertEquals(weather(null, today.plusDays(2)), build("weather.query", "el tiempo de pasado mañana", Lang.ES))
        assertEquals(DateRange(tomorrow, tomorrow), (build("calendar.query", "qué tengo mañana", Lang.ES) as QueryCalendar).range)
        assertEquals(weather("london", tomorrow), build("weather.query", "what will the weather be tomorrow in London", Lang.EN, "datetime" to "tomorrow in", "place" to "london"))
        // One day is not all that was asked.
        assertEquals(weather(null, null), build("weather.query", "will it rain between monday and wednesday", Lang.EN, "datetime" to "between monday and wednesday"))
        // The morning, and the sun.
        assertEquals(weather(null, null), build("weather.query", "el tiempo de esta mañana", Lang.ES))
        assertEquals(weather(null, null), build("weather.query", "weather and sun", Lang.EN))
    }

    @Test
    fun wakingUpIsInTheMorning() {
        val seven = SetAlarm(LocalTime.of(7, 0), tomorrow, oneOff, null)
        assertEquals(seven, build("alarm.set", "wake me up at 7", Lang.EN, "datetime" to "at 7"))
        assertEquals(seven, build("alarm.set", "wake me at 7", Lang.EN, "datetime" to "at 7"))
        assertEquals(seven, build("alarm.set", "despiértame a las 7", Lang.ES, "datetime" to "a las 7"))
        // 11 in the morning is still ahead today; noon, a stated part of the day and a plain alarm are left alone
        assertEquals(seven.copy(time = LocalTime.of(11, 0), date = today), build("alarm.set", "wake me up at 11", Lang.EN, "datetime" to "at 11"))
        assertEquals(seven.copy(time = LocalTime.NOON, date = today), build("alarm.set", "wake me up at 12", Lang.EN, "datetime" to "at 12"))
        assertEquals(seven.copy(time = LocalTime.of(19, 0), date = today), build("alarm.set", "wake me up at 7 pm", Lang.EN, "datetime" to "at 7 pm"))
        assertEquals(seven.copy(time = LocalTime.of(19, 0), date = today), build("alarm.set", "wake me up today at 7", Lang.EN, "datetime" to "today at 7"))
        assertEquals(seven.copy(time = LocalTime.of(19, 0), date = today), build("alarm.set", "set an alarm for 7", Lang.EN, "datetime" to "for 7"))
    }

    @Test
    fun deviceDefaultsAndNulls() {
        assertEquals(OpenCamera(CameraMode.PHOTO), build("camera.open", "open the camera", Lang.EN))
        assertEquals(OpenCamera(CameraMode.VIDEO), build("camera.open", "graba un vídeo", Lang.ES, "camera_mode" to "vídeo"))
        assertEquals(Flashlight(Toggle.TOGGLE), build("device.flashlight", "flashlight", Lang.EN))
        assertEquals(Flashlight(Toggle.OFF), build("device.flashlight", "desactiva la linterna", Lang.ES, "on_off" to "desactiva"))
        assertEquals(DoNotDisturb(Toggle.ON, Duration.ofMinutes(30)), build("device.dnd", "do not disturb for 30 minutes", Lang.EN, "duration" to "30 minutes"))
        assertEquals(DoNotDisturb(Toggle.TOGGLE, null), build("device.dnd", "no molestar", Lang.ES))
        assertEquals(Volume(VolumeStream.MEDIA, VolumeAction.UP, null), build("device.volume", "turn it up", Lang.EN))
        assertEquals(Volume(VolumeStream.RING, VolumeAction.DOWN, null), build("device.volume", "baja el volumen del timbre", Lang.ES, "volume_stream" to "timbre"))
        assertEquals(Volume(VolumeStream.MEDIA, VolumeAction.MAX, null), build("device.volume", "volume to max", Lang.EN, "level" to "max"))
        assertEquals(Volume(VolumeStream.MEDIA, VolumeAction.MUTE, null), build("device.volume", "mute the volume", Lang.EN))
        assertEquals(Volume(VolumeStream.MEDIA, VolumeAction.UNMUTE, null), build("device.volume", "unmute", Lang.EN))
        assertEquals(Volume(VolumeStream.MEDIA, VolumeAction.SET, 30), build("device.volume", "pon el volumen al 30 por ciento", Lang.ES, "level" to "30 por ciento"))
        assertNull(build("device.volume", "volume", Lang.EN))
        assertEquals(Brightness(LevelAction.MIN, null), build("device.brightness", "brillo al mínimo", Lang.ES, "level" to "mínimo"))
        assertEquals(Brightness(LevelAction.SET, 70), build("device.brightness", "set brightness to seventy percent", Lang.EN, "level" to "seventy percent"))
        assertEquals(Brightness(LevelAction.DOWN, null), build("device.brightness", "pon la pantalla más oscura", Lang.ES))
        assertNull(build("device.brightness", "brightness", Lang.EN))
        assertEquals(Ringer(RingerMode.VIBRATE), build("device.ringer", "put the phone on vibrate", Lang.EN, "ringer_mode" to "vibrate"))
        assertEquals(Ringer(RingerMode.SILENT), build("device.ringer", "silence my phone", Lang.EN))
        assertNull(build("device.ringer", "ringer", Lang.EN))
        assertEquals(OpenPanel(SettingPanel.BLUETOOTH, null), build("device.panel", "bluetooth settings", Lang.EN, "setting" to "bluetooth"))
        assertEquals(OpenPanel(SettingPanel.HOTSPOT, Toggle.ON), build("device.panel", "activa la zona wifi", Lang.ES, "on_off" to "activa", "setting" to "zona wifi"))
        assertEquals(OpenPanel(SettingPanel.AIRPLANE, Toggle.ON), build("device.panel", "turn on airplane mode", Lang.EN, "on_off" to "on", "setting" to "airplane mode"))
        assertNull(build("device.panel", "open settings", Lang.EN))
        assertEquals(ControlMedia(MediaAction.NEXT), build("media.control", "play the next song", Lang.EN, "media_action" to "next"))
        assertEquals(ControlMedia(MediaAction.RESUME), build("media.control", "sigue", Lang.ES))
        assertNull(build("media.control", "music", Lang.EN))
    }

    @Test
    fun travelModes() {
        assertEquals(Directions("home", TravelMode.DRIVING), build("maps.directions", "take me home", Lang.EN, "destination" to "home"))
        assertEquals(Directions("la plaza mayor", TravelMode.WALKING), build("maps.directions", "cómo llego a la plaza mayor andando", Lang.ES, "destination" to "la plaza mayor"))
        assertEquals(Directions("centro", TravelMode.TRANSIT), build("maps.directions", "llévame al centro en transporte público", Lang.ES, "destination" to "centro"))
        assertEquals(Directions("work", TravelMode.CYCLING), build("maps.directions", "directions to work by bike", Lang.EN, "destination" to "work", "travel_mode" to "bike"))
        // a mode word inside the destination does not count
        assertEquals(Directions("the train station", TravelMode.DRIVING), build("maps.directions", "navigate to the train station", Lang.EN, "destination" to "the train station"))
    }

    @Test
    fun movingSomethingByAnAmount() {
        fun alarm(text: String, lang: Lang, by: String) = (build("alarm.control", text, lang, "new_datetime" to by) as ControlAlarm).let { listOf(it.action, it.shift, it.newTime) }
        val hour = Duration.ofHours(1)
        assertEquals(listOf(AlarmAction.MOVE, hour, null), alarm("move my alarm an hour later", Lang.EN, "an hour later"))
        assertEquals(listOf(AlarmAction.MOVE, hour.negated(), null), alarm("bring my alarm forward an hour", Lang.EN, "an hour"))
        assertEquals(listOf(AlarmAction.MOVE, Duration.ofMinutes(30).negated(), null), alarm("pon la alarma media hora antes", Lang.ES, "media hora antes"))
        assertEquals(listOf(AlarmAction.MOVE, null, LocalTime.of(7, 30)), alarm("push my alarm back to 7:30", Lang.EN, "7:30"))
        val event = build("calendar.control", "push the dentist back half an hour", Lang.EN, "event_title" to "dentist", "new_datetime" to "half an hour") as ControlEvent
        assertEquals(EventAction.MOVE to Duration.ofMinutes(30), event.action to event.shift)
        val less = build("timer.control", "take five minutes off the timer", Lang.EN, "duration" to "five minutes")
        assertEquals(ControlTimer(TimerAction.ADD, null, Duration.ofMinutes(-5), false), less)
        val more = build("timer.control", "make the timer three minutes longer", Lang.EN, "duration" to "three minutes")
        assertEquals(ControlTimer(TimerAction.ADD, null, Duration.ofMinutes(3), false), more)
    }

    @Test
    fun leavingIsNotArriving() {
        fun trigger(text: String, lang: Lang, words: String) = (build("reminder.create", text, lang, "task" to if (lang == Lang.EN) "buy bread" else "comprar pan", "trigger" to words) as CreateReminder).trigger
        assertEquals(ReminderTrigger.LEAVE_WORK, trigger("recuérdame comprar pan al salir del trabajo", Lang.ES, "al salir del trabajo"))
        assertEquals(ReminderTrigger.LEAVE_HOME, trigger("recuérdame comprar pan al salir de casa", Lang.ES, "al salir de casa"))
        assertEquals(ReminderTrigger.LEAVE_WORK, trigger("remind me to buy bread when leaving work", Lang.EN, "leaving work"))
        assertEquals(ReminderTrigger.ARRIVE_WORK, trigger("recuérdame comprar pan al llegar al trabajo", Lang.ES, "al llegar al trabajo"))
        assertEquals(ReminderTrigger.ARRIVE_HOME, trigger("remind me to buy bread when i get home", Lang.EN, "when i get home"))
    }

    @Test
    fun playingItAgain() {
        for ((text, lang) in listOf("play that again" to Lang.EN, "start this song over" to Lang.EN, "ponla otra vez" to Lang.ES)) assertEquals(ControlMedia(MediaAction.RESTART), build("media.control", text, lang), text)
        for ((text, lang) in listOf("put this song on repeat" to Lang.EN, "turn on shuffle" to Lang.EN, "pon el modo aleatorio" to Lang.ES)) assertEquals(ControlMedia(MediaAction.REPEAT_OR_SHUFFLE), build("media.control", text, lang), text)
    }

    @Test
    fun whoseAddress() {
        assertEquals(ShowContact("ella", ContactField.ADDRESS), build("contact.query", "what's ella's address", Lang.EN, "contact" to "ella's"))
    }

    @Test
    fun silentModeOffIsLoud() {
        assertEquals(Ringer(RingerMode.NORMAL), build("device.ringer", "turn off silent mode", Lang.EN, "ringer_mode" to "silent mode"))
        assertEquals(Ringer(RingerMode.SILENT), build("device.ringer", "pon el móvil en silencioso", Lang.ES))
    }

    @Test
    fun aWholeSentenceIsNotAPlace() {
        assertNull((build("weather.query", "is it windy at my mother's", Lang.EN, "place" to "is it windy at my mother's") as Weather).place)
    }

    @Test
    fun conversionQuantityWords() {
        assertEquals(ConvertUnits(1.0, "mile", "km"), build("convert.units", "convert a mile to km", Lang.EN, "quantity" to "a", "unit_from" to "mile", "unit_to" to "km"))
        assertEquals(ConvertUnits(2.5, "kilos", "libras"), build("convert.units", "convierte 2,5 kilos a libras", Lang.ES, "quantity" to "2,5", "unit_from" to "kilos", "unit_to" to "libras"))
    }
}
