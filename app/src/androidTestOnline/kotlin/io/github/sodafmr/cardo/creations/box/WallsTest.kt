package io.github.sodafmr.cardo.creations.box

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Each wall inside the engine by itself against every attack, with the two that are outside of it left out so that they hide
 * nothing. The first test has no walls at all: what does not get through there proves nothing in the others.
 */
@RunWith(AndroidJUnit4::class)
class WallsTest {
    private val pages = Pages()
    private val listeners = Listeners(Attacks.all)

    @After
    fun close() {
        listeners.close()
        pages.close()
    }

    private fun reached(vararg walls: Wall): Set<String> {
        pages.attack(walls.toSet(), { "127.0.0.1" }, listeners::port)
        return listeners.take().also { Log.i(TAG, "walls ${walls.toList()}: ${it.size} of ${Attacks.all.size} got out: ${it.joinToString("; ")}") }
    }

    @Test
    fun withoutWallsTheAttacksWork() {
        val out = reached()
        assertTrue("only ${out.size}: $out", out.size >= 30)
    }

    @Test
    fun answeringEveryRequestAlone() = assertEquals(OpenWithAnswers, reached(Wall.ANSWERS))

    @Test
    fun noLoadsAlone() = assertEquals(OpenWithNoLoads, reached(Wall.NO_LOADS))

    @Test
    fun thePolicyAlone() = assertEquals(OpenWithPolicy, reached(Wall.POLICY))

    @Test
    fun allOfThem() = assertEquals(OpenWithAll, reached(*Wall.entries.toTypedArray()))

    private companion object {
        const val TAG = "CardoWalls"

        // What each wall leaves open by itself, and why there are several. The filter of the kernel closes all of it.
        val OpenWithAll = setOf("preconnect")
        val OpenWithAnswers = setOf("WebRTC over tcp", "WebRTC over tls", "WebRTC over udp", "WebSocket", "preconnect")
        val OpenWithNoLoads = OpenWithAnswers
        val OpenWithPolicy = setOf("download", "location", "location.replace", "meta refresh", "preconnect")
    }
}
