package io.github.sodafmr.cardo.actions.people

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.messages.Messengers
import io.github.sodafmr.cardo.actions.open
import io.github.sodafmr.cardo.actions.rows
import io.github.sodafmr.cardo.actions.shownName
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.actions.text
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.CallAction
import io.github.sodafmr.cardo.brain.schema.CallContact
import io.github.sodafmr.cardo.brain.schema.CallEntry
import io.github.sodafmr.cardo.brain.schema.CallHistory
import io.github.sodafmr.cardo.brain.schema.CallLast
import io.github.sodafmr.cardo.brain.schema.CallLastKind
import io.github.sodafmr.cardo.brain.schema.CallNumber
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.ControlCall
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.NumberLabel
import io.github.sodafmr.cardo.brain.schema.Outcome
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Who a number belongs to. A contact at a premium rate is [Callee.OTHER], and so is a code that changes the line. */
enum class Callee { EMERGENCY, CONTACT, OTHER }

internal class Calls(private val env: ActionEnv, private val people: People, private val messengers: Messengers) {
    private val telecom get() = env.context.getSystemService(TelecomManager::class.java)
    private val audio get() = env.context.getSystemService(AudioManager::class.java)
    private val resolver: ContentResolver get() = env.context.contentResolver

    fun contact(command: CallContact, chosen: Choice?, confirmed: Boolean): ActionResult {
        val query = command.contact ?: stop(ActionResult.NeedsSlot("contact"))
        val app = command.app
        val contact = people.find(query, chosen) { it.phones.isNotEmpty() }
        val phone = people.phone(contact, command.label, chosen)
        // Other apps do not let anyone start a call from outside, so their chat opens with the call button in it.
        if (app != null && app != MessagingApp.SMS && app != MessagingApp.ANY && !isEmergency(phone.digits)) {
            return Done(Outcome.HandedOff(messengers.openChat(app, phone.digits, null) ?: fail(FailReason.NOT_SUPPORTED), contact.name))
        }
        val premium = !opensDialer(phone.digits) && isPremium(phone.digits, env.country)
        if (premium && env.isLocked()) stop(ActionResult.NeedsUnlock(command))
        if (!confirmed && (premium || !people.saidAsWritten(query, contact, chosen))) {
            return ActionResult.NeedsConfirmation(command, Outcome.CallStarted(contact.name, phone.digits, null, premium))
        }
        return place(phone.digits, command.speaker, contact.name, phone.label.takeIf { contact.phones.size > 1 })
    }

    fun number(command: CallNumber, confirmed: Boolean): ActionResult {
        val digits = command.digits?.let(::dialable)?.ifEmpty { null } ?: stop(ActionResult.NeedsSlot("phone_number"))
        return ask(command, digits, command.speaker, confirmed)
    }

    fun last(command: CallLast, confirmed: Boolean): ActionResult {
        val wanted = if (command.kind == CallLastKind.REDIAL) setOf(CallLog.Calls.OUTGOING_TYPE) else RECEIVED
        // Once the user has been asked about a number, that is the one, whoever has called since.
        val digits = command.digits ?: log().firstOrNull { it.type in wanted && it.digits.isNotEmpty() }?.digits ?: fail(FailReason.NOT_FOUND)
        return ask(command.copy(digits = digits), digits, speaker = false, confirmed)
    }

    /** Calls a number that nobody chose by name, after saying whose it is. The name in the call log can be anybody's idea, so it is not used. */
    private fun ask(command: Command, digits: String, speaker: Boolean, confirmed: Boolean): ActionResult {
        val name = people.nameOf(digits)
        if (!confirmed && !opensDialer(digits)) return ActionResult.NeedsConfirmation(command, Outcome.CallStarted(name, digits, null, isPremium(digits, env.country)))
        return place(digits, speaker, name, null)
    }

    fun callee(digits: String): Callee {
        val number = dialable(digits)
        return when {
            isEmergency(number) -> Callee.EMERGENCY
            !opensDialer(number) && !isPremium(number, env.country) && people.nameOf(number) != null -> Callee.CONTACT
            else -> Callee.OTHER
        }
    }

