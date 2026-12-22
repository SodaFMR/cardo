package io.github.sodafmr.cardo.brain.dialog

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.match.Candidate
import io.github.sodafmr.cardo.brain.match.EntityMatcher
import io.github.sodafmr.cardo.brain.nlu.CommandBuilder
import io.github.sodafmr.cardo.brain.nlu.Interpretation
import io.github.sodafmr.cardo.brain.nlu.SlotSpan
import io.github.sodafmr.cardo.brain.nlu.Understanding
import io.github.sodafmr.cardo.brain.respond.Phrasebook
import io.github.sodafmr.cardo.brain.respond.ResponseWriter
import io.github.sodafmr.cardo.brain.rules.DateTimeParser
import io.github.sodafmr.cardo.brain.rules.DurationParser
import io.github.sodafmr.cardo.brain.rules.NumberParser
import io.github.sodafmr.cardo.brain.rules.PhoneNumberParser
import io.github.sodafmr.cardo.brain.rules.TimeContext
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.brain.text.Fold
import io.github.sodafmr.cardo.brain.text.TextNormalizer
import io.github.sodafmr.cardo.brain.text.WakeWord
import java.time.Clock

/**
 * The conversation state machine the app drives: [start], then [onUtterance] / [onUiAction] / [onResult]. It never
 * throws; an unexpected call (a result with nothing running, a pick with no choice pending) is [Turn.Close].
 *
 * - **Wake phrase.** In a voice-woken session the first utterance must start with the phrase of the chosen language (or
 *   the bare name when the setting allows it), otherwise it was a false wake and the session closes silently. Gesture
 *   sessions and follow-ups need none. Leading wake phrases are stripped, repeatedly; one alone answers "Yes?" and
 *   listens.
 * - **Confidence.** At 0.85 or more Cardo acts; from 0.50 it asks between the top two intents (a yes/no question
 *   when the second is out of scope); below that it says so and offers a web search for the user's words.
 * - **Questions.** A missing required value (and an unstated time for an event) is asked before running.
 *   The answer is appended to the original text as one more slot and the command rebuilt; typed slots (duration,
 *   time, phone number, quantity) must parse whole, other slots take the answer as said. An unusable answer (to a
 *   question, choice or confirmation) is asked once more, then "not heard" with the Type button while it stays
 *   pending; a third miss gives up.
 * - **Pending turns.** While a question, choice, confirmation or offer is pending, cancel/no cancels, repeat replays,
 *   and a different full command (Review Focus 4) replaces it. A slot answer the slot parser accepts whole ("5
 *   minutes") stays an answer. A free-text answer (message body, note, task, title...) is always the value; only a
 *   full cancel, no or repeat interrupts it.
 * - **Results.** Choices and confirmations keep the turn open; done, permission, unlock and failures end it, except
 *   a failure with a suggestion, which asks "Did you mean ...?". A reply after reading messages targets the last
 *   replyable message read.
 * - **Language.** The session's language, from start to end.
 * - **Faults.** Anything thrown inside is reported to [onFault] and the turn is [Turn.Close].
 */
