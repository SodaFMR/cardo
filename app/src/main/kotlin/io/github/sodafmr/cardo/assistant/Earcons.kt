package io.github.sodafmr.cardo.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import io.github.sodafmr.cardo.R

/** The two short sounds of Cardo: it listens, and it is done. */
class Earcons(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(1)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .build()
    private val wake = pool.load(context, R.raw.cardo_wake, 1)
    private val done = pool.load(context, R.raw.cardo_done, 1)

    fun wake() = play(wake)

    fun done() = play(done)

    private fun play(sound: Int) {
        pool.play(sound, 1f, 1f, 1, 0, 1f)
    }
}
