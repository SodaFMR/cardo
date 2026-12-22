package io.github.sodafmr.cardo.actions.web

import android.content.Intent
import android.net.Uri
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.appFor
import io.github.sodafmr.cardo.actions.appLabel
import io.github.sodafmr.cardo.actions.appToChoose
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.open
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.HandoffReason
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.Translate
import io.github.sodafmr.cardo.brain.schema.WebSearch

/** Searches in the user's browser, with the search engine of the settings. */
internal class Web(private val env: ActionEnv) {
    fun search(command: WebSearch): ActionResult = search(command.query ?: stop(ActionResult.NeedsSlot("search_query")), reason = null)

    /** [reason] is why Cardo does not answer itself. */
    fun search(query: String, reason: HandoffReason?): ActionResult =
        Done(Outcome.HandedOff(env.open(page(query)) ?: fail(FailReason.NO_HANDLER_APP, "browser"), query, reason))

    /** What [search] would do, without doing it. */
    fun plan(query: String, reason: HandoffReason?): Outcome.HandedOff =
        Outcome.HandedOff(env.context.appFor(page(query))?.let(env.context::appLabel) ?: env.appToChoose(page(query)) ?: fail(FailReason.NO_HANDLER_APP, "browser"), query, reason)

    /** Android has no way to say into which language, so the user picks it in the app that opens. */
    fun translate(command: Translate): ActionResult {
        val text = command.text ?: stop(ActionResult.NeedsSlot("search_query"))
        val app = env.open(Intent(Intent.ACTION_TRANSLATE).putExtra(Intent.EXTRA_TEXT, text)) ?: fail(FailReason.NOT_SUPPORTED)
        return Done(Outcome.HandedOff(app, text))
    }

    private fun page(query: String) = Intent(Intent.ACTION_VIEW, Uri.parse(env.settings.searchEngine.url + Uri.encode(query))).addCategory(Intent.CATEGORY_BROWSABLE)
}
