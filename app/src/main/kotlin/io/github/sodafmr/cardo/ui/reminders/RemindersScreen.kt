package io.github.sodafmr.cardo.ui.reminders

import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.ReminderItem
import io.github.sodafmr.cardo.ui.components.CardoScreen
import io.github.sodafmr.cardo.ui.components.EmptyState
import io.github.sodafmr.cardo.ui.components.ScreenMargin
import io.github.sodafmr.cardo.ui.components.SectionHeader
import io.github.sodafmr.cardo.ui.components.UndoSnackbarHost
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.components.rememberUndoableRemovals
import io.github.sodafmr.cardo.ui.components.tileShape
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelFormats
import io.github.sodafmr.cardo.ui.panel.cards.rememberPanelFormats
import io.github.sodafmr.cardo.ui.panel.cards.repeatSummary
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.temporal.ChronoUnit
import io.github.sodafmr.cardo.ui.theme.Space
import io.github.sodafmr.cardo.ui.components.TileGap

internal object RemindersTags {
    const val LIST = "reminders_list"
    const val EMPTY = "reminders_empty"
    fun row(id: Long) = "reminder_$id"
    fun check(id: Long) = "reminder_check_$id"
}

private enum class Day(val label: Int) {
    Today(R.string.day_today),
    Tomorrow(R.string.day_tomorrow),
    Later(R.string.reminders_later),
    NoDate(R.string.reminders_no_date),
}

