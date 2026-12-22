package io.github.sodafmr.cardo.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import kotlinx.coroutines.launch
import io.github.sodafmr.cardo.ui.theme.Corners

/**
 * Write or edit one note in a bottom sheet. Closing the sheet any way (Save, swipe down, tap outside, back) keeps what
 * was typed, so a note is never lost by a stray gesture; clearing the text and closing keeps nothing. An existing note
 * can also be deleted from here.
 *
 * @param initial the text of the note being edited, null for a new note.
 * @param onSave the trimmed, non-blank text to keep (only called when it changed).
 * @param onDelete delete this note (existing notes only); null hides the button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoteEditor(
    initial: String?,
    onSave: (String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf(initial.orEmpty()) }
    // Set by the first Save, Delete or dismiss: later taps while the sheet slides away do nothing.
    var closing by remember { mutableStateOf(false) }
    fun keep() {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty() && trimmed != initial?.trim()) onSave(trimmed)
    }
    fun close(save: Boolean) {
        if (closing) return
        closing = true
        if (save) keep()
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }
    ModalBottomSheet(
        onDismissRequest = { if (!closing) { closing = true; keep() }; onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = Corners.Sheet, topEnd = Corners.Sheet),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        NoteEditorContent(
            text = text,
            onTextChange = { text = it },
            isNew = initial == null,
            closing = closing,
            onSave = { close(save = true) },
            onDelete = onDelete?.let { delete -> { if (!closing) { delete(); close(save = false) } } },
        )
    }
}

/** The inside of the sheet (also what the screenshots show): header, the writing field and Save. */
@Composable
internal fun NoteEditorContent(
    text: String,
    onTextChange: (String) -> Unit,
    isNew: Boolean,
    closing: Boolean,
    onSave: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    LaunchedEffect(autoFocus) { if (autoFocus) runCatching { focus.requestFocus() } }
    val canSave = text.isNotBlank() && !closing
    Column(
        modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(if (isNew) R.string.notes_new else R.string.notes_edit),
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (onDelete != null) {
                val label = stringResource(R.string.notes_delete)
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = !closing, role = Role.Button, onClick = onDelete)
                        .semantics { contentDescription = label }
                        .testTag(NotesTags.EDITOR_DELETE),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(CardoIcons.Delete, contentDescription = null, tint = colors.error)
                }
            }
        }
        Spacer(Modifier.size(12.dp))
        val hint = stringResource(R.string.notes_hint)
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Corners.Small))
                .background(colors.surfaceContainerHighest.copy(alpha = 0.6f))
                .border(1.dp, colors.outlineVariant, RoundedCornerShape(Corners.Small))
                .heightIn(min = 140.dp)
                .padding(16.dp),
        ) {
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                minLines = 4,
                maxLines = 10,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = hint }.testTag(NotesTags.EDITOR_FIELD),
                decorationBox = { inner ->
                    if (text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                    inner()
                },
            )
        }
        Spacer(Modifier.size(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .then(if (canSave) Modifier.background(PanelPalette.PrimaryGradient) else Modifier.background(colors.surfaceVariant))
                    .clickable(enabled = canSave, role = Role.Button, onClick = onSave)
                    .padding(horizontal = 32.dp, vertical = 12.dp)
                    .testTag(NotesTags.EDITOR_SAVE),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.notes_save),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (canSave) PanelPalette.OnPrimary else colors.onSurfaceVariant,
                )
            }
        }
    }
}
