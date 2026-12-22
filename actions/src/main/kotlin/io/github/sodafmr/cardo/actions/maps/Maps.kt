package io.github.sodafmr.cardo.actions.maps

import android.content.Intent
import android.net.Uri
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.isInstalled
import io.github.sodafmr.cardo.actions.open
import io.github.sodafmr.cardo.actions.people.People
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.Directions
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.MapsSearch
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.TravelMode
import io.github.sodafmr.cardo.brain.text.Fold

/** The user's maps app does the work. Cardo gives it words and never a position. */
internal class Maps(private val env: ActionEnv, private val people: People) {
    fun search(command: MapsSearch): ActionResult {
        val query = command.query ?: stop(ActionResult.NeedsSlot("search_query"))
        return opened(env.open(place(query), GOOGLE), query)
    }

    fun directions(command: Directions): ActionResult {
        val said = command.destination ?: stop(ActionResult.NeedsSlot("destination"))
        val address = when (Fold.key(said)) {
            in HOME -> env.settings.homeAddress ?: people.known().home
            in WORK -> env.settings.workAddress ?: people.known().work
            else -> null
        } ?: said // The maps app may know where "home" is.
        val route = when (command.mode) {
            TravelMode.DRIVING -> navigation(address, "d")
            TravelMode.WALKING -> navigation(address, "w")
            TravelMode.CYCLING -> navigation(address, "b")
            // Navigation has no public transport; this address does, and only that app understands it.
            TravelMode.TRANSIT -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&travelmode=transit&destination=${Uri.encode(address)}")).setPackage(GOOGLE).takeIf { env.context.isInstalled(GOOGLE) }
        }
        // The answer says the word the user said, and not the address.
        return opened(route?.let { env.open(it, GOOGLE) } ?: env.open(place(address), GOOGLE), said)
    }

    private fun navigation(address: String, mode: String) = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${Uri.encode(address)}&mode=$mode"))

    private fun place(query: String) = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(query)}"))

    private fun opened(app: String?, query: String) = Done(Outcome.HandedOff(app ?: fail(FailReason.NO_HANDLER_APP, "maps"), query))

    private companion object {
        const val GOOGLE = "com.google.android.apps.maps"
        val HOME = setOf("home", "my home", "my house", "my place", "casa", "mi casa")
        val WORK = setOf("work", "my work", "the office", "my office", "office", "trabajo", "el trabajo", "mi trabajo", "la oficina", "mi oficina", "oficina", "al trabajo")
    }
}
