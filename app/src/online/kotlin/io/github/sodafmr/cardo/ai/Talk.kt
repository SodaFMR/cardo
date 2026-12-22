package io.github.sodafmr.cardo.ai

import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.dialog.Turn
import io.github.sodafmr.cardo.brain.dialog.undoOf
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.ComposeEmail
import io.github.sodafmr.cardo.brain.schema.CreateEvent
import io.github.sodafmr.cardo.brain.schema.CreateNote
import io.github.sodafmr.cardo.brain.schema.CreateReminder
import io.github.sodafmr.cardo.brain.schema.Directions
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.ReadMessages
import io.github.sodafmr.cardo.brain.schema.SendMessage
import io.github.sodafmr.cardo.brain.schema.SetAlarm
import io.github.sodafmr.cardo.brain.schema.SetTimer
import io.github.sodafmr.cardo.brain.schema.WebSearch
import io.github.sodafmr.cardo.net.ai.AiEvent
import io.github.sodafmr.cardo.net.ai.AiFailure
import io.github.sodafmr.cardo.net.ai.AiRequest
import io.github.sodafmr.cardo.net.ai.AiTurn
import io.github.sodafmr.cardo.net.ai.Provider
import io.github.sodafmr.cardo.ui.panel.PanelPhase
import java.time.Clock
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What [Talk] needs from the rest of the app. */
internal interface TalkPhone {
    /** The connected account; null when there is none. */
    val provider: Provider?
    val clock: Clock

    /** Where emails for the user's dot go; null until they say. */
    val dotAddress: String?

    /** The name of the app in which the dot answers. */
    val dotApp: String

    fun ask(request: AiRequest): Flow<AiEvent>

    /** Through the same rules as a spoken command. */
    suspend fun execute(turn: Turn.Run): ActionResult

    /** A text of the app in [lang]. */
    fun text(lang: Lang, id: Int, vararg values: Any): String

    /** The picture of what was under the panel; null when Android gave none. */
    suspend fun screenshot(stage: Stage): ByteArray?

    fun has(permission: CardoPermission): Boolean

    fun allow(stage: Stage, permission: CardoPermission)

    fun openAccount(stage: Stage)

    fun openLink(stage: Stage, url: String)

    /** Asks where [text] should be kept, and keeps it there. */
    fun save(stage: Stage, title: String, text: String)
}

/**
 * The open conversation with the user's AI. It is in memory only: the words of both, what became of the proposals, and
 * nothing of what Cardo did by itself. It ends with the panel.
 */
internal class Talk(private val phone: TalkPhone, private val workshop: Workshop?) : AnswerButtons {
    private val turns = mutableListOf<AiTurn>()

    /** What the user did with the last proposals. The AI hears of it with their next words. */
    private val notes = mutableListOf<String>()

    /** The words of strangers are in the conversation, from the web or from the screen. */
    private var foreign = false
    private var stage: Stage? = null
    private var view: AnswerView? = null
    private val undo = mutableListOf<Turn.Run>()

    /** Forgets everything. Work that goes on in the background goes on. */
    fun end() {
        forget()
        stage = null
        view = null
        undo.clear()
    }

    private fun forget() {
        turns.clear()
        notes.clear()
        foreign = false
    }

    suspend fun answer(words: String, stage: Stage) {
        this.stage = stage
        val before = view
        if (before?.waits == true && before.offer != null && !stage.onlyAnswers) {
            // Only a tap accepts. A spoken yes stays here, so that nobody else's voice does.
            if (Requests.isYes(words)) return remind(before, stage)
            if (Requests.isNo(words)) return drop(before, stage)
        }
        if (before != null && undo.isNotEmpty() && Requests.isUndo(words)) return undoPlan(before, stage)
        before?.let(::settle)
        val creation = workshop?.current
        when {
            Requests.isUndo(words) && creation != null -> return undoCreation(words, stage)
            Requests.isStop(words) && workshop?.work?.value?.running == true -> return stopBuilding(words, stage)
            Requests.isFromTheDot(words, stage.lang) -> return fromTheDot(words, stage)
            Requests.isForTheDot(words, stage.lang) -> return toTheDot(words, stage)
            Requests.isScreen(words, stage.lang) && !stage.onlyAnswers -> return showScreen(words, stage)
        }
        ask(words, stage, picture = null)
    }

