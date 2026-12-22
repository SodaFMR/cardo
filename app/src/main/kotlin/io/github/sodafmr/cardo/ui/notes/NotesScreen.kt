package io.github.sodafmr.cardo.ui.notes

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.ui.components.CardoScreen
import io.github.sodafmr.cardo.ui.components.EmptyState
import io.github.sodafmr.cardo.ui.components.ScreenMargin
import io.github.sodafmr.cardo.ui.components.UndoSnackbarHost
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.components.rememberUndoableRemovals
import io.github.sodafmr.cardo.ui.components.tileShape
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelFormats
import io.github.sodafmr.cardo.ui.panel.cards.rememberPanelFormats
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.text.Normalizer
import java.time.ZoneId
import java.util.Locale
import io.github.sodafmr.cardo.ui.theme.Space
import io.github.sodafmr.cardo.ui.theme.Corners
import io.github.sodafmr.cardo.ui.components.TileGap

/** One note as the notes list shows it. */
data class NoteUi(val id: Long, val text: String, val createdAt: Instant)

internal object NotesTags {
    const val LIST = "notes_list"
    const val EMPTY = "notes_empty"
    const val NO_MATCH = "notes_no_match"
    const val SEARCH = "notes_search"
    const val NEW = "notes_new"
    const val EDITOR_FIELD = "notes_editor_field"
    const val EDITOR_SAVE = "notes_editor_save"
    const val EDITOR_DELETE = "notes_editor_delete"
    fun row(id: Long) = "note_$id"
}

/**
 * The notes Cardo took, newest first, with a search field that filters as you type and a "New note" button. Tapping
 * a note opens it in the editor sheet ([NoteEditor]); swiping a row to the left deletes it with an Undo snackbar
 * ([onDelete] runs when the snackbar goes, never after Undo). With no notes it suggests asking Cardo.
 *
 * Stateless: [notes] is the truth; the caller adds, changes and drops notes in response to the callbacks.
 *
 * @param clock decides the day shown on each note (tests and screenshots pin it).
 * @param initialQuery what the search field starts with, when the notes about something were asked for.
 */
@Composable
fun NotesScreen(
    notes: List<NoteUi>,
    onCreate: (String) -> Unit,
    onUpdate: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.systemDefaultZone(),
    initialQuery: String = "",
) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    // The note being edited; null with the editor open means a new note.
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val removals = rememberUndoableRemovals(stringResource(R.string.action_undo))
    LaunchedEffect(notes) { removals.retain(notes.map { it.id }) }
    val formats = rememberPanelFormats(clock, ticking = true)
    val deletedMessage = stringResource(R.string.notes_deleted_message)
    val currentDelete = rememberUpdatedState(onDelete)
    val removeNote: (Long) -> Unit = { id -> removals.remove(id, deletedMessage) { currentDelete.value(id) } }

    val live = notes.filter { it.id !in removals.hidden }.sortedByDescending { it.createdAt }
    val q = query.trim()
    val shown = if (q.isEmpty()) live else live.filter { searchKey(it.text).contains(searchKey(q)) }

    CardoScreen(
        stringResource(R.string.notes_title),
        onBack,
        modifier,
        snackbarHost = { UndoSnackbarHost(removals) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editingId = null; editorOpen = true },
                icon = { Icon(CardoIcons.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.notes_new)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag(NotesTags.NEW),
            )
        },
    ) {
        when {
            live.isEmpty() -> Box(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = ScreenMargin).testTag(NotesTags.EMPTY),
                contentAlignment = Alignment.Center,
            ) {
                EmptyState(
                    stringResource(R.string.notes_empty_title),
                    stringResource(R.string.notes_empty_body),
                    stringResource(R.string.notes_empty_example),
                    Modifier.padding(bottom = FabRoom),
                )
            }
            else -> Column(Modifier.fillMaxSize()) {
                SearchField(query, { query = it })
                if (shown.isEmpty()) {
                    Text(
                        stringResource(R.string.notes_no_match, q),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenMargin, vertical = 48.dp).testTag(NotesTags.NO_MATCH),
                    )
                } else {
                    NoteList(shown, formats, clock.zone, onOpen = { editingId = it; editorOpen = true }, onDelete = removeNote)
                }
            }
        }
    }

    if (editorOpen) {
        val note = notes.firstOrNull { it.id == editingId }
        if (editingId != null && note == null) {
            // The note was deleted while its editor was open.
            LaunchedEffect(Unit) { editorOpen = false }
        } else {
            NoteEditor(
                initial = note?.text,
                onSave = { text -> if (note == null) onCreate(text) else onUpdate(note.id, text) },
                onDelete = note?.let { n -> { removeNote(n.id) } },
                onDismiss = { editorOpen = false },
            )
        }
    }
}

