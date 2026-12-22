package io.github.sodafmr.cardo.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Corners
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * How a capsule or a knob slides to its new place, like a drop: the end in front leaves at once and settles slowly, the
 * end behind lets go late and catches up, so it stretches on the way and is itself again when it arrives.
 */
internal val FrontEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val BackEasing = CubicBezierEasing(0.45f, 0f, 0.15f, 1f)
private const val SLIDE_MS = 420

/**
 * On or off: a raised knob in a groove that fills with thistle. A null [onChange] only shows the state, for a row that
 * is itself the switch.
 */
@Composable
internal fun CardoSwitch(checked: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val reduced = LocalReducedMotion.current
    val source = remember { MutableInteractionSource() }
    val target = if (checked) 1f else 0f
    val millis = if (reduced) 0 else SLIDE_MS
    val on by animateFloatAsState(target, tween(millis, easing = FrontEasing), label = "front")
    val back by animateFloatAsState(target, tween(millis, easing = BackEasing), label = "back")
    val lit = reliefTone(Tone.Primary).groove()
    Box(
        modifier
            .then(
                if (onChange == null) Modifier
                else Modifier.toggleable(checked, source, indication = null, enabled = enabled, role = Role.Switch, onValueChange = onChange).minimumInteractiveComponentSize(),
            )
            .alpha(if (enabled) 1f else 0.4f)
            .focusRing(source, CircleShape)
            .size(SwitchWidth, SwitchHeight)
            .clip(CircleShape)
            .hollow(CircleShape),
    ) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = on }.relief(lit, CircleShape, Sunk))
        Box(
            Modifier
                .padding(KnobGap)
                .placedAt {
                    val travel = (SwitchWidth - KnobWidth - KnobGap * 2).toPx()
                    Rect(travel * min(on, back), 0f, travel * max(on, back) + KnobWidth.toPx(), (SwitchHeight - KnobGap * 2).toPx())
                }
                .relief(if (isLightTheme || checked) KnobTone else reliefTone(Tone.Plain).seated(), CircleShape),
        )
    }
}

/** The face it has at rest, cut in instead of raised. */
private fun ReliefTone.groove() = ReliefTone(face, face, content, light, lip, cast, contact, hollow)

private val Sunk: () -> Float = { 1f }
private val SwitchWidth = 60.dp
private val SwitchHeight = 32.dp
private val KnobWidth = 34.dp
private val KnobGap = 3.dp

/** White in both themes, so the knob is the bright part of the control. */
internal val KnobTone = ReliefTone(
    face = Color.White,
    sunkFace = Color(0xFFDEE2E7),
    content = Color(0xFF0B0B0C),
    light = Color.White,
    lip = Color(0xFFC3CAD2),
    cast = Color.Transparent,
    contact = Color.Black.copy(alpha = 0.38f),
    hollow = Color(0xFF333E44).copy(alpha = 0.42f),
    height = Height.Seated,
)

/** The mark of an exclusive choice: an empty hollow, or a raised thistle bead sitting in it. */
@Composable
internal fun ChoiceMark(selected: Boolean, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val on by animateFloatAsState(if (selected) 1f else 0f, tween(if (reduced) 0 else SLIDE_MS, easing = FrontEasing), label = "mark")
    Box(modifier.size(26.dp).hollow(CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer { alpha = on; scaleX = 0.6f + 0.4f * on; scaleY = scaleX }.size(16.dp).relief(reliefTone(Tone.Primary).seated(), CircleShape))
    }
}

/**
 * A few short options in one oval groove; a thistle capsule slides to the chosen one and the words turn white only where
 * it covers them. Behaves as a radio group. If the labels do not fit side by side (Spanish at 200% text) the options
 * stack, one per line, so a word is never cut.
 */
