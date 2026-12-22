package io.github.sodafmr.cardo.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space

/** How a [PillButton] looks: the violet gradient, a quieter tonal pill (still enabled), or disabled grey. */
internal enum class PillLook { Filled, Tonal, Disabled }

internal const val CROSSFADE_MS = 250

/** The calm fade every button and step uses. */
internal val FadeSpring = spring<Float>(stiffness = Spring.StiffnessMediumLow)

/**
 * The app's one button: a full-width pill, 56 dp tall or more when the label wraps. [PillLook.Filled] is the violet
 * gradient with white text, [PillLook.Tonal] a lilac container, [PillLook.Disabled] a quiet grey that tells TalkBack
 * why ([disabledReason]). Looks change with springs, or a short fade under reduced motion.
 */
@Composable
internal fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    look: PillLook = PillLook.Filled,
    icon: ImageVector? = null,
    disabledReason: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val enabled = look != PillLook.Disabled
    val gradient by animateFloatAsState(if (look == PillLook.Filled) 1f else 0f, if (reduced) tween(CROSSFADE_MS) else FadeSpring, label = "gradient")
    val colorSpec: FiniteAnimationSpec<Color> = if (reduced) tween(CROSSFADE_MS) else spring(stiffness = Spring.StiffnessMediumLow)
    // Tonal on dark is the panel's night violet: the dark primaryContainer is saturated and would compete with a filled button.
    val light = isLightTheme
    val fill by animateColorAsState(
        when {
            look == PillLook.Disabled -> colors.onSurface.copy(alpha = 0.10f)
            light -> colors.primaryContainer
            else -> PanelPalette.Tonal
        },
        colorSpec,
        label = "fill",
    )
    val content by animateColorAsState(
        when (look) {
            PillLook.Filled -> PanelPalette.OnPrimary
            PillLook.Tonal -> if (light) colors.onPrimaryContainer else PanelPalette.Text
            PillLook.Disabled -> colors.onSurface.copy(alpha = 0.38f)
        },
        colorSpec,
        label = "content",
    )
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(CircleShape)
            .drawWithCache {
                onDrawBehind {
                    drawRect(fill)
                    drawRect(PanelPalette.PrimaryGradient, alpha = gradient)
                }
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (!enabled && disabledReason != null) stateDescription = disabledReason }
            .padding(horizontal = Space.XXL, vertical = Space.M),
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

/** A text-only action: violet label, 48 dp target. */
@Composable
internal fun QuietButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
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
