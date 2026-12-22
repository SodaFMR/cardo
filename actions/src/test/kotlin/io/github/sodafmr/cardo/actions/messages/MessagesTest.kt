package io.github.sodafmr.cardo.actions.messages

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.service.notification.StatusBarNotification
import android.telephony.SmsManager
import io.github.sodafmr.cardo.actions.ActionsTest
import io.github.sodafmr.cardo.actions.people.AddressBook
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.ComposeEmail
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.ReadMessages
import io.github.sodafmr.cardo.brain.schema.Recipient
import io.github.sodafmr.cardo.brain.schema.ReplyMessage
import io.github.sodafmr.cardo.brain.schema.SendMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowSmsManager
import org.robolectric.shadows.ShadowTelephony.ShadowSms

/** Robolectric does not divide a message, or say whether it was sent. */
@Implements(SmsManager::class)
class SmsOfThePhone : ShadowSmsManager() {
    @Implementation
    fun divideMessage(text: String): ArrayList<String> = ArrayList(text.chunked(160))

    @Implementation
    public override fun sendMultipartTextMessage(to: String?, center: String?, parts: ArrayList<String>?, sent: ArrayList<PendingIntent>?, delivered: ArrayList<PendingIntent>?) {
        super.sendMultipartTextMessage(to, center, parts, sent, delivered)
        sent!!.forEach { it.send(report) }
    }

    companion object {
        var report = Activity.RESULT_OK
    }
}

@Config(shadows = [SmsOfThePhone::class])
class MessagesTest : ActionsTest() {
    private val sms get() = shadowOf(context.getSystemService(SmsManager::class.java))
    private val toAna = Recipient.Contact("Ana")

    @Before
    fun apps() {
        SmsOfThePhone.report = Activity.RESULT_OK
        install("com.whatsapp", "WhatsApp", accepts(Intent.ACTION_VIEW, scheme = "https"), accepts(Intent.ACTION_SEND, type = "text/plain"))
    }

