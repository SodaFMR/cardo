package io.github.sodafmr.cardo.actions.people

import android.content.ContentUris
import android.content.Intent
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.open
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.brain.match.Candidate
import io.github.sodafmr.cardo.brain.match.EntityMatcher
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.ContactField
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.NumberLabel
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.ShowContact
import io.github.sodafmr.cardo.brain.text.Fold

/** From here on a match is good enough to act on without asking. */
internal const val SURE = 0.85f

internal fun sameNumber(a: String, b: String, country: String): Boolean = a == b || (a.isNotEmpty() && b.isNotEmpty() && PhoneNumberUtils.areSamePhoneNumber(a, b, country))

/** Finds the person the user means, and asks when it could be more than one. */
internal class People(private val env: ActionEnv, private val source: ContactSource) {
    private fun book(): AddressBook {
        env.require(CardoPermission.CONTACTS)
        return source.load()
    }

    /** The address book when Cardo may read it; empty otherwise. */
    fun known(): AddressBook = if (env.permissions.has(CardoPermission.CONTACTS)) source.load() else AddressBook(emptyList())

    /**
     * The contact in [chosen], or the one called [query]. When several fit, those with [has] go first and are the only
     * ones offered. It stops with a question, or with the closest name when nothing is close enough.
     */
    fun find(query: String, chosen: Choice?, has: (Contact) -> Boolean): Contact {
        val book = book()
        chosen?.let { byChoice(it, book)?.let { found -> return found } }
        val scored = EntityMatcher(candidates(book), env.lang()).match(query, limit = 20)
        // "Ana" is the contact called Ana, when there is one, and not also Ana López.
        val bar = if (scored.firstOrNull()?.score == 1f) 1f else SURE
        val sure = scored.filter { it.score >= bar }.map { it.item }.distinctBy { Fold.key(it.name) to it.phones.map(PhoneEntry::digits) }
        if (sure.isEmpty()) fail(FailReason.NOT_FOUND_CONTACT, query, scored.firstOrNull()?.item?.name)
        val useful = sure.filter(has).ifEmpty { sure }
        if (useful.size > 1) {
            stop(ActionResult.NeedsChoice("contact", useful.take(MAX_CHOICES).map { Choice("$CONTACT${it.id}", it.name, it.phones.firstOrNull()?.digits ?: it.emails.firstOrNull()?.address) }))
        }
        return useful.single()
    }

    /**
     * True when the user picked [contact] or said a name of theirs as it is written. A recogniser writes many names wrong, so
     * one that only sounds alike is good enough to find somebody, and is read out before anything reaches that person.
     */
    fun saidAsWritten(query: String, contact: Contact, chosen: Choice?): Boolean =
        chosen != null || EntityMatcher(candidates(book()).filter { it.item.id == contact.id }, env.lang()).match(query).any { it.score > SURE }

    private fun candidates(book: AddressBook): List<Candidate<Contact>> {
        val family = book.family.entries.groupBy({ Fold.key(it.value) }, { it.key })
        return book.contacts.map { Candidate(it, listOf(it.name) + it.nicknames, family[Fold.key(it.name)].orEmpty().toSet()) }
    }

    private fun byChoice(chosen: Choice, book: AddressBook): Contact? {
        val id = chosen.id.substringAfter(':').toLongOrNull() ?: return null
        return when (chosen.id.substringBefore(':') + ":") {
            CONTACT -> book.contacts.firstOrNull { it.id == id }
            PHONE -> book.contacts.firstOrNull { contact -> contact.phones.any { it.id == id } }
            EMAIL -> book.contacts.firstOrNull { contact -> contact.emails.any { it.id == id } }
            else -> null
        }
    }

    /** The number to use: the one in [chosen], the one with [label], the main one, or the only one. */
    fun phone(contact: Contact, label: NumberLabel?, chosen: Choice?, preferMobile: Boolean = false): PhoneEntry {
        contact.phones.firstOrNull { "$PHONE${it.id}" == chosen?.id }?.let { return it }
        val distinct = contact.phones.sortedByDescending { it.primary }.fold(emptyList<PhoneEntry>()) { kept, phone ->
            if (kept.any { sameNumber(it.digits, phone.digits) }) kept else kept + phone
        }
        if (distinct.isEmpty()) fail(FailReason.NO_NUMBER, contact.name)
        val asked = distinct.filter { it.label == label }.ifEmpty { distinct }
        asked.singleOrNull()?.let { return it }
        asked.firstOrNull { it.primary }?.let { return it }
        if (preferMobile) asked.singleOrNull { it.label == NumberLabel.MOBILE }?.let { return it }
        stop(ActionResult.NeedsChoice("number_label", asked.take(MAX_CHOICES).map { Choice("$PHONE${it.id}", contact.name, it.digits, it.label) }))
    }

    fun email(contact: Contact, chosen: Choice?): EmailEntry? {
        contact.emails.firstOrNull { "$EMAIL${it.id}" == chosen?.id }?.let { return it }
        val distinct = contact.emails.sortedByDescending { it.primary }.distinctBy { it.address.lowercase() }
        if (distinct.size < 2 || distinct.first().primary) return distinct.firstOrNull()
        stop(ActionResult.NeedsChoice("contact", distinct.take(MAX_CHOICES).map { Choice("$EMAIL${it.id}", contact.name, it.address) }))
    }

    fun nameOf(number: String): String? = known().contacts.firstOrNull { contact -> contact.phones.any { sameNumber(it.digits, number) } }?.name

    fun sameNumber(a: String, b: String): Boolean = sameNumber(a, b, env.country)

    /** True when [term] is somebody in the address book, so that it is not looked up on the internet. */
    fun isContact(term: String): Boolean {
        val key = Fold.key(term)
        return known().contacts.any { contact -> (contact.nicknames + contact.name).any { Fold.key(it) == key } }
    }

    fun show(command: ShowContact, chosen: Choice?): ActionResult {
        val query = command.contact ?: stop(ActionResult.NeedsSlot("contact"))
        val field = command.field
        val contact = find(query, chosen) { field == null || values(it, field).isNotEmpty() }
        if (field == null) {
            val card = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contact.id))
            return ActionResult.Done(Outcome.HandedOff(env.open(card) ?: fail(FailReason.NO_HANDLER_APP), contact.name))
        }
        return ActionResult.Done(Outcome.ContactIs(contact.name, field, values(contact, field)))
    }

    private fun values(contact: Contact, field: ContactField): List<String> =
        when (field) {
            ContactField.PHONE -> contact.phones.sortedByDescending { it.primary }.map { it.digits }.fold(emptyList()) { kept, n -> if (kept.any { sameNumber(it, n) }) kept else kept + n }
            ContactField.EMAIL -> contact.emails.sortedByDescending { it.primary }.map { it.address }.distinctBy { it.lowercase() }
            ContactField.ADDRESS -> contact.addresses.distinct()
            ContactField.BIRTHDAY -> listOfNotNull(contact.birthday)
        }

    companion object {
        const val CONTACT = "contact:"
        const val PHONE = "phone:"
        const val EMAIL = "email:"
        const val MAX_CHOICES = 5
    }
}
