package io.github.sodafmr.cardo.creations.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.creations.CreationIcons
import io.github.sodafmr.cardo.ui.components.CROSSFADE_MS
import io.github.sodafmr.cardo.ui.components.CardoSheet
import io.github.sodafmr.cardo.ui.components.KeyButton
import io.github.sodafmr.cardo.ui.components.PillButton
import io.github.sodafmr.cardo.ui.components.PillLook
import io.github.sodafmr.cardo.ui.components.SheetColumn
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Space
import kotlinx.coroutines.delay

/** Why a creation is not running. */
internal enum class Trouble {
    /** It does not answer: an endless loop, most likely. */
    STUCK,

    /** Its engine ended, or it had to be stopped. */
    STOPPED,

    /** It was deleted. */
    GONE,

    /** This phone does not let Cardo close the network of the box. */
    PHONE,

    /** There is no engine, or it is too old. */
    ENGINE,
}

internal object BoxTags {
    const val BAR = "box_bar"
    const val CLOSE = "box_close"
    const val MORE = "box_more"
    const val BEFORE = "box_before"
    const val AGAIN = "box_again"
}

/**
 * A creation and the bar of Cardo above it, which always says its name and what it is, and always closes it.
 *
 * @param before the version that can be gone back to, if any.
 * @param page the creation itself, in the size and place it is given.
 */
@Composable
internal fun BoxScreen(
    name: String,
    ready: Boolean,
    trouble: Trouble?,
    before: Int?,
    onClose: () -> Unit,
    onBefore: () -> Unit,
    onAgain: () -> Unit,
    page: @Composable (Modifier) -> Unit,
) {
    var more by rememberSaveable { mutableStateOf(false) }
    val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier
                .testTag(BoxTags.BAR)
                // Its shadow falls on the page, which is drawn after it.
                .zIndex(1f)
                .fillMaxWidth()
                .cardoTile(RectangleShape)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .heightIn(min = 64.dp)
                .padding(horizontal = Space.M, vertical = Space.S),
            horizontalArrangement = Arrangement.spacedBy(Space.M),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KeyButton(CardoIcons.Close, stringResource(R.string.panel_close), onClose, Modifier.testTag(BoxTags.CLOSE))
            Column(Modifier.weight(1f)) {
                Text(name, style = CardoType.BodyStrong, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.creation_kind), style = CardoType.Small, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = CardoType.Small.fontSize))
            }
            if (trouble == null) KeyButton(CreationIcons.More, stringResource(R.string.creation_more), { more = true }, Modifier.testTag(BoxTags.MORE))
        }
        if (trouble == null) {
            // The page comes in when it is drawn, so the white of an engine that is starting is never seen.
            val shown by animateFloatAsState(if (ready) 1f else 0f, tween(CROSSFADE_MS), label = "page")
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                page(
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(sides)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                        .graphicsLayer { alpha = shown },
                )
                if (!ready) Opening()
            }
        } else {
            Broken(name, trouble, before, onBefore, onAgain, Modifier.weight(1f).windowInsetsPadding(sides))
        }
    }
    if (more && trouble == null) {
        CardoSheet({ more = false }) { close ->
            SheetColumn(name) {
                if (before != null) {
                    SheetRow(CardoIcons.Undo, stringResource(R.string.creation_before, before), stringResource(R.string.creation_before_body), { close(); onBefore() }, Modifier.testTag(BoxTags.BEFORE))
                }
                SheetRow(CardoIcons.Refresh, stringResource(R.string.creation_again), stringResource(R.string.creation_again_body), { close(); onAgain() }, Modifier.testTag(BoxTags.AGAIN))
            }
        }
    }
}

/** Said only when the engine takes its time to start, so that most of the time nobody sees it. */
@Composable
private fun Opening() {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(OPENING_AFTER_MS)
        late = true
    }
    if (late) Text(stringResource(R.string.creation_opening), style = CardoType.Body, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private const val OPENING_AFTER_MS = 1_000L

/** What there is instead of the page: what happened, and the way on. */
@Composable
private fun Broken(name: String, trouble: Trouble, before: Int?, onBefore: () -> Unit, onAgain: () -> Unit, modifier: Modifier) {
    val (title, body) = when (trouble) {
        Trouble.STUCK -> stringResource(R.string.creation_stuck_title, name) to stringResource(R.string.creation_stuck_body)
        Trouble.STOPPED -> stringResource(R.string.creation_stopped_title, name) to stringResource(R.string.creation_stopped_body)
        Trouble.GONE -> stringResource(R.string.creation_gone_title) to stringResource(R.string.creation_gone_body)
        Trouble.PHONE -> stringResource(R.string.creation_phone_title) to stringResource(R.string.creation_phone_body)
        Trouble.ENGINE -> stringResource(R.string.creation_engine_title) to stringResource(R.string.creation_engine_body)
    }
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)).padding(horizontal = Space.XXL, vertical = Space.Section),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = CardoType.Title, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 440.dp).semantics { heading() })
        Spacer(Modifier.height(Space.M))
        Text(body, style = CardoType.Body, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 440.dp))
        if (trouble == Trouble.STUCK || trouble == Trouble.STOPPED) {
            Spacer(Modifier.height(Space.Section))
            Column(Modifier.widthIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(Space.M)) {
                if (before != null) PillButton(stringResource(R.string.creation_before, before), onBefore, Modifier.testTag(BoxTags.BEFORE))
                PillButton(stringResource(R.string.creation_again), onAgain, Modifier.testTag(BoxTags.AGAIN), if (before == null) PillLook.Filled else PillLook.Tonal)
            }
        }
    }
}
