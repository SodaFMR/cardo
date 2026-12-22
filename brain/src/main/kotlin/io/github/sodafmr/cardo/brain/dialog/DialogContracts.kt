package io.github.sodafmr.cardo.brain.dialog

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.Response
import io.github.sodafmr.cardo.brain.schema.Ringing
import io.github.sodafmr.cardo.brain.schema.UiAction
import java.time.Duration

/**
 * [lang] is the language chosen in settings; it fixes understanding and replies for the whole session. [ringing] is
 * what was ringing when the session opened, so that a bare "stop" or "answer" is about that. [bareWakeWord] is the
 * setting that also accepts "Cardo" on its own as the wake phrase.
 *
 * [external] is null unless the user has connected an AI of their own, which then gets what Cardo cannot do. It says
 * whether some words are for it whatever command they sound like ("build me a timer for my workouts").
 */
data class SessionInfo(
    val wokenByVoice: Boolean,
    val locked: Boolean,
    val lang: Lang,
    val ringing: Ringing? = null,
    val bareWakeWord: Boolean = false,
    val external: ((words: String) -> Boolean)? = null,
)

sealed interface Turn {
    /**
     * The caller executes [command], then calls [DialogManager.onResult]. [consent] is the user's answer when
     * [CardoPermission.ONLINE] was just asked: the caller stores it first, so with true the command goes online and
     * with false it hands off. Null = it was not asked.
     */
    data class Run(val command: Command, val chosen: Choice? = null, val confirmed: Boolean = false, val consent: Boolean? = null) : Turn

    /**
     * [listen] = keep the microphone open for the next words, without a wake word. With [followUp] nothing was asked:
     * the window is short ([FOLLOW_UP_WINDOW]), has no prompt, and silence (an empty utterance) closes the session.
     * [canUndo] = something was just created, and [DialogManager.onUndo] deletes it.
     */
    data class Reply(val response: Response, val listen: Boolean, val followUp: Boolean = false, val canUndo: Boolean = false) : Turn

    /** [words] go to the user's own AI, as they were said. Whatever comes next is the next [DialogManager.onUtterance]. */
    data class Ask(val words: String) : Turn

    data object Close : Turn
}

/** How long to listen after an answer for a request in a row. */
val FOLLOW_UP_WINDOW: Duration = Duration.ofSeconds(5)

interface DialogManager {
    /** Whether the phone is locked. [start] sets it, and it can change in the middle of a session. */
    var locked: Boolean

    fun start(session: SessionInfo)

    fun onUtterance(text: String): Turn

    fun onUiAction(action: UiAction): Turn

    /** The undo button of an answer with [Turn.Reply.canUndo]. */
    fun onUndo(): Turn

    fun onResult(result: ActionResult): Turn

    /** The user pressed something that is this [command]. It runs like a spoken one, in place of whatever was pending. */
    fun onChosen(command: Command): Turn
}
