package io.github.sodafmr.cardo.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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
import io.github.sodafmr.cardo.ui.components.FadeSpring
import io.github.sodafmr.cardo.ui.components.MaxContentWidth
import io.github.sodafmr.cardo.ui.components.PillButton
import io.github.sodafmr.cardo.ui.components.cardoCardColor
import io.github.sodafmr.cardo.ui.components.cardoTileBorder
import io.github.sodafmr.cardo.ui.flower.CardoFlower
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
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
internal fun StepTitle(text: String, style: TextStyle = CardoType.Title, modifier: Modifier = Modifier) {
    Text(
        text,
        style = style.copy(lineBreak = LineBreak.Heading),
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().semantics { heading() },
    )
}

/** Short centred copy with balanced lines, so no word is left alone on the last one. */
@Composable
internal fun StepBody(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = CardoType.Body.copy(lineBreak = LineBreak.Heading),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth(),
    )
}

/** The step's symbol: a white glyph on the violet gradient, inside a faint halo. */
@Composable
internal fun Medallion(icon: ImageVector) {
    Box(
        Modifier.padding(top = Space.L).size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(PanelPalette.PrimaryGradient), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = PanelPalette.OnPrimary, modifier = Modifier.size(36.dp))
        }
    }
}

internal fun onboardingCardColor(scheme: ColorScheme): Color = cardoCardColor(scheme)

/** A rounded group, the onboarding's one card style (setup status, battery guide). */
@Composable
internal fun OnboardingCard(modifier: Modifier = Modifier, borderColor: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(onboardingCardColor(MaterialTheme.colorScheme))
            .border(1.dp, borderColor ?: cardoTileBorder(), CardShape)
            .padding(Space.XL),
        content = content,
    )
}

/**
 * One of a few exclusive choices (a language, a mode): a large tile with a radio mark at the end. The chosen one has
 * a violet border and wash, and unfolds [detail] when it has one. Put the tiles in a `selectableGroup`.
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
    val colorSpec: FiniteAnimationSpec<Color> = if (reduced) tween(CROSSFADE_MS) else spring(stiffness = Spring.StiffnessMediumLow)
    val border by animateColorAsState(if (selected) colors.primary else cardoTileBorder(), colorSpec, label = "choiceBorder")
    val card = onboardingCardColor(colors)
    val fill by animateColorAsState(if (selected) colors.primary.copy(alpha = 0.08f).compositeOver(card) else card, colorSpec, label = "choiceFill")
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(fill)
            .border(if (selected) 2.dp else 1.dp, border, CardShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 72.dp)
            .padding(horizontal = Space.XL, vertical = Space.L),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                IconTile(icon)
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
            RadioMark(selected)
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

/** A ring that fills with a check when chosen. */
@Composable
private fun RadioMark(selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(28.dp)
            .clip(CircleShape)
            .then(if (selected) Modifier.background(colors.primary) else Modifier.border(2.dp, colors.outline, CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(CardoIcons.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(18.dp))
    }
}

/**
 * A setup item: its icon, name and status, and the button that sets it up. When it is done the button folds away, the
 * border turns violet and a check springs onto the icon.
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
    val border by animateColorAsState(
        if (done) colors.primary.copy(alpha = 0.55f) else cardoTileBorder(),
        if (reduced) tween(CROSSFADE_MS) else spring(stiffness = Spring.StiffnessMediumLow),
        label = "border",
    )
    OnboardingCard(borderColor = border) {
        if (header != null) {
            header()
            Spacer(Modifier.height(Space.L))
        }
        Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            Box {
                leading()
                CheckBadge(done, Modifier.align(Alignment.BottomEnd).offset(x = Space.XS, y = Space.XS))
            }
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
                PillButton(action, onAction, Modifier.heightIn(min = 48.dp))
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

/** A 48 dp round tile with a glyph. */
@Composable
internal fun IconTile(icon: ImageVector) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(48.dp).clip(CircleShape).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(24.dp))
    }
}

/** Cardo as the system's app picker shows it: the bloom on Night, like the launcher icon. */
@Composable
internal fun AppIconTile() {
    Box(Modifier.size(48.dp).clip(CircleShape).background(CardoColors.Night), contentAlignment = Alignment.Center) {
        // An icon, so always the resting bloom. Its box is wider than the tile; only glow is clipped.
        CardoFlower(state = FlowerState.Appear, level = { 0f }, modifier = Modifier.requiredSize(60.dp), frameOverride = RestingBloom)
    }
}

private val RestingBloom = FlowerFrame(FlowerState.Appear, progress = 1f, level = 0f)

/** A violet check that springs onto the tile once a step is done (fades under reduced motion). */
@Composable
internal fun CheckBadge(done: Boolean, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(
        visible = done,
        modifier = modifier,
        enter = if (reduced) fadeIn(tween(CROSSFADE_MS)) else scaleIn(BadgeSpring) + fadeIn(FadeSpring),
        exit = fadeOut(if (reduced) tween(CROSSFADE_MS) else FadeSpring),
    ) {
        val colors = MaterialTheme.colorScheme
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(onboardingCardColor(colors))
                .padding(Space.Hair)
                .clip(CircleShape)
                .background(colors.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(CardoIcons.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(14.dp))
        }
    }
}

/** Bouncy on purpose: the one moment of play in setup. */
private val BadgeSpring: FiniteAnimationSpec<Float> = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium)