class CardoDialog(
    private val understanding: Understanding,
    private val writer: ResponseWriter,
    clock: Clock,
    private val onFault: (RuntimeException) -> Unit = {},
) : DialogManager {
    private val builder = CommandBuilder(clock)
    private val dates = DateTimeParser(clock)

    private var state: DialogState = DialogState.Idle
    private var lang = Lang.EN
    private var needsWake = false
    private var bareWakeWord = false
    private var locked = false
    private var misses = 0
    private var lastReply: Turn.Reply? = null
    private var lastMessageKey: String? = null

    override fun start(session: SessionInfo) {
        state = DialogState.Idle
        lang = session.lang
        needsWake = session.wokenByVoice
        bareWakeWord = session.bareWakeWord
        locked = session.locked
        misses = 0
        lastReply = null
        lastMessageKey = null
    }

    override fun onUtterance(text: String): Turn = guarded { utterance(text) }

    override fun onUiAction(action: UiAction): Turn = guarded { uiAction(action) }

    override fun onResult(result: ActionResult): Turn = guarded { result(result) }

    /**
     * The parsers and the writer do not throw; this only keeps the "never throws" promise if something else does (an
     * [Understanding] implementation, say). The fault goes to [onFault] (the app logs it; tests count it).
     */
    private inline fun guarded(block: () -> Turn): Turn =
        try {
            block()
        } catch (e: RuntimeException) {
            try {
                onFault(e)
            } catch (_: RuntimeException) {
                // a broken hook must not break the promise either
            }
            state = DialogState.Idle
            Turn.Close
        }

    // ---- utterances ------------------------------------------------------------------------------------------------

    /** One utterance: [text] is normalized and after the wake word, [original] is what to search the web for. */
    private class Utterance(val text: String, val original: String, val meaning: Interpretation) {
        fun says(vararg intents: String) = meaning.intent in intents && meaning.confidence >= ASK

        /** A full match for a real command: it replaces whatever was pending. Small talk does not. */
        val isNewCommand: Boolean
            get() = meaning.confidence >= ACT && meaning.intent in IntentCatalog.ids && meaning.intent !in DIALOG_WORDS && meaning.intent !in SMALL_TALK && meaning.intent != OUT_OF_SCOPE
    }

    private fun utterance(text: String): Turn {
        if (state == DialogState.Ended) return Turn.Close
        var rest = TextNormalizer.normalize(text)
        var woke = false
        if (needsWake) {
            needsWake = false
            // A false wake folds away silently.
            if (WakeWord.end(rest, lang, bareWakeWord) == null) return end()
        }
        // Once awake, the name on its own is dropped too, except inside an answer ("cardo mariano" can be searched for).
        val bare = bareWakeWord || state == DialogState.Idle
        while (WakeWord.end(rest, lang, bare) != null) {
            woke = true
            rest = WakeWord.strip(rest, lang, bare)
        }
        if (rest.isEmpty()) return if (woke) say(writer.listening(lang), listen = true) else notHeard()

        val meaning = understanding.interpret(rest, lang)
        val u = Utterance(rest, if (woke) rest else text.trim(), meaning)
        return when (val s = state) {
            is DialogState.AwaitingSlot -> answerSlot(s, u)
            is DialogState.AwaitingChoice -> answerChoice(s, u)
            is DialogState.AwaitingConfirmation -> answerConfirmation(s, u)
            is DialogState.AwaitingIntent -> answerIntent(s, u)
            is DialogState.AwaitingConsent -> answerConsent(s, u)
            is DialogState.OfferingWebSearch -> answerOffer(u) { run(WebSearch(s.query)) }
            is DialogState.OfferingSuggestion -> answerOffer(u) { acceptSuggestion(s) }
            else -> fresh(u)
        }
    }

    /** A new request, with nothing pending (or replacing what was). */
    private fun fresh(u: Utterance): Turn {
        val m = u.meaning
        return when {
            m.intent == OUT_OF_SCOPE || m.intent !in IntentCatalog.ids || m.confidence < ASK -> {
                state = DialogState.OfferingWebSearch(u.original)
                say(writer.outOfScope(u.original, lang), listen = true)
            }
            m.confidence < ACT -> {
                val second = m.alternatives.map { it.first }.firstOrNull { it != m.intent && it in IntentCatalog.ids } ?: OUT_OF_SCOPE
                state = DialogState.AwaitingIntent(m, u.text, m.intent, second)
                say(writer.askIntent(m.intent, second, lang), listen = true)
            }
            else -> act(m, u.text)
        }
    }

    /** Carries out an interpretation that is sure enough. */
    private fun act(m: Interpretation, normalized: String): Turn =
        when (m.intent) {
            CANCEL -> cancel()
            REPEAT -> repeatLast()
            YES, NO -> idle(say(writer.cancelled(lang), listen = false))
            HELP -> idle(say(writer.help(lang), listen = false))
            GREETING, THANKS, IDENTITY -> {
                val chitchat = m.command ?: builder.build(m.intent, m.slots, lang, normalized) ?: Help
                idle(say(writer.canned(chitchat, lang), listen = false))
            }
            else -> proceed(m.intent, m.slots, normalized, m.command, previous = null)
        }

    /** Asks for the first missing value of [command], or runs it; a null [command] with nothing missing is not heard. */
    private fun proceed(intent: String, slots: List<SlotSpan>, normalized: String, command: Command?, previous: DialogState.AwaitingSlot?): Turn {
        val missing = if (command == null) missingRequired(intent, slots) else missingSlot(command)
        return when {
            missing != null -> askSlot(DialogState.AwaitingSlot(intent, missing, slots, normalized, retries = 0), previous)
            command == null -> idle(notHeard())
            command is CreateEvent && !command.allDay && builder.guessedTime(slots, lang, normalized) -> {
                state = DialogState.AwaitingConfirmation(command, chosen = null, preview = null, retries = 0)
                say(writer.confirm(command, null, lang), listen = true)
            }
            else -> run(command)
        }
    }

    /** Asks [next]'s question; asking the same slot again after [previous] counts as a miss. */
    private fun askSlot(next: DialogState.AwaitingSlot, previous: DialogState.AwaitingSlot?): Turn {
        val count = if (previous != null && previous.slot == next.slot && previous.intent == next.intent) previous.retries + 1 else 0
        return missed(count, next.copy(retries = count)) { writer.ask(next.slot, next.intent, lang) }
    }

    /**
     * The question for [pending] after [count] unusable answers: asked as usual at first and once more after a miss;
     * after the second miss "not heard" with the Type button, still pending; after a third the dialog gives up.
     */
    private inline fun missed(count: Int, pending: DialogState, question: () -> Response): Turn =
        when {
            count <= MAX_RETRIES -> {
                state = pending
                say(question(), listen = true)
            }
            count == MAX_RETRIES + 1 -> {
                state = pending
                notHeard(atLeast = 2)
            }
            else -> cancel()
        }

    private fun answerSlot(s: DialogState.AwaitingSlot, u: Utterance): Turn {
        val answer = u.text
        if (s.slot in FREE_TEXT_SLOTS) {
            // Whatever it sounds like ("call me later", "no worries"), the answer is the value; only a full cancel, no or
            // repeat interrupts it.
            if (u.meaning.confidence >= ACT) interruption(u)?.let { return it }
            return fillSlot(s, s.intent, s.slot, answer)
        }
        interruption(u)?.let { return it }
        if (s.slot in TYPED_SLOTS) {
            // Prefer the slot reading when the parser takes the whole answer ("5 minutes" is an answer, not a command).
            if (parses(s.slot, s.intent, answer)) return fillSlot(s, s.intent, s.slot, answer)
            if (u.isNewCommand) return fresh(u)
            return askSlot(s, previous = s)
        }
        if (u.isNewCommand) return fresh(u)
        // A number where a contact was asked: "a phone_number slot satisfies contact".
        if (s.slot == "contact" && PhoneNumberParser.parse(answer, lang) != null) {
            when (s.intent) {
                "message.send" -> return fillSlot(s, s.intent, "phone_number", answer)
                "call.contact" -> return fillSlot(s, "call.number", "phone_number", answer)
            }
        }
        return fillSlot(s, s.intent, s.slot, answer)
    }

    /**
     * Appends [answer] to the pending text as a [type] span and rebuilds the command. It replaces what was heard for
     * that value before, except a day the answer only adds a time to ("tomorrow", then "at 5").
     */
    private fun fillSlot(s: DialogState.AwaitingSlot, intent: String, type: String, answer: String): Turn {
        val text = if (s.normalizedText.isEmpty()) answer else s.normalizedText + " " + answer
        val earlier = s.slots.filter { it.type != type || (type == "datetime" && dates.parse(it.text + " " + answer, lang, timeContext(intent)) != null) }
        val slots = earlier + SlotSpan(type, answer, text.length - answer.length, text.length)
        return proceed(intent, slots, text, builder.build(intent, slots, lang, text), previous = s)
    }

    private fun parses(slot: String, intent: String, answer: String): Boolean =
        when (slot) {
            "duration" -> DurationParser.parse(answer, lang) != null
            "datetime" -> dates.parse(answer, lang, timeContext(intent)) != null
            "phone_number" -> PhoneNumberParser.parse(answer, lang) != null
            "quantity" -> NumberParser.parse(answer, lang) != null
            else -> false
        }

    private fun answerChoice(s: DialogState.AwaitingChoice, u: Utterance): Turn {
        // "The second one" or "the home one" picks, whatever command it sounds like.
        position(u.text, s.options) { it.numberLabel }?.let { return run(s.command, chosen = it) }
        interruption(u)?.let { return it }
        if (u.isNewCommand) return fresh(u)
        val picked = named(u.text, s.options) { listOfNotNull(it.label, it.detail) }
        if (picked != null) return run(s.command, chosen = picked)
        return missed(s.retries + 1, s.copy(retries = s.retries + 1)) { writer.askChoice(s.slot, s.options, lang) }
    }

    private fun answerConfirmation(s: DialogState.AwaitingConfirmation, u: Utterance): Turn {
        interruption(u)?.let { return it }
        if (u.isNewCommand) return fresh(u)
        if (u.says(YES)) return run(s.command, s.chosen, confirmed = true)
        return missed(s.retries + 1, s.copy(retries = s.retries + 1)) { writer.confirm(s.command, s.preview, lang) }
    }

    /** Only "cancel" drops the question; a plain "no" is an answer to keep, and the command goes on without the internet. */
    private fun answerConsent(s: DialogState.AwaitingConsent, u: Utterance): Turn =
        when {
            u.says(YES) -> consent(s, true)
            u.says(NO) -> consent(s, false)
            else -> interruption(u)
                ?: if (u.isNewCommand) fresh(u) else missed(s.retries + 1, s.copy(retries = s.retries + 1)) { writer.permission(CardoPermission.ONLINE, lang) }
        }

    private fun consent(s: DialogState.AwaitingConsent, granted: Boolean) = run(s.command, s.chosen, s.confirmed, consent = granted)

    private fun answerIntent(s: DialogState.AwaitingIntent, u: Utterance): Turn {
        interruption(u)?.let { return it }
        if (s.second == OUT_OF_SCOPE) return if (u.says(YES)) pickIntent(s, s.first) else fresh(u)
        val intents = listOf(s.first, s.second)
        position(u.text, intents)?.let { return pickIntent(s, it) }
        if (u.isNewCommand) return fresh(u)
        val picked = named(u.text, intents) { id -> listOfNotNull(Phrasebook.find("intent.$id", lang)) }
        return if (picked != null) pickIntent(s, picked) else fresh(u)
    }

    /** The picked intent's command: the interpretation's own for the top intent, else built from the same slots. */
    private fun pickIntent(s: DialogState.AwaitingIntent, intent: String): Turn {
        val m = s.interpretation
        val command = if (intent == m.intent) m.command else builder.build(intent, m.slots, lang, s.normalizedText)
        return act(m.copy(intent = intent, confidence = 1f, command = command), s.normalizedText)
    }

    /** A yes/no offer: yes accepts, no or cancel cancels, anything else is a new request. */
    private inline fun answerOffer(u: Utterance, accept: () -> Turn): Turn {
        interruption(u)?.let { return it }
        return if (u.says(YES)) accept() else fresh(u)
    }

    private fun acceptSuggestion(s: DialogState.OfferingSuggestion): Turn {
        val renamed = renamed(s.command, s.reason, s.suggestion) ?: return cancel()
        return run(renamed)
    }

    /** Cancel, no and repeat mean the same whatever is pending. */
    private fun interruption(u: Utterance): Turn? =
        when {
            u.says(CANCEL, NO) -> cancel()
            u.says(REPEAT) -> repeatLast()
            else -> null
        }

    // ---- buttons and results ---------------------------------------------------------------------------------------

    private fun uiAction(action: UiAction): Turn {
        val s = state
        if (s == DialogState.Ended) return Turn.Close
        return when (action) {
            UiAction.Confirm ->
                when (s) {
                    is DialogState.AwaitingConfirmation -> run(s.command, s.chosen, confirmed = true)
                    is DialogState.AwaitingConsent -> consent(s, true)
                    is DialogState.OfferingWebSearch -> run(WebSearch(s.query))
                    is DialogState.OfferingSuggestion -> acceptSuggestion(s)
                    is DialogState.AwaitingIntent -> if (s.second == OUT_OF_SCOPE) pickIntent(s, s.first) else Turn.Close
                    else -> Turn.Close
                }
            UiAction.CancelAction ->
                when (s) {
                    DialogState.Idle, is DialogState.Running -> Turn.Close
                    is DialogState.AwaitingConsent -> consent(s, false)
                    else -> cancel()
                }
            is UiAction.Pick ->
                when (s) {
                    is DialogState.AwaitingChoice -> s.options.firstOrNull { it.id == action.choice.id }?.let { run(s.command, chosen = it) } ?: Turn.Close
                    is DialogState.AwaitingIntent -> action.choice.id.takeIf { it == s.first || it == s.second }?.let { pickIntent(s, it) } ?: Turn.Close
                    else -> Turn.Close
                }
            is UiAction.Grant -> {
                state = DialogState.Idle // the app opens the settings screen; the user asks again afterwards
                Turn.Close
            }
            UiAction.Unlock -> {
                locked = false
                if (s is DialogState.AwaitingUnlock) run(s.command, s.chosen, s.confirmed) else Turn.Close
            }
            UiAction.Type -> {
                needsWake = false // the app shows the keyboard; the typed text comes as the next utterance
                Turn.Reply(writer.listening(lang), listen = false)
            }
        }
    }

    private fun result(result: ActionResult): Turn {
        val running = state as? DialogState.Running ?: return Turn.Close
        state = DialogState.Idle
        return when (result) {
            is ActionResult.Done -> {
                val outcome = result.outcome
                if (outcome is Outcome.MessagesRead) lastMessageKey = outcome.messages.lastOrNull { it.canReply }?.key
                say(writer.done(outcome, lang), listen = false)
            }
            is ActionResult.NeedsChoice -> {
                if (result.options.isEmpty()) return say(writer.failed(FailReason.ERROR, null, lang), listen = false)
                state = DialogState.AwaitingChoice(running.command, result.slot, result.options, retries = 0)
                say(writer.askChoice(result.slot, result.options, lang), listen = true)
            }
            is ActionResult.NeedsConfirmation -> {
                state = DialogState.AwaitingConfirmation(result.command, running.chosen, result.preview, retries = 0)
                say(writer.confirm(result.command, result.preview, lang), listen = true)
            }
            is ActionResult.NeedsSlot -> say(writer.ask(result.slot, running.command, lang), listen = true)
            is ActionResult.NeedsPermission ->
                when {
                    result.permission != CardoPermission.ONLINE -> say(writer.permission(result.permission, lang), listen = false)
                    // Whoever is next to a locked phone does not decide what may leave it.
                    locked -> askUnlock(running.command, running)
                    else -> {
                        state = DialogState.AwaitingConsent(running.command, running.chosen, running.confirmed, retries = 0)
                        say(writer.permission(result.permission, lang), listen = true)
                    }
                }
            is ActionResult.NeedsUnlock -> askUnlock(result.command, running)
            is ActionResult.Failed -> {
                val suggestion = result.suggestion?.takeIf { it.isNotBlank() }
                if (suggestion != null) state = DialogState.OfferingSuggestion(running.command, result.reason, suggestion)
                say(writer.failed(result.reason, result.detail, lang, suggestion), listen = suggestion != null)
            }
        }
    }

    private fun askUnlock(command: Command, running: DialogState.Running): Turn {
        state = DialogState.AwaitingUnlock(command, running.chosen, running.confirmed)
        return say(writer.unlock(lang), listen = false)
    }

    // ---- turns -----------------------------------------------------------------------------------------------------

    private fun run(command: Command, chosen: Choice? = null, confirmed: Boolean = false, consent: Boolean? = null): Turn.Run {
        val target = lastMessageKey
        val toRun = if (command is ReplyMessage && command.target == null && target != null) command.copy(target = target) else command
        misses = 0
        state = DialogState.Running(toRun, chosen, confirmed)
        return Turn.Run(toRun, chosen, confirmed, consent)
    }

    private fun say(response: Response, listen: Boolean): Turn.Reply {
        misses = 0
        return Turn.Reply(response, listen).also { lastReply = it }
    }

    /** Consecutive misses: the first apologizes, from the second on the reply offers typing. */
    private fun notHeard(atLeast: Int = 1): Turn.Reply {
        misses = maxOf(misses + 1, atLeast)
        return Turn.Reply(writer.notHeard(minOf(misses, 2), lang), listen = true).also { lastReply = it }
    }

    private fun repeatLast(): Turn {
        val last = lastReply ?: return notHeard()
        misses = 0
        return last
    }

    /** "Okay." and the session is over until the next [start]. */
    private fun cancel(): Turn = say(writer.cancelled(lang), listen = false).also { state = DialogState.Ended }

    private fun end(): Turn {
        state = DialogState.Ended
        return Turn.Close
    }

    private fun idle(turn: Turn): Turn {
        state = DialogState.Idle
        return turn
    }

    // ---- matching answers ------------------------------------------------------------------------------------------

    /** The option at the spoken place ("the second one", "la última", "2"), or the only one with the spoken number label ("al de casa"). */
    private fun <T> position(answer: String, options: List<T>, numberLabel: (T) -> NumberLabel? = { null }): T? =
        ordinal(answer, options.size)?.let { options[it] }
            ?: spokenLabel(answer)?.let { wanted -> options.singleOrNull { numberLabel(it) == wanted } }

    /** The option whose name [EntityMatcher] matches at 0.85 or more with no tie; null when unsure. */
    private fun <T> named(answer: String, options: List<T>, names: (T) -> List<String>): T? {
        val scored = EntityMatcher(options.map { Candidate(it, names(it)) }).match(answer, lang).filter { it.score >= SURE_MATCH }
        val best = scored.firstOrNull() ?: return null
        return best.item.takeIf { scored.count { it.score == best.score } == 1 }
    }

    /** The 0-based index an ordinal or number names, within [size]; null otherwise. */
    private fun ordinal(answer: String, size: Int): Int? {
        val words = Fold.key(answer).split(' ').filter { it.isNotEmpty() && it !in ORDINAL_FILLERS }.toMutableList()
        if (words.size > 1 && words.last() in ONE_WORDS) words.removeAt(words.lastIndex)
        if (words.isEmpty()) return null
        val phrase = words.joinToString(" ")
        if (phrase in LAST_WORDS) return size - 1
        val n = NumberParser.parseInt(phrase, lang) ?: return null
        return (n - 1).takeIf { it in 0 until size }
    }

    /** The number label [answer] consists of, apart from [LABEL_FILLERS]: "take me home" is not the home number. */
    private fun spokenLabel(answer: String): NumberLabel? =
        Fold.key(answer).split(' ').filter { it !in LABEL_FILLERS }.singleOrNull()?.let { LABEL_WORDS[it] }

    private companion object {
        const val ACT = 0.85f
        const val ASK = 0.50f
        const val SURE_MATCH = 0.85f
        const val MAX_RETRIES = 1

        const val OUT_OF_SCOPE = "out_of_scope"
        const val CANCEL = "cardo.cancel"
        const val REPEAT = "cardo.repeat"
        const val YES = "cardo.yes"
        const val NO = "cardo.no"
        const val HELP = "cardo.help"
        const val GREETING = "chitchat.greeting"
        const val THANKS = "chitchat.thanks"
        const val IDENTITY = "chitchat.identity"
        val DIALOG_WORDS = setOf(YES, NO, CANCEL, REPEAT)
        val SMALL_TALK = setOf(GREETING, THANKS, IDENTITY, HELP)

        /** Slots whose answer must parse as a whole value; every other slot takes the answer as said. */
        val TYPED_SLOTS = setOf("duration", "datetime", "phone_number", "quantity")

        /** Slots whose answer is always the value: a new command does not replace them, only a full cancel/no/repeat. */
        val FREE_TEXT_SLOTS = setOf("message_body", "note_text", "task", "event_title", "search_query", "email_subject", "label")

        val ORDINAL_FILLERS = setOf("the", "el", "la", "lo", "number", "numero", "option", "opcion", "choice")
        val ONE_WORDS = setOf("one", "uno", "una")
        val LAST_WORDS = setOf("last", "ultimo", "ultima")
        val LABEL_FILLERS =
            setOf(
                "the", "her", "his", "their", "number", "phone", "one", "on", "at", "to", "call", "please",
                "el", "la", "de", "del", "a", "al", "en", "su", "numero", "telefono", "llama", "llamale", "favor", "por",
            )
        val LABEL_WORDS: Map<String, NumberLabel> =
            mapOf(
                "mobile" to NumberLabel.MOBILE, "cell" to NumberLabel.MOBILE, "cellphone" to NumberLabel.MOBILE,
                "movil" to NumberLabel.MOBILE, "celular" to NumberLabel.MOBILE,
                "home" to NumberLabel.HOME, "landline" to NumberLabel.HOME, "casa" to NumberLabel.HOME, "fijo" to NumberLabel.HOME,
                "work" to NumberLabel.WORK, "office" to NumberLabel.WORK, "trabajo" to NumberLabel.WORK, "oficina" to NumberLabel.WORK,
            )

        fun timeContext(intent: String) =
            when (intent) {
                "alarm.set" -> TimeContext.ALARM
                "reminder.create" -> TimeContext.REMINDER
                "calendar.create" -> TimeContext.EVENT
                else -> TimeContext.QUERY
            }

        /** The first required slot with no span; a phone number satisfies "contact". */
        fun missingRequired(intent: String, slots: List<SlotSpan>): String? =
            IntentCatalog.requiredSlots(intent).firstOrNull { slot ->
                slots.none { it.type == slot || (slot == "contact" && it.type == "phone_number") }
            }

        /** The first value [command] cannot run without, in the catalog's slot order; a reminder or event needs a time. */
        fun missingSlot(command: Command): String? =
            when (command) {
                is CallContact -> "contact".takeIf { command.contact.isNullOrBlank() }
                is CallNumber -> "phone_number".takeIf { command.digits.isNullOrBlank() }
                is SendMessage -> if (command.recipient == null) "contact" else "message_body".takeIf { command.body.isNullOrBlank() }
                is ReplyMessage -> "message_body".takeIf { command.body.isNullOrBlank() }
                is SetAlarm -> "datetime".takeIf { command.time == null }
                is SetTimer -> "duration".takeIf { command.duration == null }
                is CreateReminder -> "task".takeIf { command.task.isNullOrBlank() }
                is CreateNote -> "note_text".takeIf { command.text.isNullOrBlank() }
                is CreateEvent -> if (command.title.isNullOrBlank()) "event_title" else "datetime".takeIf { command.start == null }
                is OpenApp -> "app_name".takeIf { command.name.isNullOrBlank() }
                is Calculate -> "expression".takeIf { command.expression.isNullOrBlank() }
                is ConvertUnits ->
                    when {
                        command.value == null -> "quantity"
                        command.from.isNullOrBlank() -> "unit_from"
                        command.to.isNullOrBlank() -> "unit_to"
                        else -> null
                    }
                is WebSearch -> "search_query".takeIf { command.query.isNullOrBlank() }
                is MapsSearch -> "search_query".takeIf { command.query.isNullOrBlank() }
                is Directions -> "destination".takeIf { command.destination.isNullOrBlank() }
                else -> null
            }

        /** [command] with the not-found name replaced by [name]; null when it has no such name. */
        fun renamed(command: Command, reason: FailReason, name: String): Command? =
            when (reason) {
                FailReason.NOT_FOUND_CONTACT ->
                    when (command) {
                        is CallContact -> command.copy(contact = name)
                        is SendMessage -> if (command.recipient is Recipient.Contact) command.copy(recipient = Recipient.Contact(name)) else null
                        is ReadMessages -> command.copy(contact = name)
                        else -> null
                    }
                FailReason.NOT_FOUND_APP -> (command as? OpenApp)?.copy(name = name)
                else -> null
            }
    }
}
