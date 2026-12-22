package io.github.sodafmr.cardo.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.components.CROSSFADE_MS
import io.github.sodafmr.cardo.ui.components.CardShape
import io.github.sodafmr.cardo.ui.components.OvalShape
import io.github.sodafmr.cardo.ui.components.ChoiceMark
import io.github.sodafmr.cardo.ui.components.FadeSpring
import io.github.sodafmr.cardo.ui.components.MaxContentWidth
import io.github.sodafmr.cardo.ui.components.PillButton
import io.github.sodafmr.cardo.ui.components.RowGlyph
import io.github.sodafmr.cardo.ui.components.Tone
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.components.focusRing
import io.github.sodafmr.cardo.ui.components.onFace
import io.github.sodafmr.cardo.ui.components.relief
import io.github.sodafmr.cardo.ui.components.reliefTone
import io.github.sodafmr.cardo.ui.components.rememberSink
import io.github.sodafmr.cardo.ui.flower.CardoFlower
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space

/**
 * One step's content, scrolling when it does not fit: titles line up from step to step because every page starts at
 * the top, and the text column is capped so it stays readable on a tablet. A soft fade at the bottom hints at more.
 */
@Composable
internal fun StepPage(content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val background = MaterialTheme.colorScheme.background
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = MaxContentWidth)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .heightIn(min = maxHeight)
                .padding(start = Space.XXL, end = Space.XXL, top = Space.S, bottom = Space.XXL),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
        AnimatedVisibility(
            visible = scroll.canScrollForward,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(FadeSpring),
            exit = fadeOut(FadeSpring),
        ) {
            Box(Modifier.fillMaxWidth().height(Space.Section).background(Brush.verticalGradient(listOf(background.copy(alpha = 0f), background))))
        }
    }
}

@Composable
internal fun StepTitle(text: String, style: TextStyle = CardoType.Headline, modifier: Modifier = Modifier, textAlign: TextAlign = TextAlign.Start) {
    Text(
        text,
        style = style.copy(lineBreak = LineBreak.Heading),
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = textAlign,
        modifier = modifier.fillMaxWidth().semantics { heading() },
    )
}

/** Short copy with balanced lines, so no word is left alone on the last one. */
@Composable
internal fun StepBody(text: String, modifier: Modifier = Modifier, textAlign: TextAlign = TextAlign.Start) {
    Text(
        text,
        style = CardoType.Body.copy(lineBreak = LineBreak.Heading),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = textAlign,
        modifier = modifier.fillMaxWidth(),
    )
}

/** A rounded group, the onboarding's one card style (setup status, battery guide). */
@Composable
internal fun OnboardingCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().cardoTile(CardShape).padding(Space.XL), content = content)
}

/**
 * One of a few exclusive choices (a language, a mode): a large raised key with a mark at the end. The chosen one stays
 * pressed in with a thistle edge, and unfolds [detail] when it has one. Put the tiles in a `selectableGroup`.
 */
@Composable
internal fun ChoiceTile(
    title: AnnotatedString,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    body: String? = null,
    detail: String? = null,
    icon: ImageVector? = null,
) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val source = remember { MutableInteractionSource() }
    val sunk = rememberSink(source, held = selected)
    val edge by animateColorAsState(if (selected) colors.primary else colors.primary.copy(alpha = 0f), tween(CROSSFADE_MS), label = "edge")
    Column(
        modifier
            .fillMaxWidth()
            .relief(reliefTone(Tone.Plain), OvalShape, sunk)
            .border(2.dp, edge, OvalShape)
            .focusRing(source, OvalShape)
            .selectable(selected = selected, interactionSource = source, indication = null, role = Role.RadioButton, onClick = onClick)
            .onFace(sunk)
            .heightIn(min = 72.dp)
            .padding(horizontal = Space.XL, vertical = Space.L),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                RowGlyph(icon)
                Spacer(Modifier.width(Space.L))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = if (body == null) CardoType.Subtitle else CardoType.BodyStrong, color = colors.onSurface)
                if (body != null) {
                    Spacer(Modifier.height(Space.Hair))
                    Text(body, style = CardoType.Small, color = colors.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(Space.M))
            ChoiceMark(selected)
        }
        AnimatedVisibility(
            visible = selected && detail != null,
            enter = if (reduced) fadeIn(tween(CROSSFADE_MS)) else fadeIn(FadeSpring) + expandVertically(SizeSpring),
            exit = if (reduced) fadeOut(tween(CROSSFADE_MS)) else fadeOut(FadeSpring) + shrinkVertically(SizeSpring),
        ) {
            Text(detail.orEmpty(), style = CardoType.Small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = Space.M))
        }
    }
}

/**
 * A setup item: its icon, name and status, and the button that sets it up. When it is done the button folds away and
 * the status gets a check.
 */
@Composable
internal fun SetupCard(
    leading: @Composable () -> Unit,
    title: String,
    status: String,
    done: Boolean,
    action: String,
    onAction: () -> Unit,
    header: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    OnboardingCard {
        if (header != null) {
            header()
            Spacer(Modifier.height(Space.L))
        }
        Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            leading()
            Spacer(Modifier.width(Space.L))
            Column(Modifier.weight(1f)) {
                Text(title, style = CardoType.BodyStrong, color = colors.onSurface)
                Spacer(Modifier.height(Space.Hair))
                StatusLine(status, done)
            }
        }
        AnimatedVisibility(
            visible = !done,
            enter = if (reduced) fadeIn(tween(CROSSFADE_MS)) else fadeIn(FadeSpring) + expandVertically(SizeSpring),
            exit = if (reduced) fadeOut(tween(CROSSFADE_MS)) else fadeOut(FadeSpring) + shrinkVertically(SizeSpring),
        ) {
            Column {
                Spacer(Modifier.height(Space.XL))
                PillButton(action, onAction)
            }
        }
    }
}

private val SizeSpring = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntSize.VisibilityThreshold)

@Composable
private fun StatusLine(status: String, done: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (done) {
            Icon(CardoIcons.Check, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Space.XS))
        }
        Text(status, style = if (done) CardoType.Label else CardoType.Small, color = if (done) colors.primary else colors.onSurfaceVariant)
    }
}

/** Cardo as the system's app picker shows it: the bloom on Coal, like the launcher icon. */
@Composable
internal fun AppIconTile() {
    Box(Modifier.size(48.dp).clip(CircleShape).background(CardoColors.Coal), contentAlignment = Alignment.Center) {
        // An icon, so always the resting bloom. Its box is wider than the tile; only glow is clipped.
        CardoFlower(state = FlowerState.Appear, level = { 0f }, modifier = Modifier.requiredSize(60.dp), frameOverride = RestingBloom)
    }
}

private val RestingBloom = FlowerFrame(FlowerState.Appear, progress = 1f, level = 0f)
