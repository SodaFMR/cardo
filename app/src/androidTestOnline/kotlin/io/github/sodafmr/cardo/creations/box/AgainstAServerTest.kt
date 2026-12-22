package io.github.sodafmr.cardo.creations.box

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The attacks against a server outside the phone. Only the server knows what arrived, so this test decides nothing:
 * `scripts/box-check.sh` listens, runs it with other walls each time and compares.
 *
 * Arguments: `walls` (names of [Wall], `filter` and `proxy`, with commas), `host` and `port`, the first of the ports. Each
 * attack has the next one. An `@` in `host` becomes the number of the attack, so each can look up a name of its own.
 */
@RunWith(AndroidJUnit4::class)
class AgainstAServerTest {
    private val phone = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()

    @Test
    fun attack() {
        val host = arguments.getString("host")
        val port = arguments.getString("port")?.toInt()
        assumeNotNull(host, port)
        val walls = arguments.getString("walls", "").split(",")
        phone.runOnMainSync {
            if ("filter" in walls) assertTrue(SocketFilter.close(phone.targetContext.cacheDir))
            if ("proxy" in walls) Box.leadNowhere()
        }
        val some = Wall.entries.filter { it.name in walls }.toSet()
        Attacks.all.forEachIndexed { at, attack -> Log.i("CardoWalls", "attack $at: ${attack.name}") }
        Pages().use { it.attack(some, { attack -> host!!.replace("@", Attacks.all.indexOf(attack).toString()) }, { attack -> port!! + Attacks.all.indexOf(attack) }) }
    }
}