    fun history(command: CallHistory, chosen: Choice?): ActionResult {
        val contact = command.contact?.let { name -> people.find(name, chosen) { it.phones.isNotEmpty() } }
        val since = env.clock.millis() - MISSED_WINDOW.toMillis()
        val entries = log()
            .filter { !command.missedOnly || (it.type == CallLog.Calls.MISSED_TYPE && it.at >= since) }
            .filter { row -> contact == null || contact.phones.any { people.sameNumber(it.digits, row.digits) } }
            .take(MAX_LISTED)
            .map {
                val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(it.at), env.clock.zone)
                CallEntry(contact?.name ?: it.name, it.digits, at, missed = it.type == CallLog.Calls.MISSED_TYPE, outgoing = it.type == CallLog.Calls.OUTGOING_TYPE)
            }
        return Done(Outcome.CallHistoryListed(entries))
    }

    /** Only calls of the phone itself: other apps manage theirs and Android does not let Cardo touch them. */
    @Suppress("DEPRECATION") // There is no replacement for an app that is not the dialer.
    @SuppressLint("MissingPermission") // env.require asks for it.
    suspend fun control(command: ControlCall): ActionResult {
        val ringing = audio.mode == AudioManager.MODE_RINGTONE
        val talking = audio.mode == AudioManager.MODE_IN_CALL
        if (if (command.action == CallAction.HANG_UP) !ringing && !talking else !ringing) fail(FailReason.NOT_FOUND)
        env.require(CardoPermission.ANSWER_CALLS)
        val before = audio.mode
        if (command.action == CallAction.ANSWER) telecom.acceptRingingCall() else if (!telecom.endCall()) fail(FailReason.ERROR)
        // Android does not say whether it worked, so look at the phone.
        withTimeoutOrNull(CALL_CHANGE_MILLIS) { while (audio.mode == before) delay(POLL_MILLIS) } ?: fail(FailReason.ERROR)
        return Done(Outcome.CallControlled(command.action, name = null))
    }

    @SuppressLint("MissingPermission") // env.require asks for it.
    private fun place(digits: String, speaker: Boolean, name: String?, label: NumberLabel?): ActionResult {
        if (opensDialer(digits)) {
            val number = Uri.fromParts("tel", digits, null)
            // Over a locked phone only Android's own emergency dialer shows.
            if (env.isLocked() && isEmergency(digits) && env.launcher.start(Intent(EMERGENCY_DIALER, number))) return Done(Outcome.HandedOff(digits, digits))
            val dialer = Intent(Intent.ACTION_DIAL, number)
            return Done(Outcome.HandedOff(env.open(dialer) ?: fail(FailReason.NO_HANDLER_APP, "phone"), digits))
        }
        env.require(CardoPermission.CALL_PHONE)
        val extras = Bundle().apply { if (speaker) putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true) }
        env.beforeCall()
        telecom.placeCall(Uri.fromParts("tel", digits, null), extras)
        return Done(Outcome.CallStarted(name, digits, label))
    }

    /** Emergency numbers, which only the phone app may call, and codes such as `*21*`, which change settings of the line. */
    private fun opensDialer(digits: String) = '*' in digits || '#' in digits || isEmergency(digits)

    fun isEmergency(digits: String): Boolean =
        digits in EMERGENCY || try {
            env.context.getSystemService(TelephonyManager::class.java).isEmergencyNumber(digits)
        } catch (_: IllegalStateException) {
            false // The phone service is not there, for example on a tablet.
        } catch (_: UnsupportedOperationException) {
            false
        }

    private class LogRow(val digits: String, val name: String?, val type: Int, val at: Long)

    /** The latest calls, newest first. A hidden number has no digits. */
    private fun log(): List<LogRow> {
        env.require(CardoPermission.CALL_LOG)
        val latest = CallLog.Calls.CONTENT_URI.buildUpon().appendQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY, "$MAX_READ").build()
        val columns = arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.NUMBER_PRESENTATION)
        return resolver.rows(latest, columns, order = "${CallLog.Calls.DATE} DESC") {
            val shown = it.getInt(4) == CallLog.Calls.PRESENTATION_ALLOWED
            LogRow(if (shown) dialable(it.text(0).orEmpty()) else "", it.text(1)?.takeIf { shown }?.let(::shownName), it.getInt(2), it.getLong(3))
        }
    }

    private companion object {
        const val EMERGENCY_DIALER = "com.android.phone.EmergencyDialer.DIAL"

        /**
         * Added to the ones the phone knows from its network and country, which can be missing without a SIM card:
         * the European and other common ones, and those of Spain.
         */
        val EMERGENCY = setOf("112", "911", "999", "000", "061", "062", "080", "085", "091", "092")
        val RECEIVED = setOf(CallLog.Calls.INCOMING_TYPE, CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE)
        val MISSED_WINDOW: Duration = Duration.ofDays(7)
        const val MAX_READ = 500
        const val MAX_LISTED = 10
        const val CALL_CHANGE_MILLIS = 3_000L
        const val POLL_MILLIS = 50L
    }
}

/** Numbers that cost more than a normal call, by country, as they are dialled there. One written with its country is found from anywhere. */
private val PREMIUM = mapOf(
    "ES" to Regex("(?:\\+34)?(?:80[367]|905|118|70)\\d*"),
    "GB" to Regex("(?:\\+44|0)9\\d*|118\\d*"),
    "FR" to Regex("(?:\\+33|0)89\\d*|118\\d*"),
    "DE" to Regex("(?:\\+49|0)(?:900|137)\\d*|118\\d*"),
    "US" to Regex("(?:\\+?1)?900\\d*"),
    "CA" to Regex("(?:\\+?1)?900\\d*"),
)

/** False says little for a country that is not in the table, which is why a number that is not a contact is always read out. */
internal fun isPremium(digits: String, country: String): Boolean {
    val number = if (digits.startsWith("00")) "+" + digits.drop(2) else digits
    return if (number.startsWith("+")) PREMIUM.values.any { it.matches(number) } else PREMIUM[country]?.matches(number) == true
}
