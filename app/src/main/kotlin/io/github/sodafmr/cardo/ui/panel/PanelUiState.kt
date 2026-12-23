package io.github.sodafmr.cardo.ui.panel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import io.github.sodafmr.cardo.ai.PanelExtra
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.Response
import io.github.sodafmr.cardo.ui.flower.FlowerState
import kotlinx.coroutines.delay

/** Where the assistant is in one exchange, as the panel shows it. */
enum class PanelPhase { Hidden, Listening, Thinking, Speaking, Result, Error }

/**
 * The flower state each phase rests in.
 *
 * - [PanelPhase.Hidden] maps to [FlowerState.Dismiss], not [FlowerState.Hidden]: the bud sinks back into the bezel
 *   instead of vanishing (Hidden snaps; Dismiss is the animated way out, and is a no-op on a flower already gone).
 * - [PanelPhase.Result] maps to [FlowerState.Appear], the open bloom at its resting glow; from Hidden it also rises.
 *   The celebratory [FlowerState.Success] is not a phase: it plays once per [PanelUiState.successPulse] increment.
 */
fun PanelPhase.toFlower(): FlowerState = when (this) {
    PanelPhase.Hidden -> FlowerState.Dismiss
    PanelPhase.Listening -> FlowerState.Listening
    PanelPhase.Thinking -> FlowerState.Thinking
    PanelPhase.Speaking -> FlowerState.Speaking
    PanelPhase.Result -> FlowerState.Appear
    PanelPhase.Error -> FlowerState.Error
}

/**
 * Everything the panel draws. The voice session owns it; the panel holds no state of its own beyond animation and the
 * text being typed.
 *
 * @param transcript what the user said so far (partial results welcome: new words are revealed as they arrive).
 * @param response Cardo's reply, card and buttons. Its [Response.lang] picks the language of the card and button labels.
 * @param typing opens the type bar (the keyboard button and [io.github.sodafmr.cardo.brain.schema.UiAction.Type] also
 *   open it locally).
 * @param blurBehind the window has real cross-window blur behind it, so the sheet is a lighter tint.
 * @param successPulse increment it when an action succeeded (timer set, message sent): each increment plays the
 *   flower's Success bloom once, and the flower then settles back to [phase]'s state. Pulses are counted from the value
 *   the panel first sees, so a count carried over from an earlier exchange does not replay.
 * @param canUndo what was just done can be taken back ("undo that" would work): the sheet offers it as a button.
 * @param lang the language of Cardo, for all but a [response] that has its own; null is the phone's.
 * @param extra what the user's own AI answers. It is shown while there is no [response].
 * @param haptics the user has haptics on: a click when Cardo starts to listen, and one when the answer is there.
 */
data class PanelUiState(
    val phase: PanelPhase,
    val transcript: String = "",
    val response: Response? = null,
    val typing: Boolean = false,
    val blurBehind: Boolean = false,
    val successPulse: Int = 0,
    val canUndo: Boolean = false,
    val haptics: Boolean = true,
    val extra: PanelExtra? = null,
    val lang: Lang? = null,
) {
    /** A tap on the bloom stops what Cardo or the user's own AI says or writes, and Cardo listens. */
    val canInterrupt get() = phase in setOf(PanelPhase.Speaking, PanelPhase.Result, PanelPhase.Error) || (phase == PanelPhase.Thinking && extra != null)
}

/** Test tags for the parts of the panel that tests find by structure rather than by text. */
object PanelTags {
    const val OUTSIDE = "panel_outside"
    const val CONTENT = "panel_content"
    const val FLOWER = "panel_flower"
    const val TYPE_BAR = "panel_type_bar"
    const val TYPE_FIELD = "panel_type_field"
    const val UNDO = "panel_undo"
}

/** How long a Success pulse holds before the flower settles: brightening (720 ms) and the seed flight (120 + 900 ms). */
internal const val SUCCESS_HOLD_MS = 1_100L

/**
 * The flower state to show: [phase]'s own state, [FlowerState.Success] for [SUCCESS_HOLD_MS] after each new
 * [successPulse], or [FlowerState.Dismiss] while the type bar is open (the flower yields its place to the keyboard).
 *
 * The flower only re-runs an animation when its state changes, so a pulse arriving while the previous Success is still
 * playing first returns the base state for one frame, then Success again.
 */
@Composable
internal fun rememberPanelFlowerState(phase: PanelPhase, successPulse: Int, typing: Boolean): FlowerState {
    val base = if (typing && phase != PanelPhase.Hidden) FlowerState.Dismiss else phase.toFlower()
    var settledPulse by remember { mutableIntStateOf(successPulse) }
    val pulse = remember { PulseState() }
    LaunchedEffect(successPulse) {
        if (successPulse == settledPulse) return@LaunchedEffect
        if (pulse.playing) {
            pulse.gap = true
            withFrameNanos { }
            pulse.gap = false
        }
        pulse.playing = true
        delay(SUCCESS_HOLD_MS)
        settledPulse = successPulse
        pulse.playing = false
    }
    val celebrating = successPulse != settledPulse && !pulse.gap
    val canCelebrate = base != FlowerState.Dismiss && base != FlowerState.Error
    return if (celebrating && canCelebrate) FlowerState.Success else base
}

private class PulseState {
    /** A Success is on screen (set before its hold, cleared after; a cancelled hold leaves it set on purpose). */
    var playing = false
    var gap by mutableStateOf(false)
}
