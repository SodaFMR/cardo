package io.github.sodafmr.cardo.brain.respond

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CallEntry
import io.github.sodafmr.cardo.brain.schema.CallNumber
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.CreateEvent
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.DeviceSetting
import io.github.sodafmr.cardo.brain.schema.EventItem
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.Greeting
import io.github.sodafmr.cardo.brain.schema.Identity
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.Recipient
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.ReminderItem
import io.github.sodafmr.cardo.brain.schema.ReplyMessage
import io.github.sodafmr.cardo.brain.schema.Response
import io.github.sodafmr.cardo.brain.schema.SendMessage
import io.github.sodafmr.cardo.brain.schema.Thanks
import io.github.sodafmr.cardo.brain.schema.UiAction
import java.time.Clock
import java.time.LocalDate
import kotlin.random.Random

/**
 * Turns language-free results (outcomes, questions, failures) into a [Response]: what to show, what to say, an
 * optional card and buttons. All copy lives in [Phrasebook]; number, time and list formatting in [Formats].
 *
 * The speech text of every response is passed through [Formats.speakable], so it never carries emoji, symbols or
 * markdown whatever the user's own words (message bodies, names) contained.
 */
class ResponseWriter(private val clock: Clock, private val random: Random) {
    private val today: LocalDate get() = LocalDate.now(clock)

    private fun t(key: String, lang: Lang, vararg args: String) = Phrasebook.get(key, lang, *args)

    private val confirmButtons = listOf(UiAction.Confirm, UiAction.CancelAction)

    private fun response(lang: Lang, display: String, speech: String = display, card: Card? = null, buttons: List<UiAction> = emptyList()) = Response(display, Formats.speakable(speech, lang), lang, card, buttons)

    private fun quote(text: String, lang: Lang, spoken: Boolean) = if (spoken) text else t("quote", lang, text)

    private fun endSentence(text: String) = if (text.trimEnd().lastOrNull() in setOf('.', '!', '?')) text.trim() else text.trim() + "."

    private fun sentenceCase(text: String): String {
        val i = text.indexOfFirst { it.isLetter() }
        return if (i < 0) text else text.substring(0, i) + text[i].uppercaseChar() + text.substring(i + 1)
    }

    /** A number for display or, when [spoken], with the minus sign as a word. */
    private fun num(value: Double, lang: Lang, spoken: Boolean): String {
        val text = Formats.number(value, lang)
        return if (spoken && text.startsWith("-")) t("speak.minus", lang) + " " + text.drop(1) else text
    }

    // ---- answers -------------------------------------------------------------------------------------------------

