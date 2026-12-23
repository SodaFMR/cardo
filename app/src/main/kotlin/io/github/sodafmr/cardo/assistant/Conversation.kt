package io.github.sodafmr.cardo.assistant

import android.app.KeyguardManager
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.actions.clock.ClockCore
import io.github.sodafmr.cardo.actions.clock.PhoneClock
import io.github.sodafmr.cardo.ai.PanelExtra
import io.github.sodafmr.cardo.ai.Stage
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.dialog.CardoDialog
import io.github.sodafmr.cardo.brain.dialog.FOLLOW_UP_WINDOW
import io.github.sodafmr.cardo.brain.dialog.SessionInfo
import io.github.sodafmr.cardo.brain.dialog.Turn
import io.github.sodafmr.cardo.brain.respond.ResponseWriter
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.ControlCall
import io.github.sodafmr.cardo.brain.schema.ControlMedia
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.PlayMedia
import io.github.sodafmr.cardo.brain.schema.Response
import io.github.sodafmr.cardo.brain.schema.Ringing
import io.github.sodafmr.cardo.brain.schema.UiAction
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.settings.VoiceFeedback
import io.github.sodafmr.cardo.system.CardoLog
import io.github.sodafmr.cardo.ui.panel.PanelPhase
import io.github.sodafmr.cardo.ui.panel.PanelUiState
import io.github.sodafmr.cardo.voice.VoiceEvent
import io.github.sodafmr.cardo.voice.VoicePipeline
import io.github.sodafmr.cardo.voice.VoiceState
import java.time.Duration
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One request at a time, from the moment Cardo is called until its panel folds away: it listens, asks the dialog what
 * to do, does it, answers, and listens again when there is something to wait for. The panel shows [panel].
 *
 * Everything runs in order on one lane. Whatever the user does next (a tap, a typed line, closing the panel) ends
 * what was going on, be it listening, working or talking, and goes on from there.
 */
class Conversation(private val app: CardoApp, private val engine: VoiceEngine) {
    private val lane: CoroutineScope = app.scope + Dispatchers.Default.limitedParallelism(1)
    private val steps = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val heard = Channel<VoiceEvent>(Channel.UNLIMITED)
    private val state = MutableStateFlow(PanelUiState(PanelPhase.Hidden))

    /** What the panel shows; hidden while there is no conversation. */
    val panel: StateFlow<PanelUiState> = state.asStateFlow()

