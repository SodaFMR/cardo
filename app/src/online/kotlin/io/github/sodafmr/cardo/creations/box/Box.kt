package io.github.sodafmr.cardo.creations.box

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.view.textclassifier.TextClassifier
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ServiceWorkerController
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * The walls between a creation and the network that are inside the engine. Each one closes most ways out by itself, and
 * the tests open all but one to prove it. None of them closes everything. Two more are outside of the engine and hold for
 * the whole process: [SocketFilter], which does, and [Box.leadNowhere].
 */
internal enum class Wall {
    /** Cardo answers every request itself. */
    ANSWERS,

    /** The engine is told not to use the network. */
    NO_LOADS,

    /** The page carries a policy that allows nothing from outside and has no origin. */
    POLICY,
    ;

    companion object {
        val All: Set<Wall> = entries.toSet()
    }
}

/**
 * One creation running: the view that shows it and the one way out of it, [Bridge]. Everything else a browser can do is
 * off.
 *
 * @param onReady the page has been read to its end and can be drawn. It may be said twice.
 * @param onGone the engine's process ended and the box is of no more use. True when Cardo ended it because of another
 * creation, since all that are open share that process, and false when it failed or the phone needed the memory.
 */
@SuppressLint("ViewConstructor")
internal class Box(
    context: Context,
    private val page: BoxPage,
    private val door: Door,
    private val onReady: () -> Unit,
    private val onGone: (forAnother: Boolean) -> Unit,
    private val walls: Set<Wall> = Wall.All,
    now: () -> Long = SystemClock::uptimeMillis,
) {
    private val taps = Taps(now)
    private val noise = Noise(now)
    private val main = Handler(Looper.getMainLooper())
    private val bridge = Bridge(object : Door by door { override fun misused() { main.post(::stop) } }, taps, now)

    // Off the main thread, so that a page that never stops sending cannot hold up the bar and its close button.
    private val reader = Reader { bridge.receive(null) }.apply { start() }
    private var port: WebMessagePort? = null
    private var closed = false
    private var stopped = false

    val view: WebView = Page(context, taps).apply {
        close(settings)
        setBackgroundColor(Color.TRANSPARENT)
        webViewClient = Client()
        webChromeClient = NothingElse(::heard)
        // Neither passwords nor addresses are offered to a page, and what it shows is not searched for links to other apps.
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        setTextClassifier(TextClassifier.NO_OP)
        overScrollMode = View.OVER_SCROLL_NEVER
        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
    }

    fun open() = view.loadUrl(page.address)

    /** Asks the page for a sign of life. [answer] comes back on the main thread, or never if the page is stuck. */
    fun ask(answer: () -> Unit) = view.evaluateJavascript("1") { if (!closed) answer() }

    /** Closes the sheet the page has open, if it has one, and says whether it did. A page can lie about it. */
    fun closeDialog(answer: (Boolean) -> Unit) = view.evaluateJavascript(CLOSE_DIALOG) { if (!closed) answer(it == "true") }

    /** With [stuck] it also ends the engine's process, where a page in an endless loop would go on after its view is gone. */
    fun close(stuck: Boolean = false) {
        if (closed) return
        closed = true
        port?.close()
        reader.quitSafely()
        if (stuck) end()
        view.destroy()
    }

    private fun end() {
        endedAt = SystemClock.uptimeMillis()
        view.webViewRenderProcess?.terminate()
    }

    /** The page made something happen here. The engine says it on the main thread, where a flood leaves no turn for the close button. */
    private fun heard() {
        if (noise.tooMuch()) stop()
    }

    /** Ends what the page does at once. The window is told a little later, since the view may not be destroyed in the middle of a call. */
    private fun stop() {
        if (closed || stopped) return
        stopped = true
        end()
        main.post { if (!closed) door.misused() }
    }

    private fun connect() {
        if (port != null || closed) return
        val (ours, theirs) = view.createWebMessageChannel()
        port = ours
        ours.setWebMessageCallback(
            object : WebMessagePort.WebMessageCallback() {
                override fun onMessage(port: WebMessagePort, message: WebMessage) = bridge.receive(message.data)
            },
            Handler(reader.looper),
        )
        // It goes to the main frame only, and whoever has this end is who can talk to Cardo.
        view.postWebMessage(WebMessage("", arrayOf(theirs)), Uri.EMPTY)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun close(settings: WebSettings) = with(settings) {
        javaScriptEnabled = true
        blockNetworkLoads = Wall.NO_LOADS in walls
        cacheMode = WebSettings.LOAD_NO_CACHE
        allowFileAccess = false
        allowContentAccess = false
        domStorageEnabled = false
        setGeolocationEnabled(false)
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        // It would ask a service of the phone about the address of the page.
        safeBrowsingEnabled = false
        disabledActionModeMenuItems = WebSettings.MENU_ITEM_SHARE or WebSettings.MENU_ITEM_WEB_SEARCH or WebSettings.MENU_ITEM_PROCESS_TEXT
        // The stylesheet grows the text, and the widths that go with it.
        textZoom = 100
        setSupportZoom(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) isAlgorithmicDarkeningAllowed = false
        CookieManager.getInstance().setAcceptCookie(false)
        ServiceWorkerController.getInstance().serviceWorkerWebSettings.let {
            it.blockNetworkLoads = true
            it.allowFileAccess = false
            it.allowContentAccess = false
        }
    }

    private inner class Client : WebViewClient() {
        /** Runs on a thread of the engine. */
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val own = request.url.host == Uri.parse(page.address).host
            return if (own || Wall.ANSWERS in walls) page.answer(request.method, request.url) else null
        }

        /** No other page, no other app. */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = Wall.ANSWERS in walls

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) = heard()

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = heard()

        override fun onPageFinished(view: WebView, url: String) {
            if (url != page.address) return
            connect()
            // It is there when it can be drawn, a little after it has been read. An engine that never says so is not waited for.
            val drawn = object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) = shown()
            }
            view.postVisualStateCallback(0, drawn)
            view.postDelayed(::shown, DRAWN_BY_MS)
        }

        private fun shown() {
            if (!closed) onReady()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (!closed && !stopped) onGone(SystemClock.uptimeMillis() - endedAt < OF_THE_SAME_END_MS)
            return true
        }
    }

    /**
     * The engine reads each message on this thread before it hands it over, and throws there when a page sent bytes instead
     * of text. That one counts as a message that says nothing, and the next one is read.
     */
    private class Reader(private val onUnreadable: () -> Unit) : HandlerThread("creation") {
        override fun onLooperPrepared() {
            while (true) {
                try {
                    return Looper.loop()
                } catch (_: IllegalStateException) {
                    onUnreadable()
                }
            }
        }
    }

    /** What a page can ask of the window around it: refused, without a word in the log, and counted by [heard]. */
    private class NothingElse(private val heard: () -> Unit) : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest) = request.deny()

        override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) = callback.invoke(origin, false, false)

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            heard()
            return false
        }

        override fun onShowFileChooser(view: WebView, filePathCallback: ValueCallback<Array<Uri>>, fileChooserParams: FileChooserParams): Boolean {
            filePathCallback.onReceiveValue(null)
            return true
        }

        override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult) = refuse(result)

        override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult) = refuse(result)

        override fun onJsPrompt(view: WebView, url: String, message: String, defaultValue: String, result: JsPromptResult) = refuse(result)

        override fun onJsBeforeUnload(view: WebView, url: String, message: String, result: JsResult): Boolean {
            result.confirm()
            heard()
            return true
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) = callback.onCustomViewHidden()

        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ALPHA_8)

        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
            heard()
            return true
        }

        override fun onReceivedTitle(view: WebView, title: String?) = heard()

        private fun refuse(result: JsResult): Boolean {
            result.cancel()
            heard()
            return true
        }
    }

    /** The view, telling [taps] about every tap: of a finger, of a key and of a screen reader. */
    @SuppressLint("ViewConstructor")
    private class Page(context: Context, private val taps: Taps) : WebView(context) {
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_UP) taps.seen()
            return super.onTouchEvent(event)
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_UP && event.keyCode in Presses) taps.seen()
            return super.dispatchKeyEvent(event)
        }

        override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider? = super.getAccessibilityNodeProvider()?.let { Watched(it) }

        private inner class Watched(private val inner: AccessibilityNodeProvider) : AccessibilityNodeProvider() {
            override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? = inner.createAccessibilityNodeInfo(virtualViewId)

            override fun addExtraDataToAccessibilityNodeInfo(virtualViewId: Int, info: AccessibilityNodeInfo, extraDataKey: String, arguments: Bundle?) =
                inner.addExtraDataToAccessibilityNodeInfo(virtualViewId, info, extraDataKey, arguments)

            override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
                if (action == AccessibilityNodeInfo.ACTION_CLICK) taps.seen()
                return inner.performAction(virtualViewId, action, arguments)
            }

            override fun findAccessibilityNodeInfosByText(text: String, virtualViewId: Int): List<AccessibilityNodeInfo>? =
                inner.findAccessibilityNodeInfosByText(text, virtualViewId)

            override fun findFocus(focus: Int): AccessibilityNodeInfo? = inner.findFocus(focus)
        }
    }

    companion object {
        private var prepared = false

        /** When Cardo last ended the process of the engine. */
        private var endedAt = -OF_THE_SAME_END_MS
        private const val OF_THE_SAME_END_MS = 2_000L
        private const val DRAWN_BY_MS = 1_000L

        /** Once in the process of the box, before the first page: a folder of its own for the engine, and nobody may look inside from a computer. */
        fun prepare() {
            if (prepared) return
            prepared = true
            WebView.setDataDirectorySuffix("creations")
            WebView.setWebContentsDebuggingEnabled(false)
            leadNowhere()
        }

        /**
         * The engine starts with the proxy it finds here, and at this one nobody can listen. It covers what the walls inside
         * the engine do not: a page can ask for a connection to be opened early (`<link rel="preconnect">`), which is not a
         * load and which no policy forbids. Android puts its own proxy back when the phone changes network, so this alone
         * would not be enough.
         */
        internal fun leadNowhere() {
            for (kind in listOf("http", "https")) {
                System.setProperty("$kind.proxyHost", "127.0.0.1")
                System.setProperty("$kind.proxyPort", "1")
            }
        }

        private const val CLOSE_DIALOG = "(() => { const open = [...document.querySelectorAll('dialog[open]')].pop(); if (open) open.close(); return Boolean(open); })()"

        /** The keys that press what has the focus. */
        private val Presses = setOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_SPACE)
    }
}
