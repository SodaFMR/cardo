package io.github.sodafmr.cardo.actions

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.FailReason
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/** Everything the commands need from the app. */
class ActionEnv(
    val context: Context,
    val clock: Clock,
    /** The language chosen in Cardo's settings. */
    val lang: () -> Lang,
    val launcher: Launcher,
    val permissions: PermissionGate,
    val settings: ActionSettings,
    /** Runs right before a call is placed, which needs the sound of the phone or the car for itself. */
    val beforeCall: () -> Unit = {},
    /** True whenever the lock screen is showing, even when a swipe would open it. */
    val isLocked: () -> Boolean,
) {
    internal val today: LocalDate get() = LocalDate.now(clock)
    internal val now: LocalDateTime get() = LocalDateTime.now(clock)

    internal val country: String get() = context.country

    internal fun require(vararg needed: CardoPermission) {
        needed.firstOrNull { !permissions.has(it) }?.let { stop(ActionResult.NeedsPermission(it)) }
    }
}

/** The country the phone is in, for numbers written without a prefix. */
internal val Context.country: String
    get() {
        val phone = getSystemService(TelephonyManager::class.java)
        val iso = phone?.networkCountryIso?.ifEmpty { null } ?: phone?.simCountryIso?.ifEmpty { null } ?: Locale.getDefault().country
        return iso.uppercase(Locale.ROOT)
    }

/** Starts activities. The app starts them from its voice session, so that they may open from the background. */
interface Launcher {
    /** False when no installed app can handle [intent]. */
    fun start(intent: Intent): Boolean

    /** Starts [intent] as part of the voice conversation, which some system screens need. False when it cannot. */
    fun startVoice(intent: Intent): Boolean
}

/** Without a session, for the app's own screens. */
class ContextLauncher(private val context: Context) : Launcher {
    override fun start(intent: Intent): Boolean =
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }

    override fun startVoice(intent: Intent): Boolean = false
}

/** Where to search when Cardo cannot answer. */
enum class SearchEngine(internal val url: String) {
    DUCKDUCKGO("https://duckduckgo.com/?q="),
    STARTPAGE("https://www.startpage.com/do/search?query="),
    BRAVE("https://search.brave.com/search?q="),
    BING("https://www.bing.com/search?q="),
    GOOGLE("https://www.google.com/search?q="),
}

/** The user's settings the commands read, and the two answers they remember. */
interface ActionSettings {
    /** Null = the main calendar. */
    val calendarId: Long?
    val searchEngine: SearchEngine

    /**
     * Off unless the user switched it on: a message is read back before it goes. It counts only while the phone is
     * unlocked and for somebody in the address book.
     */
    val sendWithoutConfirming: Boolean
    val homeAddress: String?
    val workAddress: String?

    /** For the weather; asked once and remembered. */
    val homeCity: String?

    /** The package of the app that plays music when none is named. */
    val musicApp: String?

    fun rememberHomeCity(name: String)

    fun rememberMusicApp(packageName: String)
}

/** Ends a command early with its [result]: a question, a missing permission or a failure found on the way. */
internal class Stop(val result: ActionResult) : Exception(null, null, false, false)

internal fun stop(result: ActionResult): Nothing = throw Stop(result)

internal fun fail(reason: FailReason, detail: String? = null, suggestion: String? = null): Nothing = stop(ActionResult.Failed(reason, detail, suggestion))
