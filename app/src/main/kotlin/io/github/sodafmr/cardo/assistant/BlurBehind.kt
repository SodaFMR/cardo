package io.github.sodafmr.cardo.assistant

import android.animation.ValueAnimator
import android.view.Window
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND
import android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND
import io.github.sodafmr.cardo.ui.theme.isReducedMotion
import java.util.function.Consumer
import kotlin.math.roundToInt

/**
 * Blurs what is behind [window] while the panel is open, on phones that can and as long as they want to: the battery
 * saver, for example, switches it off. [onChange] hears whether there is a blur, because the panel is only see-through with one.
 */
class BlurBehind(private val window: Window, private val onChange: (Boolean) -> Unit) {
    private val manager = window.context.getSystemService(WindowManager::class.java)
    private val full = (RADIUS_DP * window.context.resources.displayMetrics.density).roundToInt()
    private val listener = Consumer<Boolean> { onChange(it); move() }
    private var open = false
    private var moving: ValueAnimator? = null

    /** Also tells how things are now. */
    fun attach() = manager.addCrossWindowBlurEnabledListener(listener)

    fun detach() {
        manager.removeCrossWindowBlurEnabledListener(listener)
        moving?.cancel()
    }

    fun open(value: Boolean) {
        open = value
        move()
    }

    /**
     * As good as no blur until the next [open], at once. It is not taken away, because Android often does not draw a blur
     * that was gone and comes back a moment later.
     */
    fun pause() {
        moving?.cancel()
        if (window.attributes.blurBehindRadius > UNSEEN) set(UNSEEN)
    }

    private fun move() {
        val from = window.attributes.blurBehindRadius
        val to = blurRadius(open, manager.isCrossWindowBlurEnabled, full)
        moving?.cancel()
        if (from == to) return
        if (window.context.isReducedMotion()) return set(to)
        moving = ValueAnimator.ofInt(from, to).apply {
            duration = if (to > from) IN_MILLIS else OUT_MILLIS
            addUpdateListener { set(it.animatedValue as Int) }
            start()
        }
    }

    /**
     * The blur comes with a dimming that nobody can see. Android 17 (seen on the emulator) takes a layer that only blurs
     * for an invisible one when it begins at zero, and often leaves it so when the blur grows. One that dims is drawn.
     */
    private fun set(radius: Int) {
        window.attributes = window.attributes.apply {
            blurBehindRadius = radius
            dimAmount = FAINT
            flags = if (radius > 0) flags or BEHIND else flags and BEHIND.inv()
        }
    }

    private companion object {
        const val RADIUS_DP = 40
        const val FAINT = 0.01f
        const val BEHIND = FLAG_BLUR_BEHIND or FLAG_DIM_BEHIND

        /** In pixels. */
        const val UNSEEN = 1
        const val IN_MILLIS = 220L
        const val OUT_MILLIS = 160L
    }
}

/** No blur without the phone's leave, and none for a panel that is not there. */
internal fun blurRadius(open: Boolean, allowed: Boolean, full: Int): Int = if (open && allowed) full else 0
