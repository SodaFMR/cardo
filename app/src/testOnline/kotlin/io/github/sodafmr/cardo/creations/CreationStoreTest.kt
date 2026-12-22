package io.github.sodafmr.cardo.creations

import java.io.File
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CreationStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private var clock = Instant.parse("2026-12-22T10:00:00Z")
    private var language = "en"
    private val samples = object : Samples {
        override val ids = listOf("tip", "quiz")
        override fun title(id: String) = if (language == "es") "Ejemplo $id" else "Sample $id"
        override fun icon(id: String) = "star"
        override fun html(id: String) = "<p>$id</p>"
    }
    private lateinit var store: CreationStore

    @Before
    fun open() {
        store = CreationStore(folder.root, samples) { clock }
    }

    private fun save(id: String? = null, title: String = "Dice", html: String = "<p>1</p>"): Creation {
        clock = clock.plusSeconds(1)
        return (store.save(id, title, html) as Saved.Done).creation
    }

    private fun refused(id: String? = null, title: String = "Dice", html: String = "<p>1</p>") = (store.save(id, title, html) as Saved.Refused).problems

    @Test
    fun `what is saved is there after opening again`() {
        val made = save()
        assertEquals(1, made.version)
        assertFalse(made.sample)
        val again = CreationStore(folder.root, samples)
        assertEquals(made, again.creation(made.id))
        assertEquals("<p>1</p>", again.html(made.id))
        assertEquals(listOf(made.id, "tip", "quiz"), again.list().map { it.id })
    }

    @Test
    fun `undo goes back and nothing is lost`() {
        val id = save().id
        save(id, html = "<p>2</p>")
        save(id, html = "<p>3</p>")
        assertEquals(2, store.undo(id)!!.version)
        assertEquals("<p>2</p>", store.html(id))
        // What comes after an undo is made from the version on the screen, and undo goes back there.
        assertEquals(4, save(id, html = "<p>4</p>").version)
        assertEquals(2, store.before(id))
        assertEquals(2, store.undo(id)!!.version)
        assertEquals(1, store.undo(id)!!.version)
        assertNull(store.undo(id))
        assertEquals(listOf(1, 2, 3, 4), store.about(id)!!.versions.map { it.number })
        assertEquals(3, store.use(id, 3)!!.version)
        assertNull(store.use(id, 9))
        assertEquals("<p>4</p>", store.html(id, 4))
    }

    @Test
    fun `only the last versions are kept`() {
        val id = save().id
        repeat(CreationStore.MAX_VERSIONS + 4) { save(id, html = "<p>$it</p>") }
        val numbers = store.about(id)!!.versions.map { it.number }
        assertEquals(CreationStore.MAX_VERSIONS, numbers.size)
        assertEquals(CreationStore.MAX_VERSIONS + 5, numbers.last())
        assertEquals(CreationStore.MAX_VERSIONS, File(folder.root, id).list()!!.size)
        repeat(CreationStore.MAX_VERSIONS - 1) { assertNotNull(store.undo(id)) }
        assertNull(store.undo(id))
    }

    @Test
    fun `a page that would not work is not kept`() {
        assertEquals(1, refused(html = "<script src='https://example.com/a.js'></script>").size)
        assertEquals(listOf("Give the creation a name."), refused(title = "\n"))
        assertTrue("no longer there" in refused(id = "nobody").single())
        assertEquals(emptyList<Any>(), store.list().filterNot { it.sample })
        val id = save().id
        refused(id, html = "<iframe></iframe>")
        assertEquals(1, store.creation(id)!!.version)
    }

    @Test
    fun `there is a limit to how many there are`() {
        repeat(CreationStore.MAX_CREATIONS) { save() }
        assertTrue("already 60 creations" in refused().single())
        save(store.list().first().id)
    }

    @Test
    fun `there is a limit to the room they take`() {
        val id = save().id
        File(folder.root, id).resolve("old").outputStream().use { it.channel.position(CreationStore.MAX_TOTAL_BYTES).write(java.nio.ByteBuffer.allocate(1)) }
        assertTrue("all the room" in refused().single())
    }

    @Test
    fun `a sample becomes the user's own when it changes and comes back with undo`() {
        assertEquals(Creation("tip", "Sample tip", 1, Instant.EPOCH, true), store.creation("tip"))
        assertEquals("<p>tip</p>", store.html("tip"))
        val changed = save("tip", "Sample tip", "<p>mine</p>")
        assertFalse(changed.sample)
        assertEquals(2, changed.version)
        language = "es"
        assertEquals("Ejemplo tip", store.creation("tip")!!.title)
        assertTrue(store.undo("tip")!!.sample)
        assertEquals("<p>tip</p>", store.html("tip"))
        store.rename("tip", "Bill")
        assertEquals("Bill", store.creation("tip")!!.title)
    }

    @Test
    fun `a deleted sample stays away until it is asked for`() {
        save("tip", html = "<p>mine</p>")
        store.keepData("tip", "{}")
        store.delete("tip")
        assertEquals(listOf("quiz"), store.list().map { it.id })
        assertNull(store.html("tip"))
        assertNull(store.data("tip"))
        assertTrue(store.missingSamples())
        store.restoreSamples()
        assertFalse(store.missingSamples())
        assertEquals(1, store.creation("tip")!!.version)
        assertNull(store.data("tip"))
    }

    @Test
    fun `each version remembers the sign it asks for`() {
        fun icon(id: String) = store.about(id)!!.let { about -> about.versions.single { it.number == about.current }.icon }
        val id = save(html = "<meta name=icon content=dice><p>1</p>").id
        assertEquals("dice", icon(id))
        save(id, html = "<meta name='icon' content='nothing like it'>")
        assertNull(icon(id))
        store.undo(id)
        assertEquals("dice", icon(id))
        assertEquals("star", icon("tip"))
    }

    @Test
    fun `deleting takes everything away`() {
        val id = save().id
        store.keepData(id, "{\"a\":1}")
        store.delete(id)
        assertNull(store.creation(id))
        assertFalse(store.keepData(id, "{}"))
        assertEquals(listOf("lock"), folder.root.list()!!.asList())
    }

    @Test
    fun `each creation has its own data, up to a limit, across versions`() {
        val one = save().id
        val two = save().id
        assertTrue(store.keepData(one, "\"one\""))
        assertNull(store.data(two))
        assertFalse(store.keepData(one, "ñ".repeat(CreationStore.MAX_DATA_BYTES / 2 + 1)))
        save(one)
        assertEquals("\"one\"", store.data(one))
        assertTrue(store.keepData(two, "x".repeat(CreationStore.MAX_DATA_BYTES)))
    }

    @Test
    fun `a name that is not one of ours reaches no file`() {
        File(folder.root.parentFile, "outside.json").writeText("{\"title\":\"x\",\"current\":1,\"versions\":[{\"number\":1,\"at\":0}]}")
        for (id in listOf("../outside", "..", "", "a/b", "A", "tip.json", "a".repeat(41))) {
            assertNull(store.creation(id))
            assertNull(store.html(id))
            assertFalse(store.keepData(id, "1"))
            assertNull(store.rename(id, "x"))
        }
    }

    @Test
    fun `a file that was damaged is as if it were not there`() {
        val id = save().id
        for (text in listOf("", "{", "[]", "{\"title\":\"x\"}", "{\"title\":\"x\",\"versions\":[],\"current\":1}")) {
            File(folder.root, "$id.json").writeText(text)
            assertEquals(listOf("tip", "quiz"), store.list().map { it.id })
        }
    }

    @Test
    fun `a change cut short leaves what there was`() {
        val id = save().id
        // What stays behind when the app is stopped while writing: the new text, and the old description.
        File(folder.root, "$id/2.html").writeText("<p>half")
        File(folder.root, "$id.json.new").writeText("{\"tit")
        assertEquals(1, store.creation(id)!!.version)
        assertEquals("<p>1</p>", store.html(id))
        assertEquals(2, save(id, html = "<p>2</p>").version)
        assertEquals("<p>2</p>", store.html(id))
    }

    @Test
    fun `changes at the same time wait for each other`() {
        val id = save().id
        val pool = Executors.newFixedThreadPool(4)
        val stores = List(4) { CreationStore(folder.root, samples) { clock } }
        stores.forEach { other -> pool.execute { repeat(4) { other.save(id, "Dice", "<p>x</p>") } } }
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))
        assertEquals(17, store.creation(id)!!.version)
    }
}
