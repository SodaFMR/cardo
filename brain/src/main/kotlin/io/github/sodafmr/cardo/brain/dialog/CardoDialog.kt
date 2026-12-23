package io.github.sodafmr.cardo.brain.dialog

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.match.Candidate
import io.github.sodafmr.cardo.brain.match.EntityMatcher
import io.github.sodafmr.cardo.brain.nlu.CommandBuilder
import io.github.sodafmr.cardo.brain.nlu.Dictation
import io.github.sodafmr.cardo.brain.nlu.Interpretation
import io.github.sodafmr.cardo.brain.nlu.SlotSpan
import io.github.sodafmr.cardo.brain.nlu.Understanding
import io.github.sodafmr.cardo.brain.respond.Phrasebook
import io.github.sodafmr.cardo.brain.respond.ResponseWriter
import io.github.sodafmr.cardo.brain.rules.Cities
import io.github.sodafmr.cardo.brain.rules.DateTimeParser
import io.github.sodafmr.cardo.brain.rules.DurationParser
import io.github.sodafmr.cardo.brain.rules.NumberParser
import io.github.sodafmr.cardo.brain.rules.PhoneNumberParser
import io.github.sodafmr.cardo.brain.rules.TimeContext
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.brain.text.Emoji
import io.github.sodafmr.cardo.brain.text.Fold
import io.github.sodafmr.cardo.brain.text.TextNormalizer
import io.github.sodafmr.cardo.brain.text.WakeWord
import io.github.sodafmr.cardo.brain.text.Written
import java.time.Clock
import java.time.Duration

/**
 * The conversation state machine the app drives: [start], then [onUtterance] / [onUiAction] / [onResult]. It never
 * throws; an unexpected call (a result with nothing running, a pick with no choice pending) is [Turn.Close]. It holds one
 * conversation, so its calls must not overlap.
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
 *   question or choice) is asked once more, then "not heard" with the Type button while it stays pending; a third
 *   miss gives up.
 * - **Confirmations.** Only a sure and plain yes confirms. Anything unclear is asked once more and then cancels.
 * - **Pending turns.** While a question, choice, confirmation or offer is pending, cancel/no cancels, repeat replays,
 *   and a different full command replaces it. A slot answer the slot parser accepts whole ("5
 *   minutes") stays an answer. A free-text answer (message body, note, task, title...) is always the value; only a
 *   full cancel, no or repeat interrupts it.
 * - **Results.** Choices and confirmations keep the turn open; permission, unlock and failures end it, except a
 *   failure with a suggestion, which asks "Did you mean ...?". A reply after reading messages targets the last
 *   replyable message read. An unlock counts for [UNLOCK_WINDOW]; after that the request is forgotten.
 * - **After an answer** ([DialogState.FollowUp]) the microphone stays open for a moment, except after a call, music or
 *   anything that opened a screen. Only a full match counts there, or a television would talk to Cardo: silence and
 *   everything unclear close without a word. "And tomorrow?" and "and in Cádiz?" repeat a weather, calendar or time
 *   question, "another one" a joke or a throw, and "undo that" deletes what was just created or puts back what was deleted.
 * - **The user's own AI.** When there is one ([SessionInfo.external]), it gets what surely is no command, the questions
 *   that Cardo could only hand to a browser and the facts that nobody else knew; with a doubt the user is asked first.
 *   From then until the conversation closes everything that is not surely a command goes to it. Commands are never sent.
 * - **Ringing.** A bare "stop" is about the ringing alarm, and "yes" or "no" about the ringing call.
 * - **Language.** The session's language, from start to end.
 * - **Faults.** Anything thrown inside is reported to [onFault] and the turn is [Turn.Close].
 */
