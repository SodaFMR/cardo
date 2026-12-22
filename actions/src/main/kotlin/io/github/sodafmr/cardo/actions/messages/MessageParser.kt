package io.github.sodafmr.cardo.actions.messages

import android.app.Notification
import android.app.Person
import android.content.Context
import android.provider.Telephony
import android.service.notification.StatusBarNotification
import io.github.sodafmr.cardo.actions.appLabel
import io.github.sodafmr.cardo.actions.people.dialable
import io.github.sodafmr.cardo.brain.schema.IncomingMessage
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.UntrustedText
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Takes the messages out of a notification. Everything in it was written by somebody else. */
internal class MessageParser(private val context: Context) {
    fun messages(notification: StatusBarNotification): List<StoredMessage> {
        val content = notification.notification
        val app = appOf(notification.packageName, content) ?: return emptyList()
        if (notification.packageName == context.packageName) return emptyList()
        if (content.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT) != 0) return emptyList()

        val extras = content.extras
        val reply = replyButton(content)
        val label = context.appLabel(notification.packageName)
        fun stored(sender: CharSequence, text: CharSequence, at: Long, group: String?, number: String?): StoredMessage {
            val body = text.toString()
            val message = IncomingMessage(
                key = "${notification.key}|$at|${(sender.toString() + body).hashCode()}",
                app = app,
                appLabel = label,
                sender = UntrustedText(sender.toString()),
                text = if (VerificationCode.isIn(body)) null else UntrustedText(body),
                at = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()),
                canReply = reply != null,
            )
            return StoredMessage(message, Instant.ofEpochMilli(at), notification.key, notification.packageName, group, number, reply)
        }

        val title = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: extras.getCharSequence(Notification.EXTRA_TITLE)
        val chat = extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.let(Notification.MessagingStyle.Message::getMessagesFromBundleArray).orEmpty()
        if (chat.isNotEmpty()) {
            // Some apps name the group and do not mark it as one. Taking a chat for a group only means asking more.
            val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) || extras.containsKey(Notification.EXTRA_CONVERSATION_TITLE)
            val group = if (isGroup) UntrustedText(title?.toString().orEmpty()).shown else null
            // A message without a sender is one the user wrote.
            return chat.filter { it.senderPerson != null && !it.text.isNullOrBlank() }.map { stored(it.senderPerson?.name ?: title ?: label, it.text, it.timestamp, group, numberOf(it.senderPerson)) }
        }
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT)
        if (title.isNullOrBlank() || text.isNullOrBlank()) return emptyList()
        return listOf(stored(title, text, content.`when`.takeIf { it > 0 } ?: notification.postTime, null, null))
    }

    private fun appOf(packageName: String, content: Notification): MessagingApp? =
        Messengers.appOf(packageName)
            ?: when {
                packageName == Telephony.Sms.getDefaultSmsPackage(context) -> MessagingApp.SMS
                content.category == Notification.CATEGORY_EMAIL -> MessagingApp.EMAIL
                content.category == Notification.CATEGORY_MESSAGE -> MessagingApp.ANY
                else -> null
            }

    private fun numberOf(sender: Person?): String? = sender?.uri?.takeIf { it.startsWith("tel:") }?.removePrefix("tel:")?.let(::dialable)

    private fun replyButton(content: Notification): Notification.Action? {
        val buttons = content.actions.orEmpty().toList() + Notification.WearableExtender(content).actions
        val typed = buttons.filter { button -> button.remoteInputs.orEmpty().any { it.allowFreeFormInput } }
        return typed.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY } ?: typed.firstOrNull()
    }
}

/** Codes to sign in or to pay. Cardo says that one arrived and never what it is. */
internal object VerificationCode {
    /** Four to eight digits, also split in two, or a mix of capitals and digits such as `G-4F7K2P`. */
    private val CODE = Regex("(?<![\\p{L}\\d])(?:\\d{4,8}|\\d{2,4}[ -]\\d{2,4}|[A-Z]{1,3}-\\d{4,8}|(?=[A-Z0-9-]*\\d)(?=[A-Z0-9-]*[A-Z])[A-Z0-9]{2,5}-?[A-Z0-9]{2,5})(?![\\p{L}\\d])")
    private val ABOUT_A_CODE = Regex(
        "\\b(?:codes?|c[oó]digos?|claves?|pin|otp|passcode|password|contraseña|token|verif\\w+|autentic\\w+|authentic\\w+|autoriz\\w+|authoriz\\w+|one-time|un solo uso|2fa|log ?in|sign ?in|inici\\w+ (?:de )?sesi[oó]n)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun isIn(text: String): Boolean = ABOUT_A_CODE.containsMatchIn(text) && CODE.containsMatchIn(text)
}
