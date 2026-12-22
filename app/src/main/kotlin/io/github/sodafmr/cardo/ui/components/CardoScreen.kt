package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Space

/**
 * The frame of every secondary screen: the page, a top bar with the back button and the
 * title, room for a snackbar and a floating button, and the content centred and capped at [MaxContentWidth] so
 * it stays readable on a tablet; a screen with two panes passes a wider [maxContentWidth]. Insets are handled here; [content] only adds its own margins.
 */
@Composable
internal fun CardoScreen(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    maxContentWidth: Dp = MaxContentWidth,
    content: @Composable () -> Unit,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { CardoTopBar(title, onBack, maxContentWidth, actions) },
        snackbarHost = snackbarHost,
        floatingActionButton = floatingActionButton,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = maxContentWidth).fillMaxSize()) { content() }
        }
    }
}

/**
 * The back key, optional actions, and the title: under them in large type, or beside the key where the window is low
 * (a phone on its side).
 */
@Composable
private fun CardoTopBar(title: String, onBack: () -> Unit, maxWidth: Dp, actions: @Composable RowScope.() -> Unit) {
    val low = LocalConfiguration.current.screenHeightDp < 480
    val heading: @Composable (Modifier) -> Unit = {
        Text(title, style = if (low) CardoType.Subtitle else CardoType.Title, color = MaterialTheme.colorScheme.onBackground, modifier = it.semantics { heading() })
    }
    // The frame leaves this to the bar. Without it the back key is under the clock of the phone.
    val clear = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Column(Modifier.fillMaxWidth().windowInsetsPadding(clear), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.widthIn(max = maxWidth).fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = ScreenMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KeyButton(CardoIcons.ArrowBack, stringResource(R.string.nav_back), onBack)
            Spacer(Modifier.width(Space.L))
            if (low) heading(Modifier.weight(1f).padding(vertical = Space.S)) else Spacer(Modifier.weight(1f))
            actions()
        }
        if (!low) heading(Modifier.widthIn(max = maxWidth).fillMaxWidth().padding(start = ScreenMargin + Space.XS, end = ScreenMargin, top = Space.M, bottom = Space.L))
    }
}
