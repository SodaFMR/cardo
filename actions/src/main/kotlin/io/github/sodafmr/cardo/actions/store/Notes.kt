package io.github.sodafmr.cardo.actions.store

import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.AppScreens
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.brain.match.Words
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.CreateNote
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.ShowNotes
import kotlinx.coroutines.flow.Flow

class Notes internal constructor(private val env: ActionEnv) {
    private val dao get() = CardoDatabase.get(env.context).notes()

    internal suspend fun create(command: CreateNote): ActionResult {
        val text = command.text?.ifBlank { null } ?: stop(ActionResult.NeedsSlot("note_text"))
        return Done(Outcome.NoteCreated(create(text), text))
    }

    /** The app's own screen shows them, all or the ones about something. */
    internal suspend fun show(command: ShowNotes): ActionResult {
        val screen = AppScreens.intent(env.context, AppScreens.SHOW_NOTES)
        command.query?.let { query ->
            if (Words.find(query, dao.all()) { it.text }.isEmpty()) fail(FailReason.NOT_FOUND)
            screen.putExtra(AppScreens.EXTRA_QUERY, query)
        }
        return if (env.launcher.start(screen)) Done(Outcome.Screen) else ActionResult.Failed(FailReason.ERROR)
    }

    /** "Undo that", right after saving one. */
    internal suspend fun undo(chosen: Choice?): ActionResult {
        val id = chosen?.id?.toLongOrNull() ?: fail(FailReason.NOT_SUPPORTED)
        return if (dao.delete(id) > 0) Done(Outcome.NoteDeleted) else ActionResult.Failed(FailReason.NOT_FOUND)
    }

    /** For the notes screen, the newest first. Only after the first unlock. */
    fun observe(): Flow<List<Note>> = dao.observe()

    /** The notes about [query], for the screen opened with [AppScreens.EXTRA_QUERY]. */
    suspend fun about(query: String): List<Note> = Words.find(query, dao.all()) { it.text }

    suspend fun create(text: String): Long = dao.add(Note(text = text, createdAt = env.clock.millis()))

    suspend fun update(id: Long, text: String) = dao.update(id, text)

    suspend fun delete(id: Long): Boolean = dao.delete(id) > 0
}
