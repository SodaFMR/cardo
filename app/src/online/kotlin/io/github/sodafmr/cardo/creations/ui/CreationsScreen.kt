package io.github.sodafmr.cardo.creations.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.creations.CreationCheck
import io.github.sodafmr.cardo.creations.CreationIcons
import io.github.sodafmr.cardo.creations.Creations
import io.github.sodafmr.cardo.creations.Sample
import io.github.sodafmr.cardo.ui.components.ActionTile
import io.github.sodafmr.cardo.ui.components.CardShape
import io.github.sodafmr.cardo.ui.components.CardoField
import io.github.sodafmr.cardo.ui.components.CardoScreen
import io.github.sodafmr.cardo.ui.components.CardoSheet
import io.github.sodafmr.cardo.ui.components.PillButton
import io.github.sodafmr.cardo.ui.components.PillLook
import io.github.sodafmr.cardo.ui.components.ScreenMargin
import io.github.sodafmr.cardo.ui.components.SectionHeader
import io.github.sodafmr.cardo.ui.components.SectionNote
import io.github.sodafmr.cardo.ui.components.SheetColumn
import io.github.sodafmr.cardo.ui.components.TileGroup
import io.github.sodafmr.cardo.ui.components.TileText
import io.github.sodafmr.cardo.ui.components.UndoSnackbarHost
import io.github.sodafmr.cardo.ui.components.UndoableRemovals
import io.github.sodafmr.cardo.ui.components.reliefButton
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelFormats
import io.github.sodafmr.cardo.ui.panel.cards.rememberPanelFormats
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Space
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** What the list of creations asks of its host. */
internal interface CreationsCallbacks {
    fun open(id: String)
    fun use(id: String, version: Int)
    fun rename(id: String, title: String)
    fun pin(id: String)
    fun share(id: String)
    fun export(id: String, title: String)
    fun delete(id: String)

    /** Asks for the file of a creation to add. What it turns out to be comes back as `incoming`. */
    fun chooseFile()
    fun add(title: String?, html: String)
    fun forgetFile()
    fun restoreSamples()
    fun failureSeen()
}

internal object CreationsTags {
    const val LIST = "creations_list"
    const val OPEN_FILE = "creations_open_file"
    const val RESTORE = "creations_restore"
    const val VERSIONS = "creations_versions"
    const val RENAME = "creations_rename"
    const val NAME = "creations_name"
    const val SAVE = "creations_save"
    const val PIN = "creations_pin"
    const val SHARE = "creations_share"
    const val EXPORT = "creations_export"
    const val DELETE = "creations_delete"
    const val ADD = "creations_add"
    fun key(id: String) = "creation_$id"
    fun more(id: String) = "creation_more_$id"
    fun version(number: Int) = "creation_version_$number"
}

/**
 * The creations as keys to press: the user's own first, then the samples. The dots of each one open a sheet with its
 * versions, its name, the ways to take it out of here, and delete, which can be undone. Stateless: [shelf] is the
 * truth, null until it has been read.
 *
 * @param incoming the file the user chose to add, once it has been read.
 * @param failed the last file could not be written.
 */
