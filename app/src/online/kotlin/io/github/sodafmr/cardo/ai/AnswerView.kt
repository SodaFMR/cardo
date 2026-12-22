package io.github.sodafmr.cardo.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.net.ai.AiFailure
import io.github.sodafmr.cardo.net.ai.Provider

/** How far an answer is. */
internal enum class Progress {
    /** Sent, and nothing has come back. */
    WAITING,

    /** The same, for so long that Cardo says so. */
    SLOW,

    /** The AI looks something up. */
    SEARCHING, WRITING, DONE,

    /** It broke off or was stopped, and what came until then stays. */
    INCOMPLETE,
}

/** One step of the list card. */
@Stable
internal class StepRow(val command: Command) {
    /** The user can leave one out before accepting. */
    var wanted by mutableStateOf(true)
    var state by mutableStateOf(StepState.PROPOSED)
}

internal enum class StepState { PROPOSED, DOING, DONE, FAILED, UNDONE }

/** What waits for a tap under an answer. */
@Stable
internal sealed interface Offer {
    /** Several things for the phone, on one card. */
    class Plan(val rows: List<StepRow>) : Offer {
        /** The user has accepted it, and it only tells how it went. */
        var finished by mutableStateOf(false)

        /** What a step lacked. */
        var permission by mutableStateOf<CardoPermission?>(null)
        var canUndo by mutableStateOf(false)
    }

    /** A message, an email or the way to a place. */
    class Alone(val command: Command) : Offer

    class Build(val title: String, val what: String) : Offer

    class Change(val title: String, val what: String) : Offer

    class Document(val title: String, val text: String) : Offer {
        var saved by mutableStateOf(false)
    }

    /** The screen as it was when the user asked. Nothing of it has left. */
    class Screen(val picture: ByteArray, val words: String) : Offer
}

/** What the user can press. [Talk] does it. */
internal interface AnswerButtons {
    fun accept(view: AnswerView)

    fun refuse(view: AnswerView)

    fun undo(view: AnswerView)

    fun allow(permission: CardoPermission)

    /** The way out when the AI gives no answer. */
    fun searchTheWeb(view: AnswerView)

    fun again(view: AnswerView)

    fun openAccount()

    /** The provider's own page about use and limits. */
    fun openUsage(provider: Provider)

    fun openLink(url: String)

    fun stopWork()
}

/** Everything the sheet shows of one answer. It changes while the answer arrives. */
@Stable
internal class AnswerView(override val lang: Lang, val provider: Provider?, val words: String, val buttons: AnswerButtons) : PanelExtra {
    /** Who got the question. Null while nothing has left the phone. */
    var sentTo by mutableStateOf<Provider?>(null)

    /** A sentence of Cardo's own, for what has nothing to do with the provider. */
    var note by mutableStateOf<String?>(null)
    var text by mutableStateOf("")
    var progress by mutableStateOf(Progress.WAITING)
    var trouble by mutableStateOf<AiFailure?>(null)
    var offer by mutableStateOf<Offer?>(null)

    /** The conversation before this one was long enough and is no longer sent. */
    var startsAnew by mutableStateOf(false)
    val sources = mutableStateListOf<Source>()

    /** The creation that is being written for this answer. */
    var work by mutableStateOf<Work?>(null)

    /** Cardo may not show notifications, so it could not tell when [work] ends with the panel closed. */
    var mute by mutableStateOf(false)

    class Source(val title: String, val url: String)

    override val waits: Boolean
        get() = work?.running == true || when (val offer = offer) {
            null -> false
            is Offer.Plan -> !offer.finished
            is Offer.Document -> !offer.saved
            else -> true
        }

    @Composable
    override fun Content(modifier: Modifier) = AnswerSheet(this, modifier)
}