    /** The answer for something that was done; carries a card where one fits (see the mapping in each branch). */
    fun done(outcome: Outcome, lang: Lang): Response =
        when (outcome) {
            is Outcome.CallStarted -> {
                val name = outcome.name
                val labelKey = "done.call.contact.${outcome.label}".takeIf { outcome.label != null && Phrasebook.find(it, lang) != null } ?: "done.call.contact"
                fun text(spoken: Boolean) =
                    when {
                        name == null -> t("done.call.number", lang, Formats.digits(outcome.digits, spoken, lang))
                        else -> t(labelKey, lang, name)
                    }
                val shown = name ?: Formats.digits(outcome.digits, false, lang)
                response(lang, text(false), text(true), Card.Contact(shown, outcome.digits, outcome.label))
            }

            is Outcome.CallHistoryListed -> callHistory(outcome, lang)

            is Outcome.MessageSent -> {
                val to = outcome.recipientName?.let { t("to.person", lang, it) }.orEmpty()
                response(lang, t("done.sent", lang, to + t("app.on.${outcome.app}", lang)))
            }

            is Outcome.MessagesRead -> messagesRead(outcome, lang)

            is Outcome.AlarmSet -> {
                val whenText = Formats.scheduleFor(outcome.time, outcome.date, outcome.repeat, today, lang)
                val text = if (outcome.label != null) t("done.alarm.label", lang, whenText, outcome.label) else t("done.alarm", lang, whenText)
                response(lang, text, card = Card.Alarm(outcome.time, outcome.date, outcome.repeat, outcome.label))
            }

            is Outcome.NextAlarmIs ->
                if (outcome.at == null) {
                    response(lang, t("done.nextalarm.none", lang))
                } else {
                    response(lang, t("done.nextalarm", lang, Formats.whenText(outcome.at, today, lang)), card = Card.Alarm(outcome.at.toLocalTime(), outcome.at.toLocalDate(), Recurrence(emptySet()), null))
                }

            is Outcome.TimerSet -> {
                val length = Formats.duration(outcome.duration, lang)
                val text = if (outcome.label != null) t("done.timer.label", lang, length, outcome.label) else t("done.timer", lang, length)
                response(lang, text, card = Card.Timer(outcome.duration, outcome.label))
            }

            is Outcome.StopwatchStarted -> response(lang, t("done.stopwatch.started", lang))

            is Outcome.StopwatchStopped -> response(lang, t("done.stopwatch.stopped", lang, Formats.duration(outcome.elapsed, lang)))

            is Outcome.ReminderCreated -> {
                val whenText = Formats.scheduleFor(outcome.at.toLocalTime(), outcome.at.toLocalDate(), outcome.repeat, today, lang)
                response(lang, t("done.reminder", lang, whenText, outcome.task), card = Card.Reminder(outcome.task, outcome.at))
            }

            is Outcome.RemindersListed -> remindersListed(outcome, lang)

            is Outcome.ReminderCancelled -> response(lang, t("done.reminder.cancelled", lang, outcome.task))

            is Outcome.NoteCreated -> response(lang, t("done.note", lang), card = Card.Note(outcome.text))

            is Outcome.EventCreated -> {
                val whenText = Formats.whenText(outcome.start, today, lang, on = true)
                response(lang, t("done.event", lang, quote(outcome.title, lang, false), whenText), t("done.event", lang, outcome.title, whenText))
            }

            is Outcome.EventsListed -> eventsListed(outcome, lang)

            is Outcome.AppOpened -> response(lang, t("done.app", lang, outcome.label))

            is Outcome.DeviceChanged -> response(lang, deviceChanged(outcome, lang))

            is Outcome.PanelOpened -> response(lang, t("done.panel", lang, t("panel.${outcome.setting}", lang)))

            is Outcome.Battery -> {
                val key = if (outcome.charging) "done.battery.charging" else "done.battery"
                val value = "${outcome.percent}%" + if (outcome.charging) ", " + t("card.charging", lang) else ""
                response(lang, t(key, lang, outcome.percent.toString()), card = Card.Info(t("card.battery", lang), value))
            }

            is Outcome.MediaDone -> response(lang, t("done.media.${outcome.action}", lang))

            is Outcome.TimeIs -> {
                val local = outcome.time.toLocalTime()
                val one = if (lang == Lang.ES && local.hour == 1) ".one" else ""
                val shown = Formats.time(local, lang)
                val text = if (outcome.place == null) t("done.time$one", lang, shown) else t("done.time.place$one", lang, shown, outcome.place)
                val title = if (outcome.place == null) t("card.time", lang) else t("card.time.place", lang, outcome.place)
                response(lang, text, card = Card.Info(title, shown))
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
                response(lang, t(key, lang, full), card = Card.Info(t("card.date", lang), full))
            }

            is Outcome.Computed -> {
                val result = Formats.number(outcome.result, lang)
                response(
                    lang,
                    display = t("done.computed", lang, outcome.expression, result),
                    speech = t("done.computed", lang, Formats.speakExpression(outcome.expression, lang), num(outcome.result, lang, spoken = true)),
                    card = Card.Calc(outcome.expression, result),
                )
            }

            is Outcome.Converted -> {
                val key = if (outcome.value == 1.0) "done.converted.one" else "done.converted"
                fun text(spoken: Boolean) = t(key, lang, num(outcome.value, lang, spoken), outcome.from, num(outcome.result, lang, spoken), outcome.to)
                val result = Formats.number(outcome.result, lang) + " " + outcome.to
                val expression = t("card.convert", lang, Formats.number(outcome.value, lang), outcome.from, outcome.to)
                response(lang, text(false), text(true), Card.Calc(expression, result))
            }

            is Outcome.HandedOff -> {
                val text = if (outcome.query == null) t("done.handoff", lang, outcome.appLabel) else t("done.handoff.query", lang, outcome.appLabel, outcome.query)
                response(lang, text, card = Card.Handoff(outcome.appLabel, outcome.query))
            }

            Outcome.Screen -> response(lang, t("done.screen", lang))
        }

