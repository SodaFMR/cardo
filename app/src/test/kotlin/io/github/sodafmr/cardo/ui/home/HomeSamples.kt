package io.github.sodafmr.cardo.ui.home

import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState

internal const val HOME_PHONE = "w411dp-h891dp-xhdpi"
internal const val HOME_ES = "es-rES-$HOME_PHONE"

/** Listening (Always), Cardo is the assistant, three reminders to come. */
internal val ListeningHome = HomeUiState(
    listening = true,
    listeningMode = ListeningMode.ALWAYS,
    pausedReason = null,
    isDefaultAssistant = true,
    upcomingReminders = 3,
)

/** The listening bloom mid-sway, crown lifted by a little sound. */
internal val HomeFlowerFrame = FlowerFrame(FlowerState.Listening, progress = 0.35f, level = 0.3f)
