package io.github.sodafmr.cardo.ui.notes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.ui.components.CardoField
import io.github.sodafmr.cardo.ui.components.KeyButton
import io.github.sodafmr.cardo.ui.components.PillButton
import io.github.sodafmr.cardo.ui.components.PillLook
import io.github.sodafmr.cardo.ui.components.cardoDialogColor
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.Space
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
        containerColor = cardoDialogColor(MaterialTheme.colorScheme),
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
                KeyButton(CardoIcons.Delete, stringResource(R.string.notes_delete), onDelete, Modifier.testTag(NotesTags.EDITOR_DELETE), enabled = !closing, tint = colors.error)
            }
        }
        Spacer(Modifier.size(12.dp))
        val hint = stringResource(R.string.notes_hint)
        CardoField(
            value = text,
            onValueChange = onTextChange,
            fieldModifier = Modifier.focusRequester(focus).testTag(NotesTags.EDITOR_FIELD),
            hint = hint,
            description = hint,
            singleLine = false,
            minLines = 5,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
        )
        Spacer(Modifier.size(Space.XL))
        PillButton(stringResource(R.string.notes_save), onSave, Modifier.testTag(NotesTags.EDITOR_SAVE), if (canSave) PillLook.Filled else PillLook.Disabled)
    }
}