@Composable
internal fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val segment = (maxWidth - TrackPadding * 2) / options.size
        val fits = options.all { (_, label) ->
            with(density) { measurer.measure(label, CardoType.Label, softWrap = false, maxLines = 1).size.width.toDp() } <= segment - SegmentTextPadding * 2
        }
        val places = remember(options.size, fits) { mutableStateMapOf<Int, Rect>() }
        val target = places[options.indexOfFirst { it.first == selected }]
        val front = remember(options.size, fits) { Animatable(Rect.Zero, Rect.VectorConverter) }
        val back = remember(options.size, fits) { Animatable(Rect.Zero, Rect.VectorConverter) }
        val reduced = LocalReducedMotion.current
        LaunchedEffect(target, front) {
            if (target == null) return@LaunchedEffect
            if (front.value == Rect.Zero || reduced) {
                front.snapTo(target)
                back.snapTo(target)
            } else {
                launch { front.animateTo(target, tween(SLIDE_MS, easing = FrontEasing)) }
                launch { back.animateTo(target, tween(SLIDE_MS, easing = BackEasing)) }
            }
        }
        val capsule = {
            val (a, b) = front.value to back.value
            Rect(min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom))
        }
        val track = if (fits) CircleShape else StackedTrack
        val words: @Composable (Boolean) -> Unit = { ink ->
            val each: @Composable (Int, Modifier) -> Unit = { i, place ->
                val (value, label) = options[i]
                Segment(
                    label,
                    if (ink) colors.onSurface else reliefTone(Tone.Primary).content,
                    place.then(
                        if (ink) {
                            Modifier.onPlaced { places[i] = it.boundsInParent() }
                                .selectable(value == selected, interactionSource = null, indication = null, role = Role.RadioButton) { onSelect(value) }
                        } else {
                            Modifier
                        },
                    ),
                )
            }
            if (fits) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) { options.indices.forEach { each(it, Modifier.weight(1f).fillMaxHeight()) } }
            } else {
                Column(Modifier.fillMaxWidth()) { options.indices.forEach { each(it, Modifier.fillMaxWidth()) } }
            }
        }
        Box(Modifier.fillMaxWidth().clip(track).hollow(track).padding(TrackPadding)) {
            Box(Modifier.placedAt { capsule() }.relief(reliefTone(Tone.Primary).seated(), if (fits) CircleShape else StackedCapsule))
            Box(Modifier.selectableGroup()) { words(true) }
            // The same words in white, shown only through the capsule. The ones underneath are the ones read out.
            Box(
                Modifier.clearAndSetSemantics { }.drawWithContent {
                    val r = capsule()
                    clipRect(r.left, r.top, r.right, r.bottom) { this@drawWithContent.drawContent() }
                },
            ) { words(false) }
        }
    }
}

/** Takes the size and the place of [rect], read while measuring. */
private fun Modifier.placedAt(rect: Density.() -> Rect) = layout { measurable, _ ->
    val r = rect()
    val face = measurable.measure(Constraints.fixed(r.width.roundToInt().coerceAtLeast(0), r.height.roundToInt().coerceAtLeast(0)))
    layout(0, 0) { face.place(r.left.roundToInt(), r.top.roundToInt()) }
}

@Composable
private fun Segment(label: String, color: Color, modifier: Modifier) {
    Box(modifier.heightIn(min = 48.dp).padding(horizontal = SegmentTextPadding, vertical = Space.S), contentAlignment = Alignment.Center) {
        Text(label, style = CardoType.Label, color = color, textAlign = TextAlign.Center)
    }
}

private val TrackPadding = Space.XS
private val StackedTrack = RoundedCornerShape(Corners.Card)

/** Concentric with the track around it. */
private val StackedCapsule = RoundedCornerShape(Corners.Card - TrackPadding)
private val SegmentTextPadding = Space.S

/**
 * A text field cut into its surface, an oval while it has one line, with its name above it. The edge turns to ink while it has the focus, and to the
 * error colour with [problem] written under it when what was typed cannot be kept.
 */
@Composable
internal fun CardoField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    fieldModifier: Modifier = Modifier,
    label: String? = null,
    hint: String? = null,
    description: String? = label,
    problem: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 10,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(Corners.Card)
    Column(modifier.fillMaxWidth()) {
        if (label != null) {
            Text(label, style = CardoType.Label, color = colors.onSurface, modifier = Modifier.clearAndSetSemantics { })
            Spacer(Modifier.height(Space.S))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            textStyle = CardoType.Body.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            interactionSource = source,
            modifier = fieldModifier.fillMaxWidth().semantics {
                description?.let { contentDescription = it }
                problem?.let { error(it) }
            },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .hollow(shape)
                        .then(if (problem != null) Modifier.border(2.dp, colors.error, shape) else if (focused) Modifier.border(2.dp, colors.onSurface, shape) else Modifier)
                        .heightIn(min = 56.dp)
                        .padding(horizontal = Space.XL, vertical = Space.L),
                    contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
                ) {
                    if (value.isEmpty() && hint != null) Text(hint, style = CardoType.Body, color = colors.onSurfaceVariant)
                    inner()
                }
            },
        )
        if (problem != null) {
            Spacer(Modifier.height(Space.S))
            Text(problem, style = CardoType.Small, color = colors.error)
        }
    }
}