@Composable
internal fun CreationsScreen(
    shelf: List<Creations.Shown>?,
    missingSamples: Boolean,
    canPin: Boolean,
    incoming: Creations.Incoming?,
    failed: Boolean,
    callbacks: CreationsCallbacks,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.systemDefaultZone(),
) {
    val removals = rememberRemovals(stringResource(R.string.action_undo))
    LaunchedEffect(shelf) { shelf?.let { all -> removals.retain(all.map { it.creation.id }) } }
    val formats = rememberPanelFormats(clock, ticking = true)
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val exportFailed = stringResource(R.string.creations_export_failed)
    LaunchedEffect(failed) {
        if (failed) {
            callbacks.failureSeen()
            removals.snackbarHost.showSnackbar(exportFailed)
        }
    }
    val live = shelf.orEmpty().filter { it.creation.id !in removals.hidden }
    val (samples, own) = live.partition { it.creation.sample }

    CardoScreen(stringResource(R.string.creations_title), onBack, modifier, snackbarHost = { UndoSnackbarHost(removals) }, maxContentWidth = WideContent) {
        if (shelf == null) return@CardoScreen
        BoxWithConstraints {
            val columns = if (LocalDensity.current.fontScale >= 1.3f && maxWidth < 600.dp) 1 else ((maxWidth - ScreenMargin * 2) / LeastKey).toInt().coerceIn(1, 4)
            LazyColumn(Modifier.testTag(CreationsTags.LIST), contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, bottom = Space.Section), verticalArrangement = Arrangement.spacedBy(Space.M)) {
                fun keys(shown: List<Creations.Shown>) = shown.chunked(columns).forEach { row ->
                    item(key = row.first().creation.id) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.M)) {
                            row.forEach { Key(it, formats, { callbacks.open(it.creation.id) }, { chosen = it.creation.id }, Modifier.weight(1f).fillMaxHeight()) }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                if (own.isEmpty()) {
                    item(key = "none") { SectionNote(stringResource(R.string.creations_none)) }
                } else {
                    keys(own)
                }
                if (samples.isNotEmpty()) {
                    item(key = "samples") { Header(stringResource(R.string.creations_samples), first = false) }
                    keys(samples)
                }
                item(key = "more") {
                    TileGroup(Modifier.padding(top = Space.L)) {
                        tile { ActionTile(CreationIcons.OpenFile, stringResource(R.string.creations_open_file), null, it, callbacks::chooseFile, Modifier.testTag(CreationsTags.OPEN_FILE)) }
                        if (missingSamples) {
                            tile { ActionTile(CardoIcons.Undo, stringResource(R.string.creations_restore), null, it, callbacks::restoreSamples, Modifier.testTag(CreationsTags.RESTORE), trailing = null) }
                        }
                    }
                }
            }
        }
    }

    live.firstOrNull { it.creation.id == chosen }?.let { one ->
        val deleted = stringResource(R.string.creations_deleted, one.creation.title)
        val currentDelete = rememberUpdatedState(callbacks::delete)
        val id = one.creation.id
        CardoSheet({ chosen = null }) { close ->
            CreationSheet(one, formats, canPin, callbacks, close) { removals.remove(id, deleted) { currentDelete.value(id) } }
        }
    }
    if (incoming != null) CardoSheet(callbacks::forgetFile) { close -> IncomingSheet(incoming, callbacks, close) }
}

private val WideContent = 840.dp
private val LeastKey = 164.dp

@Composable
private fun rememberRemovals(undo: String): UndoableRemovals<String> {
    val scope = rememberCoroutineScope()
    val host = remember { androidx.compose.material3.SnackbarHostState() }
    val removals = remember(scope, host, undo) { UndoableRemovals<String>(scope, host, undo) }
    DisposableEffect(removals) { onDispose { removals.commitWaiting() } }
    return removals
}

@Composable
private fun Header(text: String, first: Boolean) = SectionHeader(text, if (first) Modifier else Modifier.padding(top = 0.dp))

/** One creation: its sign and the dots at the top, its name and a line about it at the foot. */
@Composable
private fun Key(shown: Creations.Shown, formats: PanelFormats, onOpen: () -> Unit, onMore: () -> Unit, modifier: Modifier) {
    val creation = shown.creation
    val sample = Sample.of(creation.id)
    val body = if (creation.sample && sample != null) stringResource(sample.body) else stringResource(R.string.creations_version, creation.version, formats.dayInSentence(creation.changedAt.day()))
    Column(
        modifier.testTag(CreationsTags.key(creation.id)).reliefButton(CardShape, onOpen).semantics(mergeDescendants = true) {}.heightIn(min = 136.dp).padding(Space.L),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Icon(CreationIcons.of(shown.icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
            val description = stringResource(R.string.creations_more, creation.title)
            Box(
                Modifier.offset(x = Space.M, y = -Space.M).size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onMore).semantics { contentDescription = description }.testTag(CreationsTags.more(creation.id)),
                contentAlignment = Alignment.Center,
            ) { Icon(CreationIcons.More, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp)) }
        }
        TileText(creation.title, body)
    }
}

private fun Instant.day() = atZone(ZoneId.systemDefault()).toLocalDate()

private enum class SheetPage { ALL, VERSIONS, NAME }

