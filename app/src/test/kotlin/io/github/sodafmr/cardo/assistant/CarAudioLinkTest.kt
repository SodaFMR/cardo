package io.github.sodafmr.cardo.assistant

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import android.content.Intent
import android.os.Looper
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBluetoothAdapter
import org.robolectric.shadows.ShadowBluetoothDevice

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CarAudioLinkTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val headset: BluetoothHeadset = Shadow.newInstanceOf(BluetoothHeadset::class.java)
    private val car: BluetoothDevice = ShadowBluetoothDevice.newInstance("00:11:22:33:44:55")
    private val stranger: BluetoothDevice = ShadowBluetoothDevice.newInstance("66:77:88:99:AA:BB")
    private val link = CarAudioLink(context)

    @Before
    fun aConnectedCar() {
        shadowOf(context).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(headset).addConnectedDevice(car)
        shadowOf(headset).setVoiceRecognitionSupported(true)
        shadowOf(BluetoothAdapter.getDefaultAdapter()).setProfileProxy(BluetoothProfile.HEADSET, headset)
    }

    private fun prepared() = link.apply {
        prepare()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun opensTheSoundOfTheCarAndClosesIt() = runTest {
        assertTrue(prepared().open(car))
        assertTrue(link.isOpen)
        assertTrue(headset.isAudioConnected(car))
        link.close()
        assertFalse(link.isOpen)
        assertFalse(headset.isAudioConnected(car))
        link.close()
    }

    @Test
    fun aDeviceThatIsNotConnectedIsNotBelieved() = runTest {
        assertTrue(prepared().open(stranger))
        assertFalse(headset.isAudioConnected(stranger))
        assertTrue(headset.isAudioConnected(car))
    }

    @Test
    fun withoutThePermissionThePhoneHasToDo() = runTest {
        shadowOf(context).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        assertFalse(prepared().open(car))
        assertFalse(link.isOpen)
    }

    @Test
    fun aCarThatCannotIsLeftAlone() = runTest {
        shadowOf(headset).setVoiceRecognitionSupported(false)
        assertFalse(prepared().open(null))
        assertFalse(link.isOpen)
    }

    @Test
    fun withoutBluetoothItGivesUpInOneSecond() = runTest {
        ShadowBluetoothAdapter.setIsBluetoothSupported(false)
        assertFalse(link.open(car))
        assertEquals(1_000L, testScheduler.currentTime)
    }

    @Test
    fun theCarHangingUpIsNoticed() = runBlocking {
        assertTrue(prepared().open(car))
        val lost = async(start = CoroutineStart.UNDISPATCHED) { link.lost.first() }
        context.sendBroadcast(Intent(BluetoothHeadset.ACTION_AUDIO_STATE_CHANGED).putExtra(BluetoothProfile.EXTRA_STATE, BluetoothHeadset.STATE_AUDIO_DISCONNECTED))
        shadowOf(Looper.getMainLooper()).idle()
        lost.await()
    }
}