@Composable
private fun NoteList(
    notes: List<NoteUi>,
    formats: PanelFormats,
    zone: ZoneId,
    onOpen: (Long) -> Unit,
    onDelete: (Long) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize().testTag(NotesTags.LIST),
        contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, top = Space.XS, bottom = FabRoom + Space.L),
        verticalArrangement = Arrangement.spacedBy(TileGap),
    ) {
        itemsIndexed(notes, key = { _, note -> note.id }) { index, note ->
            NoteRow(note, formats, zone, tileShape(index, notes.size), onOpen, onDelete)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LazyItemScope.NoteRow(
    note: NoteUi,
    formats: PanelFormats,
    zone: ZoneId,
    shape: Shape,
    onOpen: (Long) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val state = rememberSwipeToDismissBoxState()
    LaunchedEffect(state) {
        // A row that comes back after Undo may still remember being swiped away: it returns at rest.
        if (state.currentValue != SwipeToDismissBoxValue.Settled) state.snapTo(SwipeToDismissBoxValue.Settled)
        // Swiped all the way: report the delete once.
        snapshotFlow { state.currentValue }.collect { if (it == SwipeToDismissBoxValue.EndToStart) onDelete(note.id) }
    }
    val colors = MaterialTheme.colorScheme
    val deleteLabel = stringResource(R.string.notes_delete)
    val animation = if (reduced) {
        Modifier.animateItem(fadeInSpec = tween(300), placementSpec = null, fadeOutSpec = tween(300))
    } else {
        Modifier.animateItem()
    }
    SwipeToDismissBox(
        state = state,
        modifier = animation.testTag(NotesTags.row(note.id)),
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            if (state.dismissDirection != SwipeToDismissBoxValue.Settled) {
                Box(
                    Modifier.fillMaxSize().clip(shape).background(colors.errorContainer).padding(horizontal = 24.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(CardoIcons.Delete, contentDescription = null, tint = colors.onErrorContainer, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.reminders_delete), style = MaterialTheme.typography.labelLarge, color = colors.onErrorContainer)
                    }
                }
            }
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .cardoTile(shape)
                .clickable(role = Role.Button) { onOpen(note.id) }
                .semantics(mergeDescendants = true) {
                    customActions = listOf(CustomAccessibilityAction(deleteLabel) { scope.launch { state.dismiss(SwipeToDismissBoxValue.EndToStart) }; true })
                }
                .heightIn(min = 72.dp)
                .padding(horizontal = Space.XL, vertical = Space.M),
        ) {
            Text(note.text, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(Space.S))
            val created = LocalDateTime.ofInstant(note.createdAt, zone)
            Text(formats.dayTime(created), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

/** A pill-shaped search field with a leading glyph, a hint and a clear button once something is typed. */
@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val hint = stringResource(R.string.notes_search)
    val clear = stringResource(R.string.notes_search_clear)
    val shape = RoundedCornerShape(Corners.Sheet)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = ScreenMargin, end = ScreenMargin, bottom = 12.dp)
            .heightIn(min = 56.dp)
            .cardoTile(shape)
            .padding(start = Space.L, end = Space.XS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(CardoIcons.Search, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.weight(1f).semantics { contentDescription = hint }.testTag(NotesTags.SEARCH),
            decorationBox = { inner ->
                Box(Modifier.padding(vertical = Space.M), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { onChange("") }.semantics { contentDescription = clear },
                contentAlignment = Alignment.Center,
            ) {
                Icon(CardoIcons.Close, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Lower case without accents, so "reunion" finds "Reunión". */
private fun searchKey(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)

/** What the button to add a note takes at the foot of the screen. */
private val FabRoom = Space.Page * 2
