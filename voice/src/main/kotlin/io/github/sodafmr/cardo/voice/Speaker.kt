package io.github.sodafmr.cardo.voice

/** Who lends Cardo a voice. There is one of each in every language. */
enum class Speaker { WOMAN, MAN }

/** The voice to speak with: Cardo's own, or the one of Google's app when [google] is on and the phone has it in that language. */
data class VoiceChoice(val speaker: Speaker = Speaker.WOMAN, val google: Boolean = false)
