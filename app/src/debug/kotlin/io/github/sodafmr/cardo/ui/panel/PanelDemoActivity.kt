package io.github.sodafmr.cardo.ui.panel

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.Response
import io.github.sodafmr.cardo.brain.schema.TimerItem
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.sin

/**
 * Debug builds only: the assistant panel over whatever app is in front, with a made-up voice, until the session
 * window hosts the real one. Without extras it plays one request from listening to its result; `-e phase <name>`
 * (listening, quiet, thinking, speaking, result, error) holds that phase instead.
 */
class PanelDemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val held = intent.getStringExtra("phase")
        setContent {
            var state by remember { mutableStateOf(PanelUiState(PanelPhase.Hidden)) }
            var level by remember { mutableFloatStateOf(0f) }
            var voice by remember { mutableFloatStateOf(1f) }
            LaunchedEffect(Unit) {
                val start = withFrameNanos { it }
                while (true) {
                    val t = withFrameNanos { it - start } / 1e9f
                    // Syllables in bursts with pauses between words, like speech.
                    val syllable = abs(sin(t * 9.4f)) * (0.55f + 0.45f * sin(t * 2.3f + 1f))
                    level = (voice * syllable * if (sin(t * 1.1f) > -0.55f) 1f else 0.1f).coerceIn(0f, 1f)
                }
            }
            LaunchedEffect(Unit) {
                when (held) {
                    null -> {
                        state = PanelUiState(PanelPhase.Listening)
                        delay(1_400)
                        TRANSCRIPT.split(' ').runningReduce { said, word -> "$said $word" }.forEach {
                            state = PanelUiState(PanelPhase.Listening, it)
                            delay(260)
                        }
                        delay(600)
                        state = PanelUiState(PanelPhase.Thinking, TRANSCRIPT)
                        delay(2_600)
                        state = PanelUiState(PanelPhase.Speaking, TRANSCRIPT, Reply)
                        delay(2_800)
                        state = PanelUiState(PanelPhase.Result, TRANSCRIPT, Reply, successPulse = 1)
                    }
                    "listening", "quiet" -> {
                        voice = if (held == "quiet") 0.15f else 1f
                        state = PanelUiState(PanelPhase.Listening, TRANSCRIPT)
                    }
                    "thinking" -> state = PanelUiState(PanelPhase.Thinking, TRANSCRIPT)
                    "speaking" -> state = PanelUiState(PanelPhase.Speaking, TRANSCRIPT, Reply)
                    "error" -> state = PanelUiState(PanelPhase.Error, TRANSCRIPT, Response("I couldn't set that timer.", "", Lang.EN))
                    else -> state = PanelUiState(PanelPhase.Result, TRANSCRIPT, Reply, successPulse = 1, canUndo = true)
                }
            }
            val active = state.phase == PanelPhase.Listening || state.phase == PanelPhase.Speaking
            AssistantPanel(
                state = state,
                level = { if (active) level else 0f },
                onUiAction = {},
                onTyped = { state = PanelUiState(PanelPhase.Thinking, it) },
                onUndo = { state = state.copy(canUndo = false) },
                onBloomTap = {},
                onDismiss = {
                    state = PanelUiState(PanelPhase.Hidden)
                    window.decorView.postDelayed(::finish, 700)
                },
            )
        }
    }

    private companion object {
        const val TRANSCRIPT = "Set a timer for ten minutes"
        val Reply = Response("Ten minutes, starting now.", "", Lang.EN, Card.Timers(listOf(TimerItem(1, Duration.ofMinutes(10), Duration.ofMinutes(10), Instant.now().plusSeconds(600), null))))
    }
}
