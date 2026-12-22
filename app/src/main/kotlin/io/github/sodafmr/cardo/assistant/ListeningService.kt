package io.github.sodafmr.cardo.assistant

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.IBinder
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.actions.AppScreens
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.settings.AppLanguage
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.system.CardoLog
import io.github.sodafmr.cardo.ui.home.WakeState
import io.github.sodafmr.cardo.ui.settings.SettingsPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Tells Android and the user that the microphone is open for the wake phrase, with a notification that is there for as
 * long as Cardo listens or waits to. [WakeListener] does the listening, and starts and stops this.
 */
class ListeningService : Service() {
    private val app get() = application as CardoApp
    private var scope: CoroutineScope? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == SWITCH_OFF) {
            app.update { it.copy(listeningMode = ListeningMode.OFF) }
            return START_NOT_STICKY
        }
        try {
            startForeground(LISTENING, notification(app.prefs.value?.lang ?: Lang.EN, app.listener.state.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (_: ForegroundServiceStartNotAllowedException) {
            return failed()
        } catch (_: SecurityException) {
            return failed()
        }
        if (scope == null) {
            scope = MainScope().also { scope ->
                scope.launch {
                    combine(app.prefs.filterNotNull().map { it.lang }, app.listener.state, ::Pair).collect { (lang, state) ->
                        if (state != WakeState.STOPPED) getSystemService(NotificationManager::class.java).notify(LISTENING, notification(lang, state))
                    }
                }
            }
        }
        // When Android ends the process it starts the assistant again, and the assistant starts this.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope?.cancel()
        super.onDestroy()
    }

    private fun failed(): Int {
        CardoLog.event(CardoLog.Event.LISTENING_FAILED)
        stopSelf()
        return START_NOT_STICKY
    }

    private fun notification(lang: Lang, state: WakeState): Notification {
        val words = AppLanguage.words(this, lang)
        val listening = state == WakeState.LISTENING
        val why = when (state) {
            WakeState.WAITING_FOR_CHARGER -> R.string.home_paused_charger
            WakeState.WAITING_FOR_SCREEN_OR_CHARGER -> R.string.home_paused_screen
            WakeState.LOW_BATTERY -> R.string.home_paused_battery
            WakeState.IN_CALL -> R.string.home_paused_call
            WakeState.MICROPHONE_BUSY -> R.string.home_paused_busy
            WakeState.LISTENING, WakeState.STOPPED -> R.string.home_listening_always
        }
        val off = PendingIntent.getService(this, 0, Intent(this, ListeningService::class.java).setAction(SWITCH_OFF), PendingIntent.FLAG_IMMUTABLE)
        return builder(this, words)
            .setContentTitle(if (listening) words.getString(R.string.home_listening_title, words.getString(R.string.wake_phrase)) else words.getString(R.string.home_paused_title))
            .setContentText(words.getString(why))
            .setContentIntent(screen(this, SettingsPage.WAKE))
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_launcher_monochrome), words.getString(R.string.listening_switch_off), off).build())
            .build()
    }

    companion object {
        private const val SWITCH_OFF = "io.github.sodafmr.cardo.action.STOP_LISTENING"
        private const val CHANNEL = "listening"
        private const val LISTENING = 1
        private const val TEACH_AGAIN = 2

        /** Android lets the phone's assistant start this from the background. */
        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, ListeningService::class.java))
            } catch (_: ForegroundServiceStartNotAllowedException) {
                CardoLog.event(CardoLog.Event.LISTENING_FAILED)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ListeningService::class.java))
        }

        /** The stored voiceprint no longer opens, so Cardo stays quiet until the owner teaches it again. */
        fun tellToTeachAgain(context: Context, lang: Lang, needed: Boolean) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!needed) return manager.cancel(TEACH_AGAIN)
            val words = AppLanguage.words(context, lang)
            val text = words.getString(R.string.listening_teach_again_body, words.getString(R.string.wake_phrase))
            manager.notify(
                TEACH_AGAIN,
                builder(context, words).setContentTitle(words.getString(R.string.listening_teach_again)).setContentText(text)
                    .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(screen(context, SettingsPage.MY_VOICE)).setAutoCancel(true).build(),
            )
        }

        private fun builder(context: Context, words: Context): Notification.Builder {
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, words.getString(R.string.listening_channel), NotificationManager.IMPORTANCE_LOW))
            return Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome)
        }

        private fun screen(context: Context, page: SettingsPage): PendingIntent =
            PendingIntent.getActivity(context, page.ordinal, AppScreens.intent(context, AppScreens.SHOW_SETTINGS).putExtra(AppScreens.EXTRA_PAGE, page.name), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
