package io.github.sodafmr.cardo.assistant

import android.content.Context
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
    private var blur: BlurBehind? = null
    private var blurred by mutableStateOf(false)

    override fun onCreateContentView(): View {
        val window = checkNotNull(window.window)
        window.setDecorFitsSystemWindows(false)
        @Suppress("DEPRECATION") // The new way is only for activities.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        blur = BlurBehind(window) { blurred = it }.also { it.attach() }
        owner.attach(window.decorView)
        owner.moveTo(Lifecycle.State.CREATED)
        return ComposeView(context).apply {
            setContent {
                val state by conversation.panel.collectAsState()
                AssistantPanel(state.copy(blurBehind = blurred), conversation::level, conversation::press, conversation::type, conversation::undo, conversation::interrupt, conversation::close)
            }
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        owner.moveTo(Lifecycle.State.RESUMED)
        app.launcher.session = this
        val started = args?.getBoolean(STARTED) == true
        if (!started) conversation.open()
        following?.cancel()
        following = (app.scope + Dispatchers.Main).launch {
            // A conversation that called this window can be over before the window is there.
            var seen = started
            conversation.panel.collectLatest { state ->
                blur?.open(state.phase != PanelPhase.Hidden)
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
        blur?.open(false)
        if (app.launcher.session === this) app.launcher.session = null
        owner.moveTo(Lifecycle.State.CREATED)
        conversation.close()
    }

    override fun onDestroy() {
        following?.cancel()
        blur?.detach()
        owner.moveTo(Lifecycle.State.DESTROYED)
        super.onDestroy()
    }

    override fun onBackPressed() = owner.onBackPressedDispatcher.onBackPressed()

    /** The phone was locked. A driver goes on with the phone in a pocket; anybody else is done. */
    override fun onLockscreenShown() {
        if (!app.car.isOpen) super.onLockscreenShown()
    }

    /** A system switch that was asked for by voice tells that it is done, and waits for this answer. */
    override fun onRequestCompleteVoice(request: CompleteVoiceRequest) = request.sendCompleteResult(Bundle.EMPTY)

    override fun onRequestAbortVoice(request: AbortVoiceRequest) = request.sendAbortResult(Bundle.EMPTY)

    companion object {
        /** In the arguments of the session: the conversation has already begun. */
        const val STARTED = "started"
        private const val LEAVING_MILLIS = 600L
    }
}
