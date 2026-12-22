package io.github.sodafmr.cardo.actions.media

import android.app.SearchManager
import android.content.Intent
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Looper
import android.provider.MediaStore
import android.view.KeyEvent
import io.github.sodafmr.cardo.actions.ActionsTest
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.ControlMedia
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.MediaAction
import io.github.sodafmr.cardo.brain.schema.NowPlaying
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.PlayMedia
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Shadows.shadowOf

class MediaTest : ActionsTest() {
    private val keys get() = shadowOf(context.getSystemService(AudioManager::class.java)).dispatchedMediaKeyEvents.filter { it.action == KeyEvent.ACTION_DOWN }.map { it.keyCode }
    private val search = accepts(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)

    private fun player(state: Int, title: String?, actions: Long = PlaybackState.ACTION_SEEK_TO, position: Long = 60_000): MediaController {
        val controller = MediaController(context, MediaSession(context, "test").sessionToken)
        shadowOf(controller).run {
            setPackageName("com.player")
            setPlaybackState(PlaybackState.Builder().setState(state, position, 1f, android.os.SystemClock.elapsedRealtime()).setActions(actions).build())
            setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, "Band").putLong(MediaMetadata.METADATA_KEY_DURATION, 180_000).build())
        }
        shadowOf(context.getSystemService(MediaSessionManager::class.java)).addController(controller)
        return controller
    }

    @Test
    fun `without access it presses the buttons, except to move in a song`() {
        granted -= CardoPermission.NOTIFICATION_ACCESS
        for (action in listOf(MediaAction.PAUSE, MediaAction.NEXT, MediaAction.PREVIOUS, MediaAction.RESUME)) done<Outcome.MediaDone>(ControlMedia(action))
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_PLAY), keys)
        assertNeeds(CardoPermission.NOTIFICATION_ACCESS, ControlMedia(MediaAction.BACK))
        assertNeeds(CardoPermission.NOTIFICATION_ACCESS, NowPlaying)
    }

    @Test
    fun `says what is playing, and not what is paused behind it`() {
        assertFails(FailReason.NOT_FOUND, NowPlaying)
        assertFails(FailReason.NOT_FOUND, ControlMedia(MediaAction.PAUSE))
        install("com.player", "Player")
        player(PlaybackState.STATE_PAUSED, "Old song")
        player(PlaybackState.STATE_PLAYING, "New song")
        assertEquals(Outcome.NowPlayingIs("New song", "Band", "Player"), done<Outcome.NowPlayingIs>(NowPlaying))
        assertEquals(MediaAction.PAUSE, done<Outcome.MediaDone>(ControlMedia(MediaAction.PAUSE)).action)
    }

    @Test
    fun `a player that cannot move in the song says so`() {
        player(PlaybackState.STATE_PLAYING, "Live radio", actions = PlaybackState.ACTION_PAUSE)
        assertFails(FailReason.NOT_SUPPORTED, ControlMedia(MediaAction.FORWARD, Duration.ofSeconds(30)))
    }

    @Test
    fun `plays in the only app, asks between two and remembers the answer`() {
        assertEquals(ActionResult.Failed(FailReason.NO_HANDLER_APP, "music"), run(PlayMedia("Rosalía", null)))
        install("com.one", "One", search)
        assertEquals(Outcome.HandedOff("One", "Rosalía"), done<Outcome.HandedOff>(PlayMedia("Rosalía", null)))
        assertEquals("com.one" to "Rosalía", started.single().let { it.`package` to it.getStringExtra(SearchManager.QUERY) })

        install("com.two", "Two", search)
        val question = run(PlayMedia("Rosalía", null)) as ActionResult.NeedsChoice
        assertEquals("app_name" to setOf("One", "Two"), question.slot to question.options.map { it.label }.toSet())
        done<Outcome.HandedOff>(PlayMedia("Rosalía", null), chosen = question.options.single { it.label == "Two" })
        assertEquals("com.two", settings.musicApp)
        assertEquals("Two", done<Outcome.HandedOff>(PlayMedia("Extremoduro", null)).appLabel)
        assertEquals("a named app does not change what is remembered", "One", done<Outcome.HandedOff>(PlayMedia("Extremoduro", "one")).appLabel)
        assertEquals("com.two", settings.musicApp)
    }

    @Test
    fun `an app that cannot be told what to play only opens`() {
        install("com.old", "Old Player")
        assertEquals(Outcome.HandedOff("Old Player", null), done<Outcome.HandedOff>(PlayMedia("Rosalía", "old player")))
        assertEquals(Intent.ACTION_MAIN, started.single().action)
        assertEquals(ActionResult.Failed(FailReason.NOT_FOUND_APP, "Winamp"), run(PlayMedia("Rosalía", "Winamp")))
    }

    @Test
    fun `play some music goes on with the last one`() {
        done<Outcome.MediaDone>(PlayMedia(null, null))
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_PLAY), keys)
        shadowOf(Looper.getMainLooper()).idle()
    }
}
