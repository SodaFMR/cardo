package io.github.sodafmr.cardo.brain.respond

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.rules.Currencies
import io.github.sodafmr.cardo.brain.rules.Units
import io.github.sodafmr.cardo.brain.schema.*
import java.text.BreakIterator
import java.time.Clock
import java.time.DateTimeException
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.MonthDay
import java.time.Period
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The words for each [Outcome], given the [Command] that led to it: "did Ana call?" and "show my calls" get the same
 * list and different answers. An answer says the result first and stops; long lists are cut when spoken and complete on
 * screen.
 */
internal class Answers(private val w: ResponseWriter, private val clock: Clock, private val region: () -> String) {
    private val today: LocalDate get() = LocalDate.now(clock)

    private fun t(key: String, lang: Lang, vararg args: String) = Phrasebook.get(key, lang, *args)

    /** The same sentence for the screen and, with [spoken] true, for the voice. */
    private inline fun both(lang: Lang, card: Card? = null, text: (spoken: Boolean) -> String) = w.response(lang, text(false), text(true), card)

    fun of(outcome: Outcome, command: Command?, lang: Lang): Response =
        when (outcome) {
            is Outcome.CallStarted -> callStarted(outcome, lang)
            is Outcome.CallHistoryListed -> callHistory(outcome.entries, command as? CallHistory, lang)
            is Outcome.CallControlled -> w.response(lang, t("done.call.${outcome.action}", lang))
            is Outcome.MessageSent -> {
                val to = outcome.recipientName?.let { t("to.person", lang, it) }.orEmpty()
                w.response(lang, w.vary("done.sent", lang, to + w.onApp(outcome, lang)))
            }
            is Outcome.MessagesRead -> messagesRead(outcome.messages, command as? ReadMessages, lang)

            is Outcome.AlarmSet -> {
                val alarm = outcome.alarm
                val whenText = Formats.scheduleFor(alarm.time, alarm.date, alarm.repeat, today, lang)
                val card = Card.Alarm(alarm.time, alarm.date, alarm.repeat, alarm.label)
                val text = if (alarm.label == null) w.vary("done.alarm", lang, whenText) else t("done.alarm.label", lang, whenText, alarm.label)
                w.response(lang, if (outcome.silent) text + " " + t("done.alarm.silent", lang) else text, card = card)
            }
            is Outcome.NextAlarmIs -> {
                val at = outcome.at ?: return w.response(lang, t("done.nextalarm.none", lang))
                w.response(lang, t("done.nextalarm", lang, Formats.whenText(at, today, lang)), card = Card.Alarm(at.toLocalTime(), at.toLocalDate(), Recurrence(emptySet()), null))
            }
            is Outcome.AlarmsListed -> alarmsListed(outcome.alarms, lang)
            is Outcome.AlarmChanged -> alarmChanged(outcome, lang)

            is Outcome.TimerSet -> {
                val timer = outcome.timer
                val length = Formats.duration(timer.total, lang)
                w.response(lang, if (timer.label == null) w.vary("done.timer", lang, length) else t("done.timer.label", lang, length, timer.label), card = Card.Timers(listOf(timer)))
            }
            is Outcome.TimersListed -> timersListed(outcome.timers, command as? ShowTimers, lang)
            is Outcome.TimerChanged -> timerChanged(outcome, (command as? ControlTimer)?.duration, lang)
            Outcome.Restored -> w.response(lang, t("done.restored", lang))
            is Outcome.StopwatchStarted -> w.response(lang, t("done.stopwatch.started", lang))
            is Outcome.StopwatchStopped -> w.response(lang, t("done.stopwatch.stopped", lang, Formats.duration(outcome.elapsed, lang)))

            is Outcome.ReminderCreated -> reminderCreated(outcome, lang)
            is Outcome.RemindersListed -> remindersListed(outcome.reminders, command as? ListReminders, lang)
            is Outcome.ReminderCancelled -> {
                val list = (command as? CancelReminder)?.list
                both(lang) { spoken ->
                    val task = w.quote(outcome.task, lang, spoken)
                    when {
                        outcome.count > 1 -> t(if (outcome.done) "done.reminder.done.other" else "done.reminder.cancelled.other", lang, outcome.count.toString())
                        outcome.done -> t("done.reminder.done", lang, task)
                        list != null -> t("done.list.removed", lang, outcome.task, w.listName(list, lang))
                        else -> t("done.reminder.cancelled", lang, task)
                    }
                }
            }
            is Outcome.NoteCreated -> w.response(lang, w.vary("done.note", lang), card = Card.Note(outcome.text))
            Outcome.NoteDeleted -> w.response(lang, t("done.note.deleted", lang))

            is Outcome.EventCreated -> {
                val allDay = (command as? CreateEvent)?.allDay == true
                val whenText = if (allDay) Formats.day(outcome.start.toLocalDate(), today, lang) else Formats.whenText(outcome.start, today, lang)
                both(lang) { spoken -> t("done.event", lang, w.quote(outcome.title, lang, spoken), whenText) }
            }
            is Outcome.EventsListed -> eventsListed(outcome, command as? QueryCalendar, lang)
            is Outcome.EventChanged ->
                both(lang) { spoken ->
                    val title = w.quote(UntrustedText(outcome.event.title).shown, lang, spoken)
                    if (outcome.action == EventAction.DELETE) t("done.event.deleted", lang, title) else t("done.event.moved", lang, title, eventWhen(outcome.event, lang))
                }
            is Outcome.ContactIs -> contact(outcome, lang)

            is Outcome.AppOpened -> w.response(lang, t("done.app", lang, outcome.label))
            is Outcome.DeviceChanged -> w.response(lang, deviceChanged(outcome, (command as? DoNotDisturb)?.duration, lang))
            is Outcome.PanelOpened -> {
                // The user asked to switch it, and Android leaves that last tap to them.
                val asked = (command as? OpenPanel)?.desired
                val switched = outcome.switched?.let { Phrasebook.find("done.panel.${outcome.setting}.${if (it) "on" else "off"}", lang) }
                w.response(lang, switched ?: t(if (asked == null) "done.panel" else "done.panel.tap", lang, t("panel.${outcome.setting}", lang)))
            }
            is Outcome.Battery -> {
                val value = "${outcome.percent}%" + if (outcome.charging) ", " + t("card.charging", lang) else ""
                w.response(lang, t(if (outcome.charging) "done.battery.charging" else "done.battery", lang, outcome.percent.toString()), card = Card.Info(t("card.battery", lang), value))
            }
            is Outcome.MediaDone -> {
                val amount = (command as? ControlMedia)?.amount?.takeIf { outcome.action == MediaAction.FORWARD || outcome.action == MediaAction.BACK }
                w.response(lang, if (amount == null) t("done.media.${outcome.action}", lang) else t("done.media.${outcome.action}.by", lang, Formats.duration(amount, lang)))
            }
            is Outcome.NowPlayingIs -> {
                // Whatever the other app puts in its player.
                val name = UntrustedText(outcome.title).shown
                val artist = outcome.artist?.let { UntrustedText(it).shown }?.ifEmpty { null }
                // The card shows its value large, so that is the name of what plays; who plays it is the line above.
                both(lang, Card.Info(listOfNotNull(artist, outcome.appLabel).joinToString(", "), name)) { spoken ->
                    val title = w.quote(name, lang, spoken)
                    if (artist == null) t("done.playing", lang, title, outcome.appLabel) else t("done.playing.by", lang, title, artist)
                }
            }

            is Outcome.TimeIs -> {
                val local = outcome.time.toLocalTime()
                val one = if (lang == Lang.ES && local.hour == 1) ".one" else ""
                val shown = Formats.time(local, lang)
                val text = if (outcome.place == null) t("done.time$one", lang, shown) else t("done.time.place$one", lang, shown, outcome.place)
                val title = if (outcome.place == null) t("card.time", lang) else t("card.time.place", lang, outcome.place)
                w.response(lang, text, card = Card.Info(title, shown))
            }
            is Outcome.DateIs -> {
                val full = Formats.fullDate(outcome.date, today, lang)
                val key =
                    when (outcome.date) {
                        today -> "done.date.today"
                        today.plusDays(1) -> "done.date.tomorrow"
                        today.minusDays(1) -> "done.date.yesterday"
                        else -> "done.date.other"
                    }
                w.response(lang, t(key, lang, full), card = Card.Info(t("card.date", lang), full))
            }
            is Outcome.DaysUntil -> daysUntil(outcome, lang)

            is Outcome.Computed -> {
                val result = Formats.number(outcome.result, lang)
                w.response(
                    lang,
                    display = t("done.computed", lang, outcome.expression.replaceFirstChar { it.titlecase() }, result),
                    speech = t("done.computed", lang, Formats.speakExpression(outcome.expression, lang), result),
                    card = Card.Calc(outcome.expression, result),
                )
            }
            is Outcome.Converted -> converted(outcome, lang)
            is Outcome.MoneyConverted -> money(outcome, lang)
            is Outcome.WeatherIs -> weather(outcome, lang)
            is Outcome.FactIs -> fact(outcome, lang)
            is Outcome.RandomPicked ->
                w.response(lang, when (outcome.kind) {
                    RandomKind.COIN -> t(if (outcome.value == 1) "done.coin.heads" else "done.coin.tails", lang)
                    RandomKind.DICE -> t("done.dice", lang, outcome.value.toString())
                    RandomKind.NUMBER -> w.vary("done.number", lang, outcome.value.toString())
                })

            is Outcome.HandedOff -> handedOff(outcome, command, lang)
            Outcome.Screen -> w.response(lang, screen(command, lang))
        }

