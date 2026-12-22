package io.github.sodafmr.cardo.assistant

import android.content.Context
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.ui.WindowOwner
import io.github.sodafmr.cardo.ui.panel.AssistantPanel
import io.github.sodafmr.cardo.ui.panel.PanelPhase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

/** The window of the assistant. It shows the conversation and tells it what the user does; the conversation decides the rest. */
class CardoSession(context: Context) : VoiceInteractionSession(context) {
    private val app = context.applicationContext as CardoApp
    private val conversation = app.conversation
    private val owner = WindowOwner { conversation.close() }
    private var following: Job? = null

    override fun onCreateContentView(): View {
        val window = checkNotNull(window.window)
        window.setDecorFitsSystemWindows(false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        owner.attach(window.decorView)
        owner.moveTo(Lifecycle.State.CREATED)
        return ComposeView(context).apply {
            setContent {
                val state by conversation.panel.collectAsState()
                AssistantPanel(state, conversation::level, conversation::press, conversation::type, conversation::undo, conversation::interrupt, conversation::close)
            }
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        owner.moveTo(Lifecycle.State.RESUMED)
        conversation.open()
        following?.cancel()
        following = (app.scope + Dispatchers.Main).launch {
            var seen = false
            conversation.panel.collectLatest { state ->
                if (state.phase != PanelPhase.Hidden) {
                    seen = true
                } else if (seen) {
                    // The bloom sinks first.
                    delay(LEAVING_MILLIS)
                    hide()
                }
            }
        }
    }

    override fun onHide() {
        super.onHide()
        following?.cancel()
        owner.moveTo(Lifecycle.State.CREATED)
        conversation.close()
    }

    override fun onDestroy() {
        following?.cancel()
        owner.moveTo(Lifecycle.State.DESTROYED)
        super.onDestroy()
    }

    override fun onBackPressed() = owner.onBackPressedDispatcher.onBackPressed()

    private companion object {
        const val LEAVING_MILLIS = 600L
    }
}
