package io.github.sodafmr.cardo.actions.device

import android.app.NotificationManager
import android.content.Intent
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.clock.ClockCore
import io.github.sodafmr.cardo.actions.clock.Entry
import io.github.sodafmr.cardo.actions.clock.Kind
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.open
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.Brightness
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.DeviceSetting
import io.github.sodafmr.cardo.brain.schema.DoNotDisturb
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.Flashlight
import io.github.sodafmr.cardo.brain.schema.LevelAction
import io.github.sodafmr.cardo.brain.schema.OpenPanel
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.Ringer
import io.github.sodafmr.cardo.brain.schema.RingerMode
import io.github.sodafmr.cardo.brain.schema.SettingPanel
import io.github.sodafmr.cardo.brain.schema.Toggle
import io.github.sodafmr.cardo.brain.schema.Volume
import io.github.sodafmr.cardo.brain.schema.VolumeAction
import io.github.sodafmr.cardo.brain.schema.VolumeStream
import java.time.Duration
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** The phone's own controls. Android accepts some changes and does nothing, so each one is looked at afterwards. */
internal class Device(private val env: ActionEnv, private val core: ClockCore) {
    private val audio get() = env.context.getSystemService(AudioManager::class.java)
    private val notifications get() = env.context.getSystemService(NotificationManager::class.java)
    private val resolver get() = env.context.contentResolver

    private fun Toggle.from(current: Boolean) = when (this) {
        Toggle.ON -> true
        Toggle.OFF -> false
        Toggle.TOGGLE -> !current
    }

    // ---- flashlight ------------------------------------------------------------------------------------------------

    suspend fun flashlight(command: Flashlight): ActionResult {
        val cameras = env.context.getSystemService(CameraManager::class.java)
        return try {
            val withFlash = cameras.cameraIdList.filter { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            val camera = withFlash.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK } ?: withFlash.firstOrNull() ?: fail(FailReason.NOT_SUPPORTED)
            val on = if (command.state == Toggle.TOGGLE) !isLit(cameras, camera) else command.state == Toggle.ON
            cameras.setTorchMode(camera, on)
            Done(Outcome.DeviceChanged(DeviceSetting.FLASHLIGHT, on = on))
        } catch (_: CameraAccessException) {
            ActionResult.Failed(FailReason.ERROR) // Another app is using the camera.
        }
    }