    private val keyguard = app.getSystemService(KeyguardManager::class.java)
    private val audio = app.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
        )
        .build()

    private val writer = writer { app.prefs.value }
    private val dialog by lazy { CardoDialog(app.understanding, writer, PhoneClock) { CardoLog.event(CardoLog.Event.DIALOG_FAILED) } }

    /** The last request was typed, so the answer is not spoken unless the user always wants it. */
    private var typed = false

    /** The microphone is open, for a request or for the wake phrase. */
    private var microphoneOpen = false

    /** When the user stopped talking, for the times in the log; 0 when the request was not spoken. */
    private var spokenAt = 0L

    init {
        lane.launch {
            steps.receiveAsFlow().collectLatest { step ->
                try {
                    step()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    CardoLog.event(CardoLog.Event.CONVERSATION_FAILED)
                    fold()
                }
            }
        }
        lane.launch {
            engine.voice.collectLatest { voice -> voice?.pipeline?.events?.collect(::noticed) }
        }
        lane.launch { app.car.lost.collect { close() } }
    }

    private suspend fun noticed(event: VoiceEvent) {
        val idle = state.value.phase == PanelPhase.Hidden
        when {
            idle && event == VoiceEvent.WakeDetected -> woken()
            // The microphone stopped while nobody talks to Cardo, and opens again when it is free.
            idle && event is VoiceEvent.Failed -> lane.launch {
                delay(RETRY_MILLIS)
                settle()
            }
            else -> heard.send(event)
        }
    }

    /** The level for the bloom: the microphone while it listens, Cardo's voice while it speaks. */
    fun level(): Float {
        val voice = engine.voice.value ?: return 0f
        return if (state.value.phase == PanelPhase.Speaking) voice.speech.level.value else voice.pipeline.level.value
    }

    // ---- what the user does ----------------------------------------------------------------------------------------

    /** The assistant was called with a gesture or a button. */
    fun open() = step {
        // The bloom opens at once, and says that it listens when it does.
        begin(PanelPhase.Result)
        talk(null)
    }

    /** The button of a headset or of the keyguard. Pressed in the middle of a conversation it changes nothing. */
    fun openFromButton() {
        if (state.value.phase == PanelPhase.Hidden) app.showPanel(started = false)
    }

    /** The button of the car [device]. Its microphone and speakers are used when they answer, and the phone's own when not. */
    fun openFromCar(device: BluetoothDevice?) {
        if (state.value.phase != PanelPhase.Hidden || audio.mode != AudioManager.MODE_NORMAL) return
        step {
            begin(PanelPhase.Result)
            app.showPanel(started = true)
            if (app.car.open(device)) {
                engine.load(prefs().lang).pipeline.start(engine.microphone(app.car.microphone()))
                microphoneOpen = true
            }
            // The driver looks at the road, so the sound says that it is their turn, whatever the settings say.
            app.earcons.wake()
            delay(EARCON_MILLIS)
            talk(null)
        }
    }

    /** The wake phrase was heard, and the pipeline is already listening to what comes after it. */
    private fun woken() {
        while (heard.tryReceive().isSuccess) Unit
        state.update { PanelUiState(PanelPhase.Listening, successPulse = it.successPulse) }
        steps.trySend {
            begin(PanelPhase.Listening)
            app.showPanel(started = true)
            val turn = coroutineScope {
                // Whoever says it all in one breath does not need the sound, and it would be in the recording.
                val chime = launch {
                    delay(PAUSE_MILLIS)
                    if (prefs().earcons && state.value.transcript.isEmpty()) app.earcons.wake()
                }
                hear().also { chime.cancel() }
            }
            if (turn != null) talk(turn)
        }
    }

    /** The phone was unlocked for a request that waited for it. */
    fun unlocked() = step {
        state.update { PanelUiState(PanelPhase.Thinking, successPulse = it.successPulse, haptics = it.haptics) }
        app.showPanel(started = true)
        talk(dialog.onUiAction(UiAction.Unlock))
    }

    /** A request typed in the panel. */
    fun type(text: String) = step {
        typed = true
        spokenAt = 0
        state.update { it.copy(phase = PanelPhase.Thinking, transcript = text, response = null, typing = false, canUndo = false) }
        talk(dialog.onUtterance(text))
    }

    /** A button of the answer. */
    fun press(action: UiAction) = step {
        spokenAt = 0
        when (action) {
            // The panel opens its keyboard by itself, and a pending question stays pending.
            UiAction.Type -> {
                dialog.onUiAction(action)
                state.update { it.copy(phase = PanelPhase.Result, typing = true) }
            }
            UiAction.Unlock -> leaveFor(AskActivity.forUnlock(app))
            is UiAction.Grant -> {
                dialog.onUiAction(action)
                leaveFor(AskActivity.forPermission(app, action.permission))
            }
            else -> talk(dialog.onUiAction(action))
        }
    }

    fun undo() = step {
        spokenAt = 0
        talk(dialog.onUndo())
    }

    /** A tap on the bloom: Cardo stops talking and listens. */
    fun interrupt() {
        if (state.value.canInterrupt) step { talk(null) }
    }

    /** The user is done with Cardo, or the system took the panel away. */
    fun close() {
        if (state.value.phase != PanelPhase.Hidden) step { fold() }
    }

    /** Leaves the microphone as it has to be while nobody talks to Cardo: waiting for the wake phrase, or closed. */
    fun settle() {
        lane.launch {
            val hearing = engine.voice.value?.pipeline?.state?.value == VoiceState.CAPTURING
            if (state.value.phase == PanelPhase.Hidden && !(app.listener.listens && hearing)) rest()
        }
    }

    private fun step(work: suspend () -> Unit) {
        steps.trySend {
            engine.voice.value?.let { voice ->
                voice.speech.stop()
                if (voice.pipeline.state.value == VoiceState.CAPTURING) voice.pipeline.pause()
            }
            work()
        }
    }

    // ---- the conversation ------------------------------------------------------------------------------------------

    private suspend fun prefs(): CardoPrefs = app.prefs.filterNotNull().first()

    private suspend fun begin(phase: PanelPhase) {
        val prefs = prefs()
        typed = false
        state.value = PanelUiState(phase, successPulse = state.value.successPulse, haptics = prefs.haptics)
        app.yourAi?.end()
        dialog.start(SessionInfo(wokenByVoice = false, locked = keyguard.isKeyguardLocked, lang = prefs.lang, ringing = ringing(), bareWakeWord = prefs.bareWakeWord, external = external(prefs.lang)))
        audio.requestAudioFocus(focus)
        app.scope.launch { app.actions.warmUp() }
        // Android may have asked for its memory back, or closed the app it comes from.
        app.scope.launch { engine.voice.value?.speech?.prepare() }
    }

    /** Which words are always for the user's own AI; null when there is none to ask. */
    private fun external(lang: Lang): ((String) -> Boolean)? {
        val ai = app.yourAi?.takeIf { app.choices.mode == NetMode.YOUR_AI && it.connected.value } ?: return null
        return { words -> ai.claims(words, lang, nobodyLooks) }
    }

    /** The phone is locked, its screen is off or its owner drives. */
    private val nobodyLooks get() = keyguard.isKeyguardLocked || app.car.isOpen || !app.getSystemService(PowerManager::class.java).isInteractive

    private fun ringing(): Ringing? = when {
        ClockCore.get(app).ringing.value.isNotEmpty() -> Ringing.ALARM
        audio.mode == AudioManager.MODE_RINGTONE -> Ringing.CALL
        else -> null
    }

    /** Follows the dialog from [first], or from listening when it is null, until the panel folds away or waits for a tap. */
    private suspend fun talk(first: Turn?) {
        var turn = first ?: listen(COMMAND_WINDOW) ?: return
        while (true) {
            turn = when (turn) {
                is Turn.Run -> run(turn)
                is Turn.Reply -> answer(turn) ?: return
                is Turn.Ask -> ask(turn.words) ?: return
                Turn.Close -> return fold()
            }
        }
    }

    private suspend fun run(turn: Turn.Run): Turn {
        // Whoever is next to a locked phone does not decide what may leave it.
        turn.consent?.takeUnless { keyguard.isKeyguardLocked }?.let { yes ->
            val online = app.choices.mode?.takeIf { it != NetMode.OFFLINE } ?: NetMode.ONLINE_ANSWERS
            app.decide(if (yes) online else NetMode.OFFLINE)
        }
        // The music or the call takes the sound over, so Cardo lets go of it first.
        if (turn.command is ControlMedia || turn.command is PlayMedia || turn.command is ControlCall) letGoOfTheSound()
        val result = app.executor.execute(turn.command, turn.chosen, turn.confirmed || turn.consent == false)
        dialog.locked = keyguard.isKeyguardLocked
        val reply = dialog.onResult(result)
        if (reply is Turn.Reply) {
            val outcome = (result as? ActionResult.Done)?.outcome
            val failed = result is ActionResult.Failed && result.reason in FAULTS
            state.update { it.copy(phase = if (failed) PanelPhase.Error else PanelPhase.Speaking, successPulse = it.successPulse + if (outcome.changedSomething) 1 else 0) }
            leaving = outcome.showsSomethingElse
            if (outcome.changedSomething && prefs().earcons) app.earcons.done()
        }
        return reply
    }

    /** The answer opened another app, a call or music, and Cardo gets out of the way. */
    private var leaving = false

    /** Shows and says [turn], then listens or waits. Null when the conversation is over or goes on with a tap. */
    private suspend fun answer(turn: Turn.Reply): Turn? {
        val response = turn.response
        val away = leaving.also { leaving = false }
        state.update { it.copy(phase = if (it.phase == PanelPhase.Error) it.phase else PanelPhase.Speaking, response = response, canUndo = turn.canUndo, extra = null) }
        time(CardoLog.Event.ANSWERED)
        val aloud = aloud(prefs())
        if (aloud) say(response)
        spokenAt = 0
        if (UiAction.Unlock in response.buttons) {
            if (!aloud) delay(READING_MILLIS)
            leaveFor(AskActivity.forUnlock(app))
            return null
        }
        if (turn.listen && !typed) {
            return listen(if (turn.followUp) FOLLOW_UP_WINDOW else ANSWER_WINDOW)
        }
        state.update { it.copy(phase = if (it.phase == PanelPhase.Error) it.phase else PanelPhase.Result, typing = turn.listen && !turn.followUp) }
        // A question to somebody who types waits as long as it takes.
        if (turn.listen && !turn.followUp) return null
        delay(if (away) AWAY_MILLIS else readingTime(response, aloud))
        return Turn.Close
    }

    private fun aloud(prefs: CardoPrefs) = when (prefs.voiceFeedback) {
        VoiceFeedback.ALWAYS -> true
        VoiceFeedback.AUTOMATIC -> !typed
        VoiceFeedback.NEVER -> false
    }

    /** The user's own AI answers [words]. Null when somebody who types reads the answer in their own time. */
    private suspend fun ask(words: String): Turn? {
        val ai = app.yourAi ?: return Turn.Close
        state.update { it.copy(phase = PanelPhase.Thinking, transcript = words, response = null, typing = false, canUndo = false) }
        val stage = StageOf(prefs())
        coroutineScope {
            // Whoever types did not open the microphone.
            val ear = if (stage.aloud && !typed) launch { stopWhenTold(stage) } else null
            ai.answer(words, stage)
            ear?.cancel()
        }
        time(CardoLog.Event.ANSWERED)
        spokenAt = 0
        return goOn()
    }

    /** Listens while the AI answers, only for the word that ends it. */
    private suspend fun stopWhenTold(stage: StageOf) {
        if (!app.permissions.has(CardoPermission.MICROPHONE)) return
        val pipeline = engine.load(stage.lang).pipeline
        while (heard.tryReceive().isSuccess) Unit
        openMicrophone(pipeline)
        while (true) {
            pipeline.captureNow(STOP_WINDOW)
            do {
                val event = heard.receive()
                val words = when (event) {
                    is VoiceEvent.Partial -> event.text
                    is VoiceEvent.Transcribed -> event.text
                    is VoiceEvent.Failed -> return
                    else -> ""
                }
                if (StopWords.endIn(words, stage.said, stage.lang)) return interrupt()
            } while (event is VoiceEvent.Partial)
        }
    }

    /** After an answer of the AI or a tap on it. */
    private suspend fun goOn(): Turn? {
        dialog.locked = keyguard.isKeyguardLocked
        if (!typed) return listen(ANSWER_WINDOW)
        state.update { it.copy(phase = PanelPhase.Result) }
        return null
    }

    private inner class StageOf(private val prefs: CardoPrefs) : Stage {
        override val lang get() = prefs.lang
        override val onlyAnswers get() = nobodyLooks
        override val aloud get() = aloud(prefs)

        override fun show(extra: PanelExtra) = state.update { it.copy(extra = extra, response = null, canUndo = false) }

        override fun phase(phase: PanelPhase) = state.update { it.copy(phase = phase) }

        /** The last two sentences, because the words of one are still being recognised when the next one starts. */
        @Volatile
        var said = ""
            private set
        private var sentence = ""

        override suspend fun say(sentence: String) {
            said = "${this.sentence} $sentence"
            this.sentence = sentence
            this@Conversation.say(sentence, lang)
        }

        override suspend fun picture(): Bitmap? = (app.launcher.session as? CardoSession)?.look()

        override fun succeeded() = state.update { it.copy(successPulse = it.successPulse + 1) }

        override fun act(work: suspend () -> Unit) = step {
            work()
            goOn()?.let { talk(it) }
        }

        override fun run(command: Command) = step { talk(dialog.onChosen(command)) }

        override fun ask(words: String) = step { talk(Turn.Ask(words)) }

        override fun leaveFor(window: Intent) = step { this@Conversation.leaveFor(window) }
    }

    /** Long enough to read [response], and longer for whoever asked the phone for more time. */
    private fun readingTime(response: Response, aloud: Boolean): Long {
        val base = if (response.buttons.isNotEmpty()) BUTTONS_MILLIS else READING_MILLIS + if (aloud) 0 else response.display.length * READING_MILLIS_PER_LETTER
        val shown = AccessibilityManager.FLAG_CONTENT_TEXT or if (response.buttons.isNotEmpty()) AccessibilityManager.FLAG_CONTENT_CONTROLS else 0
        return patience(base, shown)
    }

    private fun patience(millis: Long, shown: Int) = app.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(millis.toInt(), shown).toLong()

    private suspend fun say(response: Response) = say(response.speech, response.lang)

    private suspend fun say(words: String, lang: Lang) = coroutineScope {
        val speech = engine.load(lang).speech
        val first = launch {
            speech.speaking.first { it }
            time(CardoLog.Event.SPOKE)
        }
        try {
            speech.speak(words)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The answer is on the screen.
            CardoLog.event(CardoLog.Event.SPEECH_FAILED)
        }
        first.cancel()
    }

    /** Listens for up to [window] and gives the words to the dialog. Null when there is no microphone and the panel says so. */
    private suspend fun listen(window: Duration): Turn? {
        val lang = prefs().lang
        if (!app.permissions.has(CardoPermission.MICROPHONE)) return cannotListen(writer.permission(CardoPermission.MICROPHONE, lang))
        val pipeline = engine.load(lang).pipeline
        while (heard.tryReceive().isSuccess) Unit
        openMicrophone(pipeline)
        pipeline.captureNow(window)
        withTimeoutOrNull(OPENING_MILLIS) { pipeline.state.first { it == VoiceState.CAPTURING } }
        state.update { it.copy(phase = PanelPhase.Listening) }
        return hear()
    }

    /** The dialog's answer to what is being heard. */
    private suspend fun hear(): Turn? {
        val end = withTimeoutOrNull(LONGEST_MILLIS) {
            var event = heard.receive()
            while (event is VoiceEvent.Partial || event is VoiceEvent.WakeDetected) {
                if (event is VoiceEvent.Partial) show(event.text)
                event = heard.receive()
            }
            event
        }
        return when (end) {
            is VoiceEvent.Transcribed -> {
                typed = false
                spokenAt = SystemClock.elapsedRealtime() - SILENCE_MILLIS
                time(CardoLog.Event.HEARD)
                show(end.text)
                state.update { it.copy(phase = PanelPhase.Thinking) }
                dialog.onUtterance(end.text)
            }
            is VoiceEvent.Failed -> {
                CardoLog.event(CardoLog.Event.MICROPHONE_FAILED)
                cannotListen(writer.noMicrophone(prefs().lang))
            }
            is VoiceEvent.Dismissed -> Turn.Close
            else -> silence()
        }
    }

    /** Nobody said anything. A question is asked once more; without one the panel folds away, after the time it takes to read what the AI wrote. */
    private suspend fun silence(): Turn {
        val extra = state.value.extra ?: return if (state.value.response == null) Turn.Close else dialog.onUtterance("")
        state.update { it.copy(phase = PanelPhase.Result) }
        delay(patience(if (extra.waits) WAITING_MILLIS else BUTTONS_MILLIS, AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS))
        return Turn.Close
    }

    /** Without "hey Cardo", what is left starts in lower case. */
    private fun show(words: String) = state.update { it.copy(transcript = words.withCapital(), response = null, canUndo = false, extra = it.extra?.takeIf(PanelExtra::waits)) }

    private suspend fun cannotListen(why: Response): Turn? {
        state.update { it.copy(phase = PanelPhase.Error, response = why) }
        delay(readingTime(why, aloud = false))
        return Turn.Close
    }

    private fun fold() {
        letGoOfTheSound()
        state.update { it.copy(phase = PanelPhase.Hidden, typing = false) }
        app.yourAi?.end()
        rest()
    }

    /** Makes way for a window that would be behind the panel. */
    private fun leaveFor(window: Intent) {
        app.launcher.start(window)
        fold()
    }

    /** Before music, a call, or the end: they need the sound of the phone and of the car. */
    fun letGoOfTheSound() {
        audio.abandonAudioFocusRequest(focus)
        if (app.car.isOpen) {
            app.car.close()
            engine.voice.value?.pipeline?.start(engine.phoneMicrophone())
        }
    }

    private fun openMicrophone(pipeline: VoicePipeline) {
        if (!microphoneOpen || pipeline.state.value == VoiceState.IDLE) pipeline.start(engine.phoneMicrophone())
        microphoneOpen = true
    }

    private fun rest() {
        val pipeline = engine.voice.value?.pipeline ?: return
        if (app.listener.listens) {
            openMicrophone(pipeline)
            pipeline.resume()
        } else {
            pipeline.stop()
            microphoneOpen = false
        }
    }

    private fun time(event: CardoLog.Event) {
        if (spokenAt != 0L) CardoLog.event(event, SystemClock.elapsedRealtime() - spokenAt)
    }

    private companion object {
        val COMMAND_WINDOW: Duration = Duration.ofSeconds(5)
        val ANSWER_WINDOW: Duration = Duration.ofSeconds(7)

        /** Listening for "stop" begins again after this. */
        val STOP_WINDOW: Duration = Duration.ofSeconds(30)

        /** The pipeline needs this much silence to know that the user stopped. */
        const val SILENCE_MILLIS = 600L

        /** The microphone opens well within this; if it does not, the pipeline reports why. */
        const val OPENING_MILLIS = 1_000L

        /** More than the longest command and any window. */
        const val LONGEST_MILLIS = 30_000L
        const val READING_MILLIS = 4_000L
        const val READING_MILLIS_PER_LETTER = 50L
        const val BUTTONS_MILLIS = 20_000L

        /** How long the AI waits for a tap on what it proposes. */
        const val WAITING_MILLIS = 120_000L
        const val AWAY_MILLIS = 700L

        /** The length of the wake sound, which is not part of the request. */
        const val EARCON_MILLIS = 300L

        /** After the wake phrase, a silence like this is somebody who waits to be heard. */
        const val PAUSE_MILLIS = 450L
        const val RETRY_MILLIS = 5_000L

        /** Failures that are not simply an answer. */
        val FAULTS = setOf(FailReason.ERROR, FailReason.INVALID_VALUE)
    }
}

