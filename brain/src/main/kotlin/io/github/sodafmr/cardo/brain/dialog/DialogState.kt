package io.github.sodafmr.cardo.brain.dialog

import io.github.sodafmr.cardo.brain.nlu.Interpretation
import io.github.sodafmr.cardo.brain.nlu.SlotSpan
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.Outcome
import java.time.Instant

/**
 * What [CardoDialog] is waiting for between two calls. `retries` counts the unusable answers to the same question:
 * one is asked again, the second gets "not heard" with the Type button (still pending), a third gives up.
 */
internal sealed interface DialogState {
    /** Nothing pending: the next utterance is a fresh request. */
    data object Idle : DialogState

    /**
     * An answer was just given and the microphone stays open for a moment. [answered] is what "and tomorrow?" and
     * "another one" repeat; [undo] is what "undo that" runs, null when nothing was created.
     */
    data class FollowUp(val answered: Command, val undo: Turn.Run?) : DialogState

    /** A [Turn.Run] was returned; the next call should be [DialogManager.onResult]. */
    data class Running(val command: Command, val chosen: Choice?, val confirmed: Boolean) : DialogState

    /**
     * Asked for [slot] of [intent]. The answer is appended to [normalizedText] as one more [SlotSpan] and the command
     * is rebuilt from [slots] plus that span.
     */
    data class AwaitingSlot(
        val intent: String,
        val slot: String,
        val slots: List<SlotSpan>,
        val normalizedText: String,
        val retries: Int,
    ) : DialogState

    /**
     * Asked for one more value ([slot]) of a [command] that is already built. [chosen] is the pick to keep; when it is
     * null the answer itself is passed as the choice, so the executor can tell it was asked for.
     */
    data class AwaitingValue(val command: Command, val slot: String, val chosen: Choice?, val retries: Int) : DialogState

    /** The executor asked which of [options] for [command]; the pick re-runs [command] with `chosen`. */
    data class AwaitingChoice(val command: Command, val slot: String, val options: List<Choice>, val retries: Int) : DialogState

    /** [command] was read back; a yes runs it with [chosen] and `confirmed = true`. */
    data class AwaitingConfirmation(val command: Command, val chosen: Choice?, val preview: Outcome?, val retries: Int) : DialogState

    /**
     * A 0.50-0.85 interpretation: asked between [first] (the top intent) and [second]. When [second] is `out_of_scope`
     * it was a yes/no question about [first].
     */
    data class AwaitingIntent(val interpretation: Interpretation, val normalizedText: String, val first: String, val second: String) : DialogState

    /** Asked whether [command] may go online; a yes or a no re-runs it with that answer. */
    data class AwaitingConsent(val command: Command, val chosen: Choice?, val confirmed: Boolean, val retries: Int) : DialogState

    /** Offered to search the web for [query]. */
    data class OfferingWebSearch(val query: String) : DialogState

    /** Offered to ask the user's own AI about [query]. */
    data class OfferingToAsk(val query: String) : DialogState

    /** The user's own AI got the last words, and the next ones are for it too unless they are surely a command. */
    data object Talking : DialogState

    /** [command] failed for [reason]; offered "Did you mean [suggestion]?". */
    data class OfferingSuggestion(val command: Command, val reason: FailReason, val suggestion: String) : DialogState

    /** The phone must be unlocked first; [DialogManager.onUiAction] with `Unlock` before [until] re-runs exactly this. */
    data class AwaitingUnlock(val command: Command, val chosen: Choice?, val confirmed: Boolean, val until: Instant) : DialogState

    /** Cancelled, or a false wake: every input closes until the next [DialogManager.start]. */
    data object Ended : DialogState
}
