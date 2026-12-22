package io.github.sodafmr.cardo.actions.clock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Everything the clock hears from outside: Android at the time of an alarm and after a restart, and the notification buttons. */
class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        SCOPE.launch {
            try {
                handle(context.applicationContext, intent)
            } finally {
                pending?.finish()
            }
        }
    }

    internal companion object {
        const val DUE = "io.github.sodafmr.cardo.clock.DUE"
        const val STOP = "io.github.sodafmr.cardo.clock.STOP"
        const val SNOOZE = "io.github.sodafmr.cardo.clock.SNOOZE"
        const val DONE = "io.github.sodafmr.cardo.clock.DONE"
        const val PAUSE = "io.github.sodafmr.cardo.clock.PAUSE"
        const val RESUME = "io.github.sodafmr.cardo.clock.RESUME"

        private val SCOPE = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        suspend fun handle(context: Context, intent: Intent) {
            val core = ClockCore.get(context)
            val id = intent.data?.schemeSpecificPart?.toLongOrNull()
            when (intent.action) {
                Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> core.restore()
                Intent.ACTION_BOOT_COMPLETED -> {
                    core.restore()
                    core.showWaitingReminders()
                }
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> core.restore(clockChanged = true)
                DUE -> id?.let { core.due(it) }
                STOP -> id?.let { core.stop(listOf(it)) }
                SNOOZE -> id?.let { core.snooze(listOf(it)) }
                DONE -> id?.let { Reminders.complete(core, listOf(it)) }
                PAUSE -> id?.let { Timers.pause(core, it) }
                RESUME -> id?.let { Timers.resume(core, it) }
            }
        }

        /** The [id] is in the address, so that every entry has an alarm and buttons of its own. */
        fun intent(context: Context, action: String, id: Long): Intent = Intent(action, Uri.fromParts("cardo-clock", "$id", null), context, ClockReceiver::class.java).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)

        fun button(context: Context, action: String, id: Long): PendingIntent = PendingIntent.getBroadcast(context, 0, intent(context, action, id), PendingIntent.FLAG_IMMUTABLE)
    }
}