    private suspend fun ask(words: String, stage: Stage, picture: ByteArray?) {
        val provider = phone.provider
        val view = open(words, stage, provider)
        if (provider == null) return fail(view, stage, AiFailure.SIGN_IN_AGAIN)
        val isBuild = Requests.isBuild(words, stage.lang)
        if (turns.count { it.fromUser } >= MOST_TURNS) {
            forget()
            view.startsAnew = true
        }
        // What is built comes from the user's own words, so nothing a stranger wrote goes along.
        if (isBuild && foreign) forget()
        if (picture != null) foreign = true
        val offered = offered(words, stage)
        val now = LocalDateTime.now(phone.clock)
        val web = picture == null && !isBuild && offered.none { it in Tool.TOWARDS_OTHERS }
        val request = AiRequest(
            Instructions.talk(stage.lang, now, offered.isNotEmpty(), web, workshop?.current?.title),
            turns + AiTurn(fromUser = true, notes.joinToString("") { "[Cardo: $it]\n" } + words),
            offered.map { it.definition }, picture, web,
        )
        view.sentTo = provider
        stage.phase(PanelPhase.Thinking)
        // With nobody looking at the label, the voice says it.
        if (stage.onlyAnswers && stage.aloud && turns.isEmpty()) stage.say(phone.text(stage.lang, R.string.ai_say_asking, provider.label))
        val proposals = mutableListOf<Proposal>()
        var end: AiEvent? = null
        try {
            coroutineScope {
                val sentences = Channel<String>(Channel.UNLIMITED)
                launch {
                    for (sentence in sentences) {
                        stage.phase(PanelPhase.Speaking)
                        stage.say(sentence)
                    }
                }
                val slow = launch {
                    delay(SLOW_MILLIS)
                    if (view.progress == Progress.WAITING) view.progress = Progress.SLOW
                    if (stage.aloud) sentences.send(phone.text(stage.lang, R.string.ai_say_slow, provider.label))
                }
                val cut = Sentences()
                phone.ask(request).transformWhile { event ->
                    emit(event)
                    // On a plan there is no other way to ask for less, so Cardo hangs up when it has enough.
                    !(event is AiEvent.Text && event.soFar.full)
                }.collect { event ->
                    if (event !is AiEvent.Searching) slow.cancel()
                    when (event) {
                        is AiEvent.Text -> {
                            view.text = event.soFar.shown
                            view.progress = Progress.WRITING
                            if (stage.aloud) cut.next(view.text).forEach { sentences.send(it) }
                        }
                        AiEvent.Searching -> {
                            foreign = true
                            view.progress = Progress.SEARCHING
                        }
                        is AiEvent.Source -> {
                            foreign = true
                            if (view.sources.none { it.url == event.url }) view.sources += AnswerView.Source(event.title.shown, event.url)
                        }
                        is AiEvent.Writing -> if (view.progress != Progress.WRITING) view.progress = Progress.WRITING
                        is AiEvent.Proposed -> Tool.read(event.tool, event.arguments, allowed(offered), now)?.let { if (it !in proposals) proposals += it }
                        is AiEvent.Done, is AiEvent.Failed -> end = event
                    }
                }
                slow.cancel()
                if (stage.aloud) cut.next(view.text, finished = true).forEach { sentences.send(it) }
                sentences.close()
            }
        } catch (e: CancellationException) {
            view.progress = if (view.text.isEmpty()) Progress.DONE else Progress.INCOMPLETE
            remember(words, view.text)
            throw e
        }
        val failed = end as? AiEvent.Failed
        if (failed != null) {
            if (!failed.sent) view.sentTo = null
            return fail(view, stage, failed.reason)
        }
        val complete = (end as? AiEvent.Done)?.complete == true
        view.progress = if (complete) Progress.DONE else Progress.INCOMPLETE
        if (complete && !stage.onlyAnswers) offer(view, stage, proposals, isBuild)
        if (view.text.isEmpty() && view.offer == null && view.work == null) return fail(view, stage, AiFailure.BAD_ANSWER)
        remember(words, view.text.ifEmpty { view.offer?.let { "(proposed: ${describe(it)})" } ?: "(proposed: the app)" })
    }

    private fun remember(words: String, answer: String) {
        if (answer.isEmpty()) return
        turns += AiTurn(fromUser = true, notes.joinToString("") { "[Cardo: $it]\n" } + words)
        turns += AiTurn(fromUser = false, answer)
        notes.clear()
    }

    private fun open(words: String, stage: Stage, provider: Provider?): AnswerView =
        AnswerView(stage.lang, provider, words, this).also {
            view = it
            stage.show(it)
        }

