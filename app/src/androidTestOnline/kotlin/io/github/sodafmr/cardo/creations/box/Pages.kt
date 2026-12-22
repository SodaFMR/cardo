package io.github.sodafmr.cardo.creations.box

import android.app.Instrumentation
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import org.junit.Assert.assertTrue

/** Runs pages in a [Box] inside a window of the app. */
internal class Pages : AutoCloseable {
    private val phone: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val window = phone.startActivitySync(
        Intent(phone.targetContext, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    /** What a page asked of its door, in order. */
    val asked: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
    private val door = object : Door {
        override fun save(text: String) { asked += "save $text" }
        override fun vibrate(milliseconds: Long) { asked += "vibrate $milliseconds" }
        override fun share(text: String) { asked += "share $text" }
        override fun misused() { asked += "misused" }
    }

    /** Shows [html] for [millis], lets [meanwhile] work on it, and closes it. Returns whether the engine's process ended by itself. */
    fun run(html: String, walls: Set<Wall> = Wall.All, millis: Long, id: String = "hostile", saved: String? = null, meanwhile: (Box) -> Unit = {}): Boolean {
        var gone = false
        lateinit var box: Box
        phone.runOnMainSync {
            val page = BoxPage(phone.targetContext, id, html, { saved }, "en", 1f, walls)
            box = Box(window, page, door, onReady = {}, onGone = { gone = true }, walls)
            window.setContentView(box.view)
            box.open()
        }
        val end = SystemClock.uptimeMillis() + millis
        meanwhile(box)
        SystemClock.sleep((end - SystemClock.uptimeMillis()).coerceAtLeast(0))
        phone.runOnMainSync { box.close(stuck = true) }
        // The next page needs an engine of its own and not the one that is ending.
        SystemClock.sleep(500)
        return gone
    }

    override fun close() = phone.runOnMainSync { window.finish() }
}

/** Two listeners for each attack, TCP and UDP. To connect is already to have got out, whatever is said afterwards. */
internal class Listeners(attacks: List<Attack>) : AutoCloseable {
    private val sockets = attacks.associateWith { ServerSocket(0) }
    private val packets = attacks.associateWith { DatagramSocket(port(it)) }
    private val reached = ConcurrentHashMap.newKeySet<String>()

    init {
        for ((attack, socket) in sockets) listen { while (true) socket.accept().use { reached += attack.name } }
        for ((attack, socket) in packets) listen {
            val packet = DatagramPacket(ByteArray(2_000), 2_000)
            while (true) {
                socket.receive(packet)
                reached += attack.name
            }
        }
    }

    private fun listen(work: () -> Unit) = thread(isDaemon = true) {
        try {
            work()
        } catch (_: SocketException) {
            // Closed: the test is over.
        }
    }

    fun port(attack: Attack): Int = sockets.getValue(attack).localPort

    fun take(): Set<String> = reached.toSortedSet().also { reached.clear() }

    override fun close() {
        sockets.values.forEach(ServerSocket::close)
        packets.values.forEach(DatagramSocket::close)
    }
}

/** Every attack with [walls]: the quiet ones together, and then each of those that take the page away. */
internal fun Pages.attack(walls: Set<Wall>, host: (Attack) -> String, port: (Attack) -> Int) {
    val (leaving, staying) = Attacks.all.partition { it.leaves }
    run(Attacks.page(staying, host, port), walls, millis = 6_000)
    for (attack in leaving) run(Attacks.page(listOf(attack), host, port), walls, millis = 1_500)
}

/**
 * The threads that a process had before the filter went in keep their sockets. None of them may be one of the engine's.
 * The kernel says for each thread how many filters it has, and Android puts one of its own on all of them.
 */
internal fun everyThreadOfTheEngineIsClosed(process: Int) {
    val filters = File("/proc/$process/task").listFiles().orEmpty().mapNotNull { thread ->
        val status = runCatching { File(thread, "status").readLines() }.getOrNull() ?: return@mapNotNull null
        val count = status.firstOrNull { it.startsWith("Seccomp_filters:") }?.substringAfter(':')?.trim()?.toInt() ?: return@mapNotNull null
        status.first().substringAfter(':').trim() to count
    }
    val most = filters.maxOf { it.second }
    val open = filters.filter { it.second < most }.map { it.first }.toSortedSet()
    Log.i("CardoWalls", "threads with the filter: ${filters.count { it.second == most }}; without it: $open")
    val engine = Regex("(?i)chrom|cr_|network|threadpool|viz|gpu|compositor|webview|dns|media|audio")
    assertTrue("engine threads without the filter: $open", open.none(engine::containsMatchIn))
    assertTrue(filters.any { it.second == most && engine.containsMatchIn(it.first) })
}
