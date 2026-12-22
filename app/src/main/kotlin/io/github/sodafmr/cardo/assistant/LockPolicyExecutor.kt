package io.github.sodafmr.cardo.assistant

import io.github.sodafmr.cardo.actions.people.Callee
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.settings.LockGroup
import io.github.sodafmr.cardo.settings.LockRule

/**
 * What Cardo does before the phone is unlocked, in front of the [actions] that do whatever they are told. Every command
 * goes through here, also one that was confirmed or that waited for the unlock: it is the phone that says whether it is
 * locked, each time, and never the voice or the conversation.
 *
 * [callee] tells whose number it is.
 */
class LockPolicyExecutor(
    private val actions: ActionExecutor,
    private val isLocked: () -> Boolean,
    private val rules: () -> Map<LockGroup, LockRule>,
    private val callee: suspend (digits: String) -> Callee,
) : ActionExecutor {
    override suspend fun execute(command: Command, chosen: Choice?, confirmed: Boolean): ActionResult {
        if (!isLocked()) return actions.execute(command, chosen, confirmed)
        return when (rule(command)) {
            LockRule.UNLOCK -> ActionResult.NeedsUnlock(command)
            LockRule.CONFIRM if !confirmed -> ActionResult.NeedsConfirmation(command, (command as? CallContact)?.contact?.let { Outcome.CallStarted(it, "", null) }, chosen)
            LockRule.CONFIRM, LockRule.ALLOW -> actions.execute(command, chosen, confirmed).withoutNumbers()
        }
    }

    /** A new command does not compile until it has a rule. What shows something private or opens another app always waits for the unlock. */
    private suspend fun rule(command: Command): LockRule =
        when (command) {
            is ReadMessages, is CallHistory, is ShowNotes, is ListReminders, is QueryCalendar, is ShowContact, Briefing, is Parking -> LockRule.UNLOCK
            // They read out what they are about to change, and the last call says who it was with.
            is CancelReminder, is ControlEvent, is CallLast -> LockRule.UNLOCK
            is SendMessage, is ReplyMessage -> LockRule.UNLOCK
            is OpenApp, is ComposeEmail, is OpenPanel, is OpenCardoSettings, is WebSearch, is Translate, is MapsSearch, is Directions -> LockRule.UNLOCK

            is CallContact -> if (command.app == null || command.app == MessagingApp.ANY) chosen(LockGroup.CALLS) else LockRule.UNLOCK
            is CallNumber ->
                when (command.digits?.let { callee(it) }) {
                    // Without a number the question is which.
                    Callee.EMERGENCY, null -> LockRule.ALLOW
                    // The number is always read back, so a second question adds nothing.
                    Callee.CONTACT -> if (chosen(LockGroup.CALLS) == LockRule.UNLOCK) LockRule.UNLOCK else LockRule.ALLOW
                    Callee.OTHER -> LockRule.UNLOCK
                }
            is CreateReminder, is CreateNote -> chosen(LockGroup.REMINDERS_NOTES)
            is CreateEvent -> chosen(LockGroup.CALENDAR)

            // The phone allows as much on its own lock screen, or it is about nobody.
            is ControlCall, is OpenCamera, is Flashlight, is Volume, is Ringer, is DoNotDisturb, is Brightness, BatteryLevel -> LockRule.ALLOW
            is SetAlarm, ShowAlarms, NextAlarm, is ControlAlarm, is SetTimer, is ShowTimers, is ControlTimer, StartStopwatch, StopStopwatch -> LockRule.ALLOW
            is ControlMedia, is PlayMedia, NowPlaying -> LockRule.ALLOW
            is TellTime, is TellDate, is Calculate, is ConvertUnits, is PickRandom, is AskFact, is Weather -> LockRule.ALLOW
            // They only take back or put back what was just done.
            Restore, Cancel -> LockRule.ALLOW
            // The conversation answers these by itself.
            Help, Yes, No, Repeat, Greeting, Thanks, Identity, Joke, is OutOfScope -> LockRule.ALLOW
        }

    private fun chosen(group: LockGroup) = rules()[group] ?: LockRule.UNLOCK

    /** To choose between two people their names are enough. */
    private fun ActionResult.withoutNumbers(): ActionResult =
        if (this is ActionResult.NeedsChoice) copy(options = options.map { it.copy(detail = null) }) else this
}