/** Everything that can be done with one creation besides opening it. */
@Composable
internal fun CreationSheet(one: Creations.Shown, formats: PanelFormats, canPin: Boolean, callbacks: CreationsCallbacks, close: () -> Unit, onDelete: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(SheetPage.ALL) }
    val creation = one.creation
    when (page) {
        SheetPage.ALL -> SheetColumn(creation.title) {
            if (one.versions.size > 1) {
                SheetRow(CardoIcons.History, stringResource(R.string.creations_versions), pluralStringResource(R.plurals.creations_versions_count, one.versions.size, one.versions.size), { page = SheetPage.VERSIONS }, Modifier.testTag(CreationsTags.VERSIONS), opens = true)
            }
            SheetRow(CardoIcons.Edit, stringResource(R.string.creations_rename), null, { page = SheetPage.NAME }, Modifier.testTag(CreationsTags.RENAME), opens = true)
            if (canPin) SheetRow(CreationIcons.Pin, stringResource(R.string.creations_pin), null, { close(); callbacks.pin(creation.id) }, Modifier.testTag(CreationsTags.PIN))
            SheetRow(CreationIcons.Share, stringResource(R.string.creations_share), stringResource(R.string.creations_share_body), { close(); callbacks.share(creation.id) }, Modifier.testTag(CreationsTags.SHARE))
            SheetRow(CreationIcons.Save, stringResource(R.string.creations_export), stringResource(R.string.creations_export_body), { close(); callbacks.export(creation.id, creation.title) }, Modifier.testTag(CreationsTags.EXPORT))
            SheetRow(CardoIcons.Delete, stringResource(R.string.creations_delete), stringResource(R.string.creations_delete_body), { close(); onDelete() }, Modifier.testTag(CreationsTags.DELETE), destructive = true)
        }
        SheetPage.VERSIONS -> SheetColumn(stringResource(R.string.creations_versions)) {
            Text(stringResource(R.string.creations_versions_note), style = CardoType.Small, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(bottom = Space.S))
            one.versions.sortedByDescending { it.number }.forEach { version ->
                val at = if (version.at == Instant.EPOCH) stringResource(R.string.creations_version_shipped) else formats.dayTime(version.at.atZone(ZoneId.systemDefault()).toLocalDateTime())
                SheetChoice(stringResource(R.string.creations_version_number, version.number), at, version.number == creation.version, { callbacks.use(creation.id, version.number) }, Modifier.testTag(CreationsTags.version(version.number)))
            }
        }
        SheetPage.NAME -> NamePage(creation.title) { name ->
            callbacks.rename(creation.id, name)
            close()
        }
    }
}

@Composable
private fun NamePage(title: String, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(title) }
    val clean = CreationCheck.cleanTitle(name)
    val missing = stringResource(R.string.creations_name_missing)
    SheetColumn(stringResource(R.string.creations_rename)) {
        val label = stringResource(R.string.creations_name)
        CardoField(
            name, { if (it.length <= CreationCheck.MAX_TITLE * 2) name = it }, fieldModifier = Modifier.testTag(CreationsTags.NAME), label = label, problem = if (clean == null) missing else null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { clean?.let(onSave) }),
        )
        Spacer(Modifier.height(Space.XL))
        PillButton(stringResource(R.string.creations_save), { clean?.let(onSave) }, Modifier.testTag(CreationsTags.SAVE), if (clean == null) PillLook.Disabled else PillLook.Filled, disabledReason = missing)
    }
}

/** Before a page from outside is kept: what it is and what to be careful with. Or why it cannot be. */
@Composable
internal fun IncomingSheet(incoming: Creations.Incoming, callbacks: CreationsCallbacks, close: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    @Composable
    fun ColumnScope.line(text: String) = Text(text, style = CardoType.Body, color = colors.onSurface, modifier = Modifier.fillMaxWidth().padding(bottom = Space.M))
    when (incoming) {
        is Creations.Incoming.Ready -> SheetColumn(stringResource(R.string.creations_import_title, incoming.title ?: stringResource(R.string.creations_import_unnamed))) {
            line(stringResource(R.string.creations_import_body))
            line(stringResource(R.string.creations_import_warning))
            Spacer(Modifier.height(Space.S))
            PillButton(stringResource(R.string.creations_import_add), { callbacks.add(incoming.title, incoming.html) }, Modifier.testTag(CreationsTags.ADD))
            Spacer(Modifier.height(Space.M))
            PillButton(stringResource(R.string.action_cancel), close, look = PillLook.Tonal)
        }
        is Creations.Incoming.Refused -> SheetColumn(stringResource(R.string.creations_import_refused)) {
            line(
                stringResource(
                    when (incoming.why) {
                        Creations.Reason.BIG -> R.string.creations_import_big
                        Creations.Reason.UNREADABLE -> R.string.creations_import_unreadable
                        Creations.Reason.NEEDS_MORE -> R.string.creations_import_needs
                        Creations.Reason.FULL -> R.string.creations_import_full
                    },
                ),
            )
            Spacer(Modifier.height(Space.S))
            PillButton(stringResource(R.string.creations_import_understood), close)
        }
    }
}
