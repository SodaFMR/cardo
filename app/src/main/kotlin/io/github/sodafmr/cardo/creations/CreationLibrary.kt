package io.github.sodafmr.cardo.creations

import android.content.Context
import java.time.Instant
import kotlinx.coroutines.flow.Flow

/** A small app that lives inside Cardo. */
data class Creation(val id: String, val title: String, val version: Int, val changedAt: Instant, val sample: Boolean)

sealed interface Saved {
    data class Done(val creation: Creation) : Saved

    /** Not kept. [problems] are plain sentences that the AI can use to repair it. */
    data class Refused(val problems: List<String>) : Saved
}

interface CreationLibrary {
    val creations: Flow<List<Creation>>

    /** What the AI has to know to write one: the rules, the base stylesheet and the bridge. */
    val guide: String

    /** Keeps [html] as a new creation, or as the next version of [id]. */
    suspend fun save(id: String?, title: String, html: String): Saved
    suspend fun html(id: String): String?

    /** Back to the version before, or null when there is none. */
    suspend fun undo(id: String): Creation?
    suspend fun delete(id: String)
    fun open(context: Context, id: String)
}