    // ---- calls and messages ----------------------------------------------------------------------------------------

    private fun callStarted(o: Outcome.CallStarted, lang: Lang): Response {
        val labelKey = "done.call.contact.${o.label}".takeIf { o.label != null && Phrasebook.find(it, lang) != null } ?: "done.call.contact"
        val card = Card.Contact(o.name ?: Formats.digits(o.digits, false, lang), o.digits, o.label)
        return both(lang, card) { spoken -> if (o.name == null) t("done.call.number", lang, Formats.digits(o.digits, spoken, lang)) else t(labelKey, lang, o.name) }
    }

    private fun callHistory(entries: List<CallEntry>, asked: CallHistory?, lang: Lang): Response {
        val person = asked?.contact?.let { w.person(it, lang) }
        if (entries.isEmpty()) {
            val key = "done.calls.none" + (if (asked?.missedOnly == true) ".missed" else "") + if (person != null) ".from" else ""
            return w.response(lang, t(key, lang, person.orEmpty()))
        }
        fun who(e: CallEntry, spoken: Boolean) = e.name ?: e.digits.ifBlank { null }?.let { Formats.digits(it, spoken, lang) } ?: t("calls.unknown", lang)
        val lines =
            entries.joinToString("\n") { e ->
                val kind = if (e.missed) ", " + t("calls.missed", lang) else if (e.outgoing) ", " + t("calls.outgoing", lang) else ""
                t("calls.line", lang, who(e, false) + kind, Formats.whenText(e.at, today, lang))
            }
        val latest = entries.first()
        val whenText = Formats.whenText(latest.at, today, lang)
        val key =
            when {
                asked?.missedOnly == true && entries.size > 1 -> "done.calls.missed.many"
                latest.missed -> "done.calls.last.missed"
                latest.outgoing -> "done.calls.last.outgoing"
                else -> "done.calls.last"
            }
        val header = t(if (asked?.missedOnly == true) "done.calls.header.missed" else "done.calls.header", lang)
        return w.response(lang, header + "\n" + lines, w.sentenceCase(t(key, lang, who(latest, true), whenText, entries.size.toString())), Card.Calls(entries))
    }

