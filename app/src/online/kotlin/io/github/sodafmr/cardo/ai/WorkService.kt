package io.github.sodafmr.cardo.ai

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
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.settings.AppLanguage
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps Cardo alive while the user's AI writes a creation or the user signs in with the browser, and shows how it goes.
 * The work itself belongs to [CardoAi]. When a creation ends and nobody looks at the panel, a notification tells.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkService : Service() {
    private val ai get() = (application as CardoApp).yourAi as? CardoAi
    private var scope: CoroutineScope? = null

    /** The last start. Android ignores the end of an earlier one, so work that begins in that moment keeps its service. */
    private var latest = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ai = ai
        latest = startId
        if (intent?.action == STOP) {
            ai?.workshop?.stop()
            ai?.cancelConnecting()
            if (scope == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        val now = ai?.let { progress(it, it.connecting.value, it.workshop?.work?.value, it.workshop?.work?.value?.state?.value) }
        try {
            // Android wants the notification even when there is nothing left to tell.
            startForeground(WORKING, now ?: builder(this, AppLanguage.words(this, Lang.EN), CHANNEL).build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (_: ForegroundServiceStartNotAllowedException) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (ai != null && scope == null) scope = MainScope().also { it.launch { follow(ai) } } else if (now == null) stopSelf(startId)
        return START_NOT_STICKY
    }

    private suspend fun follow(ai: CardoAi) {
        val work = ai.workshop?.work ?: flowOf(null)
        combine(ai.connecting, work.flatMapLatest { now -> now?.state?.map { now to it } ?: flowOf(null) }, ::Pair).conflate().collect { (connecting, work) ->
            val notice = progress(ai, connecting, work?.first, work?.second)
            if (notice != null) {
                getSystemService(NotificationManager::class.java).notify(WORKING, notice)
                // The count of characters changes many times a second, and Android drops what comes too fast.
                kotlinx.coroutines.delay(EVERY_MILLIS)
            } else {
                work?.let { (done, state) -> tell(done, state) }
                stopSelf(latest)
            }
        }
    }

    /** What is going on; null when nothing is. */
    private fun progress(ai: CardoAi, connecting: Connecting?, work: Work?, state: WorkState?): Notification? {
        val lang = work?.lang ?: (application as CardoApp).prefs.value?.lang ?: Lang.EN
        val words = AppLanguage.words(this, lang)
        val builder = builder(this, words, CHANNEL).setOngoing(true).setOnlyAlertOnce(true).setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        when {
            work != null && work.running && state != null -> builder.setContentTitle(work.title).setContentText(line(words, lang, work, state)).setProgress(0, 0, true)
            connecting is Connecting.InBrowser -> builder.setContentTitle(words.getString(R.string.ai_notice_signing)).setContentText(words.getString(R.string.ai_notice_signing_body, connecting.provider.label))
            else -> return null
        }
        val stop = PendingIntent.getService(this, 0, Intent(this, WorkService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_launcher_monochrome), words.getString(R.string.ai_work_stop), stop).build()).build()
    }

    private fun tell(work: Work, state: WorkState) {
        if (!work.needsNotice()) return
        val words = AppLanguage.words(this, work.lang)
        val builder = builder(this, words, CHANNEL_DONE, NotificationManager.IMPORTANCE_DEFAULT).setAutoCancel(true)
        when (state) {
            is WorkState.Ready -> builder.setContentTitle(words.getString(R.string.ai_notice_ready, work.title)).setContentText(words.getString(R.string.ai_notice_ready_body))
                .setContentIntent(PendingIntent.getActivity(this, 0, WorkActivity.toOpen(this, state.creation.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            is WorkState.Failed -> {
                val why = state.reason?.let { words.getString(Talk.sentenceOf(it), ai?.provider?.label.orEmpty()) } ?: words.getString(R.string.ai_say_not_built)
                builder.setContentTitle(words.getString(R.string.ai_notice_failed, work.title)).setContentText(why).setStyle(Notification.BigTextStyle().bigText(why))
            }
            else -> return
        }
        getSystemService(NotificationManager::class.java).notify(DONE, builder.build())
    }

    /** Android ends a service of this kind after some hours. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        ai?.workshop?.stop()
        stopSelf()
    }

    override fun onDestroy() {
        scope?.cancel()
        super.onDestroy()
    }

    companion object {
        private const val STOP = "io.github.sodafmr.cardo.action.STOP_WORK"
        private const val CHANNEL = "yourAi"
        private const val CHANNEL_DONE = "yourAiDone"
        private const val WORKING = 10
        private const val DONE = 11
        private const val EVERY_MILLIS = 1_000L

        /** Called on a tap or a spoken request, when Android allows it. Without it the work goes on for as long as Android lets the app live. */
        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, WorkService::class.java))
            } catch (_: ForegroundServiceStartNotAllowedException) {
                return
            }
        }

        /** How the work goes, in one line. */
        internal fun line(words: Context, lang: Lang, work: Work, state: WorkState): String {
            fun number(n: Int) = NumberFormat.getIntegerInstance(Locale.forLanguageTag(AppLanguage.tag(lang))).format(n)
            return when (state) {
                is WorkState.Writing -> if (state.characters == 0) words.getString(R.string.ai_work_thinking, work.title) else words.getString(R.string.ai_work_writing, work.title, number(state.characters))
                is WorkState.Repairing -> words.getString(R.string.ai_work_repairing, work.title, state.time, Workshop.REPAIRS)
                else -> work.title
            }
        }

        private fun builder(context: Context, words: Context, channel: String, importance: Int = NotificationManager.IMPORTANCE_LOW): Notification.Builder {
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(channel, words.getString(if (channel == CHANNEL) R.string.ai_channel else R.string.ai_channel_done), importance))
            return Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_launcher_monochrome)
        }
    }
}
