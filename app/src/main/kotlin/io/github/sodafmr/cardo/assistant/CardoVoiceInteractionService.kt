package io.github.sodafmr.cardo.assistant

import android.service.voice.VoiceInteractionService
import io.github.sodafmr.cardo.CardoApp

/** Android keeps this service running while Cardo is the default digital assistant, from the first unlock on. */
class CardoVoiceInteractionService : VoiceInteractionService() {
    private val app get() = application as CardoApp

    /** Can come again after [onShutdown], and more than once. */
    override fun onReady() {
        super.onReady()
        // The gesture that opens the panel says nothing about the screen. Only a question about it does.
        disabledShowContext = CardoSession.SCREEN
        app.assistant = this
        app.warmUp()
        app.car.prepare()
    }

    /** The assistant shortcut of the lock screen. The panel shows above it. */
    override fun onLaunchVoiceAssistFromKeyguard() = app.conversation.openFromButton()

    override fun onShutdown() {
        leave()
        super.onShutdown()
    }

    override fun onDestroy() {
        leave()
        super.onDestroy()
    }

    private fun leave() {
        if (app.assistant !== this) return
        app.assistant = null
        app.listener.stop()
    }
}
