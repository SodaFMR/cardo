package io.github.sodafmr.cardo.actions.people

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import io.github.sodafmr.cardo.brain.match.Relation
import io.github.sodafmr.cardo.brain.schema.NumberLabel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ContactsTest {
    @Test
    fun `reads the address book and the user's own card once`() {
        Robolectric.buildContentProvider(ContactsProvider::class.java).create(ContactsContract.AUTHORITY)
        ContactsProvider.reads = 0
        val contacts = AndroidContacts(RuntimeEnvironment.getApplication().contentResolver)
        val book = contacts.load()

        val ana = Contact(
            7, "Ana Pérez", listOf("Anita"),
            listOf(PhoneEntry(3, "+34600111222", NumberLabel.MOBILE, true), PhoneEntry(4, "956000111", NumberLabel.WORK, false)),
            listOf(EmailEntry(5, "ana@example.com", false)), listOf("Calle Sol 3"), "--05-12",
        )
        assertEquals(AddressBook(listOf(ana), mapOf(Relation.MOTHER to "Carmen"), home = "Calle Luna 5", work = null), book)
        contacts.load()
        assertEquals("one read of the contacts and one of the user's card", 2, ContactsProvider.reads)
    }

    @Test
    fun `birthdays become ISO dates`() {
        for ((stored, iso) in listOf("1990-05-12" to "1990-05-12", "19900512" to "1990-05-12", "--05-12" to "--05-12", "--0512" to "--05-12", "1990-05-12T00:00:00.000Z" to "1990-05-12", "May 12" to "May 12")) {
            assertEquals(iso, isoDay(stored))
        }
    }
}

class ContactsProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor {
        reads++
        val cursor = MatrixCursor(projection)
        fun row(id: Long, kind: String, value: String?, type: Int, primary: Int = 0, contact: Long = 7, name: String = "Ana Pérez") {
            if (kind in args!!) cursor.addRow(arrayOf<Any?>(id, contact, name, kind, value, type, primary))
        }
        if ("profile" in uri.pathSegments) {
            row(90, ContactsContract.CommonDataKinds.Relation.CONTENT_ITEM_TYPE, "Carmen", ContactsContract.CommonDataKinds.Relation.TYPE_MOTHER)
            row(91, StructuredPostal.CONTENT_ITEM_TYPE, "Calle Luna 5", StructuredPostal.TYPE_HOME)
        } else {
            row(1, StructuredName.CONTENT_ITEM_TYPE, "Ana Pérez", 0)
            row(2, Nickname.CONTENT_ITEM_TYPE, "Anita", 0)
            row(3, Phone.CONTENT_ITEM_TYPE, "+34 600 111 222", Phone.TYPE_MOBILE, primary = 1)
            row(4, Phone.CONTENT_ITEM_TYPE, "(956) 000-111", Phone.TYPE_WORK)
            row(5, Email.CONTENT_ITEM_TYPE, "ana@example.com", Email.TYPE_HOME)
            row(6, StructuredPostal.CONTENT_ITEM_TYPE, "Calle Sol 3", StructuredPostal.TYPE_HOME)
            row(8, Event.CONTENT_ITEM_TYPE, "--0512", Event.TYPE_BIRTHDAY)
        }
        return cursor
    }

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

    companion object {
        var reads = 0
    }
}
