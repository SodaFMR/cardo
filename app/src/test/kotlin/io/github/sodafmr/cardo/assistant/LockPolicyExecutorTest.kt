package io.github.sodafmr.cardo.assistant

import io.github.sodafmr.cardo.actions.people.Callee
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.settings.DefaultLockRules
import io.github.sodafmr.cardo.settings.LockGroup
import io.github.sodafmr.cardo.settings.LockRule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LockPolicyExecutorTest {
    private val once = Recurrence(emptySet())

    /** Each of these shows something private, sends something or opens another app. */
    private val afterUnlocking: List<Command> = listOf(
        ReadMessages(null, MessagingApp.ANY), CallHistory(false), ShowNotes(), ListReminders(null), QueryCalendar(null, false), ShowContact("Ana", null), Briefing,
        SendMessage(Recipient.Contact("Ana"), "hi", MessagingApp.SMS), ReplyMessage("ok"), ComposeEmail("Ana", null, "hi"),
        CallLast(CallLastKind.REDIAL), CancelReminder(null), ControlEvent(EventAction.DELETE, null, null, null, null, null), CreateEvent("Dentist", null, null, false, null),
        OpenApp("Maps"), OpenPanel(SettingPanel.WIFI, null), OpenCardoSettings(null), WebSearch("cats"), Translate("hi", null), MapsSearch("cafe"),
        Directions("Vigo", TravelMode.DRIVING), Parking(ParkingAction.FIND),
    )

    private val atOnce: List<Command> = listOf(
        CallContact("Ana", null, false), CallNumber("112", false), ControlCall(CallAction.ANSWER),
        SetAlarm(null, null, once, null), ShowAlarms, NextAlarm, ControlAlarm(AlarmAction.OFF, null, null, null, null, false),
        SetTimer(null, null), ShowTimers(), ControlTimer(TimerAction.PAUSE, null, null, false), StartStopwatch, StopStopwatch,
        CreateReminder("buy bread", null, once), CreateNote("bread"), Restore, Cancel,
        OpenCamera(CameraMode.PHOTO), Flashlight(Toggle.ON), Volume(VolumeStream.MEDIA, VolumeAction.UP, null), Ringer(RingerMode.NORMAL), DoNotDisturb(Toggle.ON, null),
        Brightness(LevelAction.UP, null), BatteryLevel, ControlMedia(MediaAction.PLAY), PlayMedia(null, null), NowPlaying,
        TellTime(null), TellDate(null), Calculate("1+1"), ConvertUnits(1.0, "km", "m"), PickRandom(RandomKind.COIN, null), AskFact("cats", FactAspect.SUMMARY, ""), Weather(null, null, WeatherAspect.GENERAL),
        Help, Yes, No, Repeat, Greeting, Thanks, Identity, Joke, OutOfScope(""),
    )

    private val done = ActionResult.Done(Outcome.Screen)
    private val executed = mutableListOf<Command>()
    private var result: ActionResult = done
    private var locked = true
    private var rules = DefaultLockRules
    private val executor = LockPolicyExecutor(
        object : ActionExecutor {
            override suspend fun execute(command: Command, chosen: Choice?, confirmed: Boolean) = result.also { executed += command }
        },
        { locked },
        { rules },
        { digits ->
            when (digits) {
                "112" -> Callee.EMERGENCY
                "600111222" -> Callee.CONTACT
                else -> Callee.OTHER
            }
        },
    )

    private fun run(command: Command, confirmed: Boolean = false) = runBlocking { executor.execute(command, null, confirmed) }

    @Test
    fun `every command has been thought about`() =
        assertEquals(Command::class.java.permittedSubclasses.map { it.simpleName }.sorted(), (afterUnlocking + atOnce).map { it.javaClass.simpleName }.sorted())

    @Test
    fun `nothing private runs before unlocking, not even after a yes`() {
        for (command in afterUnlocking) for (confirmed in listOf(false, true)) {
            assertEquals(ActionResult.NeedsUnlock(command), run(command, confirmed))
        }
        assertEquals(emptyList<Command>(), executed)
        locked = false
        for (command in afterUnlocking) assertEquals(done, run(command))
        assertEquals(afterUnlocking, executed)
    }

    @Test
    fun `no rule of the user opens what is private`() {
        rules = LockGroup.entries.associateWith { LockRule.ALLOW }
        for (command in afterUnlocking.filter { it !is CreateEvent }) assertEquals(ActionResult.NeedsUnlock(command), run(command))
        assertEquals(done, run(CreateEvent("Dentist", null, null, false, null)))
    }

    @Test
    fun `the rest runs`() {
        for (command in atOnce) assertEquals(done, run(command))
        assertEquals(atOnce, executed)
    }

    @Test
    fun `the user can ask for a question or the unlock`() {
        val own = listOf(CallContact("Ana", null, false), CreateReminder("buy bread", null, once), CreateNote("bread"), CreateEvent("Dentist", null, null, false, null))
        rules = LockGroup.entries.associateWith { LockRule.CONFIRM }
        for (command in own) {
            assertEquals(command, (run(command) as ActionResult.NeedsConfirmation).command)
            assertEquals(done, run(command, confirmed = true))
        }
        assertEquals(own, executed)
        rules = LockGroup.entries.associateWith { LockRule.UNLOCK }
        for (command in own) assertEquals(ActionResult.NeedsUnlock(command), run(command, confirmed = true))
        assertEquals("an emergency never waits", done, run(CallNumber("112", false)))
    }

    @Test
    fun `a number that is not a contact waits for the unlock, and so does a call through another app`() {
        for (command in listOf(CallNumber("612345678", false), CallNumber("*21*600111222#", false), CallContact("Ana", null, false, MessagingApp.WHATSAPP))) {
            assertEquals(ActionResult.NeedsUnlock(command), run(command, confirmed = true))
        }
        assertEquals(done, run(CallNumber("600111222", false)))
    }

    @Test
    fun `the numbers of a contact are not shown to choose from`() {
        result = ActionResult.NeedsChoice("contact", listOf(Choice("phone:1", "Ana", "600 111 222", NumberLabel.MOBILE)))
        assertEquals(ActionResult.NeedsChoice("contact", listOf(Choice("phone:1", "Ana", null, NumberLabel.MOBILE))), run(CallContact("Ana", null, false)))
        locked = false
        assertEquals(result, run(CallContact("Ana", null, false)))
    }
}
