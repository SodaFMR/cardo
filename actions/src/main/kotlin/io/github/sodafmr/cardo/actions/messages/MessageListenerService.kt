package io.github.sodafmr.cardo.actions.messages

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Hears the notifications the user allowed Cardo to read, and keeps the messages among them for a day. */
class MessageListenerService : NotificationListenerService() {
    private val parser by lazy { MessageParser(this) }

    override fun onListenerConnected() {
        // What arrived while Cardo was not running.
        activeNotifications.orEmpty().forEach(::keep)
    }

    override fun onNotificationPosted(notification: StatusBarNotification) = keep(notification)

    override fun onNotificationRemoved(notification: StatusBarNotification) = MessageStore.markThreadRead(notification.key)

    private fun keep(notification: StatusBarNotification) {
        try {
            parser.messages(notification).forEach(MessageStore::put)
        } catch (_: RuntimeException) {
            // Another app wrote it: one that cannot be read is skipped, and must not stop the ones after it.
        }
    }
}