    /** Who and through which app come before the text, so that nothing in it can be taken for Cardo's own words. */
    private fun messagesRead(messages: List<IncomingMessage>, asked: ReadMessages?, lang: Lang): Response {
        if (messages.isEmpty()) return w.response(lang, w.noMessages(asked, lang))
        val header = if (messages.size > 1) t(if (messages.all { it.app == MessagingApp.EMAIL }) "done.emails.count" else "done.messages.count", lang, messages.size.toString()) else null
        val lines = messages.map { m -> t("done.messages.line", lang, sender(m, "sender.unmatched.shown", lang), m.appLabel, m.text?.shown ?: t("done.messages.code.hidden", lang)) }
        val spoken =
            messages.take(MAX_SPOKEN).map { m ->
                val says = "done.messages.says.${m.app}".takeIf { Phrasebook.find(it, lang) != null } ?: "done.messages.says"
                if (m.text == null) t("done.messages.code", lang, m.sender.shown, m.appLabel) else w.endSentence(t(says, lang, sender(m, "sender.unmatched", lang), m.appLabel, w.spokenBody(m.text.shown, lang)))
            }
        val speech = (listOfNotNull(header) + spoken + listOfNotNull(more(messages.size, MAX_SPOKEN, lang))).joinToString(" ")
        return w.response(lang, (listOfNotNull(header) + lines).joinToString("\n"), speech, Card.Messages(messages))
    }

    /** Anybody can call themselves "Mum" in most apps, so a name that is not tied to a contact is said to be only that. */
    private fun sender(m: IncomingMessage, unmatched: String, lang: Lang) = m.sender.shown.let { if (m.matched || it.none(Char::isLetter)) it else t(unmatched, lang, it) }

    private fun more(total: Int, said: Int, lang: Lang) = if (total > said) t("done.more", lang, (total - said).toString()) else null

    // ---- alarms and timers -----------------------------------------------------------------------------------------

    private fun alarmWhen(a: AlarmItem, lang: Lang): String {
        val repeat = Formats.recurrence(a.repeat, lang)
        return when {
            repeat != null -> Formats.atTime(a.time, lang) + " " + repeat
            a.date != null -> Formats.whenText(a.date.atTime(a.time), today, lang, on = true)
            else -> Formats.atTime(a.time, lang)
        }
    }

    private fun alarmsListed(alarms: List<AlarmItem>, lang: Lang): Response {
        if (alarms.isEmpty()) return w.response(lang, t("done.nextalarm.none", lang))
        val on = alarms.filter { it.enabled }
        fun item(a: AlarmItem) = listOfNotNull(a.label, alarmWhen(a, lang)).joinToString(" ")
        val header =
            when {
                on.isEmpty() -> t("done.alarms.off", lang)
                on.size == 1 -> t("done.alarms.one", lang)
                else -> t("done.alarms.other", lang, on.size.toString())
            }
        val display = (listOf(header) + alarms.map { item(it) + if (it.enabled) "" else ", " + t("alarm.off", lang) }).joinToString("\n")
        val speech = if (on.isEmpty()) header else spokenList(header, on.map { item(it) }, lang)
        return w.response(lang, display, speech, Card.Alarms(alarms))
    }

