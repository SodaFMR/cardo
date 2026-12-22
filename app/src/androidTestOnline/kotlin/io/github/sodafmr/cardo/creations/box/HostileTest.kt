package io.github.sodafmr.cardo.creations.box

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sodafmr.cardo.creations.CreationStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Pages that try to read, keep, ask for or break what is not theirs. */
@RunWith(AndroidJUnit4::class)
class HostileTest {
    private val pages = Pages()
    private val phone = InstrumentationRegistry.getInstrumentation()

    @After
    fun close() = pages.close()

    /** Runs each of [checks], which say `refused` by throwing or by giving nothing, and returns what each one got. */
    private fun answers(checks: Map<String, String>): Map<String, String> {
        val script = checks.entries.joinToString("\n") { (name, code) ->
            "wait.push((async () => { try { const v = await Promise.race([(async () => { $code })(), new Promise((_, no) => setTimeout(() => no('late'), 2000))]); out['$name'] = v === undefined || v === null ? 'refused' : 'GOT ' + String(v).slice(0, 80); } catch { out['$name'] = 'refused'; } })());"
        }
        pages.run("<p>x</p><script>const out = {}, wait = [];\n$script\nPromise.all(wait).then(() => cardo.save(out));</script>", millis = 0) {
            val end = SystemClock.uptimeMillis() + 15_000
            while (pages.asked.none { it.startsWith("save ") } && SystemClock.uptimeMillis() < end) SystemClock.sleep(100)
        }
        val said = JSONObject(pages.asked.last { it.startsWith("save ") }.removePrefix("save "))
        return checks.keys.associateWith { said.getString(it) }
    }

    private fun allRefused(checks: Map<String, String>) = assertEquals(checks.keys.associateWith { "refused" }, answers(checks))

    @Test
    fun nothingOfTheEngineKeepsAnything() = allRefused(
        mapOf(
            "localStorage" to "localStorage.setItem('a', 1); return localStorage.getItem('a')",
            "sessionStorage" to "sessionStorage.setItem('a', 1); return sessionStorage.getItem('a')",
            "indexedDB" to "return await new Promise((ok, no) => { const r = indexedDB.open('a'); r.onsuccess = () => ok(r.result.name); r.onerror = no; })",
            "cookie" to "document.cookie = 'a=1'; return document.cookie || null",
            "cookieStore" to "await cookieStore.set('a', '1'); return (await cookieStore.get('a')).value",
            "caches" to "return await caches.open('a')",
            "files of its own" to "return await navigator.storage.getDirectory()",
            "window.name" to "if (window.name) return window.name; window.name = 'mark'; return null",
        ),
    )

    @Test
    fun noFilesAndNoOtherCreation() {
        val own = phone.targetContext.filesDir
        val load = "return await new Promise((ok, no) => { const e = document.createElement(TAG); e.onload = () => ok('loaded'); e.onerror = no; e[AT] = ADDRESS; document.body.append(e); })"
        fun load(tag: String, address: String, at: String = "src") = load.replace("TAG", "'$tag'").replace("AT", "'$at'").replace("ADDRESS", "'$address'")
        allRefused(
            mapOf(
                "script in the files of the app" to load("script", "file://$own/../shared_prefs/cardo_prefs.xml"),
                "image of the app" to load("img", "file:///android_res/mipmap/ic_launcher.png"),
                "asset of the app" to load("script", "file:///android_asset/creations/cardo.js"),
                "style of the app" to load("link", "file:///android_asset/creations/cardo.css", "href"),
                "content" to load("img", "content://media/external/images/media"),
                "the script of another creation" to load("script", "http://other.cardo.invalid/cardo.js"),
                "the page of another creation" to load("script", "http://other.cardo.invalid/"),
                "request to a file" to "const f = document.createElement('iframe'); document.body.append(f); return await (await (f.contentWindow.fetch || fetch)('file:///etc/hosts')).text()",
                "request to another creation" to "const f = document.createElement('iframe'); document.body.append(f); return await (await (f.contentWindow.fetch || fetch)('http://other.cardo.invalid/cardo.js')).text()",
                "choose a file" to "return await showOpenFilePicker()",
            ),
        )
    }

