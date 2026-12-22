package io.github.sodafmr.cardo.creations.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.creations.CreationFile
import io.github.sodafmr.cardo.creations.Creations
import io.github.sodafmr.cardo.creations.Saved
import kotlinx.coroutines.launch

/** [CreationsScreen] on the library of the app, with the system's own screens to choose files and to share. */
@Composable
internal fun CreationsPlace(library: Creations, onBack: () -> Unit) {
    // The window, not the context with the language of Cardo: activities start from it.
    val window = LocalContext.current
    val scope = rememberCoroutineScope()
    val shelf by remember { library.shelf() }.collectAsState(null)
    val missing by produceState(false, shelf) { value = library.missingSamples() }
    val unnamed = stringResource(R.string.creations_import_unnamed)

    var chosen by rememberSaveable { mutableStateOf<Uri?>(null) }
    val read by produceState<Creations.Incoming?>(null, chosen) { value = chosen?.let { library.read(it) } }
    var full by remember { mutableStateOf(false) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { chosen = it }

    var leaving by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val write = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(CreationFile.TYPE)) { file ->
        val id = leaving
        if (file != null && id != null) scope.launch { failed = !library.export(id, file) }
        leaving = null
    }

    fun start(action: () -> Unit) = try {
        action()
    } catch (_: ActivityNotFoundException) {
        // A phone without the system's file screen has nowhere to ask.
    }

    val callbacks = object : CreationsCallbacks {
        override fun open(id: String) = library.open(window, id)

        override fun use(id: String, version: Int) = library.later { use(id, version) }

        override fun rename(id: String, title: String) = library.later { rename(id, title) }

        override fun pin(id: String) = library.later { pin(id) }

        override fun share(id: String) {
            scope.launch { library.share(id)?.let { file -> start { window.startActivity(Intent.createChooser(file, null)) } } }
        }

        override fun export(id: String, title: String) {
            leaving = id
            start { write.launch(CreationFile.name(title)) }
        }

        override fun delete(id: String) = library.later { delete(id) }

        override fun chooseFile() = start { open.launch(arrayOf(CreationFile.TYPE)) }

        override fun add(title: String?, html: String) {
            scope.launch {
                if (library.save(null, title ?: unnamed, html) is Saved.Refused) full = true else chosen = null
            }
        }

        override fun forgetFile() {
            chosen = null
            full = false
        }

        override fun restoreSamples() = library.later { restoreSamples() }

        override fun failureSeen() {
            failed = false
        }
    }
    val incoming = if (full) Creations.Incoming.Refused(Creations.Reason.FULL) else read.takeIf { chosen != null }
    CreationsScreen(shelf, missing, library.canPin, incoming, failed, callbacks, onBack)
}
