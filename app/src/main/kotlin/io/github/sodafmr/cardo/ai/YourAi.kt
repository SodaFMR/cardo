package io.github.sodafmr.cardo.ai

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.ui.panel.PanelPhase
import kotlinx.coroutines.flow.StateFlow

/**
 * The user's own AI, as the rest of Cardo sees it. It gets what Cardo cannot do, once the user has connected an account
 * and chosen that mode. Cardo Offline has none.
 */
interface YourAi {
    /** An account is connected, whether or not its mode is the chosen one. */
    val connected: StateFlow<Boolean>

    /** Where the words go while it is connected. */
    val hosts: Set<String>

    /** The apps whose notifications are answers for the user. Cardo reads them aloud when asked, if it may see notifications. */
    val follows: Set<String>

    /**
     * Whether [words] are for the AI even if they sound like a command of the phone, as "build me a timer for my workouts"
     * or "set an alarm for seven and remind me to call mum". With [onlyAnswers] there is nothing to press on its card.
     */
    fun claims(words: String, lang: Lang, onlyAnswers: Boolean): Boolean

    /** Answers [words] on the [stage] and returns when everything is said. Cancelling it ends the request too. */
    suspend fun answer(words: String, stage: Stage)

    /** The panel folded away. The conversation is over, and nothing of it is kept. */
    fun end()

    /** Connecting an account, its limits, and disconnecting it. */
    @Composable
    fun AccountScreen(onBack: () -> Unit)
}

/** The panel and the voice of Cardo, lent to the user's own AI while it answers. */
interface Stage {
    val lang: Lang

    /** The phone is locked, its screen is off or its owner drives: there is an answer, and nothing to press. */
    val onlyAnswers: Boolean

    /** The answer is said too. A question that was typed is answered on the screen, unless the user always wants the voice. */
    val aloud: Boolean

    /** Puts [extra] where the answers of Cardo are. */
    fun show(extra: PanelExtra)

    fun phase(phase: PanelPhase)

    /** Says [sentence] and returns when it has been said. */
    suspend fun say(sentence: String)

    /** A picture of what is under the panel, taken now; null when Android or the app on the screen does not allow it. */
    suspend fun picture(): Bitmap?

    /** Something was done, and the bloom celebrates it. */
    fun succeeded()

    // What the user presses on an extra. Each of these ends whatever is going on, like any other tap on the panel.

    /** Does [work], and listens again. */
    fun act(work: suspend () -> Unit)

    /** Runs [command] like a spoken one, with the questions, the confirmation and the rules of a locked phone that it has. */
    fun run(command: Command)

    /** Sends [words] to the AI as if the user had said them. */
    fun ask(words: String)

    /** Opens [window], and the panel folds away. */
    fun leaveFor(window: Intent)
}

/** Something that draws itself in the sheet, in the place of an answer of Cardo. */
@Stable
interface PanelExtra {
    /** The language of its words, whatever the phone's own language is. */
    val lang: Lang

    /** It has something to press, so it stays when nobody says anything, and the next words do not take it away until they are answered. */
    val waits: Boolean

    @Composable
    fun Content(modifier: Modifier)
}
