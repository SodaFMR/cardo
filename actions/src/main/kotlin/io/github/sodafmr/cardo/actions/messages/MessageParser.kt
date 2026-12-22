package io.github.sodafmr.cardo.actions.messages

import android.app.Notification
import android.app.Person
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Telephony
import android.service.notification.StatusBarNotification
import io.github.sodafmr.cardo.actions.appLabel
import io.github.sodafmr.cardo.actions.country
import io.github.sodafmr.cardo.actions.people.ContactSource
import io.github.sodafmr.cardo.actions.people.dialable
import io.github.sodafmr.cardo.actions.shownName
import io.github.sodafmr.cardo.brain.schema.IncomingMessage
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.UntrustedText
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Takes the messages out of a notification. Everything in it was written by somebody else. */
internal class MessageParser(private val context: Context, private val contacts: ContactSource) {
    fun messages(notification: StatusBarNotification): List<StoredMessage> {
        val content = notification.notification
        val app = appOf(notification.packageName, content) ?: return emptyList()
        if (notification.packageName == context.packageName) return emptyList()
        if (content.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT) != 0) return emptyList()

        val extras = content.extras
        val reply = replyButton(content)
        val label = context.appLabel(notification.packageName)
        fun stored(name: CharSequence, text: CharSequence, at: Long, group: String?, person: Person?): StoredMessage {
            val body = text.toString()
            val sender = Sender(app, shownName(name.toString()), numberOf(person), contactOf(person))
            val known = isKnown(sender)
            val message = IncomingMessage(
                key = "${notification.key}|$at|${(name.toString() + body).hashCode()}",
                app = app,
                appLabel = label,
                sender = UntrustedText(sender.name),
                text = if (VerificationCode.isIn(body, known)) null else UntrustedText(body),
                at = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()),
                canReply = reply != null,
                matched = known,
            )
            return StoredMessage(message, Instant.ofEpochMilli(at), notification.key, notification.packageName, sender, group, reply)
        }

        val title = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: extras.getCharSequence(Notification.EXTRA_TITLE)
        val chat = extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.let(Notification.MessagingStyle.Message::getMessagesFromBundleArray).orEmpty()
        if (chat.isNotEmpty()) {
            // Some apps name the group and do not mark it as one. Taking a chat for a group only means asking more.
            val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) || extras.containsKey(Notification.EXTRA_CONVERSATION_TITLE)
            val group = if (isGroup) UntrustedText(title?.toString().orEmpty()).shown else null
            // A message without a sender is one the user wrote.
            return chat.filter { it.senderPerson != null && !it.text.isNullOrBlank() }.map { stored(it.senderPerson?.name ?: title ?: label, it.text, it.timestamp, group, it.senderPerson) }
        }
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT)
        if (title.isNullOrBlank() || text.isNullOrBlank()) return emptyList()
        return listOf(stored(title, text, content.`when`.takeIf { it > 0 } ?: notification.postTime, null, null))
    }

    /** Any app can say that its notification is a message from Mum, so only the ones Cardo knows and the ones the user chose count. */
    private fun appOf(packageName: String, content: Notification): MessagingApp? {
        Messengers.appOf(packageName)?.let { return it }
        if (packageName == Telephony.Sms.getDefaultSmsPackage(context)) return MessagingApp.SMS
        if (packageName in MessageStore.followed()) return MessagingApp.ANY
        val app = when (content.category) {
            Notification.CATEGORY_EMAIL -> MessagingApp.EMAIL
            Notification.CATEGORY_MESSAGE -> MessagingApp.ANY
            else -> return null
        }
        if (packageName in MessageStore.allowed()) return app
        if (packageName != context.packageName) MessageStore.refuse(packageName)
        return null
    }

    private fun isKnown(sender: Sender): Boolean =
        try {
            contacts.load().contacts.any { sender.isContact(it, context.country) }
        } catch (_: SecurityException) {
            false // Without the address book, everybody is a stranger.
        }

    private fun numberOf(sender: Person?): String? = sender?.uri?.takeIf { it.startsWith("tel:") }?.removePrefix("tel:")?.let(::dialable)

    /** Some apps point at the row of the address book. */
    private fun contactOf(sender: Person?): Long? {
        val row = sender?.uri?.let(Uri::parse)?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT && it.authority == ContactsContract.AUTHORITY } ?: return null
        return try {
            ContactsContract.Contacts.lookupContact(context.contentResolver, row)?.let(ContentUris::parseId)
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun replyButton(content: Notification): Notification.Action? {
        val buttons = content.actions.orEmpty().toList() + Notification.WearableExtender(content).actions
        val typed = buttons.filter { button -> button.remoteInputs.orEmpty().any { it.allowFreeFormInput } }
        return typed.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY } ?: typed.firstOrNull()
    }
}