    private fun callHistory(outcome: Outcome.CallHistoryListed, lang: Lang): Response {
        val entries = outcome.entries
        if (entries.isEmpty()) return response(lang, t("done.calls.none", lang))
        fun who(e: CallEntry, spoken: Boolean) = e.name ?: Formats.digits(e.digits, spoken, lang)
        val lines =
            entries.joinToString("\n") { e ->
                val who = who(e, false) + if (e.missed) ", " + t("calls.missed", lang) else ""
                t("calls.line", lang, who, Formats.whenText(e.at, today, lang))
            }
        val latest = entries.first()
        val last = t(if (latest.missed) "done.calls.last.missed" else "done.calls.last", lang, who(latest, true), Formats.whenText(latest.at, today, lang))
        val speech = if (entries.size > 1) t("done.calls.count", lang, entries.size.toString()) + " " + last else last
        return response(lang, t("done.calls.header", lang) + "\n" + lines, speech, Card.Calls(entries))
    }

    private fun messagesRead(outcome: Outcome.MessagesRead, lang: Lang): Response {
        val messages = outcome.messages
        if (messages.isEmpty()) return response(lang, t("done.messages.none", lang))
        val display =
            messages.joinToString("\n") { m -> t("done.messages.line", lang, m.sender, m.appLabel, m.text) }
                .let { lines -> if (messages.size > 1) t("done.messages.count", lang, messages.size.toString()) + "\n" + lines else lines }
        val spoken = messages.take(MAX_SPOKEN).joinToString(" ") { m -> endSentence(t("done.messages.says", lang, m.sender, m.text)) }
        val speech =
            buildString {
                if (messages.size > 1) append(t("done.messages.count", lang, messages.size.toString())).append(' ')
                append(spoken)
                if (messages.size > MAX_SPOKEN) append(' ').append(t("done.more", lang, (messages.size - MAX_SPOKEN).toString()))
            }
        return response(lang, display, speech, Card.Messages(messages))
    }

    private fun remindersListed(outcome: Outcome.RemindersListed, lang: Lang): Response {
        val items = outcome.reminders
        if (items.isEmpty()) return response(lang, t("done.reminders.none", lang))
        val header = if (items.size == 1) t("done.reminders.one", lang) else t("done.reminders.other", lang, items.size.toString())
        fun item(r: ReminderItem): String {
            val whenText = Formats.recurrence(r.repeat, lang)?.let { Formats.atTime(r.at.toLocalTime(), lang) + " " + it } ?: Formats.whenText(r.at, today, lang, on = true)
            return "${r.task} $whenText"
        }
        val display = header + "\n" + items.joinToString("\n") { item(it) }
        val speech = endSentence(header.removeSuffix(":") + ": " + Formats.list(items.take(MAX_SPOKEN).map { item(it) }, lang)) + moreSuffix(items.size, lang)
        return response(lang, display, speech, Card.Reminders(items))
    }

    private fun moreSuffix(total: Int, lang: Lang) = if (total > MAX_SPOKEN) " " + t("done.more", lang, (total - MAX_SPOKEN).toString()) else ""

    private fun eventsListed(outcome: Outcome.EventsListed, lang: Lang): Response {
        val range: DateRange = outcome.range
        val singleDay = range.start == range.endInclusive
        val rangeText =
            if (singleDay) {
                Formats.day(range.start, today, lang, on = true)
            } else {
                t("range.multi", lang, Formats.shortDate(range.start, today, lang), Formats.shortDate(range.endInclusive, today, lang))
            }
        val events = outcome.events
        if (events.isEmpty()) return response(lang, t("done.events.none", lang, rangeText))
        fun item(e: EventItem): String {
            val day = if (singleDay) "" else Formats.day(e.start.toLocalDate(), today, lang, on = true)
            return if (e.allDay) {
                t("event.allday", lang, listOf(e.title, day).filter { it.isNotEmpty() }.joinToString(" "))
            } else {
                listOf(e.title, day, Formats.atTime(e.start.toLocalTime(), lang)).filter { it.isNotEmpty() }.joinToString(" ")
            }
        }
        val header = if (events.size == 1) t("done.events.one", lang, rangeText) else t("done.events.other", lang, events.size.toString(), rangeText)
        val display = header + "\n" + events.joinToString("\n") { item(it) }
        val speech = endSentence(header.removeSuffix(":") + ": " + Formats.list(events.take(MAX_SPOKEN).map { item(it) }, lang)) + moreSuffix(events.size, lang)
        return response(lang, display, speech, Card.Events(range, events))
    }