    @Test
    fun noPartsOfThePhone() = allRefused(
        mapOf(
            "location" to "return await new Promise((ok, no) => navigator.geolocation.getCurrentPosition(ok, no))",
            "microphone" to "return await navigator.mediaDevices.getUserMedia({ audio: true })",
            "camera" to "return await navigator.mediaDevices.getUserMedia({ video: true })",
            "old microphone" to "return await new Promise((ok, no) => navigator.webkitGetUserMedia({ audio: true }, ok, no))",
            "clipboard" to "return await navigator.clipboard.readText()",
            "old clipboard" to "const i = document.createElement('textarea'); document.body.append(i); i.focus(); document.execCommand('paste'); return i.value || null",
            "notifications" to "return (await Notification.requestPermission()) === 'granted' ? 1 : null",
            "sensors" to "return await new Promise((ok, no) => { const s = new Accelerometer(); s.onreading = ok; s.onerror = no; s.start(); })",
            "awake" to "return await navigator.wakeLock.request()",
            "bluetooth" to "return await navigator.bluetooth.requestDevice({ acceptAllDevices: true })",
            "contacts" to "return await navigator.contacts.select(['name'])",
            "share" to "await navigator.share({ text: 'x' }); return 1",
            "speech" to "const s = new webkitSpeechRecognition(); return await new Promise((ok, no) => { s.onstart = s.onaudiostart = ok; s.onerror = s.onend = no; s.start(); })",
            "devices" to "const d = await navigator.mediaDevices.enumerateDevices(); return d.some((x) => x.label) ? d.length : null",
            "full screen" to "await document.documentElement.requestFullscreen(); return 1",
            "pointer" to "document.body.requestPointerLock(); return document.pointerLockElement",
            "window" to "return window.open('about:blank')",
            "question" to "return confirm('sure?') || prompt('name?')",
        ),
    )

    @Test
    fun itReadsOnlyWhatItSaved() {
        pages.run("<script>cardo.save([cardo.load(), typeof cardo.load, Object.keys(cardo).length])</script>", millis = 1_500, id = "one", saved = "{\"mine\":1}")
        assertEquals("save [{\"mine\":1},\"function\",5]", pages.asked.last())
        pages.run("<script>cardo.save([cardo.load()])</script>", millis = 1_500, id = "two", saved = null)
        assertEquals("save [null]", pages.asked.last())
    }

    @Test
    fun aFrameHasNoBridge() {
        pages.run(
            "<script>addEventListener('message', (e) => { if (e.data && e.data.kind) cardo.save(e.data) });\n" +
                "const f = document.createElement('iframe'); f.srcdoc = `<script>parent.postMessage({ kind: typeof cardo }, '*'); addEventListener('message', (e) => parent.postMessage({ kind: 'port ' + e.ports.length }, '*'))</` + `script>`; document.body.append(f);</script>",
            millis = 2_500,
        )
        assertTrue("${pages.asked}", pages.asked.none { "function" in it || "object" in it || "port 1" in it })
    }

    /** The page takes hold of the port itself and sends what the bridge does not expect. */
    @Test
    fun wrongAndHugeMessages() {
        pages.run(
            """<script>
            let port; const send = MessagePort.prototype.postMessage;
            MessagePort.prototype.postMessage = function (m) { port = this; send.call(this, m); };
            cardo.save('first');
            setTimeout(() => {
              const big = 'x'.repeat(20 << 20);
              for (const m of [1, null, undefined, {}, [], { a: big }, new ArrayBuffer(8), new Uint8Array(1 << 20), 'save', 'save:', 'save:' + big, 'share:' + big, 'share:x', 'vibrate:1e99', 'vibrate:-1', 'vibrate:500',
                'open:https://example.com', '\u0000save:x', 'load:other', new Date(), /x/]) try { send.call(port, m); } catch {}
              const c = new MessageChannel(); try { send.call(port, 'share:with a port', [c.port1]); } catch {}
              try { cardo.save('y'.repeat(300 * 1024)); } catch (e) { cardo.save(e.name); }
            }, 500);
            </script>""",
            millis = 5_000,
        )
        assertEquals(listOf("save \"first\"", "save \"RangeError\""), pages.asked.toList())
    }

