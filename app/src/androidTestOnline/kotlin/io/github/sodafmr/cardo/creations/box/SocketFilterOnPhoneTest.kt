package io.github.sodafmr.cardo.creations.box

import android.os.Process
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.net.InetAddress
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The kernel's filter with no other wall. It cannot be taken off again, so this class needs a process for itself:
 * `am instrument -e class …SocketFilterOnPhoneTest`.
 */
@RunWith(AndroidJUnit4::class)
class SocketFilterOnPhoneTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun nothingGetsOut() {
        // Listening needs a socket too, so they are opened before.
        Listeners(Attacks.all).use { listeners ->
            assertFalse(SocketFilter.isClosed())
            var closed = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync { closed = SocketFilter.close(context.cacheDir) }
            assertTrue(closed)
            Pages().use { pages ->
                pages.attack(emptySet(), { "127.0.0.1" }, listeners::port)
                val out = listeners.take()
                Log.i("CardoWalls", "filter alone: ${out.size} of ${Attacks.all.size} got out: $out")
                assertEquals(emptySet<String>(), out)
                pages.run("<p>x</p>", millis = 3_000) { everyThreadOfTheEngineIsClosed(Process.myPid()) }
            }
            InstrumentationRegistry.getInstrumentation().runOnMainSync(::noSocketsHere)
        }
    }

    private fun noSocketsHere() {
        for (domain in listOf(OsConstants.AF_INET, OsConstants.AF_INET6)) {
            for (type in listOf(OsConstants.SOCK_STREAM, OsConstants.SOCK_DGRAM, OsConstants.SOCK_RAW)) {
                try {
                    Os.close(Os.socket(domain, type, 0))
                    fail("a socket of $domain and $type opened")
                } catch (e: ErrnoException) {
                    assertEquals(OsConstants.EACCES, e.errno)
                }
            }
        }
        // Android refuses a lookup on the main thread, and one it starts has the same filter.
        var refused = false
        thread { refused = runCatching { InetAddress.getByName("cardo-canary.example.com") }.isFailure }.join()
        assertTrue("a name was looked up", refused)
    }
}
