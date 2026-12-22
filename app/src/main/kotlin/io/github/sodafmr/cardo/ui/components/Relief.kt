package io.github.sodafmr.cardo.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/*
 * The app's material, at two heights. Lists and cards are low sheets; buttons and keys stand higher; what is filled in
 * or slid along is cut into either. Words on the page have no surface at all, so nothing with a surface is ever flat. A
 * face is one plain colour with a hard edge: a thread of light along the top, a lip of the darker colour along the foot,
 * and the shadow it casts. Pressed, it sinks: the edge and the shadow go and the hollow shows.
 */

/** The colours of one raised face. */
@Immutable
internal class ReliefTone(
    val face: Color,
    val sunkFace: Color,
    val content: Color,
    /** The thread of light on the upper edge. */
    val light: Color,
    /** The lip along the lower edge: the side of the piece, seen from slightly above. */
    val lip: Color,
    /** What it casts on the page: a wide soft shadow (none under a low sheet), and a tight one where it touches. */
    val cast: Color,
    val contact: Color,
    /** The shade inside it while it is sunk. */
    val hollow: Color,
    val height: Height = Height.Key,
) {
    /** The same piece sitting in a groove. */
    fun seated() = ReliefTone(face, sunkFace, content, light, lip, Color.Transparent, contact, hollow, Height.Seated)
}

/**
 * How high a piece stands: the [lip] on its lower edge, and how far under it the tight shadow falls. A low sheet only
 * shades what is under it: rows are stacked, and none may darken the foot of the one above. What sits in a groove
 * shades it evenly all around, so that it is seen in the middle of it.
 */
internal enum class Height(val lip: Dp, val drop: Dp, val blur: Dp) {
    Key(2.dp, 1.5.dp, 4.dp),
    Sheet(1.dp, 4.dp, 4.dp),
    Seated(1.dp, 0.dp, 3.dp),
}

internal enum class Tone {
    /** Thistle: the one thing to do next, and what has been chosen. */
    Primary,

    /** White on the light page, graphite on the dark one: everything else that can be pressed. */
    Plain,

    /** Deletes for good. */
    Danger,
}

internal val ThistleOnLight = thistle(CardoColors.Thistle, Color(0xFF5A1A65), Color(0xFF611F6C), Color(0xFF3B0F42).copy(alpha = 0.50f))
internal val ThistleOnDark = thistle(CardoColors.ThistleLit, Color(0xFF651F73), Color(0xFF651F72), Color.Black.copy(alpha = 0.70f))

private fun thistle(face: Color, lip: Color, sunk: Color, cast: Color) = ReliefTone(
    face, sunk, Color.White,
    light = Color.White.copy(alpha = 0.34f),
    lip = lip,
    cast = cast,
    contact = Color.Black.copy(alpha = 0.26f),
    hollow = Color(0xFF1E0323).copy(alpha = 0.70f),
)

internal val PlainOnLight = ReliefTone(
    Color.White, Color(0xFFE3E6EA), CardoColors.Ink,
    light = Color.White,
    lip = Color(0xFFCBD2DA),
    cast = Color(0xFF333E44).copy(alpha = 0.30f),
    contact = Color(0xFF333E44).copy(alpha = 0.20f),
    hollow = Color(0xFF333E44).copy(alpha = 0.42f),
)

internal val PlainOnDark = ReliefTone(
    Color(0xFF2A2D31), Color(0xFF17191B), CardoColors.Chalk,
    light = Color.White.copy(alpha = 0.18f),
    lip = Color(0xFF141618),
    cast = Color.Black.copy(alpha = 0.45f),
    contact = Color.Black.copy(alpha = 0.35f),
    hollow = Color.Black.copy(alpha = 0.80f),
)

internal val DangerTone = ReliefTone(
    Color(0xFFB3261E), Color(0xFF861812), Color.White,
    light = Color.White.copy(alpha = 0.34f),
    lip = Color(0xFF7D1610),
    cast = Color(0xFF410303).copy(alpha = 0.50f),
    contact = Color.Black.copy(alpha = 0.26f),
    hollow = Color(0xFF2B0000).copy(alpha = 0.70f),
)

/** The low sheet that lists and cards are made of. */
internal val SheetOnLight = ReliefTone(
    Color.White, Color(0xFFE3E6EA), CardoColors.Ink,
    light = Color.White,
    lip = Color(0xFFD5DBE2),
    cast = Color.Transparent,
    contact = Color(0xFF333E44).copy(alpha = 0.18f),
    hollow = Color(0xFF333E44).copy(alpha = 0.30f),
    height = Height.Sheet,
)

internal val SheetOnDark = ReliefTone(
    Color(0xFF17191B), Color(0xFF0E0F11), CardoColors.Chalk,
    light = Color.White.copy(alpha = 0.12f),
    lip = Color(0xFF08090A),
    cast = Color.Transparent,
    contact = Color.Black.copy(alpha = 0.60f),
    hollow = Color.Black.copy(alpha = 0.60f),
    height = Height.Sheet,
)

