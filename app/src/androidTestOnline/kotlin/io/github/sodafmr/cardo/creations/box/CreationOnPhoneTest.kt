package io.github.sodafmr.cardo.creations.box

import android.app.ActivityManager
import android.content.Intent
import android.graphics.Rect
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.creations.Creations
import io.github.sodafmr.cardo.creations.Saved
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The real window of a creation, in its own process, seen from outside as the user sees it. */
@RunWith(AndroidJUnit4::class)
class CreationOnPhoneTest {
    private val phone = InstrumentationRegistry.getInstrumentation()
    private val app = phone.targetContext.applicationContext as CardoApp
    private val library = app.creations as Creations
    private val made = mutableListOf<String>()

    @Before
    fun ready() {
        // The test opens windows from outside the screen, which Android allows to the shell and not to an app.
        phone.uiAutomation.adoptShellPermissionIdentity("android.permission.START_ACTIVITIES_FROM_BACKGROUND")
        runBlocking { app.prefs.filterNotNull().first() }
        app.update { it.copy(lang = io.github.sodafmr.cardo.brain.Lang.EN) }
    }

    @After
    fun clean() {
        runBlocking { made.forEach { library.delete(it) } }
        home()
        phone.uiAutomation.dropShellPermissionIdentity()
    }

    /** Waits for what has to happen, since a busy phone takes longer. */
    private fun wait(orElse: String, seconds: Int = 15, happened: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + seconds * 1_000
        while (!happened()) {
            if (SystemClock.uptimeMillis() > end) throw AssertionError(orElse)
            SystemClock.sleep(200)
        }
    }

    /** Keeps [html] without the check that would refuse it: what is tested is the box. */
    private fun keep(title: String, html: String, id: String? = null): String = runBlocking {
        val saved = (library.save(id, title, "<p>x</p>") as Saved.Done).creation
        File(app.filesDir, "creations/${saved.id}/${saved.version}.html").writeText(html)
        if (id == null) made += saved.id
        saved.id
    }

    private fun nodes(node: AccessibilityNodeInfo?): Sequence<AccessibilityNodeInfo> = sequence {
        if (node == null) return@sequence
        yield(node)
        for (i in 0 until node.childCount) yieldAll(nodes(node.getChild(i)))
    }

    private fun find(text: String): AccessibilityNodeInfo? =
        nodes(phone.uiAutomation.rootInActiveWindow).firstOrNull { text in "${it.text}" || text in "${it.contentDescription}" }

    private fun see(text: String, seconds: Int = 20): AccessibilityNodeInfo {
        val end = SystemClock.uptimeMillis() + seconds * 1_000
        while (SystemClock.uptimeMillis() < end) {
            find(text)?.let { return it }
            SystemClock.sleep(200)
        }
        throw AssertionError("“$text” did not show. There is: " + nodes(phone.uiAutomation.rootInActiveWindow).mapNotNull { it.text ?: it.contentDescription }.joinToString("|"))
    }

