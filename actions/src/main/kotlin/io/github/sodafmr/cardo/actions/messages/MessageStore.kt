package io.github.sodafmr.cardo.actions.messages

import android.app.Notification
import io.github.sodafmr.cardo.brain.schema.IncomingMessage
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import java.time.Duration
import java.time.Instant

/**
 * A message as its notification brought it. [thread] is the notification it came in, [group] the name of the group when it
 * was not sent to the user alone, [number] the sender's when the app gives it, and [reply] the app's own reply button.
 */
class StoredMessage(val message: IncomingMessage, val at: Instant, val thread: String, val packageName: String, val group: String? = null, val number: String? = null, val reply: Notification.Action? = null)

/** The messages of the last day, in memory only: nothing is written down, and a restart forgets them. */
object MessageStore {
    private val messages = LinkedHashMap<String, StoredMessage>()
    private val read = HashSet<String>()

    @Synchronized
    fun put(message: StoredMessage) {
        // The same message comes again every time its notification changes, perhaps with a newer reply button.
        messages[message.message.key] = message
    }

    /** Oldest first, without the ones already read. */
    @Synchronized
    fun unread(now: Instant, wanted: (StoredMessage) -> Boolean): List<StoredMessage> = recent(now).filter { it.message.key !in read && wanted(it) }

    @Synchronized
    fun markRead(keys: Collection<String>) {
        read += keys
    }

    /** The user saw them in the app itself. They can still be answered. */
    @Synchronized
    fun markThreadRead(thread: String) {
        read += messages.values.filter { it.thread == thread }.map { it.message.key }
    }

    @Synchronized
    fun find(now: Instant, wanted: (StoredMessage) -> Boolean): StoredMessage? = recent(now).lastOrNull(wanted)

    @Synchronized
    fun clear() {
        messages.clear()
        read.clear()
    }

    private fun recent(now: Instant): List<StoredMessage> {
        messages.values.removeAll { it.at < now - KEPT }
        read.retainAll(messages.keys)
        return messages.values.sortedBy { it.at }
    }

    /** Emails are only read when asked for as such. */
    internal fun StoredMessage.isFrom(app: MessagingApp): Boolean = if (app == MessagingApp.ANY) message.app != MessagingApp.EMAIL else message.app == app

    private val KEPT: Duration = Duration.ofHours(24)
}
