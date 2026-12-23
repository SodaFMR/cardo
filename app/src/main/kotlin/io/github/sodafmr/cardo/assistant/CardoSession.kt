package io.github.sodafmr.cardo.assistant

import android.content.Context
import android.graphics.Bitmap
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The window of the assistant. It shows the conversation and tells it what the user does; the conversation decides the rest. */
class CardoSession(context: Context) : VoiceInteractionSession(context) {
    private val app = context.applicationContext as CardoApp
    private val conversation = app.conversation
    private val owner = WindowOwner { conversation.close() }
    private var following: Job? = null
    private var blur: BlurBehind? = null
    private var blurred by mutableStateOf(false)

    /** Waits for a picture of the screen while the panel is out of the way for it. */
    private var looking: CompletableDeferred<Bitmap?>? = null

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
                val prefs by app.prefs.collectAsState()
                AssistantPanel(state.copy(blurBehind = blurred, lang = prefs?.lang), conversation::level, conversation::press, conversation::type, conversation::undo, conversation::interrupt, conversation::close)
            }
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        // Only a picture was asked for, and the panel never closed.
        if (looking != null) return
        owner.moveTo(Lifecycle.State.RESUMED)
        app.launcher.session = this
        val started = args?.getBoolean(STARTED) == true
        if (!started) conversation.open()
        following?.cancel()
        following = (app.scope + Dispatchers.Main).launch {
            // A conversation that called this window can be over before the window is there.
            var seen = started
            conversation.panel.collectLatest { state ->
                if (looking == null) blur?.open(state.phase != PanelPhase.Hidden)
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

    /**
     * A picture of the screen without the panel. Android takes one while it opens the panel, so the panel is opened again
     * although it is there. It turns see-through for the picture and does not close: Android 17 gives nothing to an
     * assistant without a window on the screen. Nothing else asks for a picture, and for the rest of the time
     * [CardoVoiceInteractionService] keeps Android from handing one over.
     *
     * Android gives no picture to an assistant that does not ask for the texts of the app as well. Those are not read.
     */
    suspend fun look(): Bitmap? = withContext(Dispatchers.Main) {
        val panel = window.window?.decorView ?: return@withContext null
        val picture = CompletableDeferred<Bitmap?>()
        looking = picture
        try {
            blur?.pause()
            panel.alpha = 0f
            setDisabledShowContext(0)
            delay(ASIDE_MILLIS)
            show(Bundle().apply { putBoolean(STARTED, true) }, SCREEN)
            withTimeoutOrNull(PICTURE_MILLIS) { picture.await() }
        } finally {
            looking = null
            setDisabledShowContext(SCREEN)
            panel.alpha = 1f
            blur?.open(conversation.panel.value.phase != PanelPhase.Hidden)
        }
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        looking?.complete(screenshot)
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

        /** What Android can tell an assistant about the screen: the texts of the app on it, and a picture. */
        const val SCREEN = SHOW_WITH_ASSIST or SHOW_WITH_SCREENSHOT
        private const val LEAVING_MILLIS = 600L

        /** The panel needs this to be out of sight, and Android at most this to give the picture. */
        private const val ASIDE_MILLIS = 250L
        private const val PICTURE_MILLIS = 3_000L
    }
}