    /** What can be proposed for [words]. A web search and what goes to other people are never in the same request. */
    private fun offered(words: String, stage: Stage): List<Tool> = when {
        stage.onlyAnswers -> emptyList()
        foreign -> Tool.ON_THE_PHONE
        else -> buildList {
            addAll(Tool.STEPS)
            add(Tool.WRITE_DOCUMENT)
            if (workshop != null && !workshop.busy) {
                add(Tool.BUILD_APP)
                if (workshop.current != null) add(Tool.CHANGE_APP)
            }
            if (Requests.isTowardsOthers(words)) addAll(Tool.TOWARDS_OTHERS)
        }
    }

    /** A search in the middle of the answer brings in the words of strangers, and what they may not cause is dropped. */
    private fun allowed(offered: List<Tool>) = if (foreign) offered.filter { it in Tool.ON_THE_PHONE } else offered

    private suspend fun offer(view: AnswerView, stage: Stage, proposals: List<Proposal>, isBuild: Boolean) {
        val steps = proposals.filterIsInstance<Proposal.Step>().take(Tool.MOST_STEPS)
        val build = proposals.filterIsInstance<Proposal.Build>().firstOrNull()
        val change = proposals.filterIsInstance<Proposal.Change>().firstOrNull()
        val document = proposals.filterIsInstance<Proposal.Document>().firstOrNull()
        val alone = proposals.filterIsInstance<Proposal.Alone>().firstOrNull()
        when {
            // The user asked for exactly this in their own words. A creation touches nothing outside its box, and a change can be undone.
            build != null && isBuild -> return build(view, stage, build.title, build.what)
            change != null && Requests.isChange(view.words, stage.lang) -> return change(view, stage, change.what)
            change != null -> view.offer = workshop?.current?.let { Offer.Change(it.title, change.what) }
            build != null -> view.offer = Offer.Build(build.title, build.what)
            alone != null && steps.isEmpty() -> view.offer = Offer.Alone(alone.command)
            document != null && steps.isEmpty() -> view.offer = Offer.Document(document.title, document.text)
            steps.isNotEmpty() -> view.offer = Offer.Plan(steps.map { StepRow(it.command) })
            else -> return
        }
        remind(view, stage, always = false)
    }

    /** Says that a tap is needed, on the screen and aloud. */
    private suspend fun remind(view: AnswerView, stage: Stage, always: Boolean = true) {
        val words = phone.text(stage.lang, R.string.ai_say_tap)
        if (always) {
            stage.show(view)
            view.note = words
        }
        if (stage.aloud) speak(stage, words)
    }

    private suspend fun speak(stage: Stage, words: String) {
        stage.phase(PanelPhase.Speaking)
        stage.say(words)
    }

    private suspend fun tell(view: AnswerView, stage: Stage, id: Int, vararg values: Any) {
        val words = phone.text(stage.lang, id, *values)
        view.note = words
        view.progress = Progress.DONE
        if (stage.aloud) speak(stage, words) else stage.phase(PanelPhase.Result)
    }

    private suspend fun fail(view: AnswerView, stage: Stage, reason: AiFailure) {
        view.progress = if (view.text.isEmpty()) Progress.DONE else Progress.INCOMPLETE
        view.trouble = reason
        stage.phase(PanelPhase.Error)
        if (stage.aloud) stage.say(phone.text(stage.lang, sentenceOf(reason), view.provider?.label ?: phone.text(stage.lang, R.string.mode_your_ai)))
    }

    /** What was proposed and never answered counts as declined. */
    private fun settle(view: AnswerView) {
        val offer = view.offer ?: return
        if (view.waits && view.work?.running != true) notes += "declined: ${describe(offer)}"
        view.offer = null
    }

    private suspend fun drop(view: AnswerView, stage: Stage) {
        settle(view)
        stage.show(view)
        tell(view, stage, R.string.ai_say_dropped)
    }

    // ---- what the user presses -------------------------------------------------------------------------------------

    override fun accept(view: AnswerView) {
        val stage = stage ?: return
        val offer = view.offer
        // The rules of a locked phone are in the way of every command. Everything else on a card waits for an unlocked one.
        if (stage.onlyAnswers && offer !is Offer.Plan && offer !is Offer.Alone) return
        when (offer) {
            is Offer.Plan -> stage.act { doAll(view, offer, stage) }
            is Offer.Alone -> {
                notes += "accepted: ${describe(offer)}"
                view.offer = null
                stage.run(offer.command)
            }
            is Offer.Build -> stage.act {
                view.offer = null
                build(view, stage, offer.title, offer.what)
            }
            is Offer.Change -> stage.act {
                view.offer = null
                change(view, stage, offer.what)
            }
            is Offer.Document -> {
                offer.saved = true
                notes += "accepted: ${describe(offer)}"
                phone.save(stage, offer.title, offer.text)
            }
            is Offer.Screen -> {
                view.offer = null
                stage.act { ask(offer.words, stage, offer.picture) }
            }
            null -> Unit
        }
    }

