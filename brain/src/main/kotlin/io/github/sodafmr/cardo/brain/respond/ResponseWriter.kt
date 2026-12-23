package io.github.sodafmr.cardo.brain.respond

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.brain.text.Emoji
import io.github.sodafmr.cardo.brain.text.Fold
import io.github.sodafmr.cardo.brain.text.Written
import java.time.Clock
import java.time.LocalDate
import java.util.Locale
import kotlin.random.Random

/**
 * Turns language-free results (outcomes, questions, failures) into a [Response]: what to show, what to say, an
 * optional card and buttons. All copy lives in [Phrasebook]; number, time and list formatting in [Formats]; the answer
 * for each [Outcome] in [Answers].
 *
 * The speech text of every response is passed through [Formats.speakable], so it never carries emoji, symbols or
 * markdown whatever the user's own words (message bodies, names) contained.
 *
 * [region] is the country of the phone (ISO 3166). It decides between kilometers and miles, and between Celsius and
 * Fahrenheit while [temperatureUnit] is null, which means that the user has not chosen. [hours24] is the clock of the phone,
 * which the cards follow too; null writes the hours as each language does.
 */
class ResponseWriter(
    private val clock: Clock,
    private val random: Random,
    temperatureUnit: () -> TemperatureUnit? = { null },
    private val hours24: () -> Boolean? = { null },
    region: () -> String = { Locale.getDefault().country },
) {
    private val today: LocalDate get() = LocalDate.now(clock)
    private val answers = Answers(this, clock, region) { temperatureUnit() ?: TemperatureUnit.of(region()) }

    private fun t(key: String, lang: Lang, vararg args: String) = Phrasebook.get(key, lang, *args)

    private val confirmButtons = listOf(UiAction.Confirm, UiAction.CancelAction)

    // ---- building blocks -------------------------------------------------------------------------------------------

    internal fun response(lang: Lang, display: String, speech: String = display, card: Card? = null, buttons: List<UiAction> = emptyList()) = 
        Response(onPhoneClock(display, lang), cheerful(Formats.speakable(speech, lang), lang), lang, if (card is Card.Info) card.copy(value = onPhoneClock(card.value, lang)) else card, buttons)

    private fun onPhoneClock(text: String, lang: Lang) =
        when (hours24()) {
            true -> Formats.on24Hours(text)
            false -> if (lang == Lang.ES) Formats.on12Hours(text) else text
            null -> text
        }

    /** The voice follows the signs of the text, so a "Vale" or a "Hola" that opens an answer is said with energy. The screen does not show it. */
    private fun cheerful(speech: String, lang: Lang) = if (lang == Lang.ES) OPENING.replace(speech, "¡$1$2!") else speech

    internal fun quote(text: String, lang: Lang, spoken: Boolean) = if (spoken) text else t("quote", lang, text)

    internal fun endSentence(text: String) = if (text.trimEnd().lastOrNull() in setOf('.', '!', '?', '…')) text.trim() else text.trim() + "."

    internal fun sentenceCase(text: String): String = Written.capital(text)

    /** A person as the user said it, said back: "my mum" is "your mum", "ana garcía" is "Ana García". */
    internal fun person(text: String, lang: Lang): String {
        val words = text.trim().split(' ')
        YOURS[words.first().lowercase()]?.takeIf { it.first == lang }?.let { return (listOf(it.second) + words.drop(1)).joinToString(" ") }
        if (words.first().lowercase() in PARTICLES) return text.trim()
        return words.joinToString(" ") { word -> if (word in PARTICLES) word else word.replaceFirstChar { it.uppercaseChar() } }
    }

    /** "shopping list" / "la lista de la compra". */
    internal fun listName(name: String, lang: Lang): String = t("list.name", lang, if (lang == Lang.ES && Fold.key(name) == "compra") "la $name" else name)

    /** The text of a message for the voice: known emoji by name, and something to say when there is nothing else. */
    internal fun spokenBody(text: String, lang: Lang): String = Emoji.spoken(text, lang).takeIf { body -> body.any { it.isLetterOrDigit() } } ?: t("message.wordless", lang)

    internal fun noMessages(asked: ReadMessages?, lang: Lang): String =
        when {
            asked?.contact != null -> t("done.messages.none.from", lang, person(asked.contact, lang))
            asked?.app == MessagingApp.EMAIL -> t("done.emails.none", lang)
            else -> t("done.messages.none", lang)
        }

    private val recent = HashMap<String, ArrayDeque<Int>>()

    /** One of the variants of [key], chosen with the injected random among the ones not used lately. */
    internal fun vary(key: String, lang: Lang, vararg args: String): String {
        val variants = Phrasebook.variantKeys(key, lang)
        // Reminders and the conversation can speak from different threads with the same writer.
        val pick =
            synchronized(recent) {
                val used = recent.getOrPut(key + lang) { ArrayDeque() }
                variants.indices.filter { it !in used }.random(random).also {
                    used += it
                    if (used.size > variants.size / 2) used.removeFirst()
                }
            }
        return t(variants[pick], lang, *args)
    }

    // ---- answers ---------------------------------------------------------------------------------------------------

    /** The answer for something that was done; [command] is what the user asked, and decides which part of the result is the answer. */
    fun done(outcome: Outcome, lang: Lang, command: Command? = null): Response = answers.of(outcome, command, lang)

    // ---- questions -------------------------------------------------------------------------------------------------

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
        val choices = listOf(a, b).map { Choice(it, sentenceCase(intentPhrase(it, lang)), null) }
        val text = t("askintent.either", lang, Formats.listOr(listOf(a, b).map { intentPhrase(it, lang) }, lang))
        return response(lang, text, card = Card.Choices(choices), buttons = choices.map { UiAction.Pick(it) })
    }

    private fun intentPhrase(intent: String, lang: Lang) = Phrasebook.find("intent.$intent", lang) ?: intent.replace('.', ' ').replace('_', ' ')

    // ---- confirmation ----------------------------------------------------------------------------------------------

    /**
     * Reads back what is about to happen. Messages read the body and recipient (the recipient from [preview]'s
     * `MessageSent` when there is one), a number call reads the number, an event reads title, day and time (for a
     * change, those of [preview]'s `EventChanged`), and a question Cardo cannot answer offline names the app it would open;
     * any other command gets a generic "Do you want to ...?". Always `[Confirm, CancelAction]`.
     */
    fun confirm(command: Command, preview: Outcome?, lang: Lang): Response {
        val sent = preview as? Outcome.MessageSent
        return when {
            command is SendMessage && !command.body.isNullOrBlank() -> {
                val recipient = sent?.recipientName ?: command.recipient?.let { recipientText(it, false, lang) }
                val spokenRecipient = sent?.recipientName ?: command.recipient?.let { recipientText(it, true, lang) }
                messageReadback("confirm.message", command.body, recipient, spokenRecipient, sent ?: Outcome.MessageSent(null, command.app), lang)
            }
            command is ReplyMessage && !command.body.isNullOrBlank() -> messageReadback("confirm.reply", command.body, sent?.recipientName, sent?.recipientName, sent ?: Outcome.MessageSent(null, MessagingApp.ANY), lang)
            preview is Outcome.CallStarted && (preview.premium || command !is CallNumber) -> confirmCall(preview, lang)
            command is CallNumber && !command.digits.isNullOrBlank() ->
                response(lang, t("confirm.call", lang, Formats.digits(command.digits, false, lang)), t("confirm.call", lang, Formats.digits(command.digits, true, lang)), buttons = confirmButtons)
            command is CreateEvent && !command.title.isNullOrBlank() && command.start != null ->
                confirmEvent("confirm.event", command.title, if (command.allDay) Formats.day(command.start.toLocalDate(), today, lang, on = true) else Formats.whenText(command.start, today, lang, on = true), lang)
            command is ControlEvent && preview is Outcome.EventChanged -> confirmEvent("confirm.event.${preview.action}", UntrustedText(preview.event.title).shown, answers.eventWhen(preview.event, lang), lang)
            preview is Outcome.AlarmChanged && command is ControlAlarm -> confirmAlarm(command, preview.alarms, lang)
            preview is Outcome.TimerChanged && command is ControlTimer -> confirmTimer(command, preview.timers, lang)
            preview is Outcome.RemindersListed && command is CancelReminder -> confirmReminder(command, preview.reminders, lang)
            preview is Outcome.HandedOff -> response(lang, t("confirm.handoff", lang, preview.appLabel), buttons = confirmButtons)
            else -> response(lang, t("confirm.generic", lang, intentPhrase(command.intent, lang)), buttons = confirmButtons)
        }
    }

    /** The question of [confirm] after an answer that was neither a yes nor a no. */
    fun confirmAgain(command: Command, preview: Outcome?, lang: Lang): Response =
        confirm(command, preview, lang).let { it.copy(display = t("confirm.again", lang, it.display), speech = t("confirm.again", lang, it.speech)) }

    private fun confirmEvent(key: String, title: String, whenText: String, lang: Lang) =
        response(lang, t(key, lang, quote(title, lang, false), whenText), t(key, lang, title, whenText), buttons = confirmButtons)

    /** [alarms] as they are, except for a MOVE, where they are as they would be. */
    private fun confirmAlarm(command: ControlAlarm, alarms: List<AlarmItem>, lang: Lang): Response {
        val one = alarms.singleOrNull() ?: return response(lang, t("confirm.alarm.${command.action}.other", lang, alarms.size.toString()), buttons = confirmButtons)
        val schedule = Formats.scheduleFor(one.time, one.date, one.repeat, today, lang)
        val text = if (command.action == AlarmAction.MOVE) t("confirm.alarm.MOVE", lang, Formats.ofTime(command.time ?: one.time, lang), schedule) else t("confirm.alarm.${command.action}", lang, schedule)
        return response(lang, text, buttons = confirmButtons)
    }

    private fun confirmTimer(command: ControlTimer, timers: List<TimerItem>, lang: Lang): Response {
        val one = timers.singleOrNull() ?: return response(lang, t("confirm.timer.other.${command.action}", lang, timers.size.toString()), buttons = confirmButtons)
        val amount = command.duration
        val less = command.action == TimerAction.ADD && amount?.isNegative == true
        val key = "confirm.timer.${command.action}" + if (less) ".less" else ""
        return response(lang, t(key, lang, one.label ?: Formats.duration(one.total, lang), Formats.duration(amount?.abs() ?: one.total, lang)), buttons = confirmButtons)
    }

    private fun confirmReminder(command: CancelReminder, reminders: List<ReminderItem>, lang: Lang): Response {
        val key = if (command.done) "confirm.reminder.done" else "confirm.reminder"
        val one = reminders.singleOrNull() ?: return response(lang, t("$key.other", lang, reminders.size.toString()), buttons = confirmButtons)
        val at = one.at ?: return response(lang, t(key, lang, quote(one.task, lang, false)), t(key, lang, one.task), buttons = confirmButtons)
        return confirmEvent("$key.at", one.task, answers.reminderWhen(at, one.repeat, lang), lang)
    }

    private fun recipientText(recipient: Recipient, spoken: Boolean, lang: Lang) =
        when (recipient) {
            is Recipient.Contact -> person(recipient.name, lang)
            is Recipient.Number -> Formats.digits(recipient.digits, spoken, lang)
        }

    private fun confirmCall(call: Outcome.CallStarted, lang: Lang): Response {
        if (!call.premium && call.name != null) return response(lang, t("confirm.call.contact", lang, call.name), buttons = confirmButtons)
        val key = if (call.premium) "confirm.call.premium" else "confirm.call"
        return response(lang, t(key, lang, Formats.digits(call.digits, false, lang)), t(key, lang, Formats.digits(call.digits, true, lang)), buttons = confirmButtons)
    }

    /** " on WhatsApp", or the name of an app that Cardo does not know by itself. */
    internal fun onApp(sent: Outcome.MessageSent, lang: Lang): String = if (sent.app == MessagingApp.ANY && sent.appLabel == null) "" else t("app.on.${sent.app}", lang, sent.appLabel.orEmpty())

    private fun messageReadback(key: String, body: String, recipient: String?, spokenRecipient: String?, sent: Outcome.MessageSent, lang: Lang): Response {
        fun text(spoken: Boolean): String {
            val who = if (spoken) spokenRecipient else recipient
            val question = t(key, lang, if (spoken) spokenBody(body, lang) else quote(body, lang, false), who?.let { t("to.person", lang, it) }.orEmpty() + onApp(sent, lang))
            return if (sent.parts > 1) t("confirm.message.parts", lang, question, sent.parts.toString()) else question
        }
        val card = if (key == "confirm.message") Card.Message(recipient.orEmpty(), body, sent.app) else null
        return response(lang, text(false), text(true), card, confirmButtons)
    }

    // ---- permissions, failures and everything else -----------------------------------------------------------------

    /** Why [p] is needed. ONLINE is a yes/no question to answer here; the others open a system screen. */
    fun permission(p: CardoPermission, lang: Lang): Response =
        response(lang, t("perm.$p", lang), buttons = if (p == CardoPermission.ONLINE) confirmButtons else listOf(UiAction.Grant(p)))

    fun unlock(lang: Lang): Response = response(lang, t("unlock", lang), buttons = listOf(UiAction.Unlock))

    /**
     * Explains why [command] could not be done. [detail] is the name or app kind when known; with a [suggestion] it
     * also asks "Did you mean ...?" and offers `[Confirm, CancelAction]` (a yes re-runs with the suggestion).
     */
    fun failed(reason: FailReason, detail: String?, lang: Lang, suggestion: String? = null, command: Command? = null): Response {
        val base = failure(reason, detail?.trim()?.ifEmpty { null }, command, lang)
        if (suggestion.isNullOrBlank()) return response(lang, base)
        return response(lang, base + " " + t("failed.suggestion", lang, suggestion), buttons = confirmButtons)
    }

    private fun failure(reason: FailReason, detail: String?, command: Command?, lang: Lang): String {
        val list = (command as? CancelReminder)?.list
        return when {
            reason == FailReason.NOTHING_TO_READ -> noMessages(command as? ReadMessages, lang)
            reason == FailReason.NOT_FOUND && list != null -> t("failed.NOT_FOUND.list", lang, listName(list, lang))
            // Nothing was named and nothing was found, so there is none.
            reason == FailReason.NOT_FOUND && command is ControlTimer && command.action != TimerAction.RESUME && command.label == null && command.duration == null -> t("done.timers.none", lang)
            reason == FailReason.NOT_FOUND && command is ControlAlarm && command.action != AlarmAction.STOP && command.action != AlarmAction.SNOOZE &&
                listOfNotNull(command.time, command.date, command.until, command.label).isEmpty() -> t("done.nextalarm.none", lang)
            reason == FailReason.NO_HANDLER_APP && detail != null -> {
                val english = Phrasebook.find("appkind.${detail.lowercase()}", Lang.EN) ?: detail
                val article = if (english.first().lowercaseChar() in "aeiou") "an $english" else "a $english"
                t("failed.$reason.detail", lang, article, Phrasebook.find("appkind.${detail.lowercase()}", lang) ?: detail)
            }
            else ->
                command?.let { Phrasebook.find("failed.$reason.${it.intent}", lang) }
                    ?: detail?.takeIf { Phrasebook.find("failed.$reason.detail", lang) != null }?.let { t("failed.$reason.detail", lang, if (reason == FailReason.NOT_FOUND_CONTACT) person(it, lang) else it) }
                    ?: t("failed.$reason", lang)
        }
    }

    /** Cardo cannot do this; offers a web search (the dialog maps the `Confirm` to a WebSearch hand-off). */
    fun outOfScope(lang: Lang): Response = response(lang, vary("outofscope", lang), buttons = confirmButtons)

    /** Cardo does not know and the user's own AI might; the `Confirm` sends it the words. */
    fun offerToAsk(lang: Lang): Response = response(lang, vary("offertoask", lang), buttons = confirmButtons)

    /** Attempt 1: a plain apology; from attempt 2 on, a different line and the `Type` button. */
    fun notHeard(attempt: Int, lang: Lang): Response =
        if (attempt <= 1) response(lang, vary("notheard.first", lang)) else response(lang, t("notheard.again", lang), buttons = listOf(UiAction.Type))

    /** Another app has the microphone, or the phone does not give it. */
    fun noMicrophone(lang: Lang): Response = response(lang, t("microphone.busy", lang), buttons = listOf(UiAction.Type))

    fun help(lang: Lang): Response = response(lang, t("help", lang))

    /** "Yes?" after a bare wake word; also the prompt when the user switches to typing. */
    fun listening(lang: Lang): Response = response(lang, vary("listening", lang))

    fun cancelled(lang: Lang): Response = response(lang, vary("cancelled", lang))

    fun nothingToUndo(lang: Lang): Response = response(lang, t("undo.none", lang))

    /** Greeting, thanks, identity and joke replies; any other command gets [help]. */
    fun canned(command: Command, lang: Lang): Response =
        when (command) {
            Greeting -> response(lang, vary("canned.greeting", lang))
            Thanks -> response(lang, vary("canned.thanks", lang))
            Identity -> response(lang, vary("canned.identity", lang))
            Joke -> response(lang, vary("joke", lang))
            else -> help(lang)
        }

    private companion object {
        const val MAX_SPOKEN_CHOICES = 3
        val OPENING = Regex("^(?:(Vale|Listo),|(Hola|Buenas|Hecho|De nada)\\.)")
        val YOURS = mapOf("my" to (Lang.EN to "your"), "mi" to (Lang.ES to "tu"), "mis" to (Lang.ES to "tus"))

        /** Left as they are inside a name; at the start, they make it a description ("the plumber", "el fontanero"). */
        val PARTICLES = setOf("the", "of", "and", "el", "la", "los", "las", "de", "del", "y", "van", "von", "da", "di")
    }
}
