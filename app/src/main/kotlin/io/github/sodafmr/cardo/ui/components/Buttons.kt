package io.github.sodafmr.cardo.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space

/** How a [PillButton] looks: thistle, plain (white or graphite, still enabled), the red of a delete, or flat and grey. */
internal enum class PillLook { Filled, Tonal, Danger, Disabled }

internal const val CROSSFADE_MS = 250

/** The calm fade every button and step uses. */
internal val FadeSpring = spring<Float>(stiffness = Spring.StiffnessMediumLow)

/**
 * The app's one button: a raised pill that sinks under the finger, 56 dp tall or more when the label wraps, as wide as
 * its place or, when [compact], as its label and 48 dp tall. A disabled one lies flat and tells TalkBack why
 * ([disabledReason]). A change of look fades.
 */
@Composable
internal fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    look: PillLook = PillLook.Filled,
    icon: ImageVector? = null,
    disabledReason: String? = null,
    compact: Boolean = false,
) {
    val enabled = look != PillLook.Disabled
    val source = remember { MutableInteractionSource() }
    PillFace(
        label,
        rememberSink(source),
        modifier
            .then(if (compact) Modifier else Modifier.fillMaxWidth())
            .focusRing(source, CircleShape)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (!enabled && disabledReason != null) stateDescription = disabledReason },
        look,
        icon,
        compact,
    )
}

/** The look of a [PillButton] without its click, for a card that is itself the button. */
@Composable
internal fun PillFace(
    label: String,
    sunk: () -> Float,
    modifier: Modifier = Modifier,
    look: PillLook = PillLook.Filled,
    icon: ImageVector? = null,
    compact: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val enabled = look != PillLook.Disabled
    val spec = if (LocalReducedMotion.current) tween<Float>(CROSSFADE_MS) else FadeSpring
    val main = reliefTone(if (look == PillLook.Danger) Tone.Danger else Tone.Primary)
    val plain = reliefTone(Tone.Plain)
    val filled by animateFloatAsState(if (look == PillLook.Filled || look == PillLook.Danger) 1f else 0f, spec, label = "filled")
    val raised by animateFloatAsState(if (look == PillLook.Disabled) 0f else 1f, spec, label = "raised")
    val content = lerp(colors.onSurface.copy(alpha = 0.45f), lerp(plain.content, main.content, filled), raised)
    Box(modifier, contentAlignment = Alignment.Center) {
        if (raised < 1f) Box(Modifier.matchParentSize().clip(CircleShape).background(colors.onSurface.copy(alpha = 0.08f * (1f - raised))))
        if (filled < 1f && raised > 0f) Box(Modifier.matchParentSize().fade { raised }.relief(plain, CircleShape, sunk))
        if (filled > 0f && raised > 0f) Box(Modifier.matchParentSize().fade { filled * raised }.relief(main, CircleShape, sunk))
        Row(
            Modifier
                .onFace { if (enabled) sunk() else 1f }
                .heightIn(min = if (compact) 48.dp else 56.dp)
                .padding(horizontal = if (compact) Space.XL else Space.L, vertical = Space.M),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Space.S))
            }
            Text(label, style = CardoType.BodyStrong, color = content, textAlign = TextAlign.Center)
        }
    }
}

/** Fades what is drawn without cutting off the shadow that falls outside. */
private fun Modifier.fade(alpha: () -> Float) = graphicsLayer {
    this.alpha = alpha()
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/** A round raised key with a glyph: back, delete, close. */
@Composable
internal fun KeyButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    tone: Tone = Tone.Plain,
    enabled: Boolean = true,
    tint: Color? = null,
) {
    val colors = reliefTone(tone)
    Box(
        modifier
            .size(size)
            .reliefButton(CircleShape, onClick, colors, enabled)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint ?: colors.content, modifier = Modifier.size(22.dp))
    }
}

/** A text-only action, 48 dp tall. */
@Composable
internal fun QuietButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.XL, vertical = Space.M),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = CardoType.BodyStrong, color = color, textAlign = TextAlign.Center)
    }
}

/** What an [ActionBar] shows: the main button and an optional quiet one under it. */
internal class BarActions(
    val primary: String,
    val onPrimary: () -> Unit,
    val look: PillLook = PillLook.Filled,
    val secondary: String? = null,
    val onSecondary: () -> Unit = {},
    val disabledReason: String? = null,
)

internal object ActionBarTags {
    const val PRIMARY = "action_primary"
    const val SECONDARY = "action_secondary"
}

/**
 * Pinned to the bottom of a flow: the main button, then a slot for the quiet one. The slot keeps its height when it
 * is empty, so the main button never jumps from one step to the next. Capped in width, so it stays a button on a
 * tablet. A null [actions] keeps the room and shows nothing (a step that moves on by itself).
 */
@Composable
internal fun ActionBar(actions: BarActions?, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(start = Space.XXL, end = Space.XXL, top = Space.M, bottom = Space.S),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.widthIn(max = BarWidth).fillMaxWidth().heightIn(min = 56.dp)) {
            if (actions != null) {
                PillButton(actions.primary, actions.onPrimary, Modifier.testTag(ActionBarTags.PRIMARY), actions.look, disabledReason = actions.disabledReason)
            }
        }
        Spacer(Modifier.height(Space.XS))
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            Crossfade(actions?.secondary, animationSpec = FadeSpring, label = "secondary") { label ->
                if (label != null && actions != null) QuietButton(label, actions.onSecondary, Modifier.testTag(ActionBarTags.SECONDARY))
            }
        }
    }
}

private val BarWidth = MaxContentWidth - Space.Page
