package io.github.sodafmr.cardo.creations.box

import io.github.sodafmr.cardo.creations.CreationStore
import org.junit.Assert.assertEquals
import org.junit.Test

class BridgeTest {
    private var clock = 100_000L
    private val done = mutableListOf<String>()
    private val door = object : Door {
        override fun save(text: String) = note("save ${text.length}")
        override fun vibrate(milliseconds: Long) = note("vibrate $milliseconds")
        override fun share(text: String) = note("share $text")
        override fun misused() = note("misused")
        private fun note(what: String) { done += what }
    }
    private val taps = Taps { clock }
    private val bridge = Bridge(door, taps) { clock }

    @Test
    fun `text is shared once for each tap, and only just after it`() {
        bridge.receive("share:hello")
        assertEquals(emptyList<Any>(), done)
        taps.seen()
        bridge.receive("share:hello")
        bridge.receive("share:again")
        assertEquals(listOf("share hello"), done)
        taps.seen()
        clock += 2_001
        bridge.receive("share:late")
        assertEquals(1, done.size)
        taps.seen()
        bridge.receive("share:a:b")
        assertEquals("share a:b", done.last())
    }

    @Test
    fun `it vibrates a little, and not before the first tap`() {
        bridge.receive("vibrate:40")
        assertEquals(emptyList<Any>(), done)
        taps.seen()
        bridge.receive("vibrate:999999")
        assertEquals(listOf("vibrate 500"), done)
        repeat(50) { bridge.receive("vibrate:500") }
        assertEquals(6, done.size)
        clock += Bridge.WINDOW_MS
        bridge.receive("vibrate:40")
        assertEquals("vibrate 40", done.last())
    }

    @Test
    fun `what makes no sense is ignored`() {
        taps.seen()
        val nonsense = listOf(
            null, "", ":", "save", "save:", "share:", "share:  ", "vibrate:", "vibrate:-5", "vibrate:0", "vibrate:NaN", "vibrate:1e9", "vibrate:99999999999999999999",
            "open:https://example.com", "SAVE:{}", " save:{}", "load:", "delete:all", "share:" + "x".repeat(Bridge.MAX_SHARED + 1),
            "save:" + "x".repeat(CreationStore.MAX_DATA_BYTES + 100),
        )
        nonsense.forEach(bridge::receive)
        assertEquals(emptyList<Any>(), done)
        bridge.receive("save:{}")
        assertEquals(listOf("save 2"), done)
    }

    @Test
    fun `one that never stops asking is stopped for good`() {
        repeat(Bridge.MAX_MESSAGES + 50) { bridge.receive("save:1") }
        assertEquals(1, done.count { it == "misused" })
        assertEquals(Bridge.MAX_MESSAGES, done.count { it == "save 1" })
        clock += Bridge.WINDOW_MS * 2
        bridge.receive("save:1")
        assertEquals(Bridge.MAX_MESSAGES + 1, done.size)
    }

    @Test
    fun `what a page makes happen in the window is too much only when it comes all together`() {
        val noise = Noise { clock }
        repeat(100) {
            repeat(Noise.MOST / 2) { assertEquals(false, noise.tooMuch()) }
            clock += Noise.WINDOW_MS
        }
        repeat(Noise.MOST) { assertEquals(false, noise.tooMuch()) }
        assertEquals(true, noise.tooMuch())
    }
}
