package io.github.sodafmr.cardo.actions.device

import android.app.NotificationManager
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.Settings
import io.github.sodafmr.cardo.actions.ActionsTest
import io.github.sodafmr.cardo.actions.clock.ClockReceiver
import io.github.sodafmr.cardo.actions.clock.Kind
import io.github.sodafmr.cardo.brain.schema.BatteryLevel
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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowCameraCharacteristics

class DeviceTest : ActionsTest() {
    private val audio get() = context.getSystemService(AudioManager::class.java)
    private val notifications get() = context.getSystemService(NotificationManager::class.java)

    @Test
    fun `the flashlight is the one of the back camera`() {
        assertFails(FailReason.NOT_SUPPORTED, Flashlight(Toggle.ON))
        val cameras = context.getSystemService(CameraManager::class.java)
        for ((id, facing) in listOf("0" to CameraCharacteristics.LENS_FACING_FRONT, "1" to CameraCharacteristics.LENS_FACING_BACK)) {
            val camera = ShadowCameraCharacteristics.newCameraCharacteristics()
            Shadow.extract<ShadowCameraCharacteristics>(camera).run {
                set(CameraCharacteristics.FLASH_INFO_AVAILABLE, true)
                set(CameraCharacteristics.LENS_FACING, facing)
            }
            shadowOf(cameras).addCamera(id, camera)
            cameras.setTorchMode(id, false)
        }
        assertEquals(Outcome.DeviceChanged(DeviceSetting.FLASHLIGHT, on = true), done<Outcome.DeviceChanged>(Flashlight(Toggle.ON)))
        assertEquals(false to true, shadowOf(cameras).getTorchMode("0") to shadowOf(cameras).getTorchMode("1"))
    }

    @Test
    fun `the volume goes where it is asked`() {
        shadowOf(audio).setStreamMaxVolume(15)
        assertEquals(50, done<Outcome.DeviceChanged>(Volume(VolumeStream.MEDIA, VolumeAction.SET, 50)).percent)
        assertEquals(8, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        done<Outcome.DeviceChanged>(Volume(VolumeStream.MEDIA, VolumeAction.UP, null))
        assertEquals(10, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertEquals(100, done<Outcome.DeviceChanged>(Volume(VolumeStream.ALARM, VolumeAction.MAX, null)).percent)
        assertEquals(15, audio.getStreamVolume(AudioManager.STREAM_ALARM))
        assertFails(FailReason.INVALID_VALUE, Volume(VolumeStream.MEDIA, VolumeAction.SET, 150))
    }

    @Test
    fun `the ringer changes mode`() {
        assertEquals(RingerMode.VIBRATE, done<Outcome.DeviceChanged>(Ringer(RingerMode.VIBRATE)).ringer)
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, audio.ringerMode)
    }

    @Test
    fun `do not disturb until an hour ends by itself`() {
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        assertEquals(true, done<Outcome.DeviceChanged>(DoNotDisturb(Toggle.ON, Duration.ofHours(2))).on)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_PRIORITY, notifications.currentInterruptionFilter)
        clock.advance(Duration.ofHours(2))
        runBlocking { ClockReceiver.handle(context, ClockReceiver.intent(context, ClockReceiver.DUE, core.of(Kind.DND_END).single().id)) }
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
        assertEquals(0, core.of(Kind.DND_END).size)
    }

    @Test
    fun `without that access the phone's own settings do it, or it is asked for`() {
        granted -= CardoPermission.DND_ACCESS
        assertNeeds(CardoPermission.DND_ACCESS, DoNotDisturb(Toggle.ON, null))
        onVoice = {
            notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            true
        }
        assertEquals(true, done<Outcome.DeviceChanged>(DoNotDisturb(Toggle.ON, Duration.ofMinutes(90))).on)
        val asked = spoken.last()
        assertEquals(Settings.ACTION_VOICE_CONTROL_DO_NOT_DISTURB_MODE, asked.action)
        assertEquals(true to 90, asked.getBooleanExtra(Settings.EXTRA_DO_NOT_DISTURB_MODE_ENABLED, false) to asked.getIntExtra(Settings.EXTRA_DO_NOT_DISTURB_MODE_MINUTES, 0))
        assertEquals("the phone ends it by itself", 0, core.of(Kind.DND_END).size)
    }

    @Test
    fun `the brightness follows the slider that the user sees`() {
        for (percent in 0..100) assertTrue("$percent", BrightnessScale.percent(BrightnessScale.stored(percent)) in percent - 7..percent + 7)
        assertEquals(listOf(1, 22, 255), listOf(0, 50, 100).map(BrightnessScale::stored))
        granted -= CardoPermission.WRITE_SETTINGS
        assertNeeds(CardoPermission.WRITE_SETTINGS, Brightness(LevelAction.MAX, null))
        granted += CardoPermission.WRITE_SETTINGS
        assertEquals(50, done<Outcome.DeviceChanged>(Brightness(LevelAction.SET, 50)).percent)
        assertEquals(22, Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS))
        assertEquals(70, done<Outcome.DeviceChanged>(Brightness(LevelAction.UP, null)).percent)
    }

    @Test
    fun `airplane mode is switched by voice and checked`() {
        onVoice = {
            Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, if (it.getBooleanExtra(Settings.EXTRA_AIRPLANE_MODE_ENABLED, false)) 1 else 0)
            true
        }
        assertEquals(Outcome.PanelOpened(SettingPanel.AIRPLANE, switched = true), done<Outcome.PanelOpened>(OpenPanel(SettingPanel.AIRPLANE, Toggle.TOGGLE)))
        assertEquals(Settings.ACTION_VOICE_CONTROL_AIRPLANE_MODE, spoken.single().action)
        assertEquals(emptyList<Intent>(), started)
    }

    @Test
    fun `what nobody but the user can switch opens its screen`() {
        install("com.android.settings", "Settings", accepts(Settings.Panel.ACTION_WIFI), accepts(Settings.ACTION_BATTERY_SAVER_SETTINGS), accepts(Settings.ACTION_WIRELESS_SETTINGS))
        assertEquals(Outcome.PanelOpened(SettingPanel.WIFI), done<Outcome.PanelOpened>(OpenPanel(SettingPanel.WIFI, Toggle.ON)))
        // This phone does not let a voice assistant change it.
        assertEquals(Outcome.PanelOpened(SettingPanel.BATTERY_SAVER), done<Outcome.PanelOpened>(OpenPanel(SettingPanel.BATTERY_SAVER, Toggle.ON)))
        assertEquals(Outcome.PanelOpened(SettingPanel.HOTSPOT), done<Outcome.PanelOpened>(OpenPanel(SettingPanel.HOTSPOT, null)))
        assertEquals(listOf(Settings.Panel.ACTION_WIFI, Settings.ACTION_BATTERY_SAVER_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS), started.map { it.action })
        assertFails(FailReason.NOT_SUPPORTED, OpenPanel(SettingPanel.NFC, Toggle.ON))
    }

    @Test
    fun `tells the battery`() {
        shadowOf(context.getSystemService(BatteryManager::class.java)).run {
            setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, 63)
            setIsCharging(true)
        }
        assertEquals(Outcome.Battery(63, charging = true), done<Outcome.Battery>(BatteryLevel))
    }
}