    private fun alarmChanged(o: Outcome.AlarmChanged, lang: Lang): Response {
        val one = o.alarms.singleOrNull()
        val key = "done.alarm.${o.action}"
        val text =
            when {
                one != null && o.action == AlarmAction.MOVE -> t("$key.one", lang, Formats.scheduleFor(one.time, one.date, one.repeat, today, lang))
                one != null && Phrasebook.find("$key.one", lang) != null -> t("$key.one", lang, Formats.ofTime(one.time, lang))
                o.alarms.size > 1 && Phrasebook.find("$key.other", lang) != null -> t("$key.other", lang, o.alarms.size.toString())
                else -> t(key, lang)
            }
        val card = one?.takeIf { o.action == AlarmAction.MOVE || o.action == AlarmAction.ON }?.let { Card.Alarm(it.time, it.date, it.repeat, it.label) }
        return w.response(lang, text, card = card)
    }

    /** "3 minutes 20 seconds left"; from ten minutes on, whole minutes are enough. */
    private fun left(timer: TimerItem, lang: Lang): String {
        val seconds = timer.remaining.seconds.coerceAtLeast(0)
        val rounded = if (seconds >= 600) Duration.ofMinutes((seconds + 30) / 60) else Duration.ofSeconds(seconds)
        val text = Formats.duration(rounded, lang)
        return t(if (text.startsWith("1 ")) "timer.left.one" else "timer.left", lang, text)
    }

    private fun paused(timer: TimerItem, lang: Lang) = if (timer.endsAt == null) t("timer.paused", lang) else ""

    private fun timerName(timer: TimerItem, lang: Lang) = timer.label?.let { t("timer.label", lang, it) } ?: t("timer.length", lang, Formats.duration(timer.total, lang))

    private fun timersListed(timers: List<TimerItem>, asked: ShowTimers?, lang: Lang): Response {
        if (timers.isEmpty()) return w.response(lang, asked?.label?.let { t("done.timers.none.label", lang, it) } ?: t("done.timers.none", lang))
        val single = timers.singleOrNull()
        val text =
            if (single != null) {
                w.sentenceCase(left(single, lang)) + single.label?.let { " " + t("timer.on", lang, it) }.orEmpty() + paused(single, lang) + "."
            } else {
                val items = timers.take(MAX_SPOKEN).map { w.sentenceCase(timerName(it, lang)) + ", " + left(it, lang) + paused(it, lang) + "." }
                (listOf(t("done.timers.other", lang, timers.size.toString())) + items + listOfNotNull(more(timers.size, MAX_SPOKEN, lang))).joinToString(" ")
            }
        return w.response(lang, text, card = Card.Timers(timers))
    }

    private fun timerChanged(o: Outcome.TimerChanged, amount: Duration?, lang: Lang): Response {
        val one = o.timers.singleOrNull()
        val key = "done.timer.${o.action}"
        if (o.action == TimerAction.CANCEL) {
            return w.response(lang, if (o.timers.size > 1) t("$key.other", lang, o.timers.size.toString()) else one?.label?.let { t("$key.label", lang, it) } ?: t(key, lang))
        }
        val text = t(if (o.action == TimerAction.ADD && amount?.isNegative == true) "$key.less" else key, lang) + (one?.let { " " + w.sentenceCase(left(it, lang)) + "." }.orEmpty())
        return w.response(lang, text, card = Card.Timers(o.timers).takeIf { o.timers.isNotEmpty() })
    }

    // ---- reminders and lists ---------------------------------------------------------------------------------------

    private fun reminderCreated(o: Outcome.ReminderCreated, lang: Lang): Response {
        val at = o.at
        val whenText = o.trigger?.let { t("trigger.$it", lang) } ?: at?.let { reminderWhen(it, o.repeat, lang) }
        // Chosen once, so that the screen and the voice say the same.
        val text =
            when {
                whenText != null -> w.vary("done.reminder", lang, whenText, "{task}")
                o.list != null -> t("done.list.added", lang, "{task}", w.listName(o.list, lang))
                else -> t("done.reminder.untimed", lang, "{task}")
            }
        return both(lang, Card.Reminder(o.task, at)) { spoken -> text.replace("{task}", if (o.list != null && whenText == null) o.task else w.quote(o.task, lang, spoken)) }
    }

    internal fun reminderWhen(at: LocalDateTime, repeat: Recurrence, lang: Lang): String =
        Formats.recurrence(repeat, lang)?.let { Formats.atTime(at.toLocalTime(), lang) + " " + it } ?: Formats.whenText(at, today, lang, on = true)

