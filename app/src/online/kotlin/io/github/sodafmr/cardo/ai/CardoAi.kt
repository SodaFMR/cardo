package io.github.sodafmr.cardo.ai

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.core.content.edit
import androidx.core.graphics.scale
import androidx.core.net.toUri
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.MainActivity
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.actions.AppScreens
import io.github.sodafmr.cardo.actions.appLabel
import io.github.sodafmr.cardo.actions.clock.PhoneClock
import io.github.sodafmr.cardo.assistant.AskActivity
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.dialog.Turn
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.net.NetChoices
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.net.ai.AiAccount
import io.github.sodafmr.cardo.net.ai.AiEvent
import io.github.sodafmr.cardo.net.ai.AiRequest
import io.github.sodafmr.cardo.net.ai.Provider
import io.github.sodafmr.cardo.net.ai.Secret
import io.github.sodafmr.cardo.net.ai.SignIn
import io.github.sodafmr.cardo.settings.AppLanguage
import io.github.sodafmr.cardo.system.CardoLog
import io.github.sodafmr.cardo.ui.settings.SettingsRoutes
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Connecting an account, from the tap until it works or fails. */
internal sealed interface Connecting {
    val provider: Provider

    /** The user is in the browser. */
    data class InBrowser(override val provider: Provider) : Connecting

    /** The provider is asked whether a key works. */
    data class Checking(override val provider: Provider) : Connecting

    /** Without a [result] the phone has no browser to sign in with. */
    data class Failed(override val provider: Provider, val result: SignIn?) : Connecting
}

/** The user's own AI in the app that can go online: the account, the conversation and the work it does. */
internal class CardoAi(private val app: CardoApp) : YourAi, TalkPhone {
    private val saved = app.getSharedPreferences("yourAi", Context.MODE_PRIVATE)

    /**
     * The account the user is connecting or disconnecting right now. The screen has just said where that goes, and the
     * tap allows it whatever the mode is; for everything else the chosen mode decides.
     */
    @Volatile
    private var attended: Provider? = null

    val account = AiAccount(
        app,
        object : NetChoices {
            override val mode: NetMode? get() = if (attended != null) NetMode.YOUR_AI else app.choices.mode

            override fun accepts(host: String) = attended?.let { host in it.hosts } ?: app.choices.accepts(host)
        },
        app.versionName,
    )
    private val hasAccount = MutableStateFlow(account.connection.value != null)
    private val attempt = MutableStateFlow<Connecting?>(null)
    private var job: Job? = null

    override val connected: StateFlow<Boolean> = hasAccount.asStateFlow()
    override val hosts: Set<String> get() = provider?.hosts.orEmpty()
    override val follows: Set<String> get() = if (dotAddress != null) setOf(DOT_APP) else emptySet()
    val connecting: StateFlow<Connecting?> = attempt.asStateFlow()

    /** Null in a Cardo without creations. */
    val workshop: Workshop? = app.creations?.let { library -> Workshop(app, app.scope, library, PhoneClock, ::ask) { WorkService.start(app) } }
    private val talk = Talk(this, workshop)

    /** A text that waits for the user to say where it goes. */
    @Volatile
    var document: Document? = null

    class Document(val title: String, val text: String)

    // ---- for the rest of Cardo -------------------------------------------------------------------------------------

    override fun claims(words: String, lang: Lang, onlyAnswers: Boolean): Boolean =
        Requests.isScreen(words, lang) || (!onlyAnswers && Requests.isSeveral(words, lang)) || (dotAddress != null && (Requests.isForTheDot(words, lang) || Requests.isFromTheDot(words, lang))) ||
            (workshop != null && (Requests.isBuild(words, lang) || (workshop.busy && Requests.isStop(words)) || (workshop.current != null && (Requests.isChange(words, lang) || Requests.isUndo(words)))))

    override suspend fun answer(words: String, stage: Stage) = talk.answer(words, stage)

    override fun end() = talk.end()

    @Composable
    override fun AccountScreen(onBack: () -> Unit) = YourAiScreen(app, this, onBack)

    // ---- the account -----------------------------------------------------------------------------------------------

    /** Opens the browser with [browse] and waits for the user to come back. */
    fun connect(provider: Provider, browse: (String) -> Unit) = connect(Connecting.InBrowser(provider)) {
        val words = AppLanguage.words(app, lang)
        var answered = false
        try {
            account.signIn(provider, browse) { done ->
                answered = true
                page(words.getString(if (done) R.string.ai_page_done else R.string.ai_page_failed))
            }.also { if (answered) comeBack() }
        } catch (_: ActivityNotFoundException) {
            null
        }
    }

    fun connect(provider: Provider, key: Secret) = connect(Connecting.Checking(provider)) { account.useKey(provider, key) }

    private fun connect(first: Connecting, run: suspend () -> SignIn?) {
        val before = job
        job = app.scope.launch {
            // The one before clears up after itself, and that must not touch this one.
            before?.cancelAndJoin()
            attended = first.provider
            attempt.value = first
            if (first is Connecting.InBrowser) WorkService.start(app)
            try {
                val result = run()
                if (result is SignIn.Done) {
                    app.decide(NetMode.YOUR_AI)
                    hasAccount.value = true
                }
                attempt.value = if (result is SignIn.Done || result == SignIn.Cancelled) null else Connecting.Failed(first.provider, result)
            } finally {
                attended = null
                if (attempt.value == first) attempt.value = null
            }
        }
    }

