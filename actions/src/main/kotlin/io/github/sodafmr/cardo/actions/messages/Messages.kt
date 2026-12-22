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
import io.github.sodafmr.cardo.brain.text.Fold

internal class Messages(private val env: ActionEnv, private val people: People, private val calls: Calls, private val messengers: Messengers, private val sms: SmsSender) {
    suspend fun send(command: SendMessage, chosen: Choice?, confirmed: Boolean): ActionResult {
        val recipient = command.recipient ?: stop(ActionResult.NeedsSlot("contact"))
        val body = command.body?.ifBlank { null } ?: stop(ActionResult.NeedsSlot("message_body"))
        val contact = (recipient as? Recipient.Contact)?.let { who -> people.find(who.name, chosen) { it.phones.isNotEmpty() } }
        val app = command.app
        if (app == MessagingApp.EMAIL) return email(ComposeEmail((recipient as? Recipient.Contact)?.name, null, body), chosen)

        openThread(contact, app)?.let { thread ->
            if (!confirmed && !env.settings.sendWithoutConfirming) return ActionResult.NeedsConfirmation(command, Outcome.MessageSent(contact?.name, thread.message.app))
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
        val sent = Outcome.MessageSent(contact?.name ?: people.nameOf(digits), MessagingApp.SMS)
        if (!confirmed && !env.settings.sendWithoutConfirming) return ActionResult.NeedsConfirmation(command, sent)
        if (!sms.send(digits, body)) fail(FailReason.ERROR)
        return Done(sent)
    }

    fun read(command: ReadMessages): ActionResult {
        env.require(CardoPermission.NOTIFICATION_ACCESS)
        val waiting = MessageStore.unread(env.clock.instant()) { it.isFrom(command.app) }
        val wanted = command.contact?.let { name ->
            EntityMatcher(waiting.map { Candidate(it, listOfNotNull(it.message.sender.shown, it.group)) }, env.lang())
                .match(name, limit = waiting.size).filter { it.score >= SURE }.map { it.item }.sortedBy { it.at }
        } ?: waiting
        if (wanted.isEmpty()) fail(FailReason.NOTHING_TO_READ)
        MessageStore.markRead(wanted.map { it.message.key })
        return Done(Outcome.MessagesRead(wanted.map { it.message }))
    }

    fun reply(command: ReplyMessage, confirmed: Boolean): ActionResult {
        env.require(CardoPermission.NOTIFICATION_ACCESS)
        val now = env.clock.instant()
        val target = MessageStore.find(now) { it.reply != null && (command.target == null || it.message.key == command.target) } ?: fail(FailReason.NOTHING_TO_REPLY)
        val body = command.body?.ifBlank { null } ?: stop(ActionResult.NeedsSlot("message_body"))
        // To a group, the answer goes to everybody in it, so its name is the one to read back.
        val sent = Outcome.MessageSent(target.group ?: target.message.sender.shown, target.message.app)
        if (!confirmed && !env.settings.sendWithoutConfirming) {
            // The message is fixed now: one that arrives before the "yes" must not take the answer.
            return ActionResult.NeedsConfirmation(command.copy(target = target.message.key), sent)
        }
        reply(target, body)
        return Done(sent)
    }

    fun email(command: ComposeEmail, chosen: Choice?): ActionResult {
        val address = command.recipient?.let { who -> if ('@' in who) who else people.email(people.find(who, chosen) { it.emails.isNotEmpty() }, chosen)?.address }
        val draft = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(address.orEmpty(), "@")))
        command.subject?.let { draft.putExtra(Intent.EXTRA_SUBJECT, it) }
        command.body?.let { draft.putExtra(Intent.EXTRA_TEXT, it) }
        return Done(Outcome.HandedOff(env.open(draft) ?: fail(FailReason.NO_HANDLER_APP, "email"), command.subject))
    }

    /**
     * A chat with [contact] alone that can be answered from its notification. Being called the same is not enough,
     * because in most apps people choose the name they show; the number has to match. WhatsApp is the exception, as it
     * shows the name of the address book or, for a stranger, the number.
     */
    private fun openThread(contact: Contact?, app: MessagingApp): StoredMessage? {
        if (contact == null || app == MessagingApp.SMS || !env.permissions.has(CardoPermission.NOTIFICATION_ACCESS)) return null
        return MessageStore.find(env.clock.instant()) { stored ->
            stored.reply != null && stored.group == null && stored.isFrom(app) && stored.message.app != MessagingApp.ANY &&
                (stored.number?.let { number -> contact.phones.any { people.sameNumber(it.digits, number) } }
                    ?: (stored.message.app == MessagingApp.WHATSAPP && Fold.key(stored.message.sender.shown) == Fold.key(contact.name)))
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
}
