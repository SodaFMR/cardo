package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Removal with an undo snackbar, for stateless lists that only have "remove this" callbacks.
 *
 * [remove] hides the item at once and shows [message] with an Undo action. If Undo is tapped nothing was ever reported to the
 * caller and the item simply comes back. Otherwise the removal is committed (the caller's callback runs) when the
 * snackbar goes away: after its timeout, when another removal starts, or when the screen leaves composition, so a
 * removal is never lost by navigating away. At most one removal waits at a time.
 */
@Stable
internal class UndoableRemovals<K : Any>(
    private val scope: CoroutineScope,
    val snackbarHost: SnackbarHostState,
    private val undoLabel: String,
) {
    private class Waiting<K>(val key: K, val commit: () -> Unit)

    private var waiting: Waiting<K>? = null

    /** Keys to leave out of the list: waiting for their snackbar, or committed but not yet gone from the caller's data. */
    var hidden: Set<K> by mutableStateOf(emptySet())
        private set

    /** Removes [key] with an Undo snackbar. A key that is already hidden is ignored, so a repeated tap acts once. */
    fun remove(key: K, message: String, commit: () -> Unit) {
        if (key in hidden) return
        commitWaiting()
        val entry = Waiting(key, commit)
        waiting = entry
        hidden = hidden + key
        scope.launch {
            // Another removal may have committed this one before the coroutine started: nothing to show then.
            if (waiting !== entry) return@launch
            val result = snackbarHost.showSnackbar(message, undoLabel, duration = SnackbarDuration.Short)
            if (waiting !== entry) return@launch
            waiting = null
            if (result == SnackbarResult.ActionPerformed) hidden = hidden - key else entry.commit()
        }
    }

    /** Forget hidden keys that are no longer in the caller's data: the removal went through. */
    fun retain(present: Collection<K>) {
        if (hidden.isNotEmpty() && hidden.any { it !in present && it != waiting?.key }) {
            hidden = hidden.filterTo(HashSet()) { it in present || it == waiting?.key }
        }
    }

    /** Commits the removal that is waiting for its snackbar, if any, and dismisses the snackbar. */
    fun commitWaiting() {
        val entry = waiting ?: return
        waiting = null
        entry.commit()
        snackbarHost.currentSnackbarData?.dismiss()
    }
}

@Composable
internal fun rememberUndoableRemovals(undoLabel: String): UndoableRemovals<Long> {
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    val removals = remember(scope, host, undoLabel) { UndoableRemovals<Long>(scope, host, undoLabel) }
    DisposableEffect(removals) { onDispose { removals.commitWaiting() } }
    return removals
}

/** The snackbar of [UndoableRemovals]: inverse colours, rounded like the tiles, the action in the inverse accent. */
@Composable
internal fun UndoSnackbarHost(removals: UndoableRemovals<*>, modifier: Modifier = Modifier) {
    SnackbarHost(removals.snackbarHost, modifier) { data ->
        Snackbar(
            data,
            modifier = Modifier.padding(horizontal = ScreenMargin - 4.dp),
            shape = CardShape,
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            actionColor = MaterialTheme.colorScheme.inversePrimary,
        )
    }
}
