package io.github.sodafmr.cardo.brain.schema

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertThrows

class IntentCatalogTest {
    /** One hand-written instance per [Command] subclass, so the test reads each `intent` property. */
    private val samples: List<Command> = listOf(
        CallContact(null, null, false),
        CallNumber(null, false),
        CallLast(CallLastKind.REDIAL),
        CallHistory(false),
        ControlCall(CallAction.ANSWER),
        SendMessage(null, null, MessagingApp.ANY),
        ReadMessages(null, MessagingApp.ANY),
        ReplyMessage(null, null),
        ComposeEmail(null, null, null),
        SetAlarm(null, null, Recurrence(emptySet()), null),
        ShowAlarms,
        NextAlarm,
        ControlAlarm(AlarmAction.OFF, null, null, null, null, false),
        SetTimer(null, null),
        ShowTimers(),
        ControlTimer(TimerAction.PAUSE, null, null, false),
        StartStopwatch,
        StopStopwatch,
        CreateReminder(null, null, Recurrence(emptySet())),
        ListReminders(null),
        CancelReminder(null),
        Restore,
        CreateNote(null),
        ShowNotes(),
        CreateEvent(null, null, null, false, null),
        QueryCalendar(null, false),
        ControlEvent(EventAction.MOVE, null, null, null, null, null),
        ShowContact(null, null),
        OpenApp(null),
        OpenCamera(CameraMode.PHOTO),
        Flashlight(Toggle.ON),
        Volume(VolumeStream.MEDIA, VolumeAction.UP, null),
        Ringer(RingerMode.NORMAL),
        DoNotDisturb(Toggle.ON, null),
        Brightness(LevelAction.UP, null),
        OpenPanel(SettingPanel.WIFI, null),
        BatteryLevel,
        ControlMedia(MediaAction.PLAY),
        PlayMedia(null, null),
        NowPlaying,
        TellTime(null),
        TellDate(null),
        Briefing,
        Calculate(null),
        ConvertUnits(null, null, null),
        WebSearch(null),
        AskFact(null, FactAspect.SUMMARY, ""),
        Translate(null, null),
        Weather(null, null, WeatherAspect.GENERAL),
        MapsSearch(null),
        Directions(null, TravelMode.DRIVING),
        Parking(ParkingAction.FIND),
        Help,
        Cancel,
        Yes,
        No,
        Repeat,
        OpenCardoSettings(null),
        Greeting,
        Thanks,
        Identity,
        Joke,
        PickRandom(RandomKind.COIN, null),
        OutOfScope(""),
    )

    @Test
    fun `ids has 63 unique entries`() {
        assertEquals(63, IntentCatalog.ids.size)
        assertEquals(63, IntentCatalog.ids.toSet().size)
    }

    @Test
    fun `every id is the intent of exactly one Command subclass`() {
        // Nobody asks for Restore: it is what "undo" becomes after something was deleted.
        assertEquals(IntentCatalog.ids, samples.filter { it != Restore }.map { it.intent })
    }

    @Test
    fun `samples cover every sealed subclass of Command`() {
        assertEquals(Command::class.sealedSubclasses.toSet(), samples.map { it::class }.toSet())
        assertEquals(samples.size, samples.map { it::class }.toSet().size)
    }

    @Test
    fun `slotTypes has 35 unique entries`() {
        assertEquals(35, IntentCatalog.slotTypes.size)
        assertEquals(35, IntentCatalog.slotTypes.toSet().size)
    }

    @Test
    fun `requiredSlots is defined for every id and names only known slot types`() {
        for (id in IntentCatalog.ids) {
            val required = IntentCatalog.requiredSlots(id)
            assertTrue(IntentCatalog.slotTypes.containsAll(required), "$id requires unknown slot in $required")
        }
    }

    @Test
    fun `requiredSlots values match the spec`() {
        val expected = mapOf(
            "call.contact" to setOf("contact"),
            "call.number" to setOf("phone_number"),
            "message.send" to setOf("contact", "message_body"),
            "message.reply" to setOf("message_body"),
            "alarm.set" to setOf("datetime"),
            "timer.set" to setOf("duration"),
            "reminder.create" to setOf("task"),
            "note.create" to setOf("note_text"),
            "calendar.create" to setOf("event_title", "datetime"),
            "calendar.control" to setOf("event_title"),
            "contact.query" to setOf("contact"),
            "app.open" to setOf("app_name"),
            "calc.evaluate" to setOf("expression"),
            "convert.units" to setOf("quantity", "unit_from", "unit_to"),
            "web.search" to setOf("search_query"),
            "knowledge.query" to setOf("search_query"),
            "translate.text" to setOf("search_query", "language"),
            "maps.search" to setOf("search_query"),
            "maps.directions" to setOf("destination"),
        )
        for (id in IntentCatalog.ids) {
            assertEquals(expected[id] ?: emptySet<String>(), IntentCatalog.requiredSlots(id), id)
        }
    }

    @Test
    fun `requiredSlots rejects unknown intents`() {
        assertThrows(IllegalArgumentException::class.java) { IntentCatalog.requiredSlots("no.such.intent") }
    }
}
