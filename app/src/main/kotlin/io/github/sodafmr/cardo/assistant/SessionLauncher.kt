package io.github.sodafmr.cardo.assistant

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.service.voice.VoiceInteractionSession
import io.github.sodafmr.cardo.actions.ContextLauncher
import io.github.sodafmr.cardo.actions.Launcher

/** Opens other apps. Android allows it from the background to the phone's assistant, and some system switches only from its session. */
class SessionLauncher(context: Context) : Launcher by ContextLauncher(context) {
    @Volatile var session: VoiceInteractionSession? = null

    override fun startVoice(intent: Intent): Boolean =
        try {
            session?.startVoiceActivity(intent) != null
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
}