    override fun refuse(view: AnswerView) {
        stage?.let { stage -> stage.act { drop(view, stage) } }
    }

    private suspend fun doAll(view: AnswerView, plan: Offer.Plan, stage: Stage) {
        if (plan.finished) return
        plan.finished = true
        view.note = null
        undo.clear()
        stage.phase(PanelPhase.Thinking)
        val wanted = plan.rows.filter { it.wanted }
        // Another tap or a closed panel does not leave the list half done.
        withContext(NonCancellable) {
            for (row in wanted) {
                row.state = StepState.DOING
                val result = phone.execute(Turn.Run(row.command, confirmed = true))
                row.state = if (result is ActionResult.Done) StepState.DONE else StepState.FAILED
                if (result is ActionResult.Done) undoOf(result.outcome)?.let { undo.add(0, it) }
                if (result is ActionResult.NeedsPermission) plan.permission = result.permission
                notes += "${if (result is ActionResult.Done) "done" else "failed"}: ${describe(row.command)}"
            }
        }
        plan.rows.filterNot { it.wanted }.forEach { notes += "declined: ${describe(it.command)}" }
        val done = wanted.count { it.state == StepState.DONE }
        plan.canUndo = undo.isNotEmpty()
        if (done > 0) stage.succeeded()
        if (done == wanted.size) tell(view, stage, R.string.ai_say_done) else tell(view, stage, R.string.ai_say_some_done, done, wanted.size)
    }

    override fun undo(view: AnswerView) {
        stage?.let { stage -> stage.act { undoPlan(view, stage) } }
    }

    private suspend fun undoPlan(view: AnswerView, stage: Stage) {
        val plan = view.offer as? Offer.Plan
        stage.show(view)
        val back = undo.toList().also { undo.clear() }
        plan?.canUndo = false
        val all = back.count { phone.execute(it) is ActionResult.Done } == back.size
        plan?.rows?.filter { it.state == StepState.DONE }?.forEach { it.state = StepState.UNDONE }
        notes += "undone by the user"
        tell(view, stage, if (all) R.string.ai_say_undone else R.string.ai_say_not_undone)
    }

    override fun allow(permission: CardoPermission) {
        stage?.let { phone.allow(it, permission) }
    }

    override fun searchTheWeb(view: AnswerView) {
        stage?.run(WebSearch(view.words))
    }

    override fun again(view: AnswerView) {
        stage?.ask(view.words)
    }

    override fun openAccount() {
        stage?.let(phone::openAccount)
    }

    override fun openUsage(provider: Provider) = openLink(provider.usagePage)

    override fun openLink(url: String) {
        stage?.let { phone.openLink(it, url) }
    }

    // ---- creations -------------------------------------------------------------------------------------------------

    private suspend fun build(view: AnswerView, stage: Stage, title: String, what: String) = work(view, stage, R.string.ai_say_building) { it.build(title, what, stage.lang) }

    private suspend fun change(view: AnswerView, stage: Stage, what: String) = work(view, stage, R.string.ai_say_changing) { it.change(what, stage.lang) }

    private suspend fun work(view: AnswerView, stage: Stage, says: Int, start: (Workshop) -> Work?) {
        val work = workshop?.let(start) ?: return tell(view, stage, R.string.ai_say_busy)
        view.work = work
        view.mute = !phone.has(CardoPermission.NOTIFICATIONS_POST)
        work.shown = { this.view === view && this.stage != null }
        work.onEnd = { finished -> this.stage?.let { stage -> stage.act { ready(view, stage, finished) } } }
        if (stage.aloud) speak(stage, phone.text(stage.lang, says)) else stage.phase(PanelPhase.Thinking)
    }

    /** The work ended while the panel is still open. */
    private suspend fun ready(view: AnswerView, stage: Stage, work: Work) {
        stage.show(view)
        when (val state = work.state.value) {
            is WorkState.Ready -> {
                notes += "the app “${state.creation.title}” is ready and open"
                stage.succeeded()
                tell(view, stage, R.string.ai_say_ready, state.creation.title)
                workshop?.open(stage, state.creation.id)
            }
            is WorkState.Failed -> if (state.reason != null) fail(view, stage, state.reason) else tell(view, stage, R.string.ai_say_not_built)
            WorkState.Stopped -> tell(view, stage, R.string.ai_say_stopped)
            is WorkState.Writing, is WorkState.Repairing -> Unit
        }
    }