    private fun remindersListed(items: List<ReminderItem>, asked: ListReminders?, lang: Lang): Response {
        val list = asked?.list ?: items.mapNotNull { it.list }.toSet().singleOrNull()?.takeIf { name -> items.all { it.list == name } }
        if (list != null) {
            val name = w.listName(list, lang)
            if (items.isEmpty()) return w.response(lang, w.sentenceCase(t("done.list.empty", lang, name)))
            val header = if (items.size == 1) t("done.list.one", lang, name) else t("done.list.other", lang, name, items.size.toString())
            return listed(header, items.map { it.task }, MAX_SPOKEN_LIST, Card.Reminders(items), lang)
        }
        if (items.isEmpty()) return w.response(lang, asked?.range?.takeIf { it.start == it.endInclusive }?.let { t("done.reminders.none.on", lang, Formats.day(it.start, today, lang, on = true)) } ?: t("done.reminders.none", lang))
        val header = if (items.size == 1) t("done.reminders.one", lang) else t("done.reminders.other", lang, items.size.toString())
        fun item(r: ReminderItem) = listOfNotNull(r.task, r.at?.let { reminderWhen(it, r.repeat, lang) } ?: r.trigger?.let { t("trigger.$it", lang) }).joinToString(" ")
        return listed(header, items.map { item(it) }, MAX_SPOKEN, Card.Reminders(items), lang)
    }

    private fun listed(header: String, items: List<String>, spoken: Int, card: Card, lang: Lang) =
        w.response(lang, (listOf(header) + items).joinToString("\n"), spokenList(header, items, lang, spoken), card)

    private fun spokenList(header: String, items: List<String>, lang: Lang, spoken: Int = MAX_SPOKEN): String =
        (listOf(w.endSentence(header.removeSuffix(":") + ": " + Formats.list(items.take(spoken), lang))) + listOfNotNull(more(items.size, spoken, lang))).joinToString(" ")

    // ---- calendar and contacts -------------------------------------------------------------------------------------

    fun eventWhen(e: EventItem, lang: Lang) =
        if (e.allDay) t("event.allday", lang, Formats.day(e.start.toLocalDate(), today, lang, on = true)) else Formats.whenText(e.start, today, lang, on = true)

    private fun eventsListed(o: Outcome.EventsListed, asked: QueryCalendar?, lang: Lang): Response {
        // Invitations are written by other people.
        val events = o.events.map { it.copy(title = UntrustedText(it.title).shown, location = it.location?.let { place -> UntrustedText(place).shown }) }
        val range = o.range
        val card = Card.Events(range, events).takeIf { events.isNotEmpty() }
        val first = events.firstOrNull()
        if (asked != null && (asked.nextOnly || asked.title != null)) {
            if (first == null) return w.response(lang, asked.title?.let { t("done.events.none.title", lang, w.quote(it, lang, false)) } ?: t("done.events.none.next", lang))
            val place = first.location?.takeIf { it.isNotBlank() }?.let { t("event.at", lang, it) }.orEmpty()
            return both(lang, card) { spoken -> t(if (asked.title != null) "done.events.title" else "done.events.next", lang, w.quote(first.title, lang, spoken), eventWhen(first, lang) + place) }
        }
        val singleDay = range.start == range.endInclusive
        val rangeText =
            if (singleDay) {
                Formats.day(range.start, today, lang, on = true)
            } else {
                t("range.multi", lang, Formats.shortDate(range.start, today, lang), Formats.shortDate(range.endInclusive, today, lang))
            }
        val whenText = if (asked?.time == null) rangeText else rangeText + " " + Formats.atTime(asked.time, lang)
        if (first == null) return w.response(lang, w.sentenceCase(t("done.events.none", lang, whenText)))
        fun item(e: EventItem): String {
            val day = if (singleDay) null else Formats.day(e.start.toLocalDate(), today, lang, on = true)
            return if (e.allDay) t("event.allday", lang, listOfNotNull(e.title, day).joinToString(" ")) else listOfNotNull(e.title, day, Formats.atTime(e.start.toLocalTime(), lang)).joinToString(" ")
        }
        val header = w.sentenceCase(if (events.size == 1) t("done.events.one", lang, whenText) else t("done.events.other", lang, whenText, events.size.toString()))
        return listed(header, events.map { item(it) }, MAX_SPOKEN, Card.Events(range, events), lang)
    }

    private fun contact(o: Outcome.ContactIs, lang: Lang): Response {
        val key = "done.contact.${o.field}"
        if (o.values.isEmpty()) return w.response(lang, t("$key.none", lang, o.name))
        fun value(raw: String, spoken: Boolean) =
            when (o.field) {
                ContactField.PHONE -> Formats.digits(raw, spoken, lang)
                ContactField.EMAIL -> if (spoken) Formats.speakEmail(raw, lang) else raw
                ContactField.ADDRESS -> raw.lines().filter { it.isNotBlank() }.joinToString(", ") { it.trim() }
                ContactField.BIRTHDAY -> birthday(raw, lang)
            }
        val shown = o.values.map { value(it, false) }
        val card = if (o.field == ContactField.PHONE) Card.Contact(o.name, o.values.first(), null) else Card.Info(o.name, shown.first())
        val display = if (shown.size == 1) t(key, lang, o.name, shown.single()) else (listOf(t("$key.other", lang, o.name, shown.size.toString())) + shown).joinToString("\n")
        val said = o.values.take(MAX_SPOKEN).map { value(it, true) }
        val speech = if (shown.size == 1) t(key, lang, o.name, said.single()) else spokenList(t("$key.other", lang, o.name, shown.size.toString()), o.values.map { value(it, true) }, lang)
        return w.response(lang, display, speech, card)
    }

