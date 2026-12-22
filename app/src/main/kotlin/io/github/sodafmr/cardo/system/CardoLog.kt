package io.github.sodafmr.cardo.system

import android.util.Log

/**
 * The only log of the app. It takes a name from this list and numbers, so the user's words, names and the messages of
 * exceptions have no way into it.
 */
object CardoLog {
    enum class Event {
        /** Milliseconds it took to load the models of a language. */
        VOICE_LOADED, UNDERSTANDING_LOADED,

        /** The models did not load. */
        VOICE_FAILED, UNDERSTANDING_FAILED,

        /** Milliseconds from the last word of the user to the text, to the answer, and to the first sound of the answer. */
        HEARD, ANSWERED, SPOKE,

        /** Something went wrong in a conversation, and it closed. */
        CONVERSATION_FAILED, SPEECH_FAILED, DIALOG_FAILED, MICROPHONE_FAILED,
    }

    fun event(event: Event, vararg numbers: Long) {
        Log.i("Cardo", (listOf(event.name) + numbers.map { it.toString() }).joinToString(" "))
    }
}
