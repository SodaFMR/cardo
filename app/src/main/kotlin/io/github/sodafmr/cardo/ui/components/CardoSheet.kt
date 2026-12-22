package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Corners
import io.github.sodafmr.cardo.ui.theme.Space
import kotlinx.coroutines.launch

/**
 * A bottom sheet in the app's shape and fill, for a small thing to fill in. [content] gets a function that slides the
 * sheet away and then calls [onDismiss]; leaving any other way calls [onDismiss] alone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardoSheet(onDismiss: () -> Unit, content: @Composable (close: () -> Unit) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Set by the first button: later taps while the sheet slides away do nothing.
    var closing by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = Corners.Sheet, topEnd = Corners.Sheet),
        containerColor = cardoDialogColor(MaterialTheme.colorScheme),
    ) {
        content {
            if (!closing) {
                closing = true
                scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }
            }
        }
    }
}

/** What a sheet can delete: the action, how a screen reader names it, and the tag tests find it by. */
internal class SheetDelete(val label: String, val tag: String, val onClick: () -> Unit)

/**
 * The inside of a [CardoSheet]: the title with an optional delete button, and the content, scrolling when it is
 * tall. In a wide window it stays a column in the middle, so fields and buttons do not stretch across it.
 */
@Composable
internal fun SheetColumn(title: String, modifier: Modifier = Modifier, delete: SheetDelete? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .wrapContentWidth()
            .widthIn(max = SheetContentWidth)
            .padding(start = Space.XL, end = Space.XL, bottom = Space.XL),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = CardoType.Subtitle, color = colors.onSurface, modifier = Modifier.weight(1f).semantics { heading() })
            if (delete != null) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = delete.onClick)
                        .semantics { contentDescription = delete.label }
                        .testTag(delete.tag),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(CardoIcons.Delete, contentDescription = null, tint = colors.error)
                }
            }
        }
        Spacer(Modifier.height(Space.L))
        content()
    }
}

private val SheetContentWidth = 440.dp
