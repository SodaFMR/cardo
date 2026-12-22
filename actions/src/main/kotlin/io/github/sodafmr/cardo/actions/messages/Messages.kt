package io.github.sodafmr.cardo.actions.messages

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Telephony
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.appLabel
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.messages.MessageStore.isFrom
import io.github.sodafmr.cardo.actions.open
import io.github.sodafmr.cardo.actions.people.Calls
import io.github.sodafmr.cardo.actions.people.Contact
import io.github.sodafmr.cardo.actions.people.People
import io.github.sodafmr.cardo.actions.people.SURE
import io.github.sodafmr.cardo.actions.people.dialable
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.brain.match.Candidate
import io.github.sodafmr.cardo.brain.match.EntityMatcher
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.ComposeEmail
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.ReadMessages
import io.github.sodafmr.cardo.brain.schema.Recipient
import io.github.sodafmr.cardo.brain.schema.ReplyMessage
import io.github.sodafmr.cardo.brain.schema.SendMessage
import java.time.Instant

internal class Messages(private val env: ActionEnv, private val people: People, private val calls: Calls, private val messengers: Messengers, private val sms: SmsSender) {
    suspend fun send(command: SendMessage, chosen: Choice?, confirmed: Boolean): ActionResult {
        val recipient = command.recipient ?: stop(ActionResult.NeedsSlot("contact"))
        val body = command.body?.ifBlank { null } ?: stop(ActionResult.NeedsSlot("message_body"))
        val contact = (recipient as? Recipient.Contact)?.let { who -> people.find(who.name, chosen) { it.phones.isNotEmpty() } }
        val surely = contact != null && people.saidAsWritten((recipient as Recipient.Contact).name, contact, chosen)
        val app = command.app
        if (app == MessagingApp.EMAIL) return email(ComposeEmail((recipient as? Recipient.Contact)?.name, null, body), chosen)

        openThread(contact, app)?.let { thread ->
            if (mustAsk(confirmed, known = surely && !command.drafted)) return ActionResult.NeedsConfirmation(command, Outcome.MessageSent(contact?.name, thread.message.app))
            reply(thread, body)
            return Done(Outcome.MessageSent(contact?.name, thread.message.app))
        }

        val digits = if (contact != null) people.phone(contact, null, chosen, preferMobile = true).digits else dialable((recipient as Recipient.Number).digits)
        if (app != MessagingApp.SMS && app != MessagingApp.ANY) {
            return Done(Outcome.HandedOff(messengers.openChat(app, digits, body) ?: fail(FailReason.NOT_FOUND_APP, app.name.lowercase().replaceFirstChar(Char::uppercase)), body))
        }
        if (calls.isEmergency(digits)) {
            val draft = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", digits, null)).putExtra("sms_body", body)
            return Done(Outcome.HandedOff(env.open(draft) ?: fail(FailReason.NO_HANDLER_APP), body))
        }
        if (!sms.works) fail(FailReason.NOT_SUPPORTED)
        env.require(CardoPermission.SMS)
        val parts = sms.parts(body)
        if (parts > MAX_PARTS) fail(FailReason.INVALID_VALUE)
        val name = contact?.name ?: people.nameOf(digits)
        val sent = Outcome.MessageSent(name, MessagingApp.SMS, parts = parts)
        val known = if (contact != null) surely else name != null
        if (mustAsk(confirmed, known && !command.drafted)) return ActionResult.NeedsConfirmation(command, sent)
        if (!sms.send(digits, body)) fail(FailReason.ERROR)
        return Done(sent)
    }

    fun read(command: ReadMessages): ActionResult {
        env.require(CardoPermission.NOTIFICATION_ACCESS)
        val waiting = MessageStore.unread(env.clock.instant()) { it.isFrom(command.app) }
        val wanted = command.contact?.let { name ->
            EntityMatcher(waiting.map { Candidate(it, listOfNotNull(it.message.sender.shown, it.group, it.message.appLabel.takeIf { _ -> it.message.app == MessagingApp.ANY })) }, env.lang())
                .match(name, limit = waiting.size).filter { it.score >= SURE }.map { it.item }.sortedBy { it.at }
        } ?: waiting
        if (wanted.isEmpty()) fail(FailReason.NOTHING_TO_READ)
        MessageStore.markRead(wanted.map { it.message.key })
        return Done(Outcome.MessagesRead(wanted.map { it.message }))
    }