/** What Cardo says, with the degrees the user chose in the settings. */
internal fun writer(prefs: () -> CardoPrefs?) = ResponseWriter(PhoneClock, Random.Default, { prefs()?.temperatureUnit })

/** Something on the phone is different now, and the bloom celebrates it. */
private val Outcome?.changedSomething: Boolean
    get() = when (this) {
        is Outcome.MessageSent, is Outcome.AlarmSet, is Outcome.AlarmChanged, is Outcome.TimerSet, is Outcome.TimerChanged, is Outcome.StopwatchStarted,
        is Outcome.ReminderCreated, is Outcome.ReminderCancelled, is Outcome.NoteCreated, Outcome.NoteDeleted, is Outcome.EventCreated, is Outcome.EventChanged, is Outcome.DeviceChanged,
        -> true
        else -> false
    }

/** Another app, a call or music comes to the front, and the panel would be in its way. */
private val Outcome?.showsSomethingElse: Boolean
    get() = when (this) {
        is Outcome.CallStarted, is Outcome.CallControlled, is Outcome.HandedOff, is Outcome.AppOpened, is Outcome.PanelOpened, is Outcome.MediaDone, Outcome.Screen -> true
        else -> false
    }

/** With its first letter in upper case, also behind "¿". */
internal fun String.withCapital(): String {
    val at = indexOfFirst(Char::isLetterOrDigit)
    return if (at < 0) this else replaceRange(at, at + 1, this[at].uppercase())
}
