package io.github.sodafmr.cardo.actions.clock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.DateUtils
import io.github.sodafmr.cardo.actions.AppScreens
import io.github.sodafmr.cardo.actions.R
import io.github.sodafmr.cardo.actions.store.Label
import io.github.sodafmr.cardo.brain.Lang
import java.time.Clock
import java.time.LocalDateTime
import java.util.Date
import java.util.Locale

/** [Context] with the texts of the language chosen in Cardo, which can be other than the phone's. */
internal fun Context.speaking(lang: Lang): Context = createConfigurationContext(Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(if (lang == Lang.ES) "es" else "en")) })

/** The notifications of the clock. The user's words are never on a locked screen: Android shows the public version there. */
internal class ClockNotices(private val context: Context, private val clock: Clock) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun cancel(id: Long) = manager.cancel(TAG, id.toInt())

    /** Shown by the ringing service, and the way to the ringing screen. */
    fun ringing(entry: Entry?, label: String?, lang: Lang): Notification = ringing(RINGING, entry, label, lang)

    /** For when the service cannot run: the same, and its channel has the sound. */
    fun ringAloud(id: Long, label: String?, lang: Lang) {
        val notification = ringing(RINGING_ALOUD, ClockCore.get(context)[id], label, lang)
        notification.flags = notification.flags or Notification.FLAG_INSISTENT
        manager.notify(TAG, id.toInt(), notification)
    }

    private fun ringing(channel: String, entry: Entry?, label: String?, lang: Lang): Notification {
        val words = channels(lang)
        val timer = entry?.kind == Kind.TIMER
        val title = words.getString(if (timer) R.string.timer_done else R.string.alarm)
        val time = time(words, clock.millis())
        val screen = PendingIntent.getActivity(context, 0, Intent(context, RingingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        fun build(text: String) =
            builder(channel, words).setContentTitle(title).setContentText(text).setCategory(Notification.CATEGORY_ALARM).setOngoing(true)
                .setFullScreenIntent(screen, true).setContentIntent(screen)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .apply {
                    if (entry != null) {
                        addAction(button(words.getString(R.string.stop), ClockReceiver.STOP, entry.id, free = true))
                        addAction(button(words.getString(if (timer) R.string.one_more_minute else R.string.snooze), ClockReceiver.SNOOZE, entry.id, free = true))
                    }
                }
        return build(label ?: time).setPublicVersion(build(time).build()).build()
    }

    fun reminder(id: Long, label: Label?, lang: Lang) {
        val words = channels(lang)
        fun build(title: String) =
            builder(REMINDERS, words).setContentTitle(title).setCategory(Notification.CATEGORY_REMINDER).setAutoCancel(true)
                .setContentIntent(AppScreens.open(context, AppScreens.SHOW_REMINDERS))
                .addAction(button(words.getString(R.string.done), ClockReceiver.DONE, id))
                .addAction(button(words.getString(R.string.snooze), ClockReceiver.SNOOZE, id))
        val generic = words.getString(R.string.reminder)
        val full = build(label?.text ?: generic)
        if (label != null) full.setContentText(generic)
        manager.notify(TAG, id.toInt(), full.setPublicVersion(build(generic).build()).build())
    }

    fun missed(entry: Entry, at: LocalDateTime, lang: Lang) {
        val words = channels(lang)
        val time = time(words, at.atZone(clock.zone).toInstant().toEpochMilli())
        val text = words.getString(if (entry.kind == Kind.TIMER) R.string.timer_missed else R.string.alarm_missed, time)
        manager.notify(TAG, entry.id.toInt(), builder(MISSED, words).setContentTitle(text).setContentIntent(AppScreens.open(context, AppScreens.SHOW_ALARMS)).setAutoCancel(true).build())
    }

    /** The countdown of a timer, or the stopwatch. Android draws the seconds. */
    fun running(entry: Entry, label: String?, lang: Lang) {
        val words = channels(lang)
        val stopwatch = entry.kind == Kind.STOPWATCH
        val generic = words.getString(if (stopwatch) R.string.stopwatch else R.string.timer)
        fun build(title: String) =
            builder(RUNNING, words).setContentTitle(title).setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_STOPWATCH)
                .setContentIntent(AppScreens.open(context, AppScreens.SHOW_ALARMS)).apply {
                    val left = entry.left
                    if (left != null) {
                        setContentText(words.getString(R.string.paused, DateUtils.formatElapsedTime(left / 1000)))
                        addAction(button(words.getString(R.string.resume), ClockReceiver.RESUME, entry.id))
                    } else {
                        setShowWhen(true).setWhen(entry.moment?.epoch ?: clock.millis()).setUsesChronometer(true).setChronometerCountDown(!stopwatch)
                        if (!stopwatch) addAction(button(words.getString(R.string.pause), ClockReceiver.PAUSE, entry.id))
                    }
                    if (!stopwatch) addAction(button(words.getString(R.string.cancel), ClockReceiver.STOP, entry.id))
                }
        manager.notify(TAG, entry.id.toInt(), build(label ?: generic).setPublicVersion(build(generic).build()).build())
    }

    private fun builder(channel: String, words: Context): Notification.Builder =
        Notification.Builder(words, channel).setSmallIcon(R.drawable.ic_clock).setVisibility(Notification.VISIBILITY_PRIVATE)

    /** Anybody may silence what is ringing. The other buttons are for whoever can unlock the phone. */
    private fun button(text: String, action: String, id: Long, free: Boolean = false): Notification.Action =
        Notification.Action.Builder(null as Icon?, text, ClockReceiver.button(context, action, id)).setAuthenticationRequired(!free).build()

    private fun time(words: Context, at: Long): String = DateFormat.getTimeFormat(words).apply { timeZone = java.util.TimeZone.getTimeZone(clock.zone) }.format(Date(at))

    /** Creating a channel again only updates its name, so this keeps them in the chosen language. */
    private fun channels(lang: Lang): Context {
        val words = context.speaking(lang)
        fun channel(id: String, name: Int, importance: Int, change: NotificationChannel.() -> Unit = {}) = NotificationChannel(id, words.getString(name), importance).apply(change)
        val alarm = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        manager.createNotificationChannels(
            listOf(
                // The service makes the sound, so that it does not stop when the notification is hidden.
                channel(RINGING, R.string.channel_ringing, NotificationManager.IMPORTANCE_HIGH) { setSound(null, null) },
                channel(RINGING_ALOUD, R.string.channel_ringing_aloud, NotificationManager.IMPORTANCE_HIGH) {
                    setSound(Uri.parse("android.resource://${context.packageName}/${R.raw.alarm}"), alarm)
                    enableVibration(true)
                },
                channel(REMINDERS, R.string.channel_reminders, NotificationManager.IMPORTANCE_HIGH),
                channel(RUNNING, R.string.channel_running, NotificationManager.IMPORTANCE_LOW) { setShowBadge(false) },
                channel(MISSED, R.string.channel_missed, NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
        return words
    }

    companion object {
        const val TAG = "clock"
        const val RINGING = "ringing"
        const val RINGING_ALOUD = "ringing_aloud"
        const val REMINDERS = "reminders"
        const val RUNNING = "running"
        const val MISSED = "missed"
    }
}
