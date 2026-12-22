package io.github.sodafmr.cardo.actions.messages

import android.content.Intent
import android.net.Uri
import android.telephony.PhoneNumberUtils
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.isInstalled
import io.github.sodafmr.cardo.actions.open
import io.github.sodafmr.cardo.brain.schema.MessagingApp

/** The messaging apps Cardo knows by name, and how to open a chat in them. */
internal class Messengers(private val env: ActionEnv) {
    /**
     * Opens the chat with [digits] in [app] with [text] written and not sent: only the user can press send there.
     * Returns the name of the app, or null when it is not installed.
     */
    fun openChat(app: MessagingApp, digits: String, text: String?): String? {
        val target = PACKAGES.getValue(app).firstOrNull(env.context::isInstalled) ?: return null
        val international = PhoneNumberUtils.formatNumberToE164(digits, env.country)
        val chat = international?.let { chatLink(app, it, text) }?.setPackage(target)
        // Signal has no link that carries a text, and a number without a country cannot be in a link.
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text.orEmpty()).setPackage(target)
        val home = env.context.packageManager.getLaunchIntentForPackage(target)
        return listOfNotNull(chat, share.takeIf { text != null }, home).firstNotNullOfOrNull { env.open(it) }
    }

    /** [number] is `+` and digits. */
    private fun chatLink(app: MessagingApp, number: String, text: String?): Intent? {
        val link = when (app) {
            MessagingApp.WHATSAPP -> Uri.parse("https://wa.me/${number.drop(1)}")
            MessagingApp.TELEGRAM -> Uri.parse("https://t.me/$number")
            MessagingApp.SIGNAL -> if (text == null) Uri.parse("https://signal.me/#p/$number") else return null
            else -> return null
        }
        return Intent(Intent.ACTION_VIEW, if (text == null) link else link.buildUpon().appendQueryParameter("text", text).build())
    }

    companion object {
        private val PACKAGES = mapOf(
            MessagingApp.WHATSAPP to listOf("com.whatsapp", "com.whatsapp.w4b"),
            MessagingApp.TELEGRAM to listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"),
            MessagingApp.SIGNAL to listOf("org.thoughtcrime.securesms"),
        ).withDefault { emptyList() }

        /** Email is only ever read, so these are not opened. */
        private val EMAIL = setOf(
            "com.google.android.gm", "com.microsoft.office.outlook", "com.samsung.android.email.provider", "com.yahoo.mobile.client.android.mail",
            "ch.protonmail.android", "net.thunderbird.android", "com.fsck.k9", "eu.faircode.email",
        )

        fun appOf(packageName: String): MessagingApp? = PACKAGES.entries.firstOrNull { packageName in it.value }?.key ?: MessagingApp.EMAIL.takeIf { packageName in EMAIL }

        /** For the manifest's list of apps Cardo may see. */
        val packages: List<String> get() = PACKAGES.values.flatten()
    }
}
