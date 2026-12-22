package io.github.sodafmr.cardo.ai

import android.app.Notification
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.net.ai.Provider
import io.github.sodafmr.cardo.testing.text
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** The notification while the user is in the browser. The sign-in itself is tested in :net. */
@RunWith(AndroidJUnit4::class)
class WorkServiceTest {
    private val app: CardoApp get() = ApplicationProvider.getApplicationContext()
    private val ai get() = app.yourAi as CardoAi
    private val pages = CopyOnWriteArrayList<String>()
    private val controller = Robolectric.buildService(WorkService::class.java)

    private fun until(what: String, done: () -> Boolean) {
        val limit = System.currentTimeMillis() + 10_000
        while (!done()) {
            // The clock of the main thread only moves when it is told to.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            check(System.currentTimeMillis() < limit) { "it never came to this: $what" }
            Thread.sleep(10)
        }
    }

    private fun signIn() {
        val before = pages.size
        ai.connect(Provider.CHATGPT) { pages += it }
        until("the browser opens") { pages.size > before }
    }

    @After
    fun stop() {
        ai.cancelConnecting()
        ai.forgetFailure()
    }

    @Test
    fun signingInIsShownAndItsButtonEndsIt() {
        signIn()
        controller.create().startCommand(0, 1)
        val service = controller.get()
        val notice = shadowOf(service).lastForegroundNotification
        assertEquals(text(R.string.ai_notice_signing), notice.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(text(R.string.ai_work_stop), notice.actions.single().title)
        assertFalse(shadowOf(service).isStoppedBySelf)

        val stop: Intent = shadowOf(notice.actions.single().actionIntent).savedIntent
        service.onStartCommand(stop, 0, 2)
        until("the service ends") { shadowOf(service).isStoppedBySelf }
        assertEquals(null, ai.connecting.value)
        assertFalse(ai.connected.value)
    }

    @Test
    fun withNothingToDoItEndsAtOnce() {
        controller.create().startCommand(0, 1)
        until("the service ends") { shadowOf(controller.get()).isStoppedBySelf }
    }

    @Test
    fun aPhoneWithoutABrowserIsToldSo() {
        ai.connect(Provider.CHATGPT) { throw ActivityNotFoundException() }
        until("it fails") { ai.connecting.value == Connecting.Failed(Provider.CHATGPT, null) }
    }

    @Test
    fun aSecondTryIsNotDisturbedByTheEndOfTheFirst() {
        signIn()
        signIn()
        assertEquals(Connecting.InBrowser(Provider.CHATGPT), ai.connecting.value)
        val (first, second) = pages.map { Uri.parse(it) }
        assertNotEquals(first.getQueryParameter("state"), second.getQueryParameter("state"))
        assertTrue(second.getQueryParameter("redirect_uri").orEmpty().startsWith("http://127.0.0.1:"))
    }
}
