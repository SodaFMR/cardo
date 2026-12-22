package io.github.sodafmr.cardo.net.ai

import io.github.sodafmr.cardo.net.RemoteText

/** Something the AI may propose. [parameters] is its JSON schema. What comes back is checked again by whoever reads it. */
class AiTool(val name: String, val description: String, val parameters: String)

/** One side of the open conversation, in plain words. */
class AiTurn(val fromUser: Boolean, val text: String) {
    override fun toString() = "AiTurn"
}

/** What one answer may take. */
enum class Budget(internal val tokens: Int, internal val effort: String, internal val limits: Limits) {
    /** A spoken answer. The tokens leave room for the thinking that the providers count with the answer. */
    TALK(4_000, "low", Limits(silenceMillis = 20_000, wholeMillis = 90_000, answerBytes = 1024 * 1024)),

    /** Something written in the background, such as a creation. */
    WRITE(32_000, "medium", Limits(silenceMillis = 120_000, wholeMillis = 15 * 60_000L, answerBytes = 8 * 1024 * 1024)),
}

/**
 * One question to the user's AI. [instructions] are Cardo's own, [turns] end with the words of the user, and [picture]
 * is a JPEG that goes with them. As text it hides everything.
 */
class AiRequest(
    val instructions: String,
    val turns: List<AiTurn>,
    val tools: List<AiTool> = emptyList(),
    val picture: ByteArray? = null,
    val web: Boolean = false,
    val budget: Budget = Budget.TALK,
) {
    override fun toString() = "AiRequest"
}

sealed interface AiEvent {
    /** Everything said until now. */
    data class Text(val soFar: ModelText) : AiEvent

    /** The AI looks something up on the web, so the rest of its answer has the words of strangers in it. */
    data object Searching : AiEvent

    /** A page the answer comes from. */
    data class Source(val title: RemoteText, val url: String) : AiEvent

    /** The AI writes the arguments of a tool, [characters] until now. */
    data class Writing(val characters: Int) : AiEvent

    /** The AI proposes [tool]. It only comes from an answer that is complete. The [arguments] are JSON that nobody has checked yet. */
    class Proposed(val tool: String, val arguments: String) : AiEvent {
        override fun toString() = "Proposed"
    }

    /** The end of an answer. When it is not [complete] it broke off or reached a limit, and what it proposed is dropped. */
    data class Done(val complete: Boolean) : AiEvent

    /** The end of an answer that did not come. With [sent] false the question never left the phone. */
    data class Failed(val reason: AiFailure, val sent: Boolean = true) : AiEvent
}