/** Codes to sign in or to pay. Cardo says that one arrived and never what it is. */
internal object VerificationCode {
    /** What looks like a code and is not: a price, a date. */
    private val OTHER_NUMBERS = Regex(
        "[€$£] ?\\d[\\d.,]*|\\d[\\d.,]* ?(?:[€$£]|(?:eur|usd|gbp|euros?|dollars?|pounds?|d[oó]lares|libras)\\b)|(?<!\\d)\\d{1,2}[-/]\\d{1,2}[-/](?:\\d{4}|\\d{2})(?!\\d)|(?<!\\d)\\d{4}-\\d{2}-\\d{2}(?!\\d)",
        RegexOption.IGNORE_CASE,
    )
    private val BETWEEN_DIGITS = Regex("(?<=\\d)(?:\\) ?|[ -])(?=\\d)")
    private val NUMBER = Regex("(?<![\\p{L}\\d+])(?:[A-Z]{1,3}-?)?(\\d{4,8})(?![\\p{L}\\d])")

    /** Capitals and digits together, such as `K7F-9QX`. */
    private val MIXED = Regex("(?<![\\p{L}\\d])(?=[A-Z0-9-]*\\d)(?=[A-Z0-9-]*[A-Z])[A-Z0-9]{2,5}-?[A-Z0-9]{2,5}(?![\\p{L}\\d])")
    private val SPELLED = Regex(
        "(?:(?<!\\p{L})(?:zero|oh|one|two|three|four|five|six|seven|eight|nine|cero|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve)(?!\\p{L})[\\s,.-]*){4,}",
        RegexOption.IGNORE_CASE,
    )
    private val YEAR = Regex("(?:19|20)\\d{2}")
    private val ABOUT_A_CODE = Regex(
        "(?<!\\p{L})(?:codes?|c[oó]digos?|claves?|pin|otp|passcode|password|contraseña|token|verif\\p{L}+|autentic\\p{L}+|authentic\\p{L}+|autori[sz]\\p{L}+|authori[sz]\\p{L}+|confirm\\p{L}*|security|seguridad|" +
            "one-time|un solo uso|2fa|log ?in|sign ?in|inici\\p{L}+ (?:de )?sesi[oó]n|firmar|firma|approve|transfer\\p{L}*|compra|no l[oa] compartas|(?:don['’]?t|do not|never) share)(?!\\p{L})",
        RegexOption.IGNORE_CASE,
    )

    /** [known] = the sender is in the address book. A stranger who sends a bare number sends a code more often than not. */
    fun isIn(text: String, known: Boolean): Boolean {
        val rest = text.replace(OTHER_NUMBERS, " ").replace(BETWEEN_DIGITS, "")
        val numbers = NUMBER.findAll(rest).map { it.groupValues[1] }.toList()
        val spelled = SPELLED.containsMatchIn(rest)
        return if (ABOUT_A_CODE.containsMatchIn(text)) numbers.isNotEmpty() || spelled || MIXED.containsMatchIn(rest) else !known && (spelled || numbers.any { !YEAR.matches(it) })
    }
}
