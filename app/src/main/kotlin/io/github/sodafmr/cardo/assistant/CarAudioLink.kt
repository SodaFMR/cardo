package io.github.sodafmr.cardo.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The hands-free link of a car. The car's button opens Cardo, and until the answer is over the car's microphone and
 * speakers are used. Whenever that is not possible, Cardo goes on with the phone's own.
 */
@SuppressLint("MissingPermission") // [allowed] is asked first, and a permission that goes away meanwhile is caught.
class CarAudioLink(private val context: Context) {
    private val ended = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The car hung up, or its button was pressed again. */
    val lost: SharedFlow<Unit> = ended.asSharedFlow()

    @Volatile private var headset: BluetoothHeadset? = null
    @Volatile private var car: BluetoothDevice? = null
    private var asked = false

    val allowed: Boolean get() = context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private val watcher = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val gone = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothHeadset.STATE_AUDIO_DISCONNECTED) == BluetoothHeadset.STATE_AUDIO_DISCONNECTED
            if (car != null && gone) ended.tryEmit(Unit)
        }
    }

    /** Gets hold of the link ahead of time, because after the button a car waits only five seconds. */
    fun prepare() {
        if (asked || !allowed) return
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        asked = adapter.getProfileProxy(
            context,
            object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    headset = proxy as? BluetoothHeadset
                }

                override fun onServiceDisconnected(profile: Int) {
                    headset = null
                }
            },
            BluetoothProfile.HEADSET,
        )
    }

    /** Opens the sound of the car that asked. [wanted] comes from outside, so it only counts when it is connected. False when the phone has to do. */
    suspend fun open(wanted: BluetoothDevice?): Boolean {
        prepare()
        if (!allowed) return false
        val link = headset ?: withTimeoutOrNull(PROXY_MILLIS) { while (headset == null) delay(POLL_MILLIS); headset } ?: return false
        return try {
            val connected = link.connectedDevices
            val device = connected.firstOrNull { it == wanted } ?: connected.firstOrNull { link.isVoiceRecognitionSupported(it) } ?: return false
            if (!link.startVoiceRecognition(device)) return false
            val sounds = withTimeoutOrNull(CONNECT_MILLIS) { while (!link.isAudioConnected(device)) delay(POLL_MILLIS); true } == true
            if (!sounds) {
                link.stopVoiceRecognition(device)
                return false
            }
            val signals = IntentFilter(BluetoothHeadset.ACTION_AUDIO_STATE_CHANGED)
            // The second press of the button. Before Android 17 anybody could send it, and the car just closes the sound.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) signals.addAction(Intent.ACTION_STOP_VOICE_COMMAND)
            // The Bluetooth app sends both.
            ContextCompat.registerReceiver(context, watcher, signals, ContextCompat.RECEIVER_EXPORTED)
            car = device
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /** The microphone of the car while the link is open; null lets Android choose, which then is the car too. */
    fun microphone(): AudioDeviceInfo? =
        context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }

    val isOpen: Boolean get() = car != null

    /** Gives the sound back to the car. Before a call or music, too, because they do not start over an open link. */
    fun close() {
        val device = car ?: return
        car = null
        context.unregisterReceiver(watcher)
        try {
            headset?.stopVoiceRecognition(device)
        } catch (_: SecurityException) {
            // Without the permission Android has closed it already.
        }
    }

    private companion object {
        const val PROXY_MILLIS = 1_000L
        const val CONNECT_MILLIS = 3_000L
        const val POLL_MILLIS = 50L
    }
}