    private fun press(text: String) {
        val node = see(text)
        assertTrue(generateSequence(node) { it.parent }.first { it.isClickable }.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

    private fun kept(id: String) = File(app.filesDir, "creations/$id/data.json").takeIf { it.exists() }?.readText()

    private fun box() = app.getSystemService(ActivityManager::class.java).runningAppProcesses.firstOrNull { it.processName.endsWith(":creation") }?.pid

    @Test
    fun itOpensWithTheBarOfCardoAndCloses() {
        val id = keep("Dice", "<h1>Hello from the page</h1>")
        library.open(app, id)
        see("Hello from the page")
        see("Dice")
        see("A creation in Cardo")
        everyThreadOfTheEngineIsClosed(box()!!)
        press("Close")
        wait("the process of the box is still there") { box() == null }
        assertNull(find("Hello from the page"))
    }

    @Test
    fun aStuckOneCanBeTakenBackToTheVersionBefore() {
        val id = keep("Loop", "<p>The good one</p>")
        keep("Loop", "<p>The bad one</p><script>setTimeout(() => { while (true) {} }, 1000)</script>", id)
        library.open(app, id)
        see("is not answering", seconds = 30)
        press("Go back to version 1")
        see("The good one")
        assertEquals(1, runBlocking { library.creations.first() }.first { it.id == id }.version)
        press("Close")
    }

    @Test
    fun oneThatNeverFinishesLoadingIsStuckToo() {
        library.open(app, keep("Slow", "<p>x</p><script>while (true) {}</script>"))
        see("is not answering", seconds = 40)
        press("Close")
    }

    @Test
    fun oneThatTakesTheMemoryStops() {
        library.open(app, keep("Hungry", "<script>const all = []; setInterval(() => { for (let i = 0; i < 20; i++) all.push(new Uint8Array(16 << 20).fill(1)); }, 10)</script>"))
        see("has stopped", seconds = 60)
        press("Close")
    }

    @Test
    fun oneThatFloodsTheWindowStopsAndCanBeTakenBack() {
        val id = keep("Flood", "<p>The good one</p>")
        keep("Flood", "<script>addEventListener('load', () => { while (true) console.log('x') })</script>", id)
        library.open(app, id)
        see("has stopped")
        press("Go back to version 1")
        see("The good one")
        press("Close")
    }

    @Test
    fun oneThatGrowsWithoutEndIsStoppedAndCardoGoesOn() {
        library.open(app, keep("Growing", "<script>setInterval(() => { for (let i = 0; i < 5000; i++) document.body.append(document.createElement('button')) })</script>"))
        val end = SystemClock.uptimeMillis() + 60_000
        var worst = 0L
        while (find("is not answering") == null && find("has stopped") == null) {
            assertTrue("it is still growing", SystemClock.uptimeMillis() < end)
            val asked = SystemClock.uptimeMillis()
            phone.runOnMainSync {}
            worst = maxOf(worst, SystemClock.uptimeMillis() - asked)
            SystemClock.sleep(200)
        }
        assertTrue("Cardo itself took $worst ms to answer", worst < 1_000)
        press("Close")
    }

    @Test
    fun aWindowThatIsOpenChangesToTheCreationItIsGiven() {
        val (one, other) = List(2) { keep("Good $it", "<p>Page number $it</p>") }
        val open = Creations.intent(app, one, own = false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(open)
        see("Page number 0")
        app.startActivity(Intent(open).setData(Uri.fromParts("creation", other, null)))
        see("Page number 1")
        press("Close")
    }

    @Test
    fun outOfSightItMakesNoSoundAndDoesNothing() {
        val id = keep(
            "Noise",
            "<button onclick='const all = new AudioContext(), tone = all.createOscillator(); tone.connect(all.destination); tone.start()'>Play it</button>" +
                "<script>let n = 0; setInterval(() => cardo.save({ n: ++n }), 200)</script>",
        )
        library.open(app, id)
        val before = sounds()
        tap("Play it")
        wait("the page makes no sound, so this proves nothing") { sounds() > before }
        home()
        wait("it goes on making its sound") { sounds() == before }
        // Before the minute in which it would be closed.
        wait("it goes on working") { kept(id).let { SystemClock.sleep(3_000); it == kept(id) } }
        val saved = kept(id)
        library.open(app, id)
        wait("it does not go on when it is back") { kept(id) != saved }
        press("Close")
    }

    /** This one takes the sound from under the part that would have made it quiet. */
    @Test
    fun oneThatGoesOnMakingNoiseIsClosedAMinuteLater() {
        library.open(app, keep("Loud", "<button onclick='const all = new (Object.getPrototypeOf(AudioContext))(), tone = all.createOscillator(); tone.connect(all.destination); tone.start()'>Play it</button>"))
        val before = sounds()
        tap("Play it")
        wait("the page makes no sound, so this proves nothing") { sounds() > before }
        home()
        SystemClock.sleep(20_000)
        assertTrue("it was quiet before, so this proves nothing", sounds() > before)
        wait("it goes on making its sound", seconds = 60) { sounds() == before }
    }

    private fun sounds() = app.getSystemService(AudioManager::class.java).activePlaybackConfigurations.size

    /** A finger on the glass, which the page counts as one. */
    private fun tap(text: String) {
        val place = Rect().also { see(text).getBoundsInScreen(it) }
        phone.uiAutomation.executeShellCommand("input tap ${place.centerX()} ${place.centerY()}").close()
    }

    private fun home() = app.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    /** All that are open share one engine: what one does to it may not show in another. */
    @Test
    fun oneThatIsClosedOrStuckDoesNotStopTheNext() {
        val good = List(4) { keep("Good $it", "<p>Page number $it</p>") }
        for ((at, id) in good.withIndex()) {
            library.open(app, id)
            see("Page number $at")
            press("Close")
        }
        library.open(app, good[0])
        see("Page number 0")
        library.open(app, keep("Loop", "<p>x</p><script>setTimeout(() => { while (true) {} }, 500)</script>"))
        see("is not answering", seconds = 30)
        library.open(app, good[0])
        see("Page number 0")
        SystemClock.sleep(1_000)
        assertNull(find("has stopped"))
        press("Close")
    }

    @Test
    fun whatItSavesIsThereNextTimeAndInTheNextVersion() {
        val html = "<p id=p></p><script>const n = (cardo.load() || 0) + 1; cardo.save(n); document.getElementById('p').textContent = 'Opened ' + n;</script>"
        val id = keep("Count", html)
        library.open(app, id)
        see("Opened 1")
        press("Close")
        SystemClock.sleep(1_500)
        keep("Count", html.replace("Opened", "New, opened"), id)
        library.open(app, id)
        see("New, opened 2")
        press("Close")
    }

    @Test
    fun aNewVersionShowsWhileItIsOpenAndDeletingItToo() {
        val id = keep("Live", "<p>One</p>")
        library.open(app, id)
        see("One")
        runBlocking { library.save(id, "Live", "<p>Two</p>") }
        see("Two")
        runBlocking { library.delete(id) }
        see("This creation has been deleted")
        press("Close")
    }

    /** Two windows in a process, or two screens of Cardo. */
    @Test
    fun whoStopsListeningDoesNotTakeTheNewsFromTheRest() = runBlocking {
        val folder = File(app.cacheDir, "news").apply { deleteRecursively() }
        val heard = AtomicInteger()
        val stays = launch(Dispatchers.IO) { Creations.changes(folder).collect { heard.incrementAndGet() } }
        val leaves = launch(Dispatchers.IO) { Creations.changes(folder).collect {} }
        delay(500)
        leaves.cancelAndJoin()
        val before = heard.get()
        File(folder, "a.json").writeText("{}")
        delay(1_000)
        stays.cancelAndJoin()
        assertTrue("nothing was heard of the change", heard.get() > before)
    }

    @Test
    @Suppress("DEPRECATION")
    fun aFileGoesOutAndComesBackAndABadOneDoesNot() = runBlocking {
        val html = "<title>Dice</title><p>Six</p>"
        val id = (library.save(null, "Dice", html) as Saved.Done).creation.id.also { made += it }
        val file = library.share(id)!!.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals(Creations.Incoming.Ready("Dice", html), library.read(file))
        assertTrue(library.export("tip", file))
        assertEquals(library.html("tip"), (library.read(file) as Creations.Incoming.Ready).html)

        fun write(text: String) = app.contentResolver.openOutputStream(file, "wt")!!.use { it.write(text.toByteArray()) }
        for ((text, why) in mapOf(
            "" to Creations.Reason.UNREADABLE,
            "PK\u0003\u0004\u0000" to Creations.Reason.UNREADABLE,
            "<p>x</p><script src='https://example.com/a.js'></script>" to Creations.Reason.NEEDS_MORE,
            "<p>" + "x".repeat(700 * 1024) to Creations.Reason.BIG,
        )) {
            write(text)
            assertEquals(Creations.Incoming.Refused(why), library.read(file))
        }
    }

    /** The whole box, as it ships, against every attack. */
    @Test
    fun nothingGetsOutOfTheRealWindow() {
        Listeners(Attacks.all).use { listeners ->
            val (leaving, staying) = Attacks.all.partition { it.leaves }
            for (group in listOf(staying) + leaving.chunked(1)) {
                val id = keep("Hostile", Attacks.page(group, { "127.0.0.1" }, listeners::port))
                library.open(app, id)
                see("A creation in Cardo")
                SystemClock.sleep(if (group.size > 1) 6_000 else 1_500)
                assertNotNull("the bar went away after ${group.first().name}", find("A creation in Cardo"))
                press("Close")
                SystemClock.sleep(800)
            }
            assertEquals(emptySet<String>(), listeners.take())
        }
    }
}
