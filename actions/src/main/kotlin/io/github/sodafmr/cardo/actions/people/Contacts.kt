package io.github.sodafmr.cardo.actions.people

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.Data
import android.telephony.PhoneNumberUtils
import io.github.sodafmr.cardo.actions.rows
import io.github.sodafmr.cardo.actions.shownName
import io.github.sodafmr.cardo.actions.text
import io.github.sodafmr.cardo.brain.match.Relation
import io.github.sodafmr.cardo.brain.schema.NumberLabel
import android.provider.ContactsContract.CommonDataKinds.Relation as RelationRow

/** [id] is the data row of the address book, which implies the contact. */
data class PhoneEntry(val id: Long, val digits: String, val label: NumberLabel, val primary: Boolean)

data class EmailEntry(val id: Long, val address: String, val primary: Boolean)

/** [birthday] is ISO: `1990-05-12`, or `--05-12` without the year. */
data class Contact(
    val id: Long,
    val name: String,
    val nicknames: List<String> = emptyList(),
    val phones: List<PhoneEntry> = emptyList(),
    val emails: List<EmailEntry> = emptyList(),
    val addresses: List<String> = emptyList(),
    val birthday: String? = null,
)

/** [family] is who the user's own card says their partner, mother and so on are, by name. */
data class AddressBook(val contacts: List<Contact>, val family: Map<Relation, String> = emptyMap(), val home: String? = null, val work: String? = null)

fun interface ContactSource {
    /** Needs the contacts permission. */
    fun load(): AddressBook
}

/** The phone's address book, read once and again after it changes. */
class AndroidContacts internal constructor(private val resolver: ContentResolver) : ContactSource {
    @Volatile private var cached: AddressBook? = null
    private var watching = false

    @Synchronized
    override fun load(): AddressBook {
        cached?.let { return it }
        if (!watching) {
            // Before reading, so that a change while reading is not missed.
            resolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI,
                true,
                object : ContentObserver(null) {
                    override fun onChange(selfChange: Boolean) {
                        cached = null
                    }
                },
            )
            watching = true
        }
        return read().also { cached = it }
    }

    private class Row(val id: Long, val contact: Long, val name: String?, val kind: String, val value: String?, val type: Int, val primary: Boolean)

    private fun read(): AddressBook {
        val contacts = rowsOf(Data.CONTENT_URI, KINDS).groupBy { it.contact }.map { (id, rows) -> contact(id, rows) }.filter { it.name.isNotEmpty() }
        val own = rowsOf(ContactsContract.Profile.CONTENT_URI.buildUpon().appendPath(ContactsContract.Contacts.Data.CONTENT_DIRECTORY).build(), OWN_KINDS)
        fun address(type: Int) = own.firstOrNull { it.kind == StructuredPostal.CONTENT_ITEM_TYPE && it.type == type }?.value
        val family = own.filter { it.kind == RelationRow.CONTENT_ITEM_TYPE }.mapNotNull { row -> RELATIONS[row.type]?.let { relation -> row.value?.let { relation to it } } }
        return AddressBook(contacts, family.toMap(), address(StructuredPostal.TYPE_HOME), address(StructuredPostal.TYPE_WORK))
    }

    // DATA1 is the value and DATA2 the type in every kind used here.
    private fun rowsOf(uri: android.net.Uri, kinds: List<String>): List<Row> =
        resolver.rows(
            uri,
            arrayOf(Data._ID, Data.CONTACT_ID, Data.DISPLAY_NAME_PRIMARY, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.IS_SUPER_PRIMARY),
            "${Data.MIMETYPE} IN (${kinds.joinToString { "?" }})",
            kinds.toTypedArray(),
            "${Data.CONTACT_ID}, ${Data._ID}",
        ) { Row(it.getLong(0), it.getLong(1), it.text(2), it.getString(3), it.text(4), it.getInt(5), it.getInt(6) != 0) }

    private fun contact(id: Long, rows: List<Row>): Contact {
        fun of(kind: String) = rows.filter { it.kind == kind && it.value != null }
        return Contact(
            id = id,
            name = shownName(rows.firstNotNullOfOrNull { it.name }.orEmpty()),
            nicknames = of(Nickname.CONTENT_ITEM_TYPE).map { it.value!! },
            phones = of(Phone.CONTENT_ITEM_TYPE).map { PhoneEntry(it.id, dialable(it.value!!), label(it.type), it.primary) }.filter { it.digits.any(Char::isDigit) },
            emails = of(Email.CONTENT_ITEM_TYPE).map { EmailEntry(it.id, it.value!!, it.primary) },
            addresses = of(StructuredPostal.CONTENT_ITEM_TYPE).map { it.value!! },
            birthday = of(Event.CONTENT_ITEM_TYPE).firstOrNull { it.type == Event.TYPE_BIRTHDAY }?.value?.let(::isoDay),
        )
    }

    private fun label(type: Int) =
        when (type) {
            Phone.TYPE_MOBILE -> NumberLabel.MOBILE
            Phone.TYPE_HOME -> NumberLabel.HOME
            Phone.TYPE_WORK, Phone.TYPE_WORK_MOBILE, Phone.TYPE_COMPANY_MAIN -> NumberLabel.WORK
            else -> NumberLabel.OTHER
        }

    companion object {
        @Volatile private var one: AndroidContacts? = null

        /** One for the whole app, so that the address book is read and kept once. */
        fun get(context: Context): AndroidContacts = one ?: synchronized(this) { one ?: AndroidContacts(context.applicationContext.contentResolver).also { one = it } }

        private val KINDS = listOf(StructuredName.CONTENT_ITEM_TYPE, Nickname.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE, StructuredPostal.CONTENT_ITEM_TYPE, Event.CONTENT_ITEM_TYPE)
        private val OWN_KINDS = listOf(RelationRow.CONTENT_ITEM_TYPE, StructuredPostal.CONTENT_ITEM_TYPE)
        private val RELATIONS = mapOf(
            RelationRow.TYPE_MOTHER to Relation.MOTHER,
            RelationRow.TYPE_FATHER to Relation.FATHER,
            RelationRow.TYPE_PARTNER to Relation.PARTNER,
            RelationRow.TYPE_DOMESTIC_PARTNER to Relation.PARTNER,
            RelationRow.TYPE_SPOUSE to Relation.PARTNER,
            RelationRow.TYPE_SISTER to Relation.SISTER,
            RelationRow.TYPE_BROTHER to Relation.BROTHER,
            RelationRow.TYPE_MANAGER to Relation.BOSS,
            RelationRow.TYPE_FRIEND to Relation.FRIEND,
        )
    }
}

private val STORED_DAY = Regex("(\\d{4}|-)-?(\\d{2})-?(\\d{2}).*")

/** Sync services store `19900512`, `1990-05-12T00:00:00Z` or `--0512` as well. */
internal fun isoDay(stored: String): String = STORED_DAY.matchEntire(stored)?.destructured?.let { (year, month, day) -> "$year-$month-$day" } ?: stored

/** What goes to the dialer: digits, `+`, `*`, `#` and pauses, without spaces or brackets. */
internal fun dialable(number: String): String = PhoneNumberUtils.stripSeparators(PhoneNumberUtils.convertKeypadLettersToDigits(number)).orEmpty()
