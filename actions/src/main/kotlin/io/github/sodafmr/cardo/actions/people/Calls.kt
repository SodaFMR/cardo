package io.github.sodafmr.cardo.actions.people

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

internal class Calls(private val env: ActionEnv, private val people: People, private val messengers: Messengers) {
    private val telecom get() = env.context.getSystemService(TelecomManager::class.java)
    private val audio get() = env.context.getSystemService(AudioManager::class.java)
    private val resolver: ContentResolver get() = env.context.contentResolver

    fun contact(command: CallContact, chosen: Choice?): ActionResult {
        val query = command.contact ?: stop(ActionResult.NeedsSlot("contact"))
        val app = command.app
        val contact = people.find(query, chosen) { it.phones.isNotEmpty() }
        val phone = people.phone(contact, command.label, chosen)
        // Other apps do not let anyone start a call from outside, so their chat opens with the call button in it.
        if (app != null && app != MessagingApp.SMS && app != MessagingApp.ANY && !isEmergency(phone.digits)) {
            return Done(Outcome.HandedOff(messengers.openChat(app, phone.digits, null) ?: fail(FailReason.NOT_SUPPORTED), contact.name))
        }
        return place(phone.digits, command.speaker, contact.name, phone.label.takeIf { contact.phones.size > 1 })
    }

    fun number(command: CallNumber, confirmed: Boolean): ActionResult {
        val digits = command.digits?.let(::dialable)?.ifEmpty { null } ?: stop(ActionResult.NeedsSlot("phone_number"))
        if (!confirmed && !opensDialer(digits)) return ActionResult.NeedsConfirmation(command, Outcome.CallStarted(people.nameOf(digits), digits, null))
        return place(digits, command.speaker, people.nameOf(digits), null)
    }

    fun last(command: CallLast): ActionResult {
        val wanted = if (command.kind == CallLastKind.REDIAL) setOf(CallLog.Calls.OUTGOING_TYPE) else RECEIVED
        val entry = log().firstOrNull { it.type in wanted && it.digits.isNotEmpty() } ?: fail(FailReason.NOT_FOUND)
        return place(entry.digits, speaker = false, entry.name, null)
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

    private fun place(digits: String, speaker: Boolean, name: String?, label: NumberLabel?): ActionResult {
        if (opensDialer(digits)) {
            val dialer = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", digits, null))
            return Done(Outcome.HandedOff(env.open(dialer) ?: fail(FailReason.NO_HANDLER_APP, "phone"), digits))
        }
        env.require(CardoPermission.CALL_PHONE)
        val extras = Bundle().apply { if (speaker) putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true) }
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
            LogRow(if (shown) dialable(it.text(0).orEmpty()) else "", it.text(1).takeIf { shown }, it.getInt(2), it.getLong(3))
        }
    }

    private companion object {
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
