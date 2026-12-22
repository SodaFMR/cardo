package io.github.sodafmr.cardo.actions.clock

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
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
        val title = text(20f, MIST).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        val name = text(22f, SOFT_WHITE)
        val stop = button(filled = true)
        val later = button(filled = false)
        val time = TextClock(words).apply {
            format12Hour = "h:mm"
            format24Hour = "H:mm"
            setTextColor(Color.WHITE)
            look(CLOCK_WEIGHT)
            gravity = Gravity.CENTER
        }
        val metrics = resources.displayMetrics
        // Side by side only where the screen is too low to stack them, as on a phone lying down: the clock on one
        // half, the buttons on the other.
        val wide = resources.configuration.run { screenWidthDp > screenHeightDp && screenHeightDp < 600 }
        val side = dp(24)
        val column = (if (wide) metrics.widthPixels / 2 else metrics.widthPixels) - 2 * side
        // With very large text the clock gives way, so that the time still fits in its column.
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
        root.setBackgroundColor(COAL)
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
        look(500)
        gravity = Gravity.CENTER
    }

    /** The app's typeface, with nothing but the letters deciding where the middle of a line is. */
    private fun TextView.look(weight: Int) {
        RingingLook.typeface?.let { typeface = it }
        fontVariationSettings = "'wght' $weight"
        includeFontPadding = false
    }

    /** A raised pill the width of the screen and 72 dp tall that sinks while pressed: thistle stops, graphite rings again later. */
    private fun button(filled: Boolean) = Button(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        setTextColor(Color.WHITE)
        look(700)
        isAllCaps = false
        val tone = if (filled) THISTLE else GRAPHITE
        val density = resources.displayMetrics.density
        background = StateListDrawable().apply {
            setEnterFadeDuration(SINK_MS)
            setExitFadeDuration(RISE_MS)
            addState(intArrayOf(android.R.attr.state_pressed), ReliefPill(tone, density, sunk = true))
            addState(intArrayOf(android.R.attr.state_focused), ReliefPill(tone, density, focused = true))
            addState(intArrayOf(), ReliefPill(tone, density))
        }
        // The label stands in the middle of the face, which ends where the lip begins.
        setPadding(dp(16), 0, dp(16), dp(LIP_DP.toInt()))
        stateListAnimator = null
        elevation = dp(6).toFloat()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    /** The colours of the app's dark theme, written out because this screen cannot wait for the app's theme. */
    private companion object {
        /** The width of "00:00", the widest time, in the clock's typeface, in times its size. */
        const val CLOCK_EMS = 3.3f
        const val CLOCK_WEIGHT = 650

        const val COAL = Color.BLACK
        val MIST = Color.rgb(0xAB, 0xB4, 0xBD)
        val SOFT_WHITE = Color.argb(0xCC, 0xFF, 0xFF, 0xFF)

        const val SINK_MS = 140
        const val RISE_MS = 520
    }
}

/** The lower edge of a raised pill, seen from slightly above. */
private const val LIP_DP = 2f

/** The colours of a raised pill, the same as the app's own buttons on a dark page (ui/components/Relief.kt). */
private class PillTone(val face: Int, val sunkFace: Int, val light: Int, val lip: Int, val hollow: Int)

private val THISTLE = PillTone(0xFF9238A3.toInt(), 0xFF651F72.toInt(), 0x57FFFFFF, 0xFF651F73.toInt(), 0xB31E0323.toInt())
private val GRAPHITE = PillTone(0xFF2A2D31.toInt(), 0xFF17191B.toInt(), 0x2EFFFFFF, 0xFF141618.toInt(), 0xCC000000.toInt())

/**
 * One plain colour with a thread of light on its upper edge and a lip along the lower one; [sunk], a darker face
 * with the shade of the edge falling into it. The app's buttons in a screen that has no Compose.
 */
private class ReliefPill(private val tone: PillTone, private val dp: Float, private val sunk: Boolean = false, private val focused: Boolean = false) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pill = Path()

    override fun onBoundsChange(bounds: Rect) {
        pill.rewind()
        pill.addRoundRect(RectF(bounds), bounds.height() / 2f, bounds.height() / 2f, Path.Direction.CW)
    }

    override fun draw(canvas: Canvas) {
        val layer = if (layerAlpha < 255) canvas.saveLayerAlpha(RectF(bounds), layerAlpha) else canvas.save()
        canvas.drawPath(pill, paint.apply { color = if (sunk) tone.sunkFace else tone.face })
        if (sunk) {
            edge(canvas, tone.hollow, blur = 9f, down = 3f)
        } else {
            edge(canvas, tone.lip, blur = 0f, down = -LIP_DP)
            edge(canvas, tone.light, blur = 1f, down = 1f)
        }
        if (focused) {
            paint.apply { style = Paint.Style.STROKE; strokeWidth = 4 * dp; color = Color.WHITE }
            canvas.save()
            canvas.clipPath(pill)
            canvas.drawPath(pill, paint)
            canvas.restore()
            paint.style = Paint.Style.FILL
        }
        canvas.restoreToCount(layer)
    }

    /** The shadow of everything around the pill, moved [down], where it falls inside the pill. Hard without [blur]. */
    private fun edge(canvas: Canvas, shade: Int, blur: Float, down: Float) {
        val outside = Path(pill).apply {
            offset(0f, down * dp)
            addRect(RectF(bounds).apply { inset(-40 * dp, -40 * dp) }, Path.Direction.CW)
            fillType = Path.FillType.EVEN_ODD
        }
        canvas.save()
        canvas.clipPath(pill)
        canvas.drawPath(outside, paint.apply { color = shade; maskFilter = if (blur > 0f) BlurMaskFilter(blur * dp, BlurMaskFilter.Blur.NORMAL) else null })
        canvas.restore()
        paint.maskFilter = null
    }

    override fun getOutline(outline: Outline) = outline.setRoundRect(bounds, bounds.height() / 2f)

    // StateListDrawable cross-fades its states through this.
    override fun setAlpha(alpha: Int) { layerAlpha = alpha }
    private var layerAlpha = 255
        set(value) { if (field != value) { field = value; invalidateSelf() } }

    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
