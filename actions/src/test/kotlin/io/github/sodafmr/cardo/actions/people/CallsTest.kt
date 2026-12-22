package io.github.sodafmr.cardo.actions.people

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.media.AudioManager
import android.net.Uri
import android.provider.CallLog
import android.telecom.TelecomManager
import io.github.sodafmr.cardo.actions.ActionsTest
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.CallAction
import io.github.sodafmr.cardo.brain.schema.CallContact
import io.github.sodafmr.cardo.brain.schema.CallHistory
import io.github.sodafmr.cardo.brain.schema.CallLast
import io.github.sodafmr.cardo.brain.schema.CallLastKind
import io.github.sodafmr.cardo.brain.schema.CallNumber
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.ContactField
import io.github.sodafmr.cardo.brain.schema.ControlCall
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.NumberLabel
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.ShowContact
import java.time.Duration
import org.junit.Assert.assertEquals
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

class CallsTest : ActionsTest() {
    private val telecom get() = shadowOf(context.getSystemService(TelecomManager::class.java))
    private val placed get() = telecom.allOutgoingCalls.map { it.address.schemeSpecificPart }

    @Before
    fun phoneApp() = install("com.phone", "Phone", accepts(Intent.ACTION_DIAL, scheme = "tel"))

    @Test
    fun `calls a contact with one number at once`() {
        assertEquals(Outcome.CallStarted("Ana Pérez", "600111222", null), done<Outcome.CallStarted>(CallContact("Ana", null, speaker = true)))
        val call = telecom.onlyOutgoingCall
        assertEquals("600111222", call.address.schemeSpecificPart)
        assertTrue(call.extras.getBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE))
    }

    @Test
    fun `a name that only sounds alike is read out before the call`() {
        val command = CallContact("Anna", null, false)
        assertEquals(ActionResult.NeedsConfirmation(command, Outcome.CallStarted("Ana Pérez", "600111222", null)), run(command))
        assertEquals(emptyList<String>(), placed)
        done<Outcome.CallStarted>(command, confirmed = true)
        assertEquals(listOf("600111222"), placed)
    }

    @Test
    fun `the sound is let go of before the call starts`() {
        val seen = mutableListOf<Int>()
        beforeCall = { seen += placed.size }
        done<Outcome.CallStarted>(CallContact("Ana", null, false))
        assertEquals(listOf(0), seen)
        assertEquals(1, placed.size)
    }

    @Test
    fun `my mother is who the user's own card says`() {
        assertEquals("Carmen Díaz", done<Outcome.CallStarted>(CallContact("my mom", null, false)).name)
    }

    @Test
    fun `asks which number, and the answer alone is enough`() {
        val question = run(CallContact("Luis", null, false)) as ActionResult.NeedsChoice
        assertEquals("number_label" to listOf(NumberLabel.MOBILE, NumberLabel.WORK), question.slot to question.options.map { it.numberLabel })
        assertEquals(emptyList<String>(), placed)
        assertEquals("956000111", done<Outcome.CallStarted>(CallContact("Luis", null, false), chosen = question.options[1]).digits)
    }

    @Test
    fun `a said label picks the number`() {
        assertEquals("956000111", done<Outcome.CallStarted>(CallContact("Luis", NumberLabel.WORK, false)).digits)
    }

    @Test
    fun `asks which of two people`() {
        val question = run(CallContact("Marta", null, false)) as ActionResult.NeedsChoice
        assertEquals("contact" to setOf("Marta Ruiz", "Marta Soler"), question.slot to question.options.map { it.label }.toSet())
        assertEquals("Marta Soler", done<Outcome.CallStarted>(CallContact("Marta", null, false), chosen = question.options.single { it.label == "Marta Soler" }).name)
    }

    @Test
    fun `an unknown name is not guessed`() {
        assertFails(FailReason.NOT_FOUND_CONTACT, CallContact("Wolfgang", null, false))
        assertFails(FailReason.NO_NUMBER, CallContact("Fontanero", null, false))
        assertEquals(emptyList<String>(), placed)
    }

    @Test
    fun `a number is read back first`() {
        val command = CallNumber("600 111 222", false)
        assertEquals(ActionResult.NeedsConfirmation(command, Outcome.CallStarted("Ana Pérez", "600111222", null)), run(command))
        assertEquals(emptyList<String>(), placed)
        assertEquals(Outcome.CallStarted("Ana Pérez", "600111222", null), done<Outcome.CallStarted>(command, confirmed = true))
    }

    @Test
    fun `emergency numbers and line codes only open the dialer`() {
        granted -= CardoPermission.CALL_PHONE
        for (number in listOf("112", "091", "911", "*21*600111222#")) {
            started.clear()
            assertEquals(Outcome.HandedOff("Phone", number), done<Outcome.HandedOff>(CallNumber(number, false)))
            assertEquals(Intent.ACTION_DIAL to Uri.fromParts("tel", number, null), started.single().let { it.action to it.data })
        }
        assertEquals(emptyList<String>(), placed)
    }

    @Test
    fun `an emergency number saved as a contact is not called either`() {
        book = AddressBook(listOf(Contact(9, "Policía", phones = listOf(PhoneEntry(91, "091", NumberLabel.OTHER, false)))))
        assertEquals("091", done<Outcome.HandedOff>(CallContact("Policía", null, false)).query)
        assertEquals(emptyList<String>(), placed)
    }

    @Test
    fun `asks for the access that is missing`() {
        granted -= CardoPermission.CONTACTS
        assertNeeds(CardoPermission.CONTACTS, CallContact("Ana", null, false))
        granted += CardoPermission.CONTACTS
        granted -= CardoPermission.CALL_PHONE
        assertNeeds(CardoPermission.CALL_PHONE, CallContact("Ana", null, false))
        granted -= CardoPermission.CALL_LOG
        assertNeeds(CardoPermission.CALL_LOG, CallHistory(missedOnly = true))
    }

    @Test
    fun `a WhatsApp call opens the chat`() {
        assertFails(FailReason.NOT_SUPPORTED, CallContact("Ana", null, false, MessagingApp.WHATSAPP))
        install("com.whatsapp", "WhatsApp", accepts(Intent.ACTION_VIEW, scheme = "https"))
        assertEquals(Outcome.HandedOff("WhatsApp", "Ana Pérez"), done<Outcome.HandedOff>(CallContact("Ana", null, false, MessagingApp.WHATSAPP)))
        assertEquals("https://wa.me/34600111222", started.single().dataString)
        assertEquals(emptyList<String>(), placed)
    }

    @Test
    fun `answers, declines and only when it rings`() {
        assertFails(FailReason.NOT_FOUND, ControlCall(CallAction.ANSWER))
        context.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_RINGTONE
        granted -= CardoPermission.ANSWER_CALLS
        assertNeeds(CardoPermission.ANSWER_CALLS, ControlCall(CallAction.REJECT))
    }

    @Test
    fun `the log answers who called and calls back`() {
        CallLogProvider.rows.clear()
        Robolectric.buildContentProvider(CallLogProvider::class.java).create(CallLog.AUTHORITY)
        fun call(number: String, type: Int, hoursAgo: Long, presentation: Int = CallLog.Calls.PRESENTATION_ALLOWED) =
            CallLogProvider.rows.add(arrayOf(number, null, type, clock.millis() - Duration.ofHours(hoursAgo).toMillis(), presentation))
        call("", CallLog.Calls.MISSED_TYPE, 1, CallLog.Calls.PRESENTATION_RESTRICTED)
        call("+34600111222", CallLog.Calls.MISSED_TYPE, 2)
        call("956000111", CallLog.Calls.OUTGOING_TYPE, 3)
        call("600555666", CallLog.Calls.MISSED_TYPE, 24 * 9)

        assertEquals(listOf("", "+34600111222"), done<Outcome.CallHistoryListed>(CallHistory(missedOnly = true)).entries.map { it.digits })
        assertEquals(listOf("+34600111222"), done<Outcome.CallHistoryListed>(CallHistory(missedOnly = false, contact = "Ana")).entries.map { it.digits })
        assertEquals("+34600111222", agreed<Outcome.CallStarted>(CallLast(CallLastKind.CALL_BACK)).digits)
        assertEquals("956000111", agreed<Outcome.CallStarted>(CallLast(CallLastKind.REDIAL)).digits)
    }

    @Test
    fun `calling back asks about the number, and the yes is for that one`() {
        CallLogProvider.rows.clear()
        Robolectric.buildContentProvider(CallLogProvider::class.java).create(CallLog.AUTHORITY)
        fun missed(number: String, name: String?) = CallLogProvider.rows.add(0, arrayOf(number, name, CallLog.Calls.MISSED_TYPE, clock.millis(), CallLog.Calls.PRESENTATION_ALLOWED))
        // The name kept with the call is not one of the user's contacts.
        missed("+34806123123", "Mum\u202E" + "x".repeat(700))
        val question = run(CallLast(CallLastKind.CALL_BACK)) as ActionResult.NeedsConfirmation
        assertEquals(Outcome.CallStarted(null, "+34806123123", null, premium = true), question.preview)
        assertEquals(emptyList<String>(), placed)
        missed("600111222", null)
        assertEquals("+34806123123", done<Outcome.CallStarted>(question.command, confirmed = true).digits)
        assertEquals(listOf("+34806123123"), placed)
        val listed = done<Outcome.CallHistoryListed>(CallHistory(missedOnly = true)).entries.last().name!!
        assertEquals("Mum" + "x".repeat(57), listed)
    }

    @Test
    fun `premium numbers are told apart by country`() {
        for (number in listOf("806123123", "+34905123123", "0034807123123", "11888", "704123123", "+4490912345")) assertTrue(number, isPremium(number, "ES"))
        for (number in listOf("600111222", "956000111", "+34600111222", "112", "900100100")) assertFalse(number, isPremium(number, "ES"))
        assertTrue(isPremium("09098790000", "GB"))
        assertFalse(isPremium("0912345678", "ES"))
    }

    @Test
    fun `a contact with a premium number is asked about, and not called from a locked phone`() {
        book = AddressBook(listOf(Contact(9, "Tarot", phones = listOf(PhoneEntry(91, "806123123", NumberLabel.OTHER, false)))))
        val command = CallContact("Tarot", null, false)
        assertEquals(Outcome.CallStarted("Tarot", "806123123", null, premium = true), (run(command) as ActionResult.NeedsConfirmation).preview)
        locked = true
        assertEquals(ActionResult.NeedsUnlock(command), run(command, confirmed = true))
        assertEquals(emptyList<String>(), placed)
    }

    @Test
    fun `whose number it is`() = runBlocking {
        assertEquals(Callee.EMERGENCY, actions.callee("112"))
        for (number in listOf("600111222", "+34 600 111 222")) assertEquals(number, Callee.CONTACT, actions.callee(number))
        for (number in listOf("612345678", "806123123", "*21*600111222#", "")) assertEquals(number, Callee.OTHER, actions.callee(number))
    }

    @Test
    fun `an emergency on a locked phone opens Android's emergency dialer`() {
        locked = true
        done<Outcome.HandedOff>(CallNumber("112", false))
        assertEquals("com.android.phone.EmergencyDialer.DIAL" to "tel:112", started.single().let { it.action to it.dataString })
    }

    @Test
    fun `tells what the contact has`() {
        assertEquals(Outcome.ContactIs("Ana Pérez", ContactField.BIRTHDAY, listOf("1990-05-12")), done<Outcome.ContactIs>(ShowContact("Ana", ContactField.BIRTHDAY)))
        assertEquals(listOf("600333444", "956000111"), done<Outcome.ContactIs>(ShowContact("Luis", ContactField.PHONE)).values)
        assertEquals(emptyList<String>(), done<Outcome.ContactIs>(ShowContact("Luis", ContactField.EMAIL)).values)
    }
}

class CallLogProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor {
        assertEquals("${CallLog.Calls.DATE} DESC", order)
        return MatrixCursor(projection).also { cursor -> rows.forEach(cursor::addRow) }
    }

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

    companion object {
        val rows = mutableListOf<Array<Any?>>()
    }
}
