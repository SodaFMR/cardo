package io.github.sodafmr.cardo.actions.clock

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import io.github.sodafmr.cardo.actions.R
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * What the app adds to the ringing screen. The clock, the name and the two buttons never wait for it: without it, or
 * when it fails, the screen is the same with nothing above the clock.
 */
object RingingLook {
    /** A view for the upper part of the screen. It may run before the first unlock, so it cannot read stored data. */
    @Volatile var bloom: ((Context) -> View)? = null

    /** The typeface of the app; the system's one when null. */
    @Volatile var typeface: Typeface? = null
}

/**
 * The ringing alarm or timer, over the lock screen and before the first unlock. Plain views, so that nothing but the
 * clock has to work for it to open. What the user called it shows only on an unlocked phone.
 */
class RingingActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val core by lazy { ClockCore.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        val words = speaking(core.language)
        val title = text(20f, LILAC).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        val name = text(22f, SOFT_WHITE)
        val stop = button(filled = true)
        val later = button(filled = false)
        val time = TextClock(words).apply {
            format12Hour = "h:mm"
            format24Hour = "H:mm"
            setTextColor(Color.WHITE)
            typeface = RingingLook.typeface ?: Typeface.create("sans-serif-light", Typeface.NORMAL)
            includeFontPadding = false
            gravity = Gravity.CENTER
        }
        val metrics = resources.displayMetrics
        // Side by side only where the screen is too low to stack them, as on a phone lying down: the clock on one
        // half, the buttons on the other.
        val wide = resources.configuration.run { screenWidthDp > screenHeightDp && screenHeightDp < 600 }
        val side = dp(24)
        val column = (if (wide) metrics.widthPixels / 2 else metrics.widthPixels) - 2 * side
        // With very large text the clock gives way, so that "12:30" still fits in its column.
        time.setTextSize(TypedValue.COMPLEX_UNIT_PX, min(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 84f, metrics), column / CLOCK_EMS))
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(title, wrap())
            addView(time, wrap())
            addView(name, wrap().apply { topMargin = dp(4) })
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(stop, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)))
            addView(later, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply { topMargin = dp(12) })
        }
        // The app's bloom, when there is one and it can be made. Nothing below depends on it.
        val bloom = try {
            RingingLook.bloom?.invoke(this)
        } catch (_: RuntimeException) {
            null
        }
        // The bloom takes the room the words leave, and none when they need it all.
        val upper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(FrameLayout(context).apply { bloom?.let { addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)) } }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(heading, wrap())
        }
        val buttonsWidth = min(column, dp(420))
        val root = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            if (wide) {
                orientation = LinearLayout.HORIZONTAL
                addView(upper, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
                addView(FrameLayout(context).apply { addView(buttons, FrameLayout.LayoutParams(buttonsWidth, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = side })
            } else {
                orientation = LinearLayout.VERTICAL
                addView(upper, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
                addView(buttons, LinearLayout.LayoutParams(buttonsWidth, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(40) })
            }
        }
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(GLOW, NIGHT, NIGHT))
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(side + bars.left, side + bars.top, side + bars.right, side + bars.bottom)
            insets
        }
        setContentView(root)

        scope.launch {
            core.ringing.collectLatest { ids ->
                val id = ids.lastOrNull() ?: return@collectLatest finish()
                val timer = core[id]?.kind == Kind.TIMER
                title.text = words.getString(if (timer) R.string.timer_done else R.string.alarm)
                name.text = ""
                stop.text = words.getString(R.string.stop)
                later.text = words.getString(if (timer) R.string.one_more_minute else R.string.snooze)
                stop.setOnClickListener { scope.launch { core.stop(listOf(id)) } }
                later.setOnClickListener { scope.launch { core.snooze(listOf(id)) } }
                if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) name.text = core.label(id)?.text.orEmpty()
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun wrap() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    private fun text(size: Float, color: Int) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        RingingLook.typeface?.let { typeface = it }
        gravity = Gravity.CENTER
    }

    /** A pill the width of the screen and 72 dp tall: the filled one stops, the outlined one rings again later. */
    private fun button(filled: Boolean) = Button(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        setTextColor(if (filled) ON_LILAC else Color.WHITE)
        typeface = Typeface.create(RingingLook.typeface, 600, false)
        isAllCaps = false
        stateListAnimator = null
        val shape = GradientDrawable().apply {
            cornerRadius = dp(36).toFloat()
            if (filled) setColor(LILAC) else setColor(RAISED)
            if (!filled) setStroke(dp(1), OUTLINE)
        }
        background = RippleDrawable(ColorStateList.valueOf(if (filled) RIPPLE_DARK else RIPPLE_LIGHT), shape, shape)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    /** The colours of the app's dark theme, written out because this screen cannot wait for the app's theme. */
    private companion object {
        /** The width of "12:30" in the clock's typeface, in times its size, with some air. */
        const val CLOCK_EMS = 2.7f

        val NIGHT = Color.rgb(0x0E, 0x0B, 0x14)
        val GLOW = Color.rgb(0x24, 0x18, 0x3D)
        val RAISED = Color.rgb(0x1E, 0x19, 0x2A)
        val OUTLINE = Color.argb(0x66, 0xB9, 0xA2, 0xF0)
        val LILAC = Color.rgb(0xB9, 0xA2, 0xF0)
        val ON_LILAC = Color.rgb(0x2A, 0x0F, 0x5E)
        val SOFT_WHITE = Color.argb(0xCC, 0xFF, 0xFF, 0xFF)
        val RIPPLE_DARK = Color.argb(0x33, 0x2A, 0x0F, 0x5E)
        val RIPPLE_LIGHT = Color.argb(0x33, 0xFF, 0xFF, 0xFF)
    }
}
