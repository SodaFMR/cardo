package io.github.sodafmr.cardo.creations.box

import android.app.ActivityManager
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.AndroidRuntimeException
import android.view.WindowInsets
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import io.github.sodafmr.cardo.creations.CreationStore
import io.github.sodafmr.cardo.creations.Creations
import io.github.sodafmr.cardo.creations.ui.BoxScreen
import io.github.sodafmr.cardo.creations.ui.Trouble
import io.github.sodafmr.cardo.settings.AppLanguage
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.settings.SettingsRepository
import io.github.sodafmr.cardo.ui.panel.cards.InLanguage
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The window a creation runs in. It is a process of its own, with nothing in it but the engine: a creation that hangs,
 * crashes or takes all the memory takes this process with it and never Cardo, whose alarms and microphone are in the
 * other one. The bar on top is drawn by Cardo and the page cannot reach it, so its close button always works.
 */
class CreationActivity : ComponentActivity() {
    private lateinit var id: String
    private lateinit var store: CreationStore
    private var prefs by mutableStateOf<CardoPrefs?>(null)
    private var name by mutableStateOf("")
    private var before by mutableStateOf<Int?>(null)
    private var box by mutableStateOf<Box?>(null)
    private var ready by mutableStateOf(false)
    private var trouble by mutableStateOf<Trouble?>(null)

    /** The version that is open, to know a change that matters from one that does not. */
    private var version = 0

    /** Questions to the page it has not answered. */
    private var unanswered = 0
    private var backAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        // First of all, on the thread the engine will start its own from: they inherit the closed network.
        val closed = isOwnProcess() && SocketFilter.close(cacheDir)
        if (closed) Box.prepare()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        windows++
        val asked = Creations.idOf(intent) ?: return finish()
        id = asked
        if (!closed) trouble = Trouble.PHONE
        setContent {
            val prefs = prefs ?: return@setContent
            CardoTheme {
                InLanguage(prefs.lang) {
                    BoxScreen(name, ready, trouble, before, ::finish, ::goBack, ::again) { modifier -> box?.let { Page(it, modifier) } }
                }
            }
        }
        onBackPressedDispatcher.addCallback(this) { back() }
        lifecycleScope.launch {
            val read = withContext(Dispatchers.IO) { SettingsRepository(applicationContext).prefs.first() }
            store = Creations.store(applicationContext) { read.lang }
            prefs = read
            if (trouble == null && !engineWorks()) trouble = Trouble.ENGINE
            launch { Creations.changes(applicationContext).collect { look() } }
            launch { watch() }
        }
    }

    @Composable
    private fun Page(box: Box, modifier: Modifier) = key(box) { AndroidView({ box.view }, modifier) }

    /** Reads what is known about the creation, and opens it again when its text is another one: Cardo may be changing it. */
    private suspend fun look() {
        val found = withContext(Dispatchers.IO) { store.creation(id)?.let { Triple(it, store.html(id), store.before(id)) } }
        val html = found?.second
        if (html == null) {
            fail(Trouble.GONE)
            return
        }
        name = found.first.title
        before = found.third
        title = name
        setTaskDescription(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ActivityManager.TaskDescription.Builder().setLabel(name).build() else ActivityManager.TaskDescription(name))
        if (trouble == Trouble.PHONE || trouble == Trouble.ENGINE || found.first.version == version) return
        version = found.first.version
        open(html)
    }

    private fun open(html: String) {
        val prefs = prefs ?: return
        box?.close()
        ready = false
        trouble = null
        unanswered = 0
        val page = BoxPage(applicationContext, id, html, { store.data(id) }, AppLanguage.tag(prefs.lang), resources.configuration.fontScale)
        box = try {
            Box(this, page, Hands(), onReady = { ready = true; unanswered = 0 }, onGone = { fail(Trouble.STOPPED) }).also { box ->
                // The screen already leaves room for the bars and the keyboard, and the engine would leave it once more.
                box.view.setOnApplyWindowInsetsListener { _, _ -> WindowInsets.CONSUMED }
                box.open()
            }
        } catch (_: AndroidRuntimeException) {
            trouble = Trouble.ENGINE
            null
        }
    }

    private fun fail(why: Trouble) {
        box?.close()
        box = null
        trouble = why
    }

    private fun again() {
        version = 0
        lifecycleScope.launch { look() }
    }

    private fun goBack() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { store.undo(id) }
            look()
        }
    }

    /**
     * Asks the page for a sign of life every so often. A page in an endless loop never gives one. What counts is
     * questions without an answer, not time, so a phone that is busy with something else does not raise the alarm.
     */
    private suspend fun watch() {
        while (true) {
            delay(if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) BEAT_MS else SLOW_BEAT_MS)
            val box = box ?: continue
            if (unanswered >= if (ready) BEATS else BEATS_TO_OPEN) {
                fail(Trouble.STUCK)
                continue
            }
            unanswered++
            box.ask { unanswered = 0 }
        }
    }

    /** Back closes what the page has open on top of itself, and otherwise the creation. A second press always leaves. */
    private fun back() {
        val box = box
        val now = System.nanoTime()
        if (box == null || !ready || now - backAt < SECOND_PRESS_NS) return finish()
        backAt = now
        var waiting = true
        fun leave() {
            if (waiting) finish()
            waiting = false
        }
        box.closeDialog { closed -> if (closed) waiting = false else leave() }
        lifecycleScope.launch {
            delay(ANSWER_MS)
            leave()
        }
    }

    override fun onStart() {
        super.onStart()
        box?.view?.onResume()
    }

    override fun onStop() {
        box?.view?.onPause()
        super.onStop()
    }

    override fun onDestroy() {
        box?.close()
        super.onDestroy()
        // The next creation starts with a new engine, and the memory of this one is free at once.
        windows--
        if (isFinishing && windows == 0 && isOwnProcess()) Process.killProcess(Process.myPid())
    }

    private fun isOwnProcess() = Application.getProcessName() != packageName

    private fun engineWorks(): Boolean {
        val engine = WebView.getCurrentWebViewPackage()?.versionName ?: return false
        return (engine.substringBefore('.').toIntOrNull() ?: 0) >= OLDEST_ENGINE
    }

    /** What the creation is allowed to have done. Called on the thread that reads its messages. */
    private inner class Hands : Door {
        override fun save(text: String) {
            store.keepData(id, text)
        }

        override fun vibrate(milliseconds: Long) {
            if (prefs?.haptics == true) getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(milliseconds, VibrationEffect.DEFAULT_AMPLITUDE))
        }

        override fun share(text: String) = runOnUiThread {
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@runOnUiThread
            try {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
            } catch (_: ActivityNotFoundException) {
                // Nothing on this phone takes text.
            }
        }

        override fun misused() = runOnUiThread { fail(Trouble.STOPPED) }
    }

    private companion object {
        /** How many of these windows there are in the process. Only the main thread counts. */
        var windows = 0

        const val BEAT_MS = 2_000L
        const val SLOW_BEAT_MS = 15_000L
        const val BEATS = 3
        const val BEATS_TO_OPEN = 7
        const val ANSWER_MS = 400L
        const val SECOND_PRESS_NS = 2_000_000_000L

        /** The first engine that draws the stylesheet as it is meant (`:has()` and `color-mix()`), of March 2023. */
        const val OLDEST_ENGINE = 111
    }
}