    override fun stopWork() {
        workshop?.stop()
    }

    private suspend fun stopBuilding(words: String, stage: Stage) {
        val view = open(words, stage, provider = null)
        workshop?.stop()
        tell(view, stage, R.string.ai_say_stopped)
    }

    private suspend fun undoCreation(words: String, stage: Stage) {
        val view = open(words, stage, provider = null)
        val back = workshop?.undo()
        if (back == null) tell(view, stage, R.string.ai_say_nothing_before) else {
            tell(view, stage, R.string.ai_say_version_before, back.title)
            workshop.open(stage, back.id)
        }
    }

    // ---- the screen and the dot ------------------------------------------------------------------------------------

    private suspend fun showScreen(words: String, stage: Stage) {
        val picture = phone.screenshot(stage)
        val view = open(words, stage, phone.provider)
        if (picture == null) return tell(view, stage, R.string.ai_say_no_screen)
        view.offer = Offer.Screen(picture, words)
        tell(view, stage, R.string.ai_say_check_screen, phone.provider?.label.orEmpty())
    }

    private suspend fun toTheDot(words: String, stage: Stage) {
        val view = open(words, stage, provider = null)
        val address = phone.dotAddress ?: return tell(view, stage, R.string.ai_say_no_dot)
        val message = Requests.forTheDot(words, stage.lang).orEmpty().ifBlank { return tell(view, stage, R.string.ai_say_empty_dot) }
        val body = message.replaceFirstChar(Char::uppercase)
        view.offer = Offer.Alone(ComposeEmail(address, body.lineSequence().first().take(SUBJECT), body))
        tell(view, stage, R.string.ai_say_dot)
    }

    /** What the dot answered, as its app shows it. It is read like any other message, and the AI never gets it. */
    private suspend fun fromTheDot(words: String, stage: Stage) {
        if (phone.dotAddress == null) return tell(open(words, stage, provider = null), stage, R.string.ai_say_no_dot)
        stage.run(ReadMessages(phone.dotApp, MessagingApp.ANY))
    }

    companion object {
        private const val SLOW_MILLIS = 4_000L

        /** After this many questions a new conversation starts, so that an old one is not sent and paid for again and again. */
        private const val MOST_TURNS = 10
        private const val SUBJECT = 70

        /** For the AI, in a few words. */
        private fun describe(offer: Offer): String = when (offer) {
            is Offer.Plan -> offer.rows.joinToString("; ") { describe(it.command) }
            is Offer.Alone -> describe(offer.command)
            is Offer.Build -> "building “${offer.title}”"
            is Offer.Change -> "the change"
            is Offer.Document -> "the document “${offer.title}”"
            is Offer.Screen -> "sending the screen"
        }

        private fun describe(command: Command): String = when (command) {
            is CreateNote -> "note"
            is CreateReminder -> "reminder “${command.task}”"
            is SetAlarm -> "alarm at ${command.time}"
            is SetTimer -> "timer of ${command.duration?.seconds} seconds"
            is CreateEvent -> "event “${command.title}”"
            is SendMessage -> "message"
            is ComposeEmail -> "email"
            is Directions -> "directions to ${command.destination}"
            else -> command.intent
        }

        internal fun sentenceOf(reason: AiFailure): Int = when (reason) {
            AiFailure.NO_CONNECTION, AiFailure.TIMEOUT -> R.string.ai_trouble_unreachable
            AiFailure.SIGN_IN_AGAIN -> R.string.ai_trouble_sign_in
            AiFailure.NOT_ELIGIBLE -> R.string.ai_trouble_not_eligible
            AiFailure.LIMIT_REACHED -> R.string.ai_trouble_limit
            AiFailure.NO_CREDIT -> R.string.ai_trouble_credit
            AiFailure.DAILY_LIMIT -> R.string.ai_trouble_daily
            AiFailure.DECLINED -> R.string.ai_trouble_declined
            AiFailure.BUSY -> R.string.ai_trouble_busy
            AiFailure.NO_MODEL -> R.string.ai_trouble_model
            AiFailure.BAD_ANSWER -> R.string.ai_trouble_bad_answer
            AiFailure.OFF -> R.string.ai_trouble_off
        }
    }
}
