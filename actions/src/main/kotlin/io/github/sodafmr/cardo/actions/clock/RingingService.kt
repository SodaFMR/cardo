package io.github.sodafmr.cardo.actions.clock

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import io.github.sodafmr.cardo.actions.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Makes the sound while something in [ClockCore.ringing] is due. The sound is in the app, because the user's own tone
 * may not be readable before the first unlock, and it plays as an alarm: silent mode does not stop it.
 */
class RingingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val core by lazy { ClockCore.get(this) }
    private val notices by lazy { ClockNotices(this, PhoneClock) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        show(core.ringing.value.lastOrNull(), label = null)
        scope.launch {
            core.ringing.collectLatest { ids ->
                val latest = ids.lastOrNull()
                if (latest == null) {
                    stopSelf()
                    return@collectLatest
                }
                show(latest, label = null)
                if (player == null) makeNoise(timer = core[latest]?.kind == Kind.TIMER)
                core.label(latest)?.let { show(latest, it.text) }
                delay(ClockCore.RING_LIMIT.toMillis())
                core.giveUp(ids)
            }
        }
    }

    // If Android kills it, the app puts back what was ringing when it starts again.
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private fun show(id: Long?, label: String?) =
        startForeground(NOTIFICATION, notices.ringing(id?.let { core[it] }, label, core.language), ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)

    private fun makeNoise(timer: Boolean) {
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        // Music stops meanwhile. Whether this is granted or not, the alarm sounds.
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes).build().also(audio::requestAudioFocus)
        player = MediaPlayer.create(this, if (timer) R.raw.timer else R.raw.alarm, attributes, AudioManager.AUDIO_SESSION_ID_GENERATE)?.apply {
            isLooping = true
            val talking = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION
            if (talking) setVolume(QUIET, QUIET)
            start()
        }
        val pulse = VibrationEffect.createWaveform(longArrayOf(0, 500, 700), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) vibrator.vibrate(pulse, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)) else @Suppress("DEPRECATION") vibrator.vibrate(pulse, attributes)
    }

    private val vibrator: Vibrator get() = getSystemService(VibratorManager::class.java).defaultVibrator

    override fun onDestroy() {
        scope.cancel()
        player?.release()
        vibrator.cancel()
        focus?.let(audio::abandonAudioFocusRequest)
        super.onDestroy()
    }

    private companion object {
        const val NOTIFICATION = 7_001
        const val QUIET = 0.15f
    }
}
