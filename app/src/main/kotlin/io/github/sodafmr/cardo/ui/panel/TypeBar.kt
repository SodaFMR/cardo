package io.github.sodafmr.cardo.ui.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.panel.cards.PanelType
import io.github.sodafmr.cardo.ui.theme.Corners

/**
 * Type to Cardo: a dark field with a send button, and the close button beside it. It takes focus when it
 * appears (so the keyboard opens) and submits on the send button, the keyboard's Send key or Enter. Blank text is ignored;
 * the rest is trimmed.
 */
@Composable
fun TypeBar(onSubmit: (String) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val submit = {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) {
            onSubmit(trimmed)
            text = ""
        }
    }
    Row(modifier.fillMaxWidth().testTag(PanelTags.TYPE_BAR), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = ControlSize)
                .clip(FieldShape)
                .background(FieldFill)
                .border(1.dp, PanelPalette.CardBorder, FieldShape)
                .padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = PanelType.Body.copy(color = PanelPalette.Text),
                cursorBrush = SolidColor(PanelPalette.Accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                maxLines = 4,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus)
                    // A keyboard with real keys has no Send: its Enter sends, and with Shift it begins a line.
                    .onPreviewKeyEvent { event ->
                        val sends = event.key == Key.Enter && !event.isShiftPressed
                        if (sends && event.type == KeyEventType.KeyDown) submit()
                        sends
                    }
                    .testTag(PanelTags.TYPE_FIELD),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) Text(stringResource(R.string.panel_type_hint), style = PanelType.Body, color = PanelPalette.Secondary)
                        field()
                    }
                },
            )
            Spacer(Modifier.width(8.dp))
            CircleButton(
                CardoIcons.ArrowUpward,
                contentDescription = stringResource(R.string.panel_send_typed),
                onClick = submit,
                size = 48.dp,
                filled = text.isNotBlank(),
            )
        }
        Spacer(Modifier.width(12.dp))
        CircleButton(CardoIcons.Close, stringResource(R.string.panel_close), onClose)
    }
}

private val FieldShape = RoundedCornerShape(Corners.Sheet)
private val FieldFill = PanelPalette.FieldFill