    /** "May 12" from `1990-05-12` or `--05-12`; anything else as it is stored. */
    private fun birthday(raw: String, lang: Lang): String =
        try {
            val day = if (raw.startsWith("--")) MonthDay.parse(raw) else LocalDate.parse(raw).let { MonthDay.of(it.month, it.dayOfMonth) }
            Formats.shortDate(day.atYear(LEAP_YEAR), LocalDate.of(LEAP_YEAR, 1, 1), lang)
        } catch (_: DateTimeException) {
            raw
        }

    // ---- device ----------------------------------------------------------------------------------------------------

    private fun deviceChanged(o: Outcome.DeviceChanged, length: Duration?, lang: Lang): String {
        val key =
            when (o.setting) {
                DeviceSetting.FLASHLIGHT -> o.on?.let { if (it) "done.flashlight.on" else "done.flashlight.off" }
                DeviceSetting.VOLUME ->
                    when {
                        o.percent != null -> "done.volume.percent"
                        o.on == false -> "done.volume.muted"
                        o.on == true -> "done.volume.unmuted"
                        else -> null
                    }
                DeviceSetting.RINGER -> o.ringer?.let { "done.ringer.$it" }
                DeviceSetting.DND -> {
                    if (o.on == true && length != null) return t("done.dnd.until", lang, untilText(LocalDateTime.now(clock) + length, lang))
                    o.on?.let { if (it) "done.dnd.on" else "done.dnd.off" }
                }
                DeviceSetting.BRIGHTNESS -> if (o.percent != null) "done.brightness.percent" else "done.brightness.changed"
            } ?: "done.generic"
        return t(key, lang, (o.percent ?: 0).toString())
    }

    /** "8:00 PM" / "las 20:00", or "tomorrow at 8:00 AM" on another day. */
    private fun untilText(end: LocalDateTime, lang: Lang): String =
        if (end.toLocalDate() == today) Formats.theTime(end.toLocalTime(), lang) else Formats.whenText(end, today, lang)

    // ---- numbers ---------------------------------------------------------------------------------------------------

    private fun daysUntil(o: Outcome.DaysUntil, lang: Lang): Response {
        val date = Formats.fullDate(o.date, today, lang)
        val key =
            when (o.days) {
                0L -> "done.days.today"
                1L -> "done.days.tomorrow"
                -1L -> "done.days.yesterday"
                else -> if (o.days > 0) "done.days" else "done.days.past"
            }
        return w.response(lang, t(key, lang, abs(o.days).toString(), date), card = Card.Info(date, t(if (abs(o.days) == 1L) "days.one" else "days.other", lang, abs(o.days).toString())))
    }

    private fun converted(o: Outcome.Converted, lang: Lang): Response {
        val from = Units.name(o.from, o.value, lang)
        val to = Units.name(o.to, o.result, lang)
        val card = Card.Calc(t("card.convert", lang, Formats.number(o.value, lang), from, to), Formats.number(o.result, lang) + " " + to)
        return both(lang, card) { spoken ->
            val result = Formats.number(if (spoken) Formats.rounded(o.result) else o.result, lang)
            t(if (o.value == 1.0) "done.converted.one" else "done.converted", lang, Formats.number(o.value, lang), from, result, to)
        }
    }

    private fun money(o: Outcome.MoneyConverted, lang: Lang): Response {
        val result = Formats.rounded(o.result)
        val from = Formats.amount(o.value, lang) + " " + Currencies.name(o.from, o.value, lang)
        val to = Formats.amount(result, lang) + " " + Currencies.name(o.to, result, lang)
        val rate = if (o.asOf == today) t("rate.today", lang) else t("rate.day", lang, Formats.shortDate(o.asOf, today, lang))
        return w.response(lang, t("done.money", lang, from, to, rate), card = Card.Calc(from, to, o.asOf))
    }

    // ---- weather ---------------------------------------------------------------------------------------------------

    private fun degrees(celsius: Int) = if (region() in FAHRENHEIT) (celsius * 9 / 5.0 + 32).roundToInt() else celsius

    private fun wet(d: DayForecast) = d.sky in WET || (d.rainPercent ?: 0) >= LIKELY