class CardoDialog(
    private val understanding: Understanding,
    private val writer: ResponseWriter,
    private val clock: Clock,
    private val onFault: (RuntimeException) -> Unit = {},
) : DialogManager {
    private val builder = CommandBuilder(clock)
    private val dates = DateTimeParser(clock)

    private var state: DialogState = DialogState.Idle
    private var lang = Lang.EN
    private var needsWake = false
    private var bareWakeWord = false
    override var locked = false
    private var ringing: Ringing? = null
    private var misses = 0
    private var lastReply: Turn.Reply? = null
    private var lastMessageKey: String? = null
    private var external: ((String) -> Boolean)? = null

    /** The last request, for when it turns out that only the user's own AI can answer it. */
    private var request: Utterance? = null

    /** The user's own AI has been asked something in this conversation. */
    private var talking = false

    override fun start(session: SessionInfo) {
        state = DialogState.Idle
        lang = session.lang
        needsWake = session.wokenByVoice
        bareWakeWord = session.bareWakeWord
        locked = session.locked
        ringing = session.ringing
        misses = 0
        lastReply = null
        lastMessageKey = null
        external = session.external
        talking = false
        request = null
    }

    override fun onUtterance(text: String): Turn = guarded { utterance(text) }

    override fun onUiAction(action: UiAction): Turn = guarded { uiAction(action) }

    override fun onUndo(): Turn = guarded { (state as? DialogState.FollowUp)?.undo?.let(::undo) ?: Turn.Close }

    override fun onResult(result: ActionResult): Turn = guarded { result(result) }

    override fun onChosen(command: Command): Turn = guarded { run(command) }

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

        /** Surely a yes and nothing but a yes: "he said yes" and "yes dear, I'm coming" are for somebody else. */
        val isPlainYes get() = meaning.intent == YES && meaning.confidence >= ACT && Fold.key(text) in YES_WORDS

        /** A full match for a real command: it replaces whatever was pending. Small talk does not. */
        val isNewCommand: Boolean
            get() = meaning.confidence >= ACT && meaning.intent in IntentCatalog.ids && meaning.intent !in DIALOG_WORDS && meaning.intent !in SMALL_TALK && meaning.intent != OUT_OF_SCOPE
    }

    /** What the screen shows of [text], which the recogniser wrote, while it is still being said and at the end. */
    fun heard(text: String): String = Written.heard(mended(text), lang)

    /** An answer in the user's own words, such as a message, is no command. */
    private fun mended(text: String) =
        if (state is DialogState.AwaitingSlot || state is DialogState.AwaitingValue) Written.mend(text) else Written.mendCommand(text)

    private fun utterance(heard: String): Turn {
        if (state == DialogState.Ended) return Turn.Close
        val text = mended(heard)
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
        if (rest.isEmpty()) {
            return when {
                woke -> say(writer.listening(lang), listen = true)
                state is DialogState.FollowUp || state == DialogState.Talking -> end()
                else -> notHeard()
            }
        }

        val original = if (woke) Dictation.after(text, rest) else text.trim()
        val meaning = understanding.interpret(original, lang)
        val u = certain(rest)?.let { Utterance(rest, original, meaning.copy(intent = it.intent, confidence = 1f, command = it)) }
            ?: (if (state == DialogState.Idle && !(sure(meaning, rest) && meaning.intent != OUT_OF_SCOPE)) misheardCall(rest) else null)
            ?: Utterance(rest, original, meaning)
        ringing?.let { kind -> aboutRinging(kind, u)?.let { return it } }
        return when (val s = state) {
            is DialogState.FollowUp -> followUp(s, u)
            is DialogState.AwaitingValue -> answerValue(s, u)
            is DialogState.AwaitingSlot -> answerSlot(s, u)
            is DialogState.AwaitingChoice -> answerChoice(s, u)
            is DialogState.AwaitingConfirmation -> answerConfirmation(s, u)
            is DialogState.AwaitingIntent -> answerIntent(s, u)
            is DialogState.AwaitingConsent -> answerConsent(s, u)
            is DialogState.OfferingWebSearch -> answerOffer(u) { run(WebSearch(s.query)) }
            is DialogState.OfferingToAsk -> answerOffer(u) { ask(s.query) }
            is DialogState.OfferingSuggestion -> answerOffer(u) { acceptSuggestion(s) }
            DialogState.Talking -> converse(u)
            else -> fresh(u)
        }
    }

    /** What [u] says about the alarm or call that is ringing; null when it is about something else. */
    private fun aboutRinging(kind: Ringing, u: Utterance): Turn? {
        val command = u.meaning.command
        val words = Fold.key(u.text)
        val toRun =
            when (kind) {
                Ringing.ALARM ->
                    when {
                        command is ControlAlarm && command.action == AlarmAction.SNOOZE -> command
                        command is ControlAlarm && command.action != AlarmAction.MOVE && command.action != AlarmAction.ON -> STOP_ALARM
                        u.says(CANCEL, YES) || words in STOP_WORDS || (command is ControlMedia && command.action in STOP_ACTIONS) -> STOP_ALARM
                        else -> null
                    }
                Ringing.CALL ->
                    when {
                        command is ControlCall -> ControlCall(if (command.action == CallAction.ANSWER) CallAction.ANSWER else CallAction.REJECT)
                        u.says(YES) || command == ReplyMessage(null) -> ControlCall(CallAction.ANSWER)
                        u.says(CANCEL, NO) || words in STOP_WORDS || (command is ControlMedia && command.action in STOP_ACTIONS) -> ControlCall(CallAction.REJECT)
                        else -> null
                    }
            } ?: return null
        ringing = null
        return run(toRun)
    }

    /** The words right after an answer: see "After an answer" above. */
    private fun followUp(s: DialogState.FollowUp, u: Utterance): Turn {
        val words = Fold.key(u.text)
        val same = s.answered
        return when {
            words in AGAIN_WORDS && same is Joke -> tellJoke()
            words in AGAIN_WORDS && same is PickRandom -> run(same)
            u.says(CANCEL) && s.undo != null && UNDO.containsMatchIn(words) -> undo(s.undo)
            talking -> next(same, u.text)?.let { run(it) } ?: converse(u)
            u.says(CANCEL) && ONLY_UNDO.containsMatchIn(words) -> fresh(u)
            u.says(CANCEL, YES, NO) -> end()
            else -> next(same, u.text)?.let { run(it) } ?: if (u.meaning.confidence >= ACT && u.meaning.intent != OUT_OF_SCOPE) fresh(u) else end()
        }
    }

    /** The next words of a conversation with the user's own AI: only a sure command, a goodbye or "never mind" stays here. */
    private fun converse(u: Utterance): Turn {
        val m = u.meaning
        return when {
            isForTheAi(u) -> ask(u.original)
            m.confidence >= ACT && m.intent == CANCEL && !ONLY_UNDO.containsMatchIn(Fold.key(u.text)) -> cancel()
            m.confidence >= ACT && m.intent == THANKS -> act(m, u.text)
            // "Who was she?" is about the talk, and an article would not know it.
            u.isNewCommand && sure(m, u.text) && m.intent != FACT && !isQuestion(u) -> act(m, u.text)
            else -> ask(u.original)
        }
    }

    private fun isForTheAi(u: Utterance) = external?.invoke(u.original) == true

    /**
     * The understanding calls "why do cats purr" a web search and "how many bones has a shark" a fact, but a page of results
     * or the start of an article does not answer them and the user's own AI does. What stays with Cardo is a search that
     * was asked for and "what is a fjord", which an article does answer.
     */
    private fun isQuestion(u: Utterance): Boolean {
        if (external == null) return false
        val words = Fold.key(u.text)
        val command = u.meaning.command
        return when (u.meaning.intent) {
            WEB_SEARCH -> !SEARCH.containsMatchIn(words)
            FACT -> command is AskFact && command.aspect == FactAspect.SUMMARY &&
                ABOUT.matchEntire(words)?.groupValues?.get(1).let { it == null || it != ARTICLE.replaceFirst(Fold.key(command.topic.orEmpty()), "") }
            else -> false
        }
    }

    private fun ask(words: String): Turn {
        misses = 0
        talking = true
        state = DialogState.Talking
        return Turn.Ask(words)
    }

    /** [last] asked again for the day or place in "and tomorrow?" or "¿y en Cádiz?"; null when [text] is not that. */
    private fun next(last: Command, text: String): Command? {
        if (last !is Weather && last !is QueryCalendar && last !is TellTime) return null
        val rest = NEXT_ONE.getValue(lang).find(text)?.let { text.substring(it.range.last + 1) } ?: return null
        val (day, place) = dayAndPlace(rest)
        return when (last) {
            is Weather -> if (day == null && place == null) null else last.copy(place = place ?: last.place, range = day ?: last.range)
            is QueryCalendar -> day?.takeIf { place == null }?.let { QueryCalendar(it, nextOnly = false) }
            is TellTime -> place?.takeIf { day == null }?.let { TellTime(it) }
            else -> null
        }
    }

    /** The day and the place [text] consists of, in either order; both null when a word is left over. */
    private fun dayAndPlace(text: String): Pair<DateRange?, String?> {
        val words = text.split(' ')
        for (at in 0..words.size) {
            val head = words.take(at).joinToString(" ")
            val tail = words.drop(at).joinToString(" ")
            day(head)?.let { day -> if (tail.isEmpty()) return day to null else place(tail)?.let { return day to it } }
            day(tail)?.let { day -> place(head)?.let { return day to it } }
        }
        return null to place(text)
    }

    private fun day(text: String): DateRange? =
        if (text.isEmpty()) null else dates.parseRange(text, lang) ?: dates.parse(text, lang, TimeContext.QUERY)?.takeIf { !it.assumedDate }?.date?.let { DateRange(it, it) }

    /** "In Cádiz" is a place whatever follows (a short name); without the preposition it must be a known city. */
    private fun place(text: String): String? {
        val bare = text.replace(IN_PLACE, "")
        return bare.takeIf { (it != text && it.split(' ').size <= MAX_PLACE_WORDS) || Cities.knows(it) }
    }

    /** A new request, with nothing pending (or replacing what was). */
    private fun fresh(u: Utterance): Turn {
        val m = u.meaning
        request = u
        return when {
            isForTheAi(u) || (talking && !sure(m, u.text)) -> ask(u.original)
            external != null && m.intent == OUT_OF_SCOPE && m.confidence >= ACT -> ask(u.original)
            isQuestion(u) && sure(m, u.text) -> ask(u.original)
            isQuestion(u) && m.alternatives.none { (intent, score) -> intent !in QUESTIONS && score >= RIVAL } -> offerToAsk(u)
            m.intent == OUT_OF_SCOPE || m.intent !in IntentCatalog.ids || m.confidence < ASK -> {
                if (external != null) return offerToAsk(u)
                state = DialogState.OfferingWebSearch(u.original)
                say(writer.outOfScope(lang), listen = true)
            }
            !sure(m, u.text) -> {
                val second = m.alternatives.map { it.first }.firstOrNull { it != m.intent && it in IntentCatalog.ids } ?: OUT_OF_SCOPE
                state = DialogState.AwaitingIntent(m, u.text, m.intent, second)
                say(writer.askIntent(m.intent, second, lang), listen = true)
            }
            else -> act(m, u.text)
        }
    }

    private fun offerToAsk(u: Utterance): Turn {
        state = DialogState.OfferingToAsk(u.original)
        return say(writer.offerToAsk(lang), listen = true)
    }

    private fun sure(m: Interpretation, text: String) = m.confidence >= ACT && builder.supported(m.intent, m.slots, text)

    /** The command of a sentence with only one meaning, whatever the model makes of it. Above all, a call for help. */
    private fun certain(text: String): Command? {
        val words = Fold.key(text)
        // Without saying whose, the settings are those of the phone.
        PHONE_SETTINGS.matchEntire(words)?.let { return OpenApp(it.groupValues[1]) }
        val (verb, callee) = CALL.matchEntire(words)?.destructured ?: return null
        val digits = when (verb) {
            in CALL_WORDS -> EMERGENCIES[callee] ?: PhoneNumberParser.parse(callee, lang)
            in CALL_SOUNDS -> EMERGENCIES[callee]
            else -> null
        }
        return digits?.let { CallNumber(it, speaker = false) }
    }

    /** "Cole my sister": a sentence that means nothing until its first word is a call. It is asked about and never just done. */
    private fun misheardCall(text: String): Utterance? {
        if (Fold.key(text).substringBefore(' ') !in CALL_SOUNDS) return null
        val call = (if (lang == Lang.EN) "call " else "llama ") + text.substringAfter(' ', "")
        val meaning = understanding.interpret(call, lang)
        return if (meaning.confidence >= ACT && meaning.intent.startsWith("call.")) Utterance(call, call, meaning.copy(confidence = ASK, alternatives = emptyList())) else null
    }

    /** Carries out an interpretation that is sure enough. */
    private fun act(m: Interpretation, normalized: String): Turn =
        when (m.intent) {
            CANCEL -> if (ONLY_UNDO.containsMatchIn(Fold.key(normalized))) idle(say(writer.nothingToUndo(lang), listen = false)) else cancel()
            REPEAT -> repeatLast()
            YES, NO -> idle(say(writer.cancelled(lang), listen = false))
            HELP -> answer(writer.help(lang), Help)
            GREETING -> answer(writer.canned(Greeting, lang), Greeting)
            IDENTITY -> answer(writer.canned(Identity, lang), Identity)
            JOKE -> tellJoke()
            THANKS -> idle(say(writer.canned(Thanks, lang), listen = false))
            else -> proceed(m.intent, m.slots, normalized, m.command, previous = null)
        }

    /** Asks for the first missing value of [command], or runs it; a null [command] with nothing missing is not heard. */
    private fun proceed(intent: String, slots: List<SlotSpan>, normalized: String, command: Command?, previous: DialogState.AwaitingSlot?): Turn {
        val missing = if (command == null) missingRequired(intent, slots) else missingSlot(command, slots)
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
        val answer = if (s.slot in LEAD_INS) u.text.replace(LEAD_INS.getValue(s.slot), "") else u.text
        // "Whenever" for a reminder that already has its day.
        if (s.slot == "datetime" && s.intent == "reminder.create" && Fold.key(answer) in ANY_TIME) {
            return fillSlot(s, s.intent, s.slot, if (lang == Lang.EN) "at 9 am" else "a las 9 de la mañana")
        }
        if (s.slot in FREE_TEXT_SLOTS) {
            // Whatever it sounds like ("call me later", "no worries"), the answer is the value; only a full cancel, no or
            // repeat interrupts it.
            if (u.meaning.confidence >= ACT) interruption(u)?.let { return it }
            return fillSlot(s, s.intent, s.slot, answer, Dictation.asSaid(u.original, answer))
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
    private fun fillSlot(s: DialogState.AwaitingSlot, intent: String, type: String, answer: String, said: String = answer): Turn {
        val text = if (s.normalizedText.isEmpty()) answer else s.normalizedText + " " + answer
        val earlier = s.slots.filter { it.type != type || (type == "datetime" && dates.parse(it.text + " " + answer, lang, timeContext(intent)) != null) }
        val slots = earlier + SlotSpan(type, answer, text.length - answer.length, text.length, said)
        return proceed(intent, slots, text, builder.build(intent, slots, lang, text), previous = s)
    }

    private fun parses(slot: String, intent: String, answer: String): Boolean =
        when (slot) {
            "duration" -> DurationParser.parse(answer, lang) != null
            "datetime" -> dates.parse(answer, lang, timeContext(intent)) != null
            "new_datetime" -> builder.isNewTime(answer, lang, timeContext(intent))
            "phone_number" -> PhoneNumberParser.parse(answer, lang) != null
            "quantity" -> NumberParser.parse(answer, lang) != null
            else -> false
        }

    /** The answer to a question about a built command; a message text is free text, any other value gives way to a new command. */
    private fun answerValue(s: DialogState.AwaitingValue, u: Utterance): Turn {
        if (s.slot !in FREE_TEXT_SLOTS || u.meaning.confidence >= ACT) interruption(u)?.let { return it }
        if (s.slot !in FREE_TEXT_SLOTS && u.isNewCommand) return fresh(u)
        val answer = if (s.slot == "place") u.text.replace(IN_PLACE, "") else Dictation.asSaid(u.original, u.text)
        return run(filled(s.command, s.slot, answer, lang), s.chosen ?: Choice(id = s.slot, label = answer, detail = null))
    }

    private fun askValue(next: DialogState.AwaitingValue): Turn {
        state = next
        return say(writer.ask(next.slot, next.command.intent, lang), listen = true)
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
        if (s.command is SendMessage || s.command is ReplyMessage) {
            CHANGE_IT.getValue(lang).matchEntire(u.text)?.let { said ->
                val body = said.groupValues[1]
                return if (body.isEmpty()) askValue(DialogState.AwaitingValue(s.command, "message_body", s.chosen, retries = 0)) else run(filled(s.command, "message_body", Dictation.asSaid(u.original, body), lang), s.chosen)
            }
        }
        interruption(u)?.let { return it }
        if (u.isNewCommand) return fresh(u)
        if (u.isPlainYes) return run(s.command, s.chosen, confirmed = true)
        if (s.retries > 0) return cancel()
        state = s.copy(retries = 1)
        return say(writer.confirmAgain(s.command, s.preview, lang), listen = true)
    }

    /** Only "cancel" drops the question; a plain "no" is an answer to keep, and the command goes on without the internet. */
    private fun answerConsent(s: DialogState.AwaitingConsent, u: Utterance): Turn =
        when {
            u.isPlainYes -> consent(s, true)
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
                    is DialogState.OfferingToAsk -> ask(s.query)
                    is DialogState.OfferingSuggestion -> acceptSuggestion(s)
                    is DialogState.AwaitingIntent -> if (s.second == OUT_OF_SCOPE) pickIntent(s, s.first) else Turn.Close
                    else -> Turn.Close
                }
            UiAction.CancelAction ->
                when (s) {
                    DialogState.Idle, is DialogState.FollowUp, is DialogState.Running, DialogState.Talking -> Turn.Close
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
                if (s is DialogState.AwaitingUnlock && !clock.instant().isAfter(s.until)) run(s.command, s.chosen, s.confirmed) else idle(Turn.Close)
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
                val response = writer.done(outcome, lang, running.command)
                if (leavesTheTurn(outcome)) say(response, listen = false) else answer(response, running.command, undoOf(outcome))
            }
            is ActionResult.NeedsChoice -> {
                if (result.options.isEmpty()) return say(writer.failed(FailReason.ERROR, null, lang), listen = false)
                state = DialogState.AwaitingChoice(running.command, result.slot, result.options, retries = 0)
                say(writer.askChoice(result.slot, result.options, lang), listen = true)
            }
            is ActionResult.NeedsConfirmation -> {
                state = DialogState.AwaitingConfirmation(result.command, result.chosen ?: running.chosen, result.preview, retries = 0)
                say(writer.confirm(result.command, result.preview, lang), listen = true)
            }
            is ActionResult.NeedsSlot -> askValue(DialogState.AwaitingValue(running.command, result.slot, chosen = null, retries = 0))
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
                val command = running.command
                if (external != null && command is AskFact && result.reason == FailReason.NOT_FOUND) {
                    return ask(request?.takeIf { it.text == command.question }?.original ?: command.question)
                }
                val suggestion = result.suggestion?.takeIf { it.isNotBlank() }
                if (suggestion != null) state = DialogState.OfferingSuggestion(running.command, result.reason, suggestion)
                say(writer.failed(result.reason, result.detail, lang, suggestion, running.command), listen = suggestion != null)
            }
        }
    }

    private fun askUnlock(command: Command, running: DialogState.Running): Turn {
        state = DialogState.AwaitingUnlock(command, running.chosen, running.confirmed, until = clock.instant() + UNLOCK_WINDOW)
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

    private fun say(response: Response, listen: Boolean, followUp: Boolean = false, canUndo: Boolean = false): Turn.Reply {
        misses = 0
        return Turn.Reply(response, listen, followUp, canUndo).also { lastReply = it }
    }

    /** Says [response] to [command] and keeps listening for a moment. */
    private fun answer(response: Response, command: Command, undo: Turn.Run? = null): Turn {
        state = DialogState.FollowUp(command, undo)
        return say(response, listen = true, followUp = true, canUndo = undo != null)
    }

    private fun undo(creation: Turn.Run) = run(creation.command, creation.chosen, confirmed = true)

    private fun tellJoke() = answer(writer.canned(Joke, lang), Joke)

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

    /** "Okay." and the session is over until the next [start]. A question dropped in the middle of a talk with the AI goes back to it. */
    private fun cancel(): Turn {
        val goesOn = talking && state != DialogState.Talking && state !is DialogState.FollowUp
        return say(writer.cancelled(lang), listen = goesOn, followUp = goesOn).also { state = if (goesOn) DialogState.Talking else DialogState.Ended }
    }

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
        val scored = EntityMatcher(options.map { Candidate(it, names(it)) }, lang).match(answer).filter { it.score >= SURE_MATCH }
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

        /** From here on another meaning is worth a question. */
        const val RIVAL = 0.05f
        const val SURE_MATCH = 0.85f
        const val MAX_RETRIES = 1

        const val OUT_OF_SCOPE = "out_of_scope"
        const val FACT = "knowledge.query"
        const val WEB_SEARCH = "web.search"
        const val CANCEL = "cardo.cancel"
        const val REPEAT = "cardo.repeat"
        const val YES = "cardo.yes"
        const val NO = "cardo.no"
        const val HELP = "cardo.help"
        const val GREETING = "chitchat.greeting"
        const val THANKS = "chitchat.thanks"
        const val IDENTITY = "chitchat.identity"
        const val JOKE = "chitchat.joke"
        val CALL = Regex("""(?:please )?(\w+)(?: (?:al|el|a la|a los|a una|a un|una|a|the|an|for an|for))? (.+?)(?: please| por favor)?""")
        val CALL_WORDS = setOf("call", "dial", "phone", "ring", "llama", "llamar", "marca")

        /** What the recognisers write for "call" and "llama" when they miss the first sound. */
        val CALL_SOUNDS = setOf(
            "cole", "col", "coll", "colle", "coal", "cold", "cool", "toll", "tull", "tall", "hall", "haul", "pall", "paul", "poll", "pole", "pull", "fall",
            "clama", "cama", "llamas", "llamal",
        )

        /**
         * Who helps, by name, by number, and by what the recognisers write for the number: of two equal digits they often drop
         * one. These numbers only open the dialer, so a wrong guess calls nobody.
         */
        val EMERGENCIES = mapOf(
            "112" to "emergency, emergencies, emergency services, emergency number, ambulance, one one two, one two, " +
                "emergencias, servicios de emergencia, numero de emergencias, ambulancia, uno uno dos, uno dos, ciento doce, ciento a dos",
            "911" to "nine one one, nine one, nine eleven, nine hundred one, nine hundred and one, nine hundred eleven, mine one",
            "999" to "nine nine nine, nine nine, nine ninety nine",
        ).flatMap { (digits, names) -> names.split(", ").map { it to digits } }.toMap()
        val PHONE_SETTINGS = Regex("""(?:open|abre|abreme|abrir)(?: the| los)? (settings|ajustes)""")
        val QUESTIONS = setOf(FACT, WEB_SEARCH, OUT_OF_SCOPE)
        val SEARCH = Regex("""\b(?:search|google|look up|look (?:it|this|that) up|find|web|internet|online|busca\w*|busques?|busqueda|googlea\w*|encuentra\w*|en linea)\b""")
        private const val AN_ARTICLE = "(?:the|an|a|el|la|los|las|unos|unas|una|un) "
        val ARTICLE = Regex("^$AN_ARTICLE")
        val ABOUT = Regex("(?:(?:what|who) (?:is|are|was|were)|whats|whos|tell me about|define|(?:que|quien|quienes) (?:es|son|fue|fueron|era|eran)|hablame (?:del|de|sobre)) (?:$AN_ARTICLE)?(.+)")
        val DIALOG_WORDS = setOf(YES, NO, CANCEL, REPEAT)
        val SMALL_TALK = setOf(GREETING, THANKS, IDENTITY, HELP)

        /** How long an unlock still means "go on with what I asked". */
        val UNLOCK_WINDOW: Duration = Duration.ofSeconds(30)

        val STOP_ALARM = ControlAlarm(AlarmAction.STOP, null, null, null, null, all = false)
        val STOP_ACTIONS = setOf(MediaAction.STOP, MediaAction.PAUSE)

        // Word sets and patterns below are matched on Fold.key text, except where a value is taken out of it.
        val STOP_WORDS =
            setOf(
                "off", "turn it off", "switch it off", "shut it off", "shut up", "be quiet", "quiet", "silence", "enough", "im up", "im awake", "ignore it",
                "ya", "ya voy", "calla", "callate", "silencio", "apagala", "apagalo", "parala", "quitala", "quitalo", "ya estoy despierto", "ya estoy despierta", "ignoralo",
            )
        val YES_WORDS =
            setOf(
                "yes", "yes please", "yeah", "yea", "yep", "yup", "sure", "sure thing", "ok", "okay", "okey", "ok then", "correct", "right", "thats right", "exactly", "do it", "yes do it",
                "go ahead", "yes go ahead", "confirm", "confirmed", "absolutely", "of course", "send it", "yes send it", "alright", "all right", "sounds good", "affirmative", "definitely", "perfect",
                "si", "si por favor", "vale", "claro", "claro que si", "si claro", "por supuesto", "de acuerdo", "correcto", "exacto", "eso es", "hazlo", "si hazlo", "adelante", "si adelante",
                "confirmo", "confirmar", "venga", "sip", "perfecto", "afirmativo", "mandalo", "si mandalo", "envialo", "si envialo", "dale",
            )
        val AGAIN_WORDS =
            setOf(
                "again", "one more", "one more time", "another", "another one", "do it again", "roll again", "flip again", "more",
                "otra vez", "una vez mas", "otro", "otra", "otro mas", "otra mas", "uno mas", "de nuevo", "mas",
            )
        val ANY_TIME =
            setOf(
                "whenever", "any time", "anytime", "it doesnt matter", "doesnt matter", "i dont mind", "you choose",
                "da igual", "me da igual", "cuando sea", "cuando quieras", "a cualquier hora", "a la que sea", "no importa", "elige tu",
            )

        /** "Cancel that" also undoes what was just created; "never mind" and "that's all" only close. */
        val UNDO = Regex("^(?:undo|cancel|scratch|take that back|deshaz|deshacer|cancela)")
        val ONLY_UNDO = Regex("^(?:undo|scratch|take that back|deshaz|deshacer)")

        val NEXT_ONE =
            mapOf(
                Lang.EN to Regex("^(?:and )?(?:what about |how about )|^and "),
                Lang.ES to Regex("^(?:y )?(?:qué tal|que tal|qué hay de|que hay de|qué pasa con|que pasa con) |^y "),
            )
        val CHANGE_IT =
            mapOf(
                Lang.EN to Regex("(?:no )?(?:change|edit|correct|redo|rewrite)(?: it| that| the (?:message|text))?(?: to (?:say )?(.+))?"),
                Lang.ES to Regex("(?:no )?(?:c[aá]mbial[oa]|cambia|cambiar|cambiarlo|corr[ií]gel[oa]|modif[ií]cal[oa]|ed[ií]tal[oa])(?: (?:el mensaje|el texto))?(?: (?:por|a) (.+))?"),
            )
        val IN_PLACE = Regex("^(?:(?:i'm|i am|i live|it's|it is|we're|we are|estoy|vivo|es|estamos|vivimos) )?(?:in|for|en|para) ")
        const val MAX_PLACE_WORDS = 3

        /** Words an answer may start with that are not part of the value. */
        val LEAD_INS = mapOf("new_datetime" to Regex("^(?:to|for|al|para) "), "language" to Regex("^(?:to|into|in|al|a|en) "))

        /** Slots whose answer must parse as a whole value; every other slot takes the answer as said. */
        val TYPED_SLOTS = setOf("duration", "datetime", "new_datetime", "phone_number", "quantity")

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
                "alarm.set", "alarm.control" -> TimeContext.ALARM
                "reminder.create" -> TimeContext.REMINDER
                "calendar.create", "calendar.control" -> TimeContext.EVENT
                else -> TimeContext.QUERY
            }

        /** The first required slot with no span; a phone number satisfies "contact". */
        fun missingRequired(intent: String, slots: List<SlotSpan>): String? =
            IntentCatalog.requiredSlots(intent).firstOrNull { slot ->
                slots.none { it.type == slot || (slot == "contact" && it.type == "phone_number") }
            }

        /**
         * The first value [command] cannot run without, in the catalog's slot order. An event needs a time, and so does a
         * reminder for a stated day; a reminder with nothing said about when is kept without one.
         */
        fun missingSlot(command: Command, slots: List<SlotSpan>): String? =
            when (command) {
                is CallContact -> "contact".takeIf { command.contact.isNullOrBlank() }
                is CallNumber -> "phone_number".takeIf { command.digits.isNullOrBlank() }
                is SendMessage -> if (command.recipient == null) "contact" else "message_body".takeIf { command.body.isNullOrBlank() }
                is ReplyMessage -> "message_body".takeIf { command.body.isNullOrBlank() }
                is SetAlarm -> "datetime".takeIf { command.time == null }
                is SetTimer -> "duration".takeIf { command.duration == null }
                is ControlAlarm -> "new_datetime".takeIf { command.action == AlarmAction.MOVE && command.newTime == null && command.shift == null }
                is ControlTimer -> "duration".takeIf { (command.action == TimerAction.ADD || command.action == TimerAction.SET) && command.duration == null }
                is CreateReminder ->
                    when {
                        command.task.isNullOrBlank() -> "task"
                        command.at == null && command.trigger == null && slots.any { it.type == "datetime" || it.type == "recurrence" } -> "datetime"
                        else -> null
                    }
                is CreateNote -> "note_text".takeIf { command.text.isNullOrBlank() }
                is CreateEvent -> if (command.title.isNullOrBlank()) "event_title" else "datetime".takeIf { command.start == null }
                is ControlEvent ->
                    when {
                        command.title.isNullOrBlank() && command.date == null && command.time == null -> "event_title"
                        command.action == EventAction.MOVE && command.newDate == null && command.newTime == null && command.shift == null -> "new_datetime"
                        else -> null
                    }
                is ShowContact -> "contact".takeIf { command.contact.isNullOrBlank() }
                is TellDate -> "datetime".takeIf { command.countdown && command.date == null }
                is AskFact -> "search_query".takeIf { command.topic.isNullOrBlank() && command.aspect != FactAspect.LIVE }
                is Translate -> if (command.text.isNullOrBlank()) "search_query" else "language".takeIf { command.to.isNullOrBlank() }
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

        /** [command] with [value] as its [slot]; unchanged when it has no field for it (the executor still gets the answer as the choice). */
        fun filled(command: Command, slot: String, value: String, lang: Lang): Command =
            when (command) {
                is SendMessage -> if (slot == "message_body") command.copy(body = Emoji.insert(value, lang)) else command
                is ReplyMessage -> if (slot == "message_body") command.copy(body = Emoji.insert(value, lang)) else command
                is Weather -> if (slot == "place") command.copy(place = value) else command
                is TellTime -> if (slot == "place") command.copy(place = value) else command
                else -> command
            }

        /** After these there is nothing to follow: a call, music, or another screen in front of Cardo. */
        fun leavesTheTurn(outcome: Outcome): Boolean =
            when (outcome) {
                is Outcome.CallStarted, is Outcome.CallControlled, is Outcome.HandedOff, is Outcome.AppOpened, is Outcome.PanelOpened, is Outcome.MediaDone, Outcome.Screen -> true
                is Outcome.AlarmChanged -> outcome.action == AlarmAction.STOP || outcome.action == AlarmAction.SNOOZE
                else -> false
            }

        /** [command] with the not-found name replaced by [name]; null when it has no such name. */
        fun renamed(command: Command, reason: FailReason, name: String): Command? =
            when (reason) {
                FailReason.NOT_FOUND_CONTACT ->
                    when (command) {
                        is CallContact -> command.copy(contact = name)
                        is SendMessage -> if (command.recipient is Recipient.Contact) command.copy(recipient = Recipient.Contact(name)) else null
                        is ReadMessages -> command.copy(contact = name)
                        is CallHistory -> command.copy(contact = name)
                        is ShowContact -> command.copy(contact = name)
                        is ComposeEmail -> command.copy(recipient = name)
                        else -> null
                    }
                FailReason.NOT_FOUND_APP -> (command as? OpenApp)?.copy(name = name)
                else -> null
            }
    }
}

