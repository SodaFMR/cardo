package io.github.sodafmr.cardo.ui.clock

import android.content.Context
import android.os.SystemClock
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import io.github.sodafmr.cardo.ui.WindowOwner
import io.github.sodafmr.cardo.ui.flower.CardoFlower
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import kotlin.math.sin

/**
 * The bloom on the screen that shows while an alarm or a timer rings: it swells and settles about once a second,
 * like a bell. That screen is a plain activity that has to open before the first unlock, so this view brings what
 * the bloom needs to run with it and lives exactly as long as it is attached. Where OpenGL cannot start, the bloom
 * shows its still. A [frame] holds it still at that frame, for screenshots.
 */
internal class RingingBloom(context: Context, frame: FlowerFrame? = null) : FrameLayout(context) {
    private val owner = WindowOwner {}

    init {
        owner.attach(this)
        addView(
            ComposeView(context).apply {
                setContent {
                    CardoTheme(darkTheme = true) {
                        CardoFlower(FlowerState.Speaking, level = { 0.5f + 0.5f * sin(SystemClock.uptimeMillis() / PULSE_MS * 2 * Math.PI).toFloat() }, Modifier.fillMaxSize(), frameOverride = frame)
                    }
                }
            },
        )
    }

    override fun onAttachedToWindow() {
        // Compose looks for the lifecycle from the top of the window, and a plain activity has none there.
        if (rootView.findViewTreeLifecycleOwner() == null) rootView.setViewTreeLifecycleOwner(owner)
        owner.moveTo(Lifecycle.State.RESUMED)
        super.onAttachedToWindow()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        owner.moveTo(Lifecycle.State.DESTROYED)
    }

    private companion object {
        /** One swell of the bloom. */
        const val PULSE_MS = 1_100.0
    }
}
