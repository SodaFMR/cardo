package io.github.sodafmr.cardo.assistant

import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.ui.home.WakeState
import org.junit.Assert.assertEquals
import org.junit.Test

class WakeStateTest {
    private val idle = PhoneNow(microphone = true, charging = false, battery = 80, screenOn = false, inCall = false)

    private fun check(expected: WakeState, mode: ListeningMode, phone: PhoneNow, pause: Boolean = true) =
        assertEquals("$mode $phone", expected, wakeState(CardoPrefs(listeningMode = mode, lowBatteryPause = pause), phone))

    @Test
    fun theSettingDecidesWhenThePhoneIsIdle() {
        check(WakeState.LISTENING, ListeningMode.ALWAYS, idle)
        check(WakeState.WAITING_FOR_SCREEN_OR_CHARGER, ListeningMode.SCREEN_ON_OR_CHARGING, idle)
        check(WakeState.LISTENING, ListeningMode.SCREEN_ON_OR_CHARGING, idle.copy(screenOn = true))
        check(WakeState.WAITING_FOR_CHARGER, ListeningMode.CHARGING_ONLY, idle.copy(screenOn = true))
        check(WakeState.STOPPED, ListeningMode.OFF, idle.copy(charging = true, screenOn = true))
        for (mode in ListeningMode.entries - ListeningMode.OFF) check(WakeState.LISTENING, mode, idle.copy(charging = true))
    }

    @Test
    fun aCallOrNoPermissionStopsItInEveryMode() {
        for (mode in ListeningMode.entries - ListeningMode.OFF) {
            check(WakeState.IN_CALL, mode, idle.copy(charging = true, inCall = true))
            check(WakeState.STOPPED, mode, idle.copy(charging = true, microphone = false))
        }
    }

    @Test
    fun aLowBatteryStopsItUnlessItChargesOrTheUserSaysNo() {
        val low = idle.copy(battery = LOW_BATTERY_PERCENT - 1)
        check(WakeState.LOW_BATTERY, ListeningMode.ALWAYS, low)
        check(WakeState.LISTENING, ListeningMode.ALWAYS, idle.copy(battery = LOW_BATTERY_PERCENT))
        check(WakeState.LISTENING, ListeningMode.ALWAYS, low.copy(charging = true))
        check(WakeState.LISTENING, ListeningMode.ALWAYS, low, pause = false)
    }

    @Test
    fun theBlurNeedsAnOpenPanelAndThePhonesLeave() {
        assertEquals(110, blurRadius(open = true, allowed = true, full = 110))
        assertEquals(0, blurRadius(open = true, allowed = false, full = 110))
        assertEquals(0, blurRadius(open = false, allowed = true, full = 110))
    }
}
