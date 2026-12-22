package io.github.sodafmr.cardo.actions.clock

import android.app.Activity
import android.app.KeyguardManager
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextClock
import android.widget.TextView
import io.github.sodafmr.cardo.actions.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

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

        val words = speaking(core.language)
        val title = text(28f)
        val name = text(20f)
        val stop = button()
        val later = button()
        val time = TextClock(words).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 72f)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(BACKGROUND)
            fitsSystemWindows = true
            val side = dp(24)
            setPadding(side, side, side, side)
            addView(title)
            addView(time)
            addView(name)
            addView(Space(context), LinearLayout.LayoutParams(0, dp(48)))
            for (button in listOf(stop, later)) addView(button, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply { topMargin = dp(16) })
        }
        setContentView(column)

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

    private fun text(size: Float) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
    }

    private fun button() = Button(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        isAllCaps = false
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        val BACKGROUND = Color.rgb(0x14, 0x12, 0x1C)
    }
}