    fun reply(command: ReplyMessage, chosen: Choice?, confirmed: Boolean): ActionResult {
        env.require(CardoPermission.NOTIFICATION_ACCESS)
        val now = env.clock.instant()
        val body = command.body?.ifBlank { null } ?: stop(ActionResult.NeedsSlot("message_body"))
        val wanted = command.target ?: chosen?.id
        val target = if (wanted != null) MessageStore.find(now) { it.reply != null && it.message.key == wanted } else onlyChat(now)
        if (target == null) fail(FailReason.NOTHING_TO_REPLY)
        // To a group, the answer goes to everybody in it, so its name is the one to read back.
        val sent = Outcome.MessageSent(target.addressee, target.message.app, target.message.appLabel.takeIf { target.message.app == MessagingApp.ANY })
        if (mustAsk(confirmed, known = wanted != null && target.group == null && target.message.matched)) {
            // The message is fixed now: one that arrives before the "yes" must not take the answer.
            return ActionResult.NeedsConfirmation(command.copy(target = target.message.key), sent)
        }
        reply(target, body)
        return Done(sent)
    }

    /** For an answer to nothing that was read out. With several chats waiting, it asks which one. */
    private fun onlyChat(now: Instant): StoredMessage? {
        val chats = MessageStore.chats(now) { it.reply != null }
        if (chats.size > 1) stop(ActionResult.NeedsChoice("contact", chats.take(People.MAX_CHOICES).map { Choice(it.message.key, it.addressee, it.message.appLabel) }))
        return chats.singleOrNull()
    }

    private val StoredMessage.addressee get() = group ?: message.sender.shown

    /** The user can switch the question off, for people in the address book whose name was well heard, and while the phone is unlocked. */
    private fun mustAsk(confirmed: Boolean, known: Boolean) = !confirmed && !(env.settings.sendWithoutConfirming && known && !env.isLocked())

    fun email(command: ComposeEmail, chosen: Choice?): ActionResult {
        val address = command.recipient?.let { who -> if ('@' in who) who else people.email(people.find(who, chosen) { it.emails.isNotEmpty() }, chosen)?.address }
        val draft = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(address.orEmpty(), "@")))
        command.subject?.let { draft.putExtra(Intent.EXTRA_SUBJECT, it) }
        command.body?.let { draft.putExtra(Intent.EXTRA_TEXT, it) }
        return Done(Outcome.HandedOff(env.open(draft) ?: fail(FailReason.NO_HANDLER_APP, "email"), command.subject))
    }

    /** A chat with [contact] alone that can be answered from its notification. */
    private fun openThread(contact: Contact?, app: MessagingApp): StoredMessage? {
        if (contact == null || app == MessagingApp.SMS || !env.permissions.has(CardoPermission.NOTIFICATION_ACCESS)) return null
        return MessageStore.find(env.clock.instant()) { stored ->
            stored.reply != null && stored.group == null && stored.isFrom(app) && stored.message.app != MessagingApp.ANY && stored.sender.isContact(contact, env.country)
        }
    }

    /** Presses the reply button of the notification with [body] written in it. */
    private fun reply(target: StoredMessage, body: String) {
        val button = target.reply ?: fail(FailReason.NOTHING_TO_REPLY)
        val inputs = button.remoteInputs
        val results = Bundle().apply { inputs.filter { it.allowFreeFormInput }.forEach { putCharSequence(it.resultKey, body) } }
        val filled = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        RemoteInput.addResultsToIntent(inputs, filled, results)
        RemoteInput.setResultsSource(filled, RemoteInput.SOURCE_FREE_FORM_INPUT)
        try {
            button.actionIntent.send(env.context, 0, filled)
        } catch (_: PendingIntent.CanceledException) {
            fail(FailReason.NOTHING_TO_REPLY) // The app took the notification away.
        }
        MessageStore.markRead(listOf(target.message.key))
    }

    private companion object {
        /** A longer one is an email, and each part is paid for. */
        const val MAX_PARTS = 3
    }
}