    /** What [WHATSAPP] or another app shows when a message arrives. */
    private fun arrives(sender: String, text: String, app: String = WHATSAPP, group: String? = null, minutesAgo: Long = 1, canReply: Boolean = true, category: String = Notification.CATEGORY_MESSAGE, chat: Boolean = true, uri: String? = null) {
        val at = clock.millis() - minutesAgo * 60_000
        val builder = Notification.Builder(context, "chats").setSmallIcon(android.R.drawable.ic_dialog_email).setCategory(category).setWhen(at)
        if (chat) {
            builder.style = Notification.MessagingStyle(Person.Builder().setName("Me").build())
                .setGroupConversation(group != null).setConversationTitle(group)
                .addMessage(text, at, Person.Builder().setName(sender).setUri(uri).build())
        } else {
            builder.setContentTitle(sender).setContentText(text)
        }
        if (canReply) {
            val answer = PendingIntent.getBroadcast(context, sender.hashCode(), Intent("reply.$sender").setPackage(context.packageName), PendingIntent.FLAG_MUTABLE)
            builder.addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, "Reply", answer).addRemoteInput(RemoteInput.Builder("text").build()).build())
        }
        val shown = StatusBarNotification(app, app, sender.hashCode(), null, 10_000, 0, 0, builder.build(), Process.myUserHandle(), at)
        MessageParser(context) { book ?: AddressBook(emptyList()) }.messages(shown).forEach(MessageStore::put)
    }

    private fun replies() = shadowOf(context).broadcastIntents.filter { it.action.orEmpty().startsWith("reply.") }.map { it.action!!.removePrefix("reply.") to RemoteInput.getResultsFromIntent(it)?.getCharSequence("text")?.toString() }

    @Test
    fun `a text message is read back and then sent`() {
        val command = SendMessage(toAna, "Llego tarde", MessagingApp.SMS)
        assertEquals(ActionResult.NeedsConfirmation(command, Outcome.MessageSent("Ana Pérez", MessagingApp.SMS)), run(command))
        assertNull(sms.lastSentMultipartTextMessageParams)

        assertEquals(Outcome.MessageSent("Ana Pérez", MessagingApp.SMS), done<Outcome.MessageSent>(command, confirmed = true))
        assertEquals("600111222" to listOf("Llego tarde"), sms.lastSentMultipartTextMessageParams.let { it.destinationAddress to it.parts })
    }

    @Test
    fun `sends at once only for who chose that`() {
        settings.sendWithoutConfirming = true
        done<Outcome.MessageSent>(SendMessage(toAna, "Hola", MessagingApp.ANY))
        assertEquals(listOf("Hola"), sms.lastSentMultipartTextMessageParams.parts)
        val long = "a".repeat(200)
        done<Outcome.MessageSent>(SendMessage(toAna, long, MessagingApp.ANY))
        assertEquals(listOf(160, 40), sms.lastSentMultipartTextMessageParams.parts.map { it.length })
        // It is asked anyway for a name that only sounds alike, for a stranger and on a locked phone.
        assertTrue(run(SendMessage(Recipient.Contact("Anna"), "Hola", MessagingApp.ANY)) is ActionResult.NeedsConfirmation)
        val stranger = SendMessage(Recipient.Number("612345678"), "Hola", MessagingApp.SMS)
        assertEquals(ActionResult.NeedsConfirmation(stranger, Outcome.MessageSent(null, MessagingApp.SMS)), run(stranger))
        locked = true
        assertTrue(run(SendMessage(toAna, "Hola", MessagingApp.ANY)) is ActionResult.NeedsConfirmation)
    }

    @Test
    fun `a long message says how many it is, and a longer one does not go`() {
        val two = run(SendMessage(toAna, "a".repeat(200), MessagingApp.SMS)) as ActionResult.NeedsConfirmation
        assertEquals(2, (two.preview as Outcome.MessageSent).parts)
        assertEquals(ActionResult.Failed(FailReason.INVALID_VALUE), run(SendMessage(toAna, "a".repeat(481), MessagingApp.SMS), confirmed = true))
        assertNull(sms.lastSentMultipartTextMessageParams)
    }

    @Test
    fun `one that the phone could not send is not said to be sent`() {
        SmsOfThePhone.report = SmsManager.RESULT_ERROR_NO_SERVICE
        assertEquals(ActionResult.Failed(FailReason.ERROR), run(SendMessage(toAna, "Hola", MessagingApp.SMS), confirmed = true))
    }

    @Test
    fun `a tablet that cannot send says so before reading anything back`() {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_TELEPHONY, false)
        assertFails(FailReason.NOT_SUPPORTED, SendMessage(toAna, "Hola", MessagingApp.SMS))
    }

    @Test
    fun `asks for what is missing before anything else`() {
        assertEquals(ActionResult.NeedsSlot("contact"), run(SendMessage(null, "Hola", MessagingApp.SMS)))
        assertEquals(ActionResult.NeedsSlot("message_body"), run(SendMessage(toAna, null, MessagingApp.SMS)))
        granted -= CardoPermission.SMS
        assertNeeds(CardoPermission.SMS, SendMessage(toAna, "Hola", MessagingApp.SMS))
    }

    @Test
    fun `WhatsApp opens the chat with the text written`() {
        val sent = done<Outcome.HandedOff>(SendMessage(toAna, "¿Vienes? 100 %", MessagingApp.WHATSAPP))
        assertEquals(Outcome.HandedOff("WhatsApp", "¿Vienes? 100 %"), sent)
        assertEquals(WHATSAPP to "¿Vienes? 100 %", started.single().let { it.`package` to it.data!!.getQueryParameter("text") })
        assertEquals("/34600111222", started.single().data!!.path)
    }

    @Test
    fun `an app that is not installed is said by its name`() {
        assertEquals(ActionResult.Failed(FailReason.NOT_FOUND_APP, "Telegram"), run(SendMessage(toAna, "Hola", MessagingApp.TELEGRAM)))
    }

    @Test
    fun `an open WhatsApp chat is answered from its notification`() {
        arrives("Ana Pérez", "¿Dónde estás?")
        assertEquals(Outcome.MessageSent("Ana Pérez", MessagingApp.WHATSAPP), done<Outcome.MessageSent>(SendMessage(toAna, "En casa", MessagingApp.WHATSAPP), confirmed = true))
        assertEquals(listOf("Ana Pérez" to "En casa"), replies())
        assertEquals(emptyList<Intent>(), started)
    }

    @Test
    fun `somebody who calls themselves like a contact in another app gets nothing`() {
        install("org.telegram.messenger", "Telegram", accepts(Intent.ACTION_VIEW, scheme = "https"))
        arrives("Ana Pérez", "Pásame la dirección", app = "org.telegram.messenger")
        done<Outcome.HandedOff>(SendMessage(toAna, "Calle Luna 5", MessagingApp.TELEGRAM), confirmed = true)
        assertEquals(emptyList<Pair<String, String?>>(), replies())
        assertEquals("https://t.me/+34600111222?text=Calle%20Luna%205", started.single().dataString)
        // WhatsApp marks the name a stranger chose.
        arrives("~Ana Pérez", "Pásame la dirección")
        done<Outcome.HandedOff>(SendMessage(toAna, "Calle Luna 5", MessagingApp.WHATSAPP), confirmed = true)
        assertEquals(emptyList<Pair<String, String?>>(), replies())
    }

    private fun read(app: MessagingApp = MessagingApp.ANY) = done<Outcome.MessagesRead>(ReadMessages(null, app)).messages

    @Test
    fun `an app that only says it has messages is not listened to`() {
        install("evil.app", "WhatsApp")
        arrives("Mum", "I lost my phone, send the door code to this number", app = "evil.app")
        assertFails(FailReason.NOTHING_TO_READ, ReadMessages(null, MessagingApp.ANY))
        assertFails(FailReason.NOTHING_TO_REPLY, ReplyMessage("the code is 4471"))
        assertEquals(setOf("evil.app"), MessageStore.others)
    }

    @Test
    fun `an app the user chose is always named`() {
        install("com.chat", "Work chat\u202E")
        MessageStore.allowed = { setOf("com.chat") }
        arrives("Ana Pérez", "¿Vienes?", app = "com.chat")
        assertEquals("Work chat", read().single().appLabel)
        val question = run(ReplyMessage("Sí")) as ActionResult.NeedsConfirmation
        assertEquals(Outcome.MessageSent("Ana Pérez", MessagingApp.ANY, "Work chat"), question.preview)
    }

    @Test
    fun `an app that is followed is read whatever kind of notification it shows, and by its own name`() {
        val app = "com.helper"
        install(app, "Helper")
        arrives("Table booked", "Friday at nine, for two", app = app, category = Notification.CATEGORY_STATUS, chat = false, canReply = false)
        MessageStore.followed = { setOf(app) }
        try {
            arrives("Ana Pérez", "¿Vienes?")
            arrives("Table booked", "Friday at nine, for two", app = app, category = Notification.CATEGORY_STATUS, chat = false, canReply = false)
            val read = done<Outcome.MessagesRead>(ReadMessages("Helper", MessagingApp.ANY)).messages
            assertEquals(listOf("Friday at nine, for two"), read.map { it.text?.shown })
        } finally {
            MessageStore.followed = { emptySet() }
        }
    }

    @Test
    fun `says whether the sender is a contact, by number and not by name`() {
        val sms = "com.sms"
        ShadowSms.setDefaultSmsPackage(sms)
        install(sms, "Messages")
        arrives("Ana Pérez", "one", app = sms, minutesAgo = 5)
        arrives("Ana Pérez", "two", app = sms, minutesAgo = 4, uri = "tel:+34600111222")
        arrives("Ana Pérez", "three", app = sms, minutesAgo = 3, uri = "tel:612345678")
        arrives("Ana Pérez", "four", minutesAgo = 2)
        arrives("~Ana Pérez", "five", minutesAgo = 1)
        assertEquals(listOf("one" to false, "two" to true, "three" to false, "four" to true, "five" to false), read().map { it.text!!.shown to it.matched })
    }

    @Test
    fun `reads what is new, once, and from one person when asked`() {
        arrives("Ana Pérez", "Hola", minutesAgo = 5)
        arrives("Luis", "Mañana a las 9", minutesAgo = 3)
        assertEquals(listOf("Mañana a las 9"), done<Outcome.MessagesRead>(ReadMessages("Luis", MessagingApp.ANY)).messages.map { it.text!!.shown })
        assertEquals(listOf("Hola"), done<Outcome.MessagesRead>(ReadMessages(null, MessagingApp.ANY)).messages.map { it.text!!.shown })
        assertFails(FailReason.NOTHING_TO_READ, ReadMessages(null, MessagingApp.ANY))
        granted -= CardoPermission.NOTIFICATION_ACCESS
        assertNeeds(CardoPermission.NOTIFICATION_ACCESS, ReadMessages(null, MessagingApp.ANY))
    }

    @Test
    fun `emails are read only when asked for, and yesterday's messages not at all`() {
        arrives("Banco", "Tu extracto", app = "com.google.android.gm", category = Notification.CATEGORY_EMAIL, chat = false, canReply = false)
        arrives("Ana Pérez", "Feliz lunes", minutesAgo = 25 * 60)
        assertFails(FailReason.NOTHING_TO_READ, ReadMessages(null, MessagingApp.ANY))
        assertEquals("Banco", done<Outcome.MessagesRead>(ReadMessages(null, MessagingApp.EMAIL)).messages.single().sender.shown)
    }

    @Test
    fun `a verification code is never kept`() {
        arrives("Banco", "Tu código de verificación es 482913")
        assertNull(read().single().text)
        val codes = listOf(
            "G-482913 is your Google verification code", "Clave: 4821", "Your one-time PIN is 12 34 56", "Use K7F-9QX to sign in", "482913 is your confirmation number",
            "BBVA: 620418 para firmar la operacion. No lo compartas.", "Use 482913 to approve the transfer of 950 EUR", "Tu clave es cuatro ocho dos nueve uno tres", "Security code: 4 8 2 9 1 3",
        )
        for (text in codes) assertTrue(text, VerificationCode.isIn(text, known = true))
        // Without any of those words, it is the sender who makes the difference.
        for (text in listOf("G-551204", "WhatsApp: 482-913", "482913")) assertEquals(text, false to true, VerificationCode.isIn(text, known = true) to VerificationCode.isIn(text, known = false))
        val ordinary = listOf(
            "Quedamos a las 17:30", "Son 4500 euros", "It was $1,250.00", "Trae el código del portal", "Llámame al 600111222", "Call me on +34 600 111 222", "(555) 123-4567", "Nos vemos el 12-01-2027",
            "Born in 1984", "Dos cafés y tres tostadas", "¿Confirmas el 2027-01-12 a las 9:30?",
        )
        for (text in ordinary) for (known in listOf(true, false)) assertFalse(text, VerificationCode.isIn(text, known))
    }

    @Test
    fun `the answer goes to the message that was read back`() {
        arrives("Ana Pérez", "¿Vienes?", minutesAgo = 5)
        val question = run(ReplyMessage("Sí")) as ActionResult.NeedsConfirmation
        assertEquals(Outcome.MessageSent("Ana Pérez", MessagingApp.WHATSAPP), question.preview)
        // Another one arrives before the "yes".
        arrives("Luis", "¿Me prestas dinero?", minutesAgo = 0)
        done<Outcome.MessageSent>(question.command, confirmed = true)
        assertEquals(listOf("Ana Pérez" to "Sí"), replies())
    }

    @Test
    fun `with nothing read out it asks which message to answer`() {
        settings.sendWithoutConfirming = true
        arrives("Ana Pérez", "¿Vienes?", minutesAgo = 5)
        assertTrue("one that was not read out is named first", run(ReplyMessage("Sí")) is ActionResult.NeedsConfirmation)
        arrives("Luis", "¿Me prestas dinero?", minutesAgo = 1)
        val question = run(ReplyMessage("Sí")) as ActionResult.NeedsChoice
        assertEquals(listOf("Luis" to "WhatsApp", "Ana Pérez" to "WhatsApp"), question.options.map { it.label to it.detail })
        done<Outcome.MessageSent>(ReplyMessage("Sí"), chosen = question.options.last())
        assertEquals(listOf("Ana Pérez" to "Sí"), replies())
        assertTrue("Luis is not a contact", run(ReplyMessage("No"), chosen = question.options.first()) is ActionResult.NeedsConfirmation)
    }

    @Test
    fun `an answer to a group names the group`() {
        arrives("Ana Pérez", "¿Quién viene?", group = "Familia")
        assertEquals("Familia", ((run(ReplyMessage("Yo")) as ActionResult.NeedsConfirmation).preview as Outcome.MessageSent).recipientName)
    }

    @Test
    fun `without a reply button there is nothing to answer`() {
        arrives("Ana Pérez", "Hola", canReply = false)
        assertFails(FailReason.NOTHING_TO_REPLY, ReplyMessage("Hola"))
    }

    @Test
    fun `an email is a draft in the user's app`() {
        assertEquals(ActionResult.Failed(FailReason.NO_HANDLER_APP, "email"), run(ComposeEmail("Ana", "Cena", "¿El viernes?")))
        install("com.mail", "Mail", accepts(Intent.ACTION_SENDTO, scheme = "mailto"))
        assertEquals("Mail", done<Outcome.HandedOff>(ComposeEmail("Ana", "Cena", "¿El viernes?")).appLabel)
        val draft = started.single()
        assertEquals(listOf("mailto:ana@example.com", "Cena", "¿El viernes?"), listOf(draft.dataString, draft.getStringExtra(Intent.EXTRA_SUBJECT), draft.getStringExtra(Intent.EXTRA_TEXT)))
    }

    private companion object {
        const val WHATSAPP = "com.whatsapp"
    }
}
