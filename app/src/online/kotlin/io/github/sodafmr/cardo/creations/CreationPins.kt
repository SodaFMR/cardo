package io.github.sodafmr.cardo.creations

import android.content.Context
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.drawable.Icon
import androidx.core.graphics.PathParser
import io.github.sodafmr.cardo.R

/** The creations the user put on the home screen: each with its own name and sign, on the thistle of Cardo. */
internal class CreationPins(private val context: Context) {
    private val shortcuts: ShortcutManager? = context.getSystemService(ShortcutManager::class.java)

    /** Not every home screen takes them. */
    val possible: Boolean get() = shortcuts?.isRequestPinShortcutSupported == true

    /** Android asks the user where to put it. */
    fun ask(creation: Creation, icon: String?) {
        if (possible) quietly { requestPinShortcut(shortcut(creation, icon), null) }
    }

    /** After a new name or a new sign. */
    fun update(creation: Creation, icon: String?) = quietly {
        if (pinnedShortcuts.any { it.id == creation.id }) updateShortcuts(listOf(shortcut(creation, icon)))
    }

    fun disable(id: String) = quietly {
        if (pinnedShortcuts.any { it.id == id }) disableShortcuts(listOf(id), context.getString(R.string.creation_gone_title))
    }

    /** Android limits how often an app in the background may change them, and throws while the phone is locked after a start. */
    private fun quietly(block: ShortcutManager.() -> Unit) {
        try {
            shortcuts?.block()
        } catch (_: IllegalStateException) {
            // The next change brings it up to date.
        }
    }

    private fun shortcut(creation: Creation, icon: String?) = ShortcutInfo.Builder(context, creation.id)
        .setShortLabel(creation.title)
        .setIcon(Icon.createWithAdaptiveBitmap(picture(icon)))
        .setIntent(Creations.intent(context, creation.id, own = true))
        .build()

    /** An adaptive icon is 108 dp wide and its launcher cuts a shape out of the 72 in the middle. */
    private fun picture(icon: String?): Bitmap {
        val scale = context.resources.displayMetrics.density
        val bitmap = Bitmap.createBitmap((WHOLE * scale).toInt(), (WHOLE * scale).toInt(), Bitmap.Config.ARGB_8888)
        val sign = PathParser.createPathFromPathData(CreationIcons.drawing(icon))
        val place = (WHOLE - SIGN) / 2
        sign.transform(Matrix().apply { setScale(scale * SIGN / GRID, scale * SIGN / GRID); postTranslate(place * scale, place * scale) })
        Canvas(bitmap).apply {
            drawColor(context.getColor(R.color.creation_pin))
            drawPath(sign, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }
        return bitmap
    }

    private companion object {
        const val WHOLE = 108f
        const val SIGN = 38f
        const val GRID = 24f
    }
}