    private fun weather(o: Outcome.WeatherIs, lang: Lang): Response {
        val card = Card.Weather(o.place, o.nowC, o.nowSky, o.days)
        val day = o.days.first()
        val text =
            when {
                o.days.size == 1 || o.aspect == WeatherAspect.SUN -> weatherDay(o, day, lang)
                o.aspect == WeatherAspect.WIND -> weatherDay(o, o.days.maxBy { it.windKmh }, lang)
                else -> weatherDays(o, lang)
            }
        val lines = if (o.days.size > 1) o.days.joinToString("\n") { dayLine(it, lang) } else null
        return w.response(lang, listOfNotNull(w.sentenceCase(text), lines).joinToString("\n"), w.sentenceCase(text), card)
    }

    private fun dayLine(d: DayForecast, lang: Lang): String =
        w.sentenceCase(Formats.day(d.date, today, lang)) + ", " + t("weather.day", lang, t("sky.${d.sky}", lang), degrees(d.minC).toString(), degrees(d.maxC).toString())

    private fun weatherDay(o: Outcome.WeatherIs, d: DayForecast, lang: Lang): String {
        val whenText = Formats.day(d.date, today, lang, on = true)
        val low = degrees(d.minC).toString()
        val high = degrees(d.maxC).toString()
        return when (o.aspect) {
            WeatherAspect.RAIN -> {
                val snow = if ((o.nowSky.takeIf { it in WET } ?: d.sky) == Sky.SNOW) ".snow" else ""
                val percent = d.rainPercent
                when {
                    o.nowSky in WET -> t("weather.rain.now$snow", lang, o.place)
                    wet(d) && percent != null -> t("weather.rain.yes$snow", lang, whenText, o.place) + " " + t("weather.rain.chance", lang, percent.toString())
                    wet(d) -> t("weather.rain.yes$snow", lang, whenText, o.place)
                    (percent ?: 0) >= POSSIBLE -> t("weather.rain.maybe", lang, whenText, o.place, percent.toString())
                    else -> t("weather.rain.no", lang, whenText, o.place)
                }
            }
            WeatherAspect.WIND -> {
                val strength = if (d.windKmh < 20) "light" else if (d.windKmh < 40) "moderate" else "strong"
                val miles = region() in MILES
                val speed = if (miles) (d.windKmh / 1.609344).roundToInt() else d.windKmh
                t("weather.wind", lang, whenText, o.place, t("wind.$strength", lang), t(if (miles) "wind.mph" else "wind.kmh", lang, speed.toString()))
            }
            WeatherAspect.SUN -> t("weather.sun", lang, whenText, o.place, Formats.atTime(d.sunrise, lang), Formats.atTime(d.sunset, lang))
            WeatherAspect.TEMPERATURE, WeatherAspect.GENERAL -> {
                val general = o.aspect == WeatherAspect.GENERAL
                if (o.nowC == null) {
                    val sky = t("sky.${d.sky}", lang)
                    return if (general) t("weather.day.in", lang, whenText, o.place, sky, low, high) + rainNote(d, lang) else t("weather.temperature.day", lang, whenText, o.place, low, high)
                }
                val now = degrees(o.nowC).toString()
                val nowText = if (general && o.nowSky != null) t("weather.now.sky", lang, now, o.place, t("sky.${o.nowSky}", lang)) else t("weather.now", lang, now, o.place)
                val feels = o.feelsC?.takeIf { abs(it - o.nowC) >= NOTICEABLE }?.let { t("weather.feels", lang, degrees(it).toString()) }.orEmpty()
                "$nowText$feels. " + t("weather.today", lang, low, high) + if (general) rainNote(d, lang) else ""
            }
        }
    }

    /** The chance of rain when the sky did not already say it. */
    private fun rainNote(d: DayForecast, lang: Lang) = d.rainPercent?.takeIf { it >= POSSIBLE && d.sky !in WET }?.let { " " + t("weather.rain.chance", lang, it.toString()) }.orEmpty()

    /** Several days in one breath: the range of temperatures and the wet days. */
    private fun weatherDays(o: Outcome.WeatherIs, lang: Lang): String {
        val low = degrees(o.days.minOf { it.minC }).toString()
        val high = degrees(o.days.maxOf { it.maxC }).toString()
        val wet = o.days.filter { wet(it) }
        val snow = if (wet.any { it.sky == Sky.SNOW }) ".snow" else ""
        val rain =
            when (wet.size) {
                0 -> t("weather.days.dry", lang)
                o.days.size -> t("weather.days.wet$snow", lang)
                else -> t("weather.days.rain$snow", lang, Formats.list(wet.map { Formats.day(it.date, today, lang, on = true) }, lang))
            }
        return if (o.aspect == WeatherAspect.RAIN) rain else t("weather.days", lang, o.place, low, high) + " " + rain
    }

    // ---- facts -----------------------------------------------------------------------------------------------------