@Composable
internal fun reliefTone(tone: Tone): ReliefTone = when (tone) {
    Tone.Primary -> if (isLightTheme) ThistleOnLight else ThistleOnDark
    Tone.Plain -> if (isLightTheme) PlainOnLight else PlainOnDark
    Tone.Danger -> DangerTone
}

internal val AtRest: () -> Float = { 0f }

/** A raised face of [tone] in [shape]. [sunk] goes from 0 (at rest) to 1 (pressed in) and is only read while drawing. */
internal fun Modifier.relief(tone: ReliefTone, shape: Shape, sunk: () -> Float = AtRest): Modifier = this
    .then(
        if (tone.cast == Color.Transparent) Modifier
        else Modifier.dropShadow(shape) {
            color = tone.cast
            radius = 18.dp.toPx()
            spread = -8.dp.toPx()
            offset = Offset(0f, 10.dp.toPx())
            alpha = 1f - sunk()
        },
    )
    .dropShadow(shape) {
        color = tone.contact
        radius = tone.height.blur.toPx()
        offset = Offset(0f, tone.height.drop.toPx())
        alpha = 1f - sunk()
    }
    .drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        onDrawBehind { drawOutline(outline, lerp(tone.face, tone.sunkFace, sunk())) }
    }
    .innerShadow(shape) {
        color = tone.lip
        radius = 0f
        offset = Offset(0f, -tone.height.lip.toPx())
        alpha = 1f - sunk()
    }
    .innerShadow(shape) {
        color = tone.light
        radius = 1.dp.toPx()
        offset = Offset(0f, 1.dp.toPx())
        alpha = 1f - sunk()
    }
    .innerShadow(shape) {
        color = tone.hollow
        radius = 9.dp.toPx()
        offset = Offset(0f, 3.dp.toPx())
        alpha = sunk()
    }

/** Keeps what is written on a raised face in the middle of the part above its lip, and takes it down as the face sinks. */
internal fun Modifier.onFace(sunk: () -> Float): Modifier = offset { IntOffset(0, (-Height.Key.lip.toPx() / 2 * (1f - sunk())).roundToInt()) }

/** Leaves slowly and arrives slowly, like something with weight. */
private val SinkEasing = CubicBezierEasing(0.37f, 0f, 0.2f, 1f)
private const val SINK_MS = 140
private const val RISE_MS = 520

/**
 * How far in a face is, 0..1. It goes in under the finger and comes back more slowly. A tap shorter than the way down
 * still goes all the way, so every tap is seen. While [held] (a chosen option) it stays in.
 */
@Composable
internal fun rememberSink(source: InteractionSource, held: Boolean = false): () -> Float {
    val pressed by source.collectIsPressedAsState()
    val down by rememberUpdatedState(pressed || held)
    val reduced by rememberUpdatedState(LocalReducedMotion.current)
    val sink = remember { Animatable(if (held) 1f else 0f) }
    LaunchedEffect(Unit) {
        snapshotFlow { down }.collectLatest { into ->
            val target = if (into) 1f else 0f
            when {
                sink.value == target -> Unit
                reduced -> sink.snapTo(target)
                into -> withContext(NonCancellable) { sink.animateTo(1f, tween(SINK_MS, easing = SinkEasing)) }
                else -> sink.animateTo(0f, tween(RISE_MS, easing = SinkEasing))
            }
        }
    }
    return remember { { sink.value } }
}

/** The ring that shows where the keyboard is. */
@Composable
internal fun Modifier.focusRing(source: InteractionSource, shape: Shape): Modifier {
    val focused by source.collectIsFocusedAsState()
    return if (focused) border(2.dp, MaterialTheme.colorScheme.onBackground, shape) else this
}

/** A raised face that sinks under the finger. No ripple: the movement is the answer. */
@Composable
internal fun Modifier.reliefButton(
    shape: Shape,
    onClick: () -> Unit,
    tone: ReliefTone = reliefTone(Tone.Plain),
    enabled: Boolean = true,
    onClickLabel: String? = null,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val sunk = rememberSink(source)
    return relief(tone, shape, sunk)
        .focusRing(source, shape)
        .clickable(source, indication = null, enabled = enabled, onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
        .onFace(sunk)
}

/** A place cut into the surface: text is typed in it, a switch or a segment slides along it. */
@Composable
internal fun Modifier.hollow(shape: Shape, fill: Color = hollowFill()): Modifier {
    val light = isLightTheme
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        onDrawBehind { drawOutline(outline, fill) }
    }
        .innerShadow(shape) {
            color = if (light) Color(0xFF333E44).copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.75f)
            radius = 5.dp.toPx()
            offset = Offset(0f, 2.dp.toPx())
        }
        .border(1.dp, if (light) CardoColors.Mist.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.08f), shape)
}

@Composable
internal fun hollowFill(): Color = if (isLightTheme) FieldOnLight else FieldOnDark

internal val FieldOnLight = Color(0xFFE6E8EC)
internal val FieldOnDark = Color(0xFF0B0C0D)
