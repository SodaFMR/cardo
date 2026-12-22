package io.github.sodafmr.cardo.actions.messages

import android.app.Notification
import io.github.sodafmr.cardo.actions.people.Contact
import io.github.sodafmr.cardo.actions.people.sameNumber
import io.github.sodafmr.cardo.brain.schema.IncomingMessage
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.text.Fold
import java.time.Duration
import java.time.Instant

/** Who an app says a message is from. [number] and [contactId], a row of the address book, are there when the app gives them. */
internal class Sender(val app: MessagingApp, val name: String, val number: String?, val contactId: Long?) {
    /**
     * Whether this is [contact]. Being called the same is not enough, because in most apps people choose the name they
     * show. WhatsApp is the exception: it shows the name of the address book, and for a stranger the number or the name
     * they chose with a `~` in front.
     */
    fun isContact(contact: Contact, country: String): Boolean =
        when {
            contactId != null -> contact.id == contactId
            number != null -> contact.phones.any { sameNumber(it.digits, number, country) }
            else -> app == MessagingApp.WHATSAPP && '~' !in name && Fold.key(name) == Fold.key(contact.name)
        }
}

/**
 * A message as its notification brought it. [thread] is the notification it came in, [group] the name of the group when it
 * was not sent to the user alone, and [reply] the app's own reply button.
 */
class StoredMessage internal constructor(
    val message: IncomingMessage,
    val at: Instant,
    val thread: String,
    val packageName: String,
    internal val sender: Sender,
    val group: String? = null,
    val reply: Notification.Action? = null,
)

/** The messages of the last day, in memory only: nothing is written down, and a restart forgets them. */
object MessageStore {
    private val messages = LinkedHashMap<String, StoredMessage>()
    private val read = HashSet<String>()
    private val refused = LinkedHashSet<String>()

    /** The apps, besides the ones Cardo knows, whose messages the user wants to hear. */
    @Volatile var allowed: () -> Set<String> = { emptySet() }

    /** Apps of which every notification counts as a message, whatever kind it says it is. */
    @Volatile var followed: () -> Set<String> = { emptySet() }

    /** Apps that have shown a message and are not in [allowed], for the user to choose from. */
    val others: Set<String> @Synchronized get() = refused.toSet()

    @Synchronized
    internal fun refuse(packageName: String) {
        refused += packageName
    }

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

    /** The last one of each chat, newest first. */
    @Synchronized
    fun chats(now: Instant, wanted: (StoredMessage) -> Boolean): List<StoredMessage> = recent(now).filter(wanted).reversed().distinctBy { it.thread }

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
