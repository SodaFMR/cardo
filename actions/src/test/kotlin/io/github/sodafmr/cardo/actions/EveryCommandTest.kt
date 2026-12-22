package io.github.sodafmr.cardo.actions

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.respond.Phrasebook
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.net.NetAnswer
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every command of the schema does something on the phone, or Cardo says honestly that it cannot yet. */
class EveryCommandTest : ActionsTest() {
    private val once = Recurrence(emptySet())
    private val ana = Recipient.Contact("Ana")

    private val samples: List<Command> = listOf(
        CallContact("Ana", null, false), CallNumber("600111222", false), CallLast(CallLastKind.REDIAL), CallHistory(true), ControlCall(CallAction.ANSWER),
        SendMessage(ana, "Hi", MessagingApp.SMS), ReadMessages(null, MessagingApp.ANY), ReplyMessage("Hi"), ComposeEmail("Ana", null, null),
        SetAlarm(LocalTime.of(7, 0), null, once, null), ShowAlarms, NextAlarm, ControlAlarm(AlarmAction.OFF, null, null, null, null, false),
        SetTimer(Duration.ofMinutes(5), null), ShowTimers(), ControlTimer(TimerAction.PAUSE, null, null, false), StartStopwatch, StopStopwatch,
        CreateReminder("x", null, once), ListReminders(null), CancelReminder("x"), CreateNote("x"), ShowNotes(),
        CreateEvent("x", LocalDateTime.of(2026, 12, 24, 9, 0), null, false, null), QueryCalendar(null, false), ControlEvent(EventAction.DELETE, "x", null, null, null, null),
        ShowContact("Ana", ContactField.PHONE), OpenApp("x"), OpenCamera(CameraMode.PHOTO),
        Flashlight(Toggle.ON), Volume(VolumeStream.MEDIA, VolumeAction.UP, null), Ringer(RingerMode.VIBRATE), DoNotDisturb(Toggle.ON, null), Brightness(LevelAction.UP, null),
        OpenPanel(SettingPanel.WIFI, null), BatteryLevel, ControlMedia(MediaAction.PAUSE), PlayMedia("x", null), NowPlaying,
        TellTime(null), TellDate(null), Briefing, Calculate("2 plus 2"), ConvertUnits(1.0, "miles", "km"), WebSearch("x"), AskFact("x", FactAspect.SUMMARY, "what is x"),
        Translate("x", "German"), Weather("Sevilla", null, WeatherAspect.GENERAL), MapsSearch("x"), Directions("x", TravelMode.DRIVING), Parking(ParkingAction.SAVE),
        Help, Cancel, Yes, No, Repeat, OpenCardoSettings(null), Greeting, Thanks, Identity, Joke, PickRandom(RandomKind.COIN, null), OutOfScope("x"),
    )

    /** Answered by the conversation, which never sends them to be executed. */
    private val answeredInTalk = setOf("cardo.help", "cardo.cancel", "cardo.yes", "cardo.no", "cardo.repeat", "chitchat.greeting", "chitchat.thanks", "chitchat.identity", "chitchat.joke", "out_of_scope")

    /** Left for a later version, each with a sentence of its own. */
    private val later = listOf(Briefing, Parking(ParkingAction.SAVE), Parking(ParkingAction.FIND), CreateReminder("x", null, once, trigger = ReminderTrigger.ENTER_CAR), Translate("x", "German"), CallContact("Ana", null, false, MessagingApp.WHATSAPP))

    @Test
    fun `there is a sample of every intent`() = assertEquals(IntentCatalog.ids, samples.map { it.intent })

    @Test
    fun `none is forgotten`() {
        val unsupported = samples.filter { (run(it) as? ActionResult.Failed)?.reason == FailReason.NOT_SUPPORTED }.map { it.intent }.toSet()
        // This phone has no flashlight, no Wi-Fi screen and no app to translate.
        assertEquals(answeredInTalk + setOf("info.briefing", "maps.parking", "translate.text", "device.flashlight", "device.panel"), unsupported)
    }

    @Test
    fun `what comes later is said in both languages`() {
        for (command in later) {
            assertFails(FailReason.NOT_SUPPORTED, command)
            for (language in Lang.entries) assertTrue("${command.intent} $language", Phrasebook.find("failed.NOT_SUPPORTED.${command.intent}", language) != null)
        }
    }

    @Test
    fun `without any access every command asks for it or fails without breaking`() {
        granted.clear()
        val results = samples.associateWith { run(it, confirmed = true) }
        fun asking(permission: CardoPermission) = results.filterValues { it == ActionResult.NeedsPermission(permission) }.keys.map { it.intent }
        assertEquals(listOf("call.contact", "message.send", "email.compose", "contact.query"), asking(CardoPermission.CONTACTS))
        assertEquals(listOf("call.number"), asking(CardoPermission.CALL_PHONE))
        assertEquals(listOf("call.last", "call.history"), asking(CardoPermission.CALL_LOG))
        assertEquals(listOf("alarm.set", "timer.set"), asking(CardoPermission.EXACT_ALARMS))
        assertEquals(listOf("calendar.create", "calendar.query", "calendar.control"), asking(CardoPermission.CALENDAR))
        assertEquals(listOf("message.read", "message.reply", "media.now"), asking(CardoPermission.NOTIFICATION_ACCESS))
        assertEquals(listOf("device.dnd"), asking(CardoPermission.DND_ACCESS))
        assertEquals(listOf("device.brightness"), asking(CardoPermission.WRITE_SETTINGS))
        // An error is only for the phone's own faults, and there is none here.
        assertEquals(emptyList<String>(), results.filterValues { it is ActionResult.Failed && it.reason == FailReason.ERROR }.keys.map { it.intent })
    }

    @Test
    fun `access taken away in the middle is asked for again`() {
        book = null
        assertEquals(ActionResult.NeedsPermission(CardoPermission.CONTACTS), run(ShowContact("Ana", ContactField.PHONE)))
        assertEquals("and it is still missing", ActionResult.NeedsPermission(CardoPermission.CONTACTS), run(CallContact("Ana", null, false)))
    }

    @Test
    fun `a fault of an online service is not a crash`() {
        net.answer = { throw IllegalStateException("bug") }
        assertEquals(ActionResult.Failed(FailReason.ERROR), run(Weather("Sevilla", null, WeatherAspect.GENERAL)))
        net.answer = { NetAnswer.NotFound }
    }
}