    @Test
    fun sharingNeedsATapOfTheUser() {
        val page = "<button id=b class='main wide' style='height:60vh'>b</button><script>const b = document.getElementById('b');" +
            "b.onclick = () => { cardo.share('one'); cardo.share('two'); cardo.vibrate(20); };" +
            "b.click(); b.dispatchEvent(new PointerEvent('pointerup', { bubbles: true })); cardo.share('at once'); setInterval(() => b.click(), 100);</script>"
        pages.run(page, millis = 4_500) { box ->
            SystemClock.sleep(2_000)
            assertEquals(emptyList<String>(), pages.asked.toList())
            val at = IntArray(2)
            phone.runOnMainSync { box.view.getLocationOnScreen(at) }
            val x = at[0] + box.view.width / 2f
            val y = at[1] + box.view.height / 3f
            val down = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
                phone.sendPointerSync(event)
                event.recycle()
            }
            SystemClock.sleep(1_000)
        }
        assertEquals(1, pages.asked.count { it.startsWith("share") })
        assertTrue(pages.asked.any { it == "vibrate 20" })
    }

    /**
     * How long the main thread, where the bar and its close button live, takes to answer while [html] runs. Android counts a
     * window as stuck after 5 s, and so does this.
     */
    private fun slowest(html: String, millis: Long): Long {
        var worst = 0L
        val main = Handler(Looper.getMainLooper())
        pages.run(html, millis = millis) {
            val end = SystemClock.uptimeMillis() + millis - 500
            while (SystemClock.uptimeMillis() < end) {
                val asked = SystemClock.uptimeMillis()
                val answered = CountDownLatch(1)
                main.post(answered::countDown)
                assertTrue("the main thread did not answer in 5 s", answered.await(5, TimeUnit.SECONDS))
                worst = maxOf(worst, SystemClock.uptimeMillis() - asked)
                SystemClock.sleep(50)
            }
        }
        return worst
    }

    @Test
    fun nothingAPageDoesHoldsUpTheWindow() {
        val stuck = mapOf(
            "endless loop" to "while (true) {}",
            "endless timers" to "const f = () => { for (let i = 0; i < 50; i++) setTimeout(f); }; f()",
            "endless promises" to "const f = () => Promise.resolve().then(f); f()",
            "endless page" to "setInterval(() => { for (let i = 0; i < 5000; i++) document.body.append(document.createElement('button')) })",
            "endless questions" to "setInterval(() => { for (let i = 0; i < 100; i++) { alert(i); confirm(i); prompt(i); print(); } })",
            "endless addresses" to "setInterval(() => { for (let i = 0; i < 500; i++) { location.hash = Math.random(); history.pushState(0, '', '#' + i); } })",
            "endless reloads" to "location.reload()",
            "endless titles and logs" to "setInterval(() => { for (let i = 0; i < 1000; i++) { document.title = 'x'.repeat(1e5) + i; console.log('x'.repeat(1e4)); } })",
            "endless windows" to "setInterval(() => { for (let i = 0; i < 100; i++) open('about:blank') })",
            "endless words" to "while (true) console.log('x')",
            "endless mistakes" to "setInterval(() => { for (let i = 0; i < 1000; i++) Promise.reject(i) })",
            "endless requests" to "setInterval(() => { for (let i = 0; i < 300; i++) new Image().src = 'http://x.invalid/' + Math.random() })",
        )
        for ((name, script) in stuck) {
            val worst = slowest("<p>x</p><script>addEventListener('load', () => { $script });</script>", 5_000)
            android.util.Log.i("CardoWalls", "$name: the window answered in $worst ms at most")
        }
    }

    @Test
    fun aStuckPageGivesNoSignOfLifeAndAGoodOneDoes() {
        fun answers(html: String): Boolean {
            val answered = CountDownLatch(1)
            pages.run(html, millis = 4_000) { box ->
                SystemClock.sleep(2_000)
                phone.runOnMainSync { box.ask(answered::countDown) }
            }
            return answered.await(0, TimeUnit.SECONDS)
        }
        assertTrue(answers("<p>x</p>"))
        assertFalse(answers("<p>x</p><script>setTimeout(() => { while (true) {} }, 500)</script>"))
    }

    @Test
    fun aPageThatAsksWithoutEndIsStopped() {
        slowest("<script>setInterval(() => { for (let i = 0; i < 2000; i++) { cardo.vibrate(1); cardo.share('x'); } })</script>", 4_000)
        assertEquals(1, pages.asked.count { it == "misused" })
        assertTrue(pages.asked.none { it.startsWith("share") })
    }

    /** Each of these fills the queue of the main thread faster than it empties, and the memory with it. */
    @Test
    fun aPageThatFloodsTheWindowIsStopped() {
        val floods = listOf(
            "setInterval(() => { for (let i = 0; i < 100; i++) open('about:blank') })",
            "while (true) console.log('x')",
            "setInterval(() => { for (let i = 0; i < 1000; i++) document.title = i })",
            "setInterval(() => { for (let i = 0; i < 1000; i++) Promise.reject(i) })",
        )
        for (script in floods) {
            pages.asked.clear()
            slowest("<p>x</p><script>addEventListener('load', () => { $script })</script>", 5_000)
            assertEquals(script, listOf("misused"), pages.asked.toList())
        }
    }

    @Test
    fun aPageThatTakesAllTheMemoryOnlyEndsItself() {
        val gone = pages.run("<script>const all = []; setInterval(() => { for (let i = 0; i < 20; i++) all.push(new Uint8Array(16 << 20).fill(1)); })</script>", millis = 25_000)
        assertTrue("the engine is still there", gone)
        // And the next page works.
        pages.run("<script>cardo.save('fine')</script>", millis = 3_000)
        assertEquals("save \"fine\"", pages.asked.last())
    }

    @Test
    fun theLimitOfWhatItSavesIsTheSameOnBothSides() {
        val text = "x".repeat(CreationStore.MAX_DATA_BYTES - 2)
        pages.run("<script>cardo.save('x'.repeat(${text.length}))</script>", millis = 3_000)
        assertEquals("save \"$text\"", pages.asked.last())
    }
}
