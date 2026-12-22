package io.github.sodafmr.cardo.actions.media

import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.appLabel
import io.github.sodafmr.cardo.actions.apps.Apps
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.messages.MessageListenerService
import io.github.sodafmr.cardo.actions.open
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.ControlMedia
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.MediaAction
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.PlayMedia
import java.time.Duration

/**
 * Whatever is playing, in any app. Android shows the players only to an app with access to notifications; without it,
 * Cardo can still press the same buttons as a pair of headphones.
 */
internal class Media(private val env: ActionEnv, private val apps: Apps) {
    fun control(command: ControlMedia): ActionResult {
        val action = command.action
        // Android gives no way to change this in another app.
        if (action == MediaAction.REPEAT_OR_SHUFFLE) fail(FailReason.NOT_SUPPORTED)
        if (!env.permissions.has(CardoPermission.NOTIFICATION_ACCESS)) {
            press(KEYS[action] ?: stop(ActionResult.NeedsPermission(CardoPermission.NOTIFICATION_ACCESS)))
            return Done(Outcome.MediaDone(action))
        }
        val player = player()
        if (player == null) {
            // The last app that played music can be closed, and this wakes it up.
            if (action == MediaAction.PLAY || action == MediaAction.RESUME) press(KeyEvent.KEYCODE_MEDIA_PLAY) else fail(FailReason.NOT_FOUND)
            return Done(Outcome.MediaDone(action))
        }
        val controls = player.transportControls
        when (action) {
            MediaAction.PLAY, MediaAction.RESUME -> controls.play()
            MediaAction.PAUSE -> controls.pause()
            // Few players can stop, and the rest ignore it.
            MediaAction.STOP -> if (player.can(PlaybackState.ACTION_STOP)) controls.stop() else controls.pause()
            MediaAction.NEXT -> controls.skipToNext()
            MediaAction.PREVIOUS -> controls.skipToPrevious()
            MediaAction.FORWARD -> seek(player, command.amount ?: JUMP)
            MediaAction.BACK -> seek(player, (command.amount ?: JUMP).negated())
            MediaAction.RESTART -> if (player.can(PlaybackState.ACTION_SEEK_TO)) controls.seekTo(0) else controls.skipToPrevious()
            MediaAction.REPEAT_OR_SHUFFLE -> Unit
        }
        return Done(Outcome.MediaDone(action))
    }

    fun nowPlaying(): ActionResult {
        env.require(CardoPermission.NOTIFICATION_ACCESS)
        val player = player() ?: fail(FailReason.NOT_FOUND)
        fun text(vararg keys: String) = keys.firstNotNullOfOrNull { key -> player.metadata?.getText(key)?.toString()?.ifBlank { null } }
        val title = text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: fail(FailReason.NOT_FOUND)
        return Done(Outcome.NowPlayingIs(title, text(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE), env.context.appLabel(player.packageName)))
    }

    fun play(command: PlayMedia, chosen: Choice?): ActionResult {
        val query = command.query
        val able = env.context.packageManager.queryIntentActivities(playing(query), PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }.distinct()
        val answer = chosen?.id?.takeIf { apps.byPackage(it) != null }
        val name = command.app
        val target = when {
            name != null -> answer ?: (apps.called(name) ?: fail(FailReason.NOT_FOUND_APP, name)).packageName
            // "Play some music": whatever was on.
            query == null -> return control(ControlMedia(MediaAction.PLAY))
            answer != null -> answer.also(env.settings::rememberMusicApp)
            else -> env.settings.musicApp?.takeIf { it in able } ?: when (able.size) {
                0 -> fail(FailReason.NO_HANDLER_APP, "music")
                1 -> able.single()
                else -> stop(ActionResult.NeedsChoice("app_name", able.take(MAX_CHOICES).map { Choice(it, env.context.appLabel(it), null) }))
            }
        }
        if (target in able) env.open(playing(query).setPackage(target))?.let { return Done(Outcome.HandedOff(it, query)) }
        // It cannot be told what to play, so it only opens.
        val start = env.context.packageManager.getLaunchIntentForPackage(target) ?: fail(FailReason.NOT_FOUND_APP, name)
        return Done(Outcome.HandedOff(env.open(start) ?: fail(FailReason.ERROR), null))
    }

    /** An empty search means "anything" to the player. */
    private fun playing(query: String?) = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").putExtra(SearchManager.QUERY, query.orEmpty())

    /** The one that is playing, or the latest that was: listening to the user may have paused it. */
    private fun player(): MediaController? {
        val sessions = env.context.getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(env.context, MessageListenerService::class.java))
        return sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: sessions.firstOrNull { it.playbackState != null && it.playbackState?.state != PlaybackState.STATE_NONE }
    }

    private fun MediaController.can(action: Long) = (playbackState?.actions ?: 0) and action != 0L

    private fun seek(player: MediaController, by: Duration) {
        val state = player.playbackState
        if (state == null || !player.can(PlaybackState.ACTION_SEEK_TO)) fail(FailReason.NOT_SUPPORTED)
        // The position is from the last time the player said something, not from now.
        val since = if (state.state == PlaybackState.STATE_PLAYING) ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong() else 0
        val end = player.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 } ?: Long.MAX_VALUE
        player.transportControls.seekTo((state.position + since + by.toMillis()).coerceIn(0, end))
    }

    private fun press(key: Int) {
        val audio = env.context.getSystemService(AudioManager::class.java)
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) audio.dispatchMediaKeyEvent(KeyEvent(action, key))
    }

    private companion object {
        val JUMP: Duration = Duration.ofSeconds(15)
        const val MAX_CHOICES = 5
        val KEYS = mapOf(
            MediaAction.PLAY to KeyEvent.KEYCODE_MEDIA_PLAY,
            MediaAction.RESUME to KeyEvent.KEYCODE_MEDIA_PLAY,
            MediaAction.PAUSE to KeyEvent.KEYCODE_MEDIA_PAUSE,
            MediaAction.STOP to KeyEvent.KEYCODE_MEDIA_STOP,
            MediaAction.NEXT to KeyEvent.KEYCODE_MEDIA_NEXT,
            MediaAction.PREVIOUS to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        )
    }
}
