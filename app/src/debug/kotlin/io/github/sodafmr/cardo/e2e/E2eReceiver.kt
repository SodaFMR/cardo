package io.github.sodafmr.cardo.e2e

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.settings.VoiceFeedback
import io.github.sodafmr.cardo.voice.Speaker
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Debug builds only, and only for the shell (it holds DUMP): writes what the panel shows to the log, so that a test on
 * a real phone or emulator can read it, and puts the settings a test starts from.
 */
class E2eReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as CardoApp
        if (watching.compareAndSet(false, true)) {
            app.scope.launch {
                app.conversation.panel.collect { state ->
                    val line = JSONObject()
                        .put("phase", state.phase.name)
                        .put("heard", state.transcript)
                        .put("said", state.response?.speech)
                        .put("shown", state.response?.display)
                        .put("card", state.response?.card?.javaClass?.simpleName)
                        .put("buttons", state.response?.buttons.orEmpty().joinToString { it.javaClass.simpleName })
                        .put("yourAi", state.extra != null)
                        .put("typing", state.typing)
                        .put("undo", state.canUndo)
                        .put("pulse", state.successPulse)
                    Log.i(TAG, line.toString())
                }
            }
        }
        val lang = intent.getStringExtra("lang")?.let { Lang.fromTag(it) }
        val listening = intent.getStringExtra("listening")?.let(ListeningMode::valueOf)
        val feedback = intent.getStringExtra("feedback")?.let(VoiceFeedback::valueOf)
        val speaker = intent.getStringExtra("speaker")?.let(Speaker::valueOf)
        app.update {
            it.copy(
                lang = lang ?: it.lang,
                onboardingDone = it.onboardingDone || intent.getBooleanExtra("ready", false),
                listeningMode = listening ?: it.listeningMode,
                voiceFeedback = feedback ?: it.voiceFeedback,
                speaker = speaker ?: it.speaker,
                onlyMyVoice = intent.getBooleanExtra("onlyMyVoice", it.onlyMyVoice),
            )
        }
        intent.getStringExtra("net")?.let { app.decide(NetMode.valueOf(it)) }
        intent.getStringExtra("type")?.let(app.conversation::type)
        if (intent.getBooleanExtra("quietRoom", false)) {
            app.engine.microphone = { SpokenSource(said) { Log.i(TAG, "{\"said\":true}") } }
        }
        intent.getStringExtra("say")?.let { said += File(it) }
    }

    private companion object {
        const val TAG = "CardoE2E"
        val watching = AtomicBoolean()

        /** Recordings that wait to be heard. */
        val said = ConcurrentLinkedQueue<File>()
    }
}
