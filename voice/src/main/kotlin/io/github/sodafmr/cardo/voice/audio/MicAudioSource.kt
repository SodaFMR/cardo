package io.github.sodafmr.cardo.voice.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder

/**
 * The microphone. With [preferredDevice] (a Bluetooth SCO device) the car's microphone is used, otherwise the phone's.
 *
 * The recorder stays open while the system silences it. Closing and opening it again would make Cardo the newest
 * recording client, and Android would then silence the app that the user is recording with. For the same reason
 * [available] is false after a failure for as long as another app records.
 */
class MicAudioSource(context: Context, private val preferredDevice: AudioDeviceInfo? = null) : AudioSource {
    private val context = context.applicationContext
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var recorder: AudioRecord? = null
    private var pcm = ShortArray(0)
    private var chunksUntilCheck = 0

    @Volatile
    override var deviceSampleRate: Int? = null
        private set

    @Volatile
    override var silenced = false
        private set

    override val available: Boolean
        get() = recorder != null || audioManager.activeRecordingConfigurations.isEmpty()

    @SuppressLint("MissingPermission") // It is checked first, and the app that uses this module declares it.
    override fun start() {
        if (recorder != null) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw AudioUnavailableException("The microphone permission is not granted")
        }
        val minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
        if (minimum <= 0) throw AudioUnavailableException("No recorder for $SAMPLE_RATE Hz mono: $minimum")
        val opened = try {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(
                    AudioFormat.Builder().setSampleRate(SAMPLE_RATE).setChannelMask(CHANNEL).setEncoding(ENCODING).build(),
                )
                // Half a second or more, so that decoding a chunk late never loses audio.
                .setBufferSizeInBytes(maxOf(4 * minimum, SAMPLE_RATE * Short.SIZE_BYTES / 2))
                .build()
        } catch (e: UnsupportedOperationException) {
            throw AudioUnavailableException("The recorder could not be created", e)
        }
        try {
            if (preferredDevice != null && !opened.setPreferredDevice(preferredDevice)) {
                throw AudioUnavailableException("The device ${preferredDevice.productName} cannot record")
            }
            opened.startRecording()
            if (opened.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw AudioUnavailableException("The microphone did not start")
            }
        } catch (e: IllegalStateException) {
            opened.release()
            throw AudioUnavailableException("The microphone did not start", e)
        } catch (e: AudioUnavailableException) {
            opened.release()
            throw e
        }
        recorder = opened
        chunksUntilCheck = 0
    }

    override fun read(buffer: FloatArray): Int {
        val open = recorder ?: throw AudioUnavailableException("The microphone is closed")
        if (pcm.size < buffer.size) pcm = ShortArray(buffer.size)
        val n = open.read(pcm, 0, buffer.size, AudioRecord.READ_BLOCKING)
        if (n <= 0) throw AudioUnavailableException("The microphone stopped with code $n")
        for (i in 0 until n) buffer[i] = pcm[i] / 32768f
        if (chunksUntilCheck-- <= 0) {
            chunksUntilCheck = CHUNKS_PER_CHECK
            val configuration = open.activeRecordingConfiguration
            silenced = configuration?.isClientSilenced == true
            deviceSampleRate = configuration?.format?.sampleRate ?: deviceSampleRate
        }
        return n
    }

    override fun stop() {
        val open = recorder ?: return
        recorder = null
        silenced = false
        deviceSampleRate = null
        open.release()
        pcm.fill(0)
    }

    private companion object {
        const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT

        /** The silencing state is a call to the audio server, so it is read every sixteenth chunk (320 ms). */
        const val CHUNKS_PER_CHECK = 15
    }
}
