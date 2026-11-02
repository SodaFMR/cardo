package io.github.sodafmr.cardo.ui.theme

import android.view.HapticFeedbackConstants
import android.view.View

/** The three haptic cues Cardo uses, via the platform vocabulary so they follow the user's system haptic setting. */
class Haptics(private val view: View) {
    /** Light tick: panel appears, a choice is highlighted. */
    fun tick() {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** Positive confirmation: an action succeeded. */
    fun confirm() {
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }

    /** Negative confirmation: something failed or was refused. */
    fun reject() {
        view.performHapticFeedback(HapticFeedbackConstants.REJECT)
    }
}
