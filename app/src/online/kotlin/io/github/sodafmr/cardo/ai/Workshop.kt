package io.github.sodafmr.cardo.ai

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.creations.Creation
import io.github.sodafmr.cardo.creations.CreationLibrary
import io.github.sodafmr.cardo.creations.Saved
import io.github.sodafmr.cardo.net.ai.AiEvent
import io.github.sodafmr.cardo.net.ai.AiFailure
import io.github.sodafmr.cardo.net.ai.AiRequest
import io.github.sodafmr.cardo.net.ai.AiTool
import io.github.sodafmr.cardo.net.ai.AiTurn
import io.github.sodafmr.cardo.net.ai.Budget
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONException
import org.json.JSONObject

internal sealed interface WorkState {
    /** The AI has written [characters] until now; 0 while it thinks. */
    data class Writing(val characters: Int) : WorkState

    /** Cardo found something that cannot stay, and the AI writes it again for the [time]th time. */
    data class Repairing(val time: Int, val characters: Int) : WorkState

    data class Ready(val creation: Creation) : WorkState

    /** Without a [reason], what the AI wrote did not pass Cardo's check in the end. */
    data class Failed(val reason: AiFailure?) : WorkState

    data object Stopped : WorkState
}

/** A creation being written or changed. [creation] is null for a new one. */
internal class Work(val title: String, val creation: String?, val lang: Lang) {
    private val now = MutableStateFlow<WorkState>(WorkState.Writing(0))
    val state: StateFlow<WorkState> = now.asStateFlow()
    val running: Boolean get() = state.value.let { it is WorkState.Writing || it is WorkState.Repairing }

    /** Whether the panel shows it. The one that does tells the user how it ended, with [onEnd]. */
    @Volatile
    var shown: () -> Boolean = { false }

    @Volatile
    var onEnd: (Work) -> Unit = {}

    @Volatile
    private var told = false

    fun become(next: WorkState) {
        if (!running) return
        val ends = next !is WorkState.Writing && next !is WorkState.Repairing
        if (ends) told = shown()
        now.value = next
        if (told) onEnd(this)
    }

    /** True once, when it has ended and nothing on the screen says so. */
    fun needsNotice(): Boolean = (!running && !told).also { if (it) told = true }
}

/**
 * Has creations written by the user's AI, one at a time. The work belongs to the app and not to the panel, so it goes on
 * when the panel closes; [WorkService] keeps the app alive meanwhile and tells the user how it ended.
 */
internal class Workshop(
    private val context: Context,
    private val scope: CoroutineScope,
    private val library: CreationLibrary,
    private val clock: Clock,
    private val ask: (AiRequest) -> Flow<AiEvent>,
    private val started: (Work) -> Unit,
) {
    private val latest = MutableStateFlow<Work?>(null)
    private var job: Job? = null
    private var last: Pair<Creation, Instant>? = null

    val work: StateFlow<Work?> = latest.asStateFlow()
    val busy: Boolean get() = work.value?.running == true

    /** The creation that "make the buttons bigger" is about: the last one made or changed, while that is recent. */
    val current: Creation? get() = last?.takeIf { (_, at) -> Duration.between(at, clock.instant()) < RECENT }?.first

    /** Null when something else is being built. */
    fun build(title: String, what: String, lang: Lang): Work? =
        start(Work(title, null, lang)) { "Build this app, called “$title”:\n$what" }

    fun change(what: String, lang: Lang): Work? {
        val creation = current ?: return null
        return start(Work(creation.title, creation.id, lang)) {
            val html = library.html(creation.id) ?: return@start null
            "This is the app “${creation.title}” as it is now:\n\n$html\n\nChange this and keep everything else, also what the user has saved in it:\n$what"
        }
    }

    fun stop() {
        work.value?.become(WorkState.Stopped)
        job?.cancel()
    }

    /** The creation as it was before the last change; null when there is nothing before. */
    suspend fun undo(): Creation? = current?.let { library.undo(it.id) }?.also { last = it to clock.instant() }

    fun open(stage: Stage, id: String) = library.open(
        object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) = stage.leaveFor(intent)
        },
        id,
    )

    @Synchronized
    private fun start(work: Work, first: suspend () -> String?): Work? {
        if (busy) return null
        latest.value = work
        started(work)
        job = scope.launch {
            try {
                work.become(first()?.let { write(work, it) } ?: WorkState.Failed(null))
            } catch (e: CancellationException) {
                work.become(WorkState.Stopped)
                throw e
            }
        }
        return work
    }

    private suspend fun write(work: Work, first: String): WorkState {
        val turns = mutableListOf(AiTurn(fromUser = true, first))
        for (time in 0..REPAIRS) {
            var file: AiEvent.Proposed? = null
            var end: AiEvent? = null
            work.become(if (time == 0) WorkState.Writing(0) else WorkState.Repairing(time, 0))
            ask(AiRequest(Instructions.build(work.lang, library.guide), turns.toList(), listOf(SAVE), budget = Budget.WRITE)).collect { event ->
                when (event) {
                    is AiEvent.Writing -> work.become(if (time == 0) WorkState.Writing(event.characters) else WorkState.Repairing(time, event.characters))
                    is AiEvent.Proposed -> if (event.tool == SAVE.name && file == null) file = event
                    is AiEvent.Done, is AiEvent.Failed -> end = event
                    else -> Unit
                }
            }
            (end as? AiEvent.Failed)?.let { return WorkState.Failed(it.reason) }
            val html = file?.let(::html)
            val problems = if (html == null) {
                listOf("There was no complete file. Call save_app with the title and the whole HTML file.")
            } else {
                when (val saved = library.save(work.creation, work.title, html)) {
                    is Saved.Done -> {
                        last = saved.creation to clock.instant()
                        return WorkState.Ready(saved.creation)
                    }
                    is Saved.Refused -> saved.problems
                }
            }
            turns += AiTurn(fromUser = false, html ?: "(nothing)")
            turns += AiTurn(fromUser = true, "Cardo did not accept the file:\n" + problems.take(MOST_PROBLEMS).joinToString("\n") { "- $it" } + "\nCorrect it and call save_app again with the whole file.")
        }
        return WorkState.Failed(null)
    }

    private fun html(event: AiEvent.Proposed): String? = try {
        (JSONObject(event.arguments).opt("html") as? String)?.takeIf { it.isNotBlank() }
    } catch (_: JSONException) {
        null
    }

    companion object {
        /** How often the AI may correct what Cardo refused. */
        const val REPAIRS = 3
        private const val MOST_PROBLEMS = 20
        private val RECENT: Duration = Duration.ofMinutes(30)
        private val SAVE = AiTool(
            "save_app", "Hands in the finished app.",
            """{"type":"object","properties":{"title":{"type":"string"},"html":{"type":"string","description":"The whole HTML file, from <!DOCTYPE html> to </html>."}},"required":["title","html"],"additionalProperties":false}""",
        )
    }
}
