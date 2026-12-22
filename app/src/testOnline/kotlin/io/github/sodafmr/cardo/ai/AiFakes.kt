package io.github.sodafmr.cardo.ai

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.dialog.Turn
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.creations.Creation
import io.github.sodafmr.cardo.creations.CreationLibrary
import io.github.sodafmr.cardo.creations.Saved
import io.github.sodafmr.cardo.net.ai.AiEvent
import io.github.sodafmr.cardo.net.ai.AiFailure
import io.github.sodafmr.cardo.net.ai.AiRequest
import io.github.sodafmr.cardo.net.ai.ModelText
import io.github.sodafmr.cardo.net.ai.Provider
import io.github.sodafmr.cardo.settings.AppLanguage
import io.github.sodafmr.cardo.ui.panel.PanelPhase
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.robolectric.RuntimeEnvironment

internal val App: Context get() = RuntimeEnvironment.getApplication()

/** 22 December 2026, a Tuesday, at noon. */
internal val NOON: Clock = Clock.fixed(Instant.parse("2026-12-22T12:00:00Z"), ZoneOffset.UTC)

internal fun text(raw: String) = AiEvent.Text(ModelText.of(raw, finished = true))

internal fun proposed(tool: String, json: String) = AiEvent.Proposed(tool, json)

internal val DONE = AiEvent.Done(complete = true)

/** The phone around the conversation. The AI answers with the next script of [answers], and [asked] has every request. */
internal class FakePhone(override var provider: Provider? = Provider.CHATGPT, override var dotAddress: String? = null) : TalkPhone {
    override val dotApp = "Dot app"
    override val clock = NOON
    val asked = mutableListOf<AiRequest>()
    val answers = ArrayDeque<Flow<AiEvent>>()
    val executed = mutableListOf<Turn.Run>()
    val opened = mutableListOf<String>()
    var results: (Command) -> ActionResult = { ActionResult.Done(Outcome.Screen) }
    var picture: ByteArray? = byteArrayOf(1, 2, 3)

    fun answers(vararg events: AiEvent) = apply { answers += flow { events.forEach { emit(it) } } }

    fun fails(reason: AiFailure) = answers(AiEvent.Failed(reason))

    override fun ask(request: AiRequest): Flow<AiEvent> {
        asked += request
        return answers.removeFirstOrNull() ?: error("nobody expected a request")
    }

    override suspend fun execute(turn: Turn.Run): ActionResult = results(turn.command).also { executed += turn }

    override fun text(lang: Lang, id: Int, vararg values: Any): String = AppLanguage.words(App, lang).getString(id, *values)

    override suspend fun screenshot(stage: Stage): ByteArray? = picture

    val lacks = mutableSetOf<CardoPermission>()

    override fun has(permission: CardoPermission) = permission !in lacks

    override fun allow(stage: Stage, permission: CardoPermission) { opened += "permission $permission" }

    override fun openAccount(stage: Stage) { opened += "account" }

    override fun openLink(stage: Stage, url: String) { opened += url }

    override fun save(stage: Stage, title: String, text: String) { opened += "save $title: $text" }
}

/** The panel. Whatever a button starts runs at once in [scope]. */
internal class FakeStage(private val scope: CoroutineScope, override val lang: Lang = Lang.EN, override var onlyAnswers: Boolean = false, override var aloud: Boolean = false) : Stage {
    val shown = mutableListOf<AnswerView>()
    val said = mutableListOf<String>()
    val ran = mutableListOf<Command>()
    val askedAgain = mutableListOf<String>()
    val left = mutableListOf<Intent>()
    var phase: PanelPhase? = null
    var celebrated = 0
    val view: AnswerView get() = shown.last()
    val offer: Offer? get() = view.offer

    override fun show(extra: PanelExtra) {
        if (shown.lastOrNull() !== extra) shown += extra as AnswerView
    }

    override fun phase(phase: PanelPhase) {
        this.phase = phase
    }

    override suspend fun say(sentence: String) {
        said += sentence
    }

    override suspend fun picture(): Bitmap? = null

    override fun succeeded() {
        celebrated++
    }

    override fun act(work: suspend () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { work() }
    }

    override fun run(command: Command) {
        ran += command
    }

    override fun ask(words: String) {
        askedAgain += words
    }

    override fun leaveFor(window: Intent) {
        left += window
    }
}

/** A library that keeps creations in memory. [refuse] says what is wrong with a file, and an empty list lets it in. */
internal class FakeLibrary(var refuse: (String) -> List<String> = { emptyList() }) : CreationLibrary {
    val versions = mutableMapOf<String, MutableList<String>>()
    private val titles = mutableMapOf<String, String>()
    val opened = mutableListOf<String>()
    override val creations = MutableStateFlow(emptyList<Creation>())
    override val guide = "THE GUIDE"

    private fun creation(id: String) = Creation(id, titles.getValue(id), versions.getValue(id).size, Instant.EPOCH, sample = false)

    override suspend fun save(id: String?, title: String, html: String): Saved {
        refuse(html).takeIf { it.isNotEmpty() }?.let { return Saved.Refused(it) }
        val at = id ?: "c${versions.size + 1}"
        titles[at] = title
        versions.getOrPut(at) { mutableListOf() } += html
        return Saved.Done(creation(at))
    }

    override suspend fun html(id: String): String? = versions[id]?.last()

    override suspend fun undo(id: String): Creation? {
        val all = versions.getValue(id)
        if (all.size < 2) return null
        all.removeAt(all.lastIndex)
        return creation(id)
    }

    override suspend fun delete(id: String) {
        versions -= id
    }

    override fun open(context: Context, id: String) {
        opened += id
    }
}