/**
 * The reminders still to come, grouped Today, Tomorrow and Later (reminders from earlier days that are still open
 * sit under Today). Swipe a row to the right to mark it done, to the left to delete it; the round button on the left
 * marks it done too, and TalkBack gets "Mark done" and "Delete" as actions. Either way the row folds away and a
 * snackbar offers Undo; [onComplete] or [onDelete] runs when the snackbar goes (after its timeout, with the next
 * removal, or when the screen is left) and never if Undo was tapped. A repeating reminder shows how often it repeats.
 * An empty list suggests asking Cardo.
 *
 * Stateless: [items] is the truth; once the callback has run the caller drops the item.
 *
 * @param clock decides what "today" is (tests and screenshots pin it).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersScreen(
    items: List<ReminderItem>,
    onComplete: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.systemDefaultZone(),
) {
    val removals = rememberUndoableRemovals(stringResource(R.string.action_undo))
    LaunchedEffect(items) { removals.retain(items.map { it.id }) }
    val formats = rememberPanelFormats(clock, ticking = true)
    val doneMessage = stringResource(R.string.reminders_done_message)
    val deletedMessage = stringResource(R.string.reminders_deleted_message)
    val currentComplete = rememberUpdatedState(onComplete)
    val currentDelete = rememberUpdatedState(onDelete)

    val groups = items
        .filter { it.id !in removals.hidden }
        .sortedWith(compareBy(nullsLast()) { it.at })
        .groupBy {
            val days = it.at?.let { at -> ChronoUnit.DAYS.between(formats.today, at.toLocalDate()) }
            when {
                days == null -> Day.NoDate
                days <= 0 -> Day.Today
                days == 1L -> Day.Tomorrow
                else -> Day.Later
            }
        }

    CardoScreen(
        stringResource(R.string.reminders_title),
        onBack,
        modifier,
        snackbarHost = { UndoSnackbarHost(removals) },
    ) {
        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = ScreenMargin).testTag(RemindersTags.EMPTY), contentAlignment = Alignment.Center) {
                EmptyState(
                    stringResource(R.string.reminders_empty_title),
                    stringResource(R.string.reminders_empty_body),
                    stringResource(R.string.reminders_empty_example),
                    Modifier.padding(bottom = 48.dp),
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().testTag(RemindersTags.LIST),
                contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, bottom = Space.Page),
                verticalArrangement = Arrangement.spacedBy(TileGap),
            ) {
                Day.entries.forEach { day ->
                    val rows = groups[day].orEmpty()
                    if (rows.isNotEmpty()) {
                        group(day, rows, formats, onDone = { id ->
                            removals.remove(id, doneMessage) { currentComplete.value(id) }
                        }, onDelete = { id ->
                            removals.remove(id, deletedMessage) { currentDelete.value(id) }
                        })
                    }
                }
            }
        }
    }
}

private fun LazyListScope.group(
    day: Day,
    rows: List<ReminderItem>,
    formats: PanelFormats,
    onDone: (Long) -> Unit,
    onDelete: (Long) -> Unit,
) {
    item(key = "header_${day.name}") { SectionHeader(stringResource(day.label)) }
    itemsIndexed(rows, key = { _, item -> item.id }) { index, item ->
        ReminderRow(item, day, formats, tileShape(index, rows.size), onDone, onDelete)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LazyItemScope.ReminderRow(
    item: ReminderItem,
    day: Day,
    formats: PanelFormats,
    shape: Shape,
    onDone: (Long) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val state = rememberSwipeToDismissBoxState()
    LaunchedEffect(state) {
        // A row that comes back after Undo may still remember being swiped away: it returns at rest.
        if (state.currentValue != SwipeToDismissBoxValue.Settled) state.snapTo(SwipeToDismissBoxValue.Settled)
        // Swiped (or its button pressed) all the way: report it once.
        snapshotFlow { state.currentValue }.collect { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> onDone(item.id)
                SwipeToDismissBoxValue.EndToStart -> onDelete(item.id)
                SwipeToDismissBoxValue.Settled -> Unit
            }
        }
    }
    val markDone = stringResource(R.string.reminders_mark_done)
    val delete = stringResource(R.string.reminders_delete)
    val animation = if (reduced) {
        Modifier.animateItem(fadeInSpec = tween(300), placementSpec = null, fadeOutSpec = tween(300))
    } else {
        Modifier.animateItem()
    }
    SwipeToDismissBox(
        state = state,
        modifier = animation.testTag(RemindersTags.row(item.id)),
        backgroundContent = { SwipeBackground(state.dismissDirection, shape) },
    ) {
        val colors = MaterialTheme.colorScheme
        Row(
            Modifier
                .fillMaxWidth()
                .cardoTile(shape)
                .semantics(mergeDescendants = true) {
                    customActions = listOf(
                        CustomAccessibilityAction(delete) { scope.launch { state.dismiss(SwipeToDismissBoxValue.EndToStart) }; true },
                    )
                }
                .heightIn(min = 72.dp)
                .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The round button is the quick way to mark done; its 48 dp target holds a 26 dp ring.
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClickLabel = markDone, role = Role.Button) { scope.launch { state.dismiss(SwipeToDismissBoxValue.StartToEnd) } }
                    .testTag(RemindersTags.check(item.id)),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(26.dp).border(2.dp, colors.outline, CircleShape))
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.task,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    maxLines = if (LocalDensity.current.fontScale >= 1.5f) 8 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    item.at?.let { at ->
                        val showDay = day == Day.Later || at.toLocalDate().isBefore(formats.today)
                        Detail(CardoIcons.Schedule, if (showDay) formats.dayTime(at) else formats.time(at.toLocalTime()))
                    }
                    item.list?.let { Detail(CardoIcons.Label, it) }
                    if (item.repeat.days.isNotEmpty()) Detail(CardoIcons.Repeat, repeatSummary(item.repeat, formats.locale))
                }
            }
        }
    }
}

@Composable
private fun Detail(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // The glyph grows with the text so it stays the height of the words next to it.
        val size = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.fontSize.toDp() * 1.15f }
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(size))
        Spacer(Modifier.width(Space.S))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What shows behind a swiped row: sage with a check (done) or the error tone with a bin (delete); nothing at rest. */
@Composable
private fun SwipeBackground(direction: SwipeToDismissBoxValue, shape: Shape) {
    if (direction == SwipeToDismissBoxValue.Settled) return
    val colors = MaterialTheme.colorScheme
    val done = direction == SwipeToDismissBoxValue.StartToEnd
    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(if (done) colors.tertiaryContainer else colors.errorContainer)
            .padding(horizontal = 24.dp),
        contentAlignment = if (done) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        val tint = if (done) colors.onTertiaryContainer else colors.onErrorContainer
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (done) CardoIcons.Check else CardoIcons.Delete, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (done) R.string.reminders_mark_done else R.string.reminders_delete), style = MaterialTheme.typography.labelLarge, color = tint)
        }
    }
}
