package io.github.sodafmr.cardo.assistant

import android.service.voice.VoiceInteractionService
import io.github.sodafmr.cardo.CardoApp

/** Android keeps this service running while Cardo is the default digital assistant. */
class CardoVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        (application as CardoApp).warmUp()
    }
}