    private fun deviceChanged(o: Outcome.DeviceChanged, lang: Lang): String {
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
                DeviceSetting.DND -> o.on?.let { if (it) "done.dnd.on" else "done.dnd.off" }
                DeviceSetting.BRIGHTNESS -> if (o.percent != null) "done.brightness.percent" else "done.brightness.changed"
            } ?: "done.generic"
        return t(key, lang, (o.percent ?: 0).toString())
    }

    // ---- questions -----------------------------------------------------------------------------------------------

    /** One short question for a missing [slot] of [command]; wording can depend on the intent ("Who should I call?"). */
    fun ask(slot: String, command: Command, lang: Lang): Response = ask(slot, command.intent, lang)

    /** [ask] by intent id, for when no command could be built yet. */
    fun ask(slot: String, intent: String, lang: Lang): Response {
        val text =
            Phrasebook.find("ask.$slot.$intent", lang)
                ?: Phrasebook.find("ask.$slot", lang)
                ?: t("ask.fallback", lang, slot.replace('_', ' '))
        return response(lang, text)
    }

    /** A pick-one question: a [Card.Choices] and one [UiAction.Pick] per option; speech stays short. */
    fun askChoice(slot: String, options: List<Choice>, lang: Lang): Response {
        val card = Card.Choices(options)
        val buttons = options.map { UiAction.Pick(it) }
        return response(lang, choiceQuestion(options, lang), card = card, buttons = buttons)
    }

    private fun choiceQuestion(options: List<Choice>, lang: Lang): String {
        val many = t("choice.many", lang, options.size.toString())
        if (options.size > MAX_SPOKEN_CHOICES) return many
        val labels = options.mapNotNull { it.numberLabel }
        val sameContact = options.map { it.label }.toSet().size == 1
        if (options.size > 1 && sameContact && labels.size == options.size && labels.toSet().size == labels.size) {
            val phrases = Formats.listOr(labels.map { t("labelphrase.$it", lang) }, lang)
            return sentenceCase(t("choice.numbers", lang, options.first().label, phrases))
        }
        fun name(c: Choice, withDetail: Boolean): String =
            listOfNotNull(c.label, c.numberLabel?.let { t("label.$it", lang) }, c.detail.takeIf { withDetail }).joinToString(" ")
        var names = options.map { name(it, false) }
        if (names.toSet().size != names.size) names = options.map { name(it, true) }
        if (names.toSet().size != names.size) return many
        return t("choice.list", lang, Formats.listOr(names, lang))
    }

    /** "Did you want to set a timer?" with yes/no, or a two-way pick between intents [a] and [b] (intent ids). */
    fun askIntent(a: String, b: String, lang: Lang): Response {
        if (b == "out_of_scope") return response(lang, t("askintent.yesno", lang, intentPhrase(a, lang)), buttons = confirmButtons)
        val choices = listOf(a, b).map { Choice(it, intentPhrase(it, lang), null) }
        val text = t("askintent.either", lang, Formats.listOr(choices.map { it.label }, lang))
        return response(lang, text, card = Card.Choices(choices), buttons = choices.map { UiAction.Pick(it) })
    }

    private fun intentPhrase(intent: String, lang: Lang) = Phrasebook.find("intent.$intent", lang) ?: intent.replace('.', ' ').replace('_', ' ')

    // ---- confirmation --------------------------------------------------------------------------------------------

    /**
     * Reads back what is about to happen. Messages read the body and recipient (the recipient from [preview]'s
     * `MessageSent` when there is one), a number call reads the number, an event reads title, day and time; any other
     * command gets a generic "Do you want to ...?". Always `[Confirm, CancelAction]`.
     */
    fun confirm(command: Command, preview: Outcome?, lang: Lang): Response {
        val sent = preview as? Outcome.MessageSent
        return when {
            command is SendMessage && !command.body.isNullOrBlank() -> {
                val recipient = sent?.recipientName ?: command.recipient?.let { recipientText(it, false, lang) }
                val spokenRecipient = sent?.recipientName ?: command.recipient?.let { recipientText(it, true, lang) }
                val app = sent?.app ?: command.app
                messageReadback("confirm.message", command.body, recipient, spokenRecipient, app, lang)
            }
            command is ReplyMessage && !command.body.isNullOrBlank() -> messageReadback("confirm.reply", command.body, sent?.recipientName, sent?.recipientName, sent?.app ?: MessagingApp.ANY, lang)
            command is CallNumber && !command.digits.isNullOrBlank() ->
                response(lang, t("confirm.call", lang, Formats.digits(command.digits, false, lang)), t("confirm.call", lang, Formats.digits(command.digits, true, lang)), buttons = confirmButtons)
            command is CreateEvent && !command.title.isNullOrBlank() && command.start != null -> {
                val whenText = Formats.whenText(command.start, today, lang, on = true)
                response(lang, t("confirm.event", lang, quote(command.title, lang, false), whenText), t("confirm.event", lang, command.title, whenText), buttons = confirmButtons)
            }
            else -> response(lang, t("confirm.generic", lang, intentPhrase(command.intent, lang)), buttons = confirmButtons)
        }
    }

    private fun recipientText(recipient: Recipient, spoken: Boolean, lang: Lang) =
        when (recipient) {
            is Recipient.Contact -> recipient.name
            is Recipient.Number -> Formats.digits(recipient.digits, spoken, lang)
        }

    private fun messageReadback(key: String, body: String, recipient: String?, spokenRecipient: String?, app: MessagingApp, lang: Lang): Response {
        fun text(spoken: Boolean): String {
            val who = if (spoken) spokenRecipient else recipient
            val tail = (who?.let { t("to.person", lang, it) }.orEmpty() + if (who != null) t("app.on.$app", lang) else "")
            return t(key, lang, quote(body, lang, spoken), tail)
        }
        val card = if (key == "confirm.message") Card.Message(recipient.orEmpty(), body, app) else null
        return response(lang, text(false), text(true), card, confirmButtons)
    }

    // ---- permissions, failures and everything else -----------------------------------------------------------------

    fun permission(p: CardoPermission, lang: Lang): Response = response(lang, t("perm.$p", lang), buttons = listOf(UiAction.Grant(p)))

    fun unlock(lang: Lang): Response = response(lang, t("unlock", lang), buttons = listOf(UiAction.Unlock))

    /**
     * Explains why something could not be done. [detail] is the name or app kind when known; with a [suggestion] it
     * also asks "Did you mean ...?" and offers `[Confirm, CancelAction]` (a yes re-runs with the suggestion).
     */
    fun failed(reason: FailReason, detail: String?, lang: Lang, suggestion: String? = null): Response {
        val base =
            when {
                detail.isNullOrBlank() -> t("failed.$reason", lang)
                reason == FailReason.NO_HANDLER_APP -> {
                    val kind = detail.trim()
                    val english = Phrasebook.find("appkind.${kind.lowercase()}", Lang.EN) ?: kind
                    val article = if (english.first().lowercaseChar() in "aeiou") "an $english" else "a $english"
                    t("failed.$reason.detail", lang, article, Phrasebook.find("appkind.${kind.lowercase()}", lang) ?: kind)
                }
                Phrasebook.find("failed.$reason.detail", lang) != null -> t("failed.$reason.detail", lang, detail.trim())
                else -> t("failed.$reason", lang)
            }
        if (suggestion.isNullOrBlank()) return response(lang, base)
        return response(lang, base + " " + t("failed.suggestion", lang, suggestion), buttons = confirmButtons)
    }

    /** Cardo cannot do this offline; offers a web search (the dialog maps the `Confirm` to a WebSearch hand-off). */
    fun outOfScope(text: String, lang: Lang): Response = response(lang, t("outofscope", lang), buttons = confirmButtons)

    /** Attempt 1: a plain apology; from attempt 2 on, a different line and the `Type` button. */
    fun notHeard(attempt: Int, lang: Lang): Response =
        if (attempt <= 1) response(lang, t("notheard.1", lang)) else response(lang, t("notheard.2", lang), buttons = listOf(UiAction.Type))

    fun help(lang: Lang): Response = response(lang, t("help", lang))

    /** "Yes?" after a bare wake word; also the prompt when the user switches to typing. */
    fun listening(lang: Lang): Response = response(lang, t("listening", lang))

    fun cancelled(lang: Lang): Response = response(lang, t("cancelled", lang))

    /** Greeting, thanks and identity replies, one of several variants chosen with the injected random; any other command gets [help]. */
    fun canned(command: Command, lang: Lang): Response {
        val key =
            when (command) {
                Greeting -> "canned.greeting"
                Thanks -> "canned.thanks"
                Identity -> "canned.identity"
                else -> return help(lang)
            }
        val variants = Phrasebook.variants(key, lang)
        return response(lang, variants[random.nextInt(variants.size)])
    }

    private companion object {
        const val MAX_SPOKEN = 3
        const val MAX_SPOKEN_CHOICES = 3
    }
}
