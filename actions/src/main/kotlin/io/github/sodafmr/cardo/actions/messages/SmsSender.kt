package io.github.sodafmr.cardo.actions.messages

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.telephony.SmsManager
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Sends text messages through the phone. Android keeps a copy in the user's messages app. */
class SmsSender(private val context: Context) {
    /** False on a tablet without a phone in it, where Android may take the message and do nothing. */
    val works: Boolean get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    /** How many text messages [text] takes. */
    fun parts(text: String): Int = context.getSystemService(SmsManager::class.java).divideMessage(text).size

    /** False when the phone says that it could not send it. No answer in time counts as sent: the phone goes on trying. */
    suspend fun send(digits: String, text: String): Boolean {
        val sms = context.getSystemService(SmsManager::class.java)
        val parts = sms.divideMessage(text)
        val left = AtomicInteger(parts.size)
        val sent = CompletableDeferred<Boolean>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (resultCode != Activity.RESULT_OK) sent.complete(false) else if (left.decrementAndGet() == 0) sent.complete(true)
            }
        }
        val action = "${context.packageName}.SMS_SENT.${UUID.randomUUID()}"
        context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        try {
            val reports = parts.indices.map { PendingIntent.getBroadcast(context, it, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT) }
            sms.sendMultipartTextMessage(digits, null, parts, ArrayList(reports), null)
            return withTimeoutOrNull(REPORT_MILLIS) { sent.await() } ?: true
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    private companion object {
        const val REPORT_MILLIS = 8_000L
    }
}
