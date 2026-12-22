package io.github.sodafmr.cardo.actions.messages

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.sodafmr.cardo.actions.people.AndroidContacts
import java.util.concurrent.Executors

/** Hears the notifications the user allowed Cardo to read, and keeps the messages among them for a day. */
class MessageListenerService : NotificationListenerService() {
    private val parser by lazy { MessageParser(this, AndroidContacts.get(this)) }

    /** One at a time and away from the main thread, because the address book is read to know who wrote. */
    private val lane = Executors.newSingleThreadExecutor()

    override fun onListenerConnected() {
        // What arrived while Cardo was not running.
        val waiting = activeNotifications.orEmpty()
        lane.execute { waiting.forEach(::keep) }
    }

    override fun onNotificationPosted(notification: StatusBarNotification) = lane.execute { keep(notification) }

    override fun onNotificationRemoved(notification: StatusBarNotification) = lane.execute { MessageStore.markThreadRead(notification.key) }

    override fun onDestroy() {
        lane.shutdown()
        super.onDestroy()
    }

    private fun keep(notification: StatusBarNotification) {
        try {
            parser.messages(notification).forEach(MessageStore::put)
        } catch (_: RuntimeException) {
            // Another app wrote it: one that cannot be read is skipped, and must not stop the ones after it.
        }
    }
}
