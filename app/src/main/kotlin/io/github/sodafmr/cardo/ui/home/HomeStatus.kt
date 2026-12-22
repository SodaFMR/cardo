package io.github.sodafmr.cardo.ui.home

import io.github.sodafmr.cardo.settings.ListeningMode
import kotlinx.coroutines.flow.StateFlow

/** What the wake listener is doing right now. */
enum class WakeState { LISTENING, WAITING_FOR_CHARGER, WAITING_FOR_SCREEN_OR_CHARGER, LOW_BATTERY, IN_CALL, MICROPHONE_BUSY, STOPPED }

/** The wake listener as the screens see it: only what it is doing. The service that listens is outside the screens. */
interface WakeListening {
    val state: StateFlow<WakeState>
}

/** What Home says about listening. Every value is something that is really happening, never a wish. */
enum class HomeStatus {
    LISTENING,
    PAUSED_CHARGER,
    PAUSED_SCREEN,
    PAUSED_BATTERY,
    PAUSED_CALL,
    PAUSED_BUSY,

    /** The user switched listening off. */
    OFF,

    /** Listening is on but Cardo may not use the microphone. */
    NEEDS_MICROPHONE,

    /** Listening is on and allowed, but nothing is listening. */
    NOT_RUNNING,
    ;

    /** The switch on Home is on: the user wants Cardo to listen, whether or not it can right now. */
    val wanted: Boolean get() = this != OFF

    val listening: Boolean get() = this == LISTENING
}

/**
 * The status for the user's [mode], the microphone permission and what the listener reports. The user's own choice
 * comes first, then what blocks it, then what the listener says; a listener that is missing is not listening.
 */
fun homeStatus(mode: ListeningMode, micGranted: Boolean, wake: WakeState?): HomeStatus = when {
    mode == ListeningMode.OFF -> HomeStatus.OFF
    !micGranted -> HomeStatus.NEEDS_MICROPHONE
    else -> when (wake) {
        WakeState.LISTENING -> HomeStatus.LISTENING
        WakeState.WAITING_FOR_CHARGER -> HomeStatus.PAUSED_CHARGER
        WakeState.WAITING_FOR_SCREEN_OR_CHARGER -> HomeStatus.PAUSED_SCREEN
        WakeState.LOW_BATTERY -> HomeStatus.PAUSED_BATTERY
        WakeState.IN_CALL -> HomeStatus.PAUSED_CALL
        WakeState.MICROPHONE_BUSY -> HomeStatus.PAUSED_BUSY
        WakeState.STOPPED, null -> HomeStatus.NOT_RUNNING
    }
}