    /** Android tells a new listener the current state straight away. */
    private suspend fun isLit(cameras: CameraManager, camera: String): Boolean {
        val lit = CompletableDeferred<Boolean>()
        val listener = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == camera) lit.complete(enabled)
            }
        }
        cameras.registerTorchCallback(listener, Handler(Looper.getMainLooper()))
        try {
            return withTimeoutOrNull(ANSWER_MILLIS) { lit.await() } ?: false
        } finally {
            cameras.unregisterTorchCallback(listener)
        }
    }

    // ---- sound -----------------------------------------------------------------------------------------------------

    fun volume(command: Volume): ActionResult {
        if (audio.isVolumeFixed) fail(FailReason.NOT_SUPPORTED)
        val stream = when (command.stream) {
            VolumeStream.MEDIA -> AudioManager.STREAM_MUSIC
            VolumeStream.RING -> AudioManager.STREAM_RING
            VolumeStream.ALARM -> AudioManager.STREAM_ALARM
            VolumeStream.CALL -> AudioManager.STREAM_VOICE_CALL
        }
        val most = audio.getStreamMaxVolume(stream)
        val least = audio.getStreamMinVolume(stream)
        val now = audio.getStreamVolume(stream)
        // One press of the button is too little to notice for somebody who took the trouble to ask.
        val step = (most / 10f).roundToInt().coerceAtLeast(1)
        fun percent(level: Int) = (level * 100f / most).roundToInt()
        fun set(level: Int, said: Int? = null): ActionResult {
            val wanted = level.coerceIn(least, most)
            changingSound { audio.setStreamVolume(stream, wanted, 0) }
            if (audio.getStreamVolume(stream) != wanted) fail(FailReason.ERROR)
            return Done(Outcome.DeviceChanged(DeviceSetting.VOLUME, percent = said?.takeIf { wanted == level } ?: percent(wanted)))
        }
        return when (command.action) {
            VolumeAction.UP -> set((now + step).coerceAtMost(most))
            VolumeAction.DOWN -> set((now - step).coerceAtLeast(least))
            VolumeAction.MAX -> set(most)
            VolumeAction.SET -> {
                val percent = command.percent ?: stop(ActionResult.NeedsSlot("level"))
                if (percent !in 0..100) fail(FailReason.INVALID_VALUE, "$percent%")
                set((percent / 100f * most).roundToInt(), percent)
            }
            // Some streams, such as the alarm one, cannot be silenced: they go as low as they can.
            VolumeAction.MUTE -> if (least > 0) set(least) else muted(stream, true)
            VolumeAction.UNMUTE -> if (audio.isStreamMute(stream)) muted(stream, false) else set(maxOf(now, step))
        }
    }

    private fun muted(stream: Int, mute: Boolean): ActionResult {
        changingSound { audio.adjustStreamVolume(stream, if (mute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0) }
        if (mute != (audio.isStreamMute(stream) || audio.getStreamVolume(stream) == 0)) fail(FailReason.ERROR)
        return Done(Outcome.DeviceChanged(DeviceSetting.VOLUME, on = !mute))
    }

    fun ringer(command: Ringer): ActionResult {
        val mode = when (command.mode) {
            RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
            RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            RingerMode.NORMAL -> AudioManager.RINGER_MODE_NORMAL
        }
        changingSound { audio.ringerMode = mode }
        if (audio.ringerMode != mode) fail(FailReason.NOT_SUPPORTED)
        return Done(Outcome.DeviceChanged(DeviceSetting.RINGER, ringer = command.mode))
    }

    /** Going into or out of silence is part of Do Not Disturb, and Android refuses it without that access. */
    private fun changingSound(change: () -> Unit) {
        try {
            change()
        } catch (e: SecurityException) {
            env.require(CardoPermission.DND_ACCESS)
            throw e
        }
    }

    // ---- do not disturb --------------------------------------------------------------------------------------------

    private val quiet get() = notifications.currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }

    suspend fun doNotDisturb(command: DoNotDisturb): ActionResult {
        val on = command.state.from(quiet)
        val length = command.duration.takeIf { on }
        if (length != null && (length < Duration.ofMinutes(1) || length > LONGEST_QUIET)) fail(FailReason.INVALID_VALUE)
        val allowed = env.permissions.has(CardoPermission.DND_ACCESS)
        if (allowed) notifications.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        val byAccess = allowed && becomes(on) { quiet }
        if (!byAccess) {
            // Since Android 15 an app can only end what it started itself. The phone's own settings, asked by voice, can do the rest.
            val ask = Intent(Settings.ACTION_VOICE_CONTROL_DO_NOT_DISTURB_MODE).putExtra(Settings.EXTRA_DO_NOT_DISTURB_MODE_ENABLED, on)
            length?.let { ask.putExtra(Settings.EXTRA_DO_NOT_DISTURB_MODE_MINUTES, it.toMinutes().toInt()) }
            if (!env.launcher.startVoice(ask) || !becomes(on) { quiet }) {
                env.require(CardoPermission.DND_ACCESS)
                return Done(Outcome.HandedOff(env.open(Intent(DND_SCREEN)) ?: fail(FailReason.ERROR), null))
            }
        }
        core.of(Kind.DND_END).forEach { core.remove(it.id) }
        if (length != null && byAccess) core.add(Entry(0, Kind.DND_END, moment = core.now() + length.toMillis()))
        return Done(Outcome.DeviceChanged(DeviceSetting.DND, on = on))
    }

    // ---- brightness ------------------------------------------------------------------------------------------------

    fun brightness(command: Brightness): ActionResult {
        env.require(CardoPermission.WRITE_SETTINGS)
        val now = BrightnessScale.percent(Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, BrightnessScale.MAX / 2))
        val percent = when (command.action) {
            LevelAction.UP -> (now + BRIGHTNESS_STEP).coerceAtMost(100)
            LevelAction.DOWN -> (now - BRIGHTNESS_STEP).coerceAtLeast(0)
            LevelAction.MAX -> 100
            LevelAction.MIN -> 0
            LevelAction.SET -> command.percent ?: stop(ActionResult.NeedsSlot("level"))
        }
        if (percent !in 0..100) fail(FailReason.INVALID_VALUE, "$percent%")
        // Automatic brightness stays as it is: Android takes this as the user's preference for the light there is now.
        if (!Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, BrightnessScale.stored(percent))) fail(FailReason.ERROR)
        return Done(Outcome.DeviceChanged(DeviceSetting.BRIGHTNESS, percent = percent))
    }

    // ---- what only the user can switch -----------------------------------------------------------------------------

    suspend fun panel(command: OpenPanel): ActionResult {
        val switched = command.desired?.let { byVoice(command.setting, it) }
        if (switched != null) return Done(Outcome.PanelOpened(command.setting, switched))
        SCREENS.getValue(command.setting).firstNotNullOfOrNull { env.open(Intent(it)) } ?: fail(FailReason.NOT_SUPPORTED)
        return Done(Outcome.PanelOpened(command.setting))
    }

    /** Two settings can be changed from a voice conversation. The new state, or null when this phone does not let it. */
    private suspend fun byVoice(setting: SettingPanel, desired: Toggle): Boolean? {
        val state: () -> Boolean = when (setting) {
            SettingPanel.AIRPLANE -> ({ Settings.Global.getInt(resolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0 })
            SettingPanel.BATTERY_SAVER -> ({ env.context.getSystemService(PowerManager::class.java).isPowerSaveMode })
            else -> return null
        }
        val on = desired.from(state())
        if (state() == on) return on
        val ask = if (setting == SettingPanel.AIRPLANE) {
            Intent(Settings.ACTION_VOICE_CONTROL_AIRPLANE_MODE).putExtra(Settings.EXTRA_AIRPLANE_MODE_ENABLED, on)
        } else {
            Intent(Settings.ACTION_VOICE_CONTROL_BATTERY_SAVER_MODE).putExtra(Settings.EXTRA_BATTERY_SAVER_MODE_ENABLED, on)
        }
        return on.takeIf { env.launcher.startVoice(ask) && becomes(on, state) }
    }

    private suspend fun becomes(wanted: Boolean, state: () -> Boolean): Boolean =
        withTimeoutOrNull(CHANGE_MILLIS) {
            while (state() != wanted) delay(POLL_MILLIS)
            true
        } ?: false

    fun battery(): ActionResult {
        val battery = env.context.getSystemService(BatteryManager::class.java)
        val percent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (percent !in 0..100) fail(FailReason.ERROR)
        return Done(Outcome.Battery(percent, battery.isCharging))
    }

    private companion object {
        const val ANSWER_MILLIS = 500L
        const val CHANGE_MILLIS = 2_000L
        const val POLL_MILLIS = 50L
        const val BRIGHTNESS_STEP = 20
        val LONGEST_QUIET: Duration = Duration.ofDays(1)

        // Screens of the system settings that are there on every phone and have no public name.
        const val DND_SCREEN = "android.settings.ZEN_MODE_SETTINGS"
        const val DARK_THEME_SCREEN = "android.settings.DARK_THEME_SETTINGS"
        const val HOTSPOT_SCREEN = "android.settings.TETHER_SETTINGS"

        /** The first one the phone has. */
        val SCREENS = mapOf(
            SettingPanel.WIFI to listOf(Settings.Panel.ACTION_WIFI, Settings.ACTION_WIFI_SETTINGS),
            SettingPanel.BLUETOOTH to listOf(Settings.ACTION_BLUETOOTH_SETTINGS),
            SettingPanel.MOBILE_DATA to listOf(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Settings.ACTION_DATA_USAGE_SETTINGS),
            SettingPanel.AIRPLANE to listOf(Settings.ACTION_AIRPLANE_MODE_SETTINGS),
            SettingPanel.DARK_MODE to listOf(DARK_THEME_SCREEN, Settings.ACTION_DISPLAY_SETTINGS),
            SettingPanel.BATTERY_SAVER to listOf(Settings.ACTION_BATTERY_SAVER_SETTINGS),
            SettingPanel.LOCATION to listOf(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
            SettingPanel.NFC to listOf(Settings.Panel.ACTION_NFC, Settings.ACTION_NFC_SETTINGS),
            SettingPanel.HOTSPOT to listOf(HOTSPOT_SCREEN, Settings.ACTION_WIRELESS_SETTINGS),
        )
    }
}

/**
 * Between the percentage the user sees on the brightness slider and the number Android stores, which goes up much faster
 * than the eye notices. The curve is the one of the slider itself (hybrid log-gamma), so that "50%" is its middle.
 */
internal object BrightnessScale {
    const val MIN = 1
    const val MAX = 255
    private const val R = 0.5
    private const val A = 0.17883277
    private const val B = 0.28466892
    private const val C = 0.55991073

    fun stored(percent: Int): Int {
        val slider = percent / 100.0
        val light = if (slider <= R) (slider / R) * (slider / R) else exp((slider - C) / A) + B
        return (MIN + (MAX - MIN) * light.coerceIn(0.0, 12.0) / 12).roundToInt()
    }

    fun percent(stored: Int): Int {
        val light = (stored.coerceIn(MIN, MAX) - MIN) * 12.0 / (MAX - MIN)
        return ((if (light <= 1) sqrt(light) * R else A * ln(light - B) + C) * 100).roundToInt().coerceIn(0, 100)
    }
}