    fun cancelConnecting() {
        job?.cancel()
        attempt.value = null
    }

    fun forgetFailure() {
        if (attempt.value is Connecting.Failed) attempt.value = null
    }

    /** True when the provider confirmed the end of the connection, or had nothing to end. */
    suspend fun disconnect(): Boolean {
        attended = provider
        try {
            return account.disconnect()
        } finally {
            attended = null
            if (app.choices.mode == NetMode.YOUR_AI) app.decide(NetMode.ONLINE_ANSWERS)
            hasAccount.value = false
        }
    }

    /**
     * The page as a tab of the user's own browser on top of Cardo, with its address in view. A browser that has no such
     * tabs opens it as any other page.
     */
    fun browser(address: String): Intent =
        Intent(Intent.ACTION_VIEW, address.toUri()).putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })

    /** From the browser back to Cardo, which is under it. */
    private fun comeBack() = app.startActivity(
        Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    )

    private val lang: Lang get() = app.prefs.value?.lang ?: Lang.EN

    // ---- what the conversation needs -------------------------------------------------------------------------------

    override val provider: Provider? get() = account.connection.value?.provider
    override val clock get() = PhoneClock

    override var dotAddress: String?
        get() = saved.getString(DOT, null)
        set(value) = saved.edit { putString(DOT, value) }

    override val dotApp: String get() = app.appLabel(DOT_APP)

    /** The user has read that their plan pays. */
    var knowsWhoPays: Boolean
        get() = saved.getBoolean(KNOWS, false)
        set(value) = saved.edit { putBoolean(KNOWS, value) }

    override fun ask(request: AiRequest): Flow<AiEvent> {
        var from = 0L
        var first = 0L
        return account.ask(request).onStart { from = SystemClock.elapsedRealtime() }.onEach { event ->
            val at = SystemClock.elapsedRealtime() - from
            if (first == 0L && event is AiEvent.Text) first = at
            val result = when (event) {
                is AiEvent.Done -> if (event.complete) 0L else 1L
                is AiEvent.Failed -> 2L + event.reason.ordinal
                else -> return@onEach
            }
            CardoLog.event(CardoLog.Event.YOUR_AI, provider?.ordinal?.toLong() ?: -1L, result, first, at)
        }
    }

    override suspend fun execute(turn: Turn.Run) = app.executor.execute(turn.command, turn.chosen, turn.confirmed)

    override fun text(lang: Lang, id: Int, vararg values: Any): String = AppLanguage.words(app, lang).getString(id, *values)

    override suspend fun screenshot(stage: Stage): ByteArray? {
        val picture = stage.picture() ?: return null
        return withContext(Dispatchers.Default) { jpeg(picture) }
    }

    override fun has(permission: CardoPermission) = app.permissions.has(permission)

    override fun allow(stage: Stage, permission: CardoPermission) = stage.leaveFor(AskActivity.forPermission(app, permission))

    override fun openAccount(stage: Stage) = stage.leaveFor(screen(app))

    override fun openLink(stage: Stage, url: String) = stage.leaveFor(Intent(Intent.ACTION_VIEW, url.toUri()))

    override fun save(stage: Stage, title: String, text: String) {
        document = Document(title, text)
        stage.leaveFor(WorkActivity.toSave(app))
    }

    companion object {
        private const val DOT = "dot"

        /** The app that shows what a dot answers. There is no other way for Cardo to hear of it. */
        private const val DOT_APP = "com.openai.chatgpt"
        private const val KNOWS = "knowsWhoPays"

        /** The long side of a picture that is sent. The providers make a larger one smaller anyway, and it costs more. */
        private const val LONG_SIDE = 1_568
        private const val QUALITY = 82

        fun screen(context: Context): Intent = AppScreens.intent(context, AppScreens.SHOW_SETTINGS).putExtra(AppScreens.EXTRA_PAGE, SettingsRoutes.YOUR_AI)

        internal fun jpeg(picture: Bitmap): ByteArray {
            val by = LONG_SIDE.toFloat() / max(picture.width, picture.height)
            // The compressor cannot read a picture that is in the memory of the screen.
            val soft = if (picture.config == Bitmap.Config.HARDWARE) picture.copy(Bitmap.Config.ARGB_8888, false) else picture
            val small = if (by < 1f) soft.scale((soft.width * by).toInt(), (soft.height * by).toInt()) else soft
            return ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }.toByteArray()
        }

        /** The last thing the browser shows. It has no script and asks for nothing. */
        internal fun page(words: String) = """<!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Cardo</title>
            <style>:root{color-scheme:light dark}body{font:18px/1.5 system-ui;margin:20vh auto;max-width:22em;padding:0 24px;text-align:center}</style></head><body><p>$words</p></body></html>""".trimIndent()
    }
}