private val RESTORE = Turn.Run(Restore, chosen = null, confirmed = true)

/** What deletes the thing [outcome] just created, or puts back what it deleted; null when it did neither. */
fun undoOf(outcome: Outcome): Turn.Run? {
    fun run(command: Command, id: Long, label: String) = Turn.Run(command, Choice(id.toString(), label, null), confirmed = true)
    return when (outcome) {
        is Outcome.AlarmSet -> run(ControlAlarm(AlarmAction.DELETE, null, null, null, null, all = false), outcome.alarm.id, outcome.alarm.label.orEmpty())
        is Outcome.TimerSet -> run(ControlTimer(TimerAction.CANCEL, null, null, all = false), outcome.timer.id, outcome.timer.label.orEmpty())
        is Outcome.ReminderCreated -> run(CancelReminder(null), outcome.id, outcome.task)
        is Outcome.NoteCreated -> run(Cancel, outcome.id, outcome.text)
        is Outcome.AlarmChanged -> RESTORE.takeIf { outcome.action == AlarmAction.DELETE }
        is Outcome.TimerChanged -> RESTORE.takeIf { outcome.action == TimerAction.CANCEL }
        is Outcome.ReminderCancelled -> RESTORE
        is Outcome.EventCreated -> run(ControlEvent(EventAction.DELETE, null, null, null, null, null), outcome.id, outcome.title)
        else -> null
    }
}
