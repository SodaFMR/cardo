package io.github.sodafmr.cardo.ui.home

import io.github.sodafmr.cardo.settings.ListeningMode
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeStatusTest {
    @Test
    fun offWinsOverEverythingElse() {
        for (wake in WakeState.entries + null) for (mic in listOf(true, false)) assertEquals(HomeStatus.OFF, homeStatus(ListeningMode.OFF, mic, wake))
    }

    @Test
    fun withoutTheMicrophoneItAsksForIt() {
        for (mode in ListeningMode.entries - ListeningMode.OFF) for (wake in WakeState.entries + null) {
            assertEquals(HomeStatus.NEEDS_MICROPHONE, homeStatus(mode, micGranted = false, wake))
        }
    }

    @Test
    fun otherwiseItSaysWhatTheListenerIsDoing() {
        val expected = mapOf(
            WakeState.LISTENING to HomeStatus.LISTENING,
            WakeState.WAITING_FOR_CHARGER to HomeStatus.PAUSED_CHARGER,
            WakeState.WAITING_FOR_SCREEN_OR_CHARGER to HomeStatus.PAUSED_SCREEN,
            WakeState.LOW_BATTERY to HomeStatus.PAUSED_BATTERY,
            WakeState.IN_CALL to HomeStatus.PAUSED_CALL,
            WakeState.MICROPHONE_BUSY to HomeStatus.PAUSED_BUSY,
            WakeState.STOPPED to HomeStatus.NOT_RUNNING,
            null to HomeStatus.NOT_RUNNING,
        )
        assertEquals(WakeState.entries.toSet() + null, expected.keys)
        for ((wake, status) in expected) assertEquals(status, homeStatus(ListeningMode.ALWAYS, micGranted = true, wake))
    }

    @Test
    fun onlyListeningCountsAsListeningAndOnlyOffAsUnwanted() {
        assertEquals(listOf(HomeStatus.LISTENING), HomeStatus.entries.filter { it.listening })
        assertEquals(listOf(HomeStatus.OFF), HomeStatus.entries.filter { !it.wanted })
    }
}