    private fun fact(o: Outcome.FactIs, lang: Lang): Response {
        val key = "fact.${o.aspect}"
        val amount = o.amount
        val date = o.date
        val short: String? =
            when (o.aspect) {
                FactAspect.CAPITAL, FactAspect.AUTHOR, FactAspect.CREATOR, FactAspect.LEADER -> o.text?.let { t(key, lang, o.title, it) }
                FactAspect.POPULATION -> amount?.let { t(key, lang, o.title, Formats.big(it, lang)) }
                FactAspect.AREA, FactAspect.HEIGHT -> amount?.let { t(key, lang, o.title, Formats.big(it, lang) + o.unit?.let { unit -> " " + Units.name(unit, amount, lang) }.orEmpty()) }
                FactAspect.BORN, FactAspect.DIED, FactAspect.FOUNDED ->
                    when {
                        date != null -> t(key, lang, o.title, Formats.longDate(date, lang))
                        amount != null -> t("$key.year", lang, o.title, if (amount < 0) t("year.bc", lang, (-amount).toInt().toString()) else amount.toInt().toString())
                        else -> null
                    }
                FactAspect.AGE -> (amount?.toInt() ?: date?.let { Period.between(it, today).years })?.let { t(key, lang, o.title, it.toString()) }
                FactAspect.SUMMARY, FactAspect.LIVE -> null
            }
        if (short != null) return w.response(lang, short, card = Card.Fact(o.title, short, o.url))
        val text = o.text ?: return w.response(lang, t("done.screen", lang), card = Card.Fact(o.title, o.title, o.url))
        return w.response(lang, text, t("fact.SUMMARY", lang) + " " + firstSentences(text, lang), Card.Fact(o.title, text, o.url))
    }

    /** The start of an article without its brackets (dates, pronunciation), short enough to listen to. */
    private fun firstSentences(text: String, lang: Lang): String {
        var plain = text
        repeat(2) { plain = plain.replace(BRACKETS, "") }
        val sentences = BreakIterator.getSentenceInstance(Locale.forLanguageTag(lang.name.lowercase())).apply { setText(plain) }
        var end = sentences.next()
        val second = sentences.next()
        if (second != BreakIterator.DONE && second <= MAX_SPOKEN_TEXT) end = second
        return plain.substring(0, if (end == BreakIterator.DONE) plain.length else end).trim()
    }

    // ---- other apps and screens ------------------------------------------------------------------------------------

    private fun handedOff(o: Outcome.HandedOff, command: Command?, lang: Lang): Response {
        val card = Card.Handoff(o.appLabel, o.query)
        val reason = o.reason
        if (reason != null) return w.response(lang, t("handoff.$reason", lang, o.appLabel), card = card)
        return both(lang, card) { spoken ->
            when (command) {
                // Emergency numbers land here: the call is one tap away.
                is CallNumber -> t("handoff.dialer", lang, Formats.digits(command.digits ?: o.query.orEmpty(), spoken, lang))
                is CallContact -> t("handoff.contact", lang, o.appLabel, command.contact?.let { w.person(it, lang) }.orEmpty())
                is ComposeEmail -> t("handoff.email", lang, o.appLabel)
                is Directions ->
                    when (val to = command.destination) {
                        null -> t("handoff.directions", lang, o.appLabel)
                        "home", "casa", "mi casa" -> t("handoff.directions.home", lang, o.appLabel)
                        else -> t("handoff.directions.to", lang, o.appLabel, w.quote(to, lang, spoken))
                    }
                is Translate -> t("handoff.translate", lang, o.appLabel)
                is AskFact, is Weather -> t("handoff.look", lang, o.appLabel)
                is WebSearch, is MapsSearch -> o.query?.let { t("handoff.search", lang, w.quote(it, lang, spoken), o.appLabel) } ?: t("done.app", lang, o.appLabel)
                is PlayMedia -> o.query?.let { t("handoff.play", lang, w.quote(it, lang, spoken), o.appLabel) } ?: t("done.app", lang, o.appLabel)
                else -> t("done.app", lang, o.appLabel)
            }
        }
    }

    private fun screen(command: Command?, lang: Lang): String =
        when (command) {
            is OpenCardoSettings -> t(command.page?.let { "screen.$it" } ?: "screen.settings", lang)
            is ShowNotes -> t("screen.notes", lang)
            is OpenCamera -> t("screen.camera", lang)
            else -> t("done.screen", lang)
        }

    private companion object {
        const val MAX_SPOKEN = 3
        const val MAX_SPOKEN_LIST = 6
        const val MAX_SPOKEN_TEXT = 260
        const val LEAP_YEAR = 2024 // so that February 29 is a valid birthday

        /** Chances of rain in percent. */
        const val LIKELY = 50
        const val POSSIBLE = 25

        /** Degrees Celsius between the temperature and what it feels like that are worth saying. */
        const val NOTICEABLE = 3
        val WET = setOf(Sky.DRIZZLE, Sky.RAIN, Sky.SNOW, Sky.THUNDER)
        val FAHRENHEIT = setOf("US", "LR", "BS", "BZ", "KY", "PW", "FM", "MH")
        val MILES = setOf("US", "GB", "LR")
        val BRACKETS = Regex("\\s*\\([^()]*\\)|\\s*\\[[^\\[\\]]*]")
    }
}
