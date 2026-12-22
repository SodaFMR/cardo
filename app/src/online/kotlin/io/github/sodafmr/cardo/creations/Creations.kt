package io.github.sodafmr.cardo.creations

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.FileObserver
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.creations.box.CreationActivity
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The library of Cardo: [CreationStore] off the main thread, and what the screens need besides [CreationLibrary]. */
internal class Creations(private val app: CardoApp) : CreationLibrary {
    private val store by lazy { store(app) { app.prefs.value?.lang ?: Lang.EN } }
    private val pins = CreationPins(app)

    override val creations: Flow<List<Creation>> = shelf().map { shelf -> shelf.map { it.creation } }.distinctUntilChanged()

    override val guide: String by lazy {
        app.assets.open("creations/guide.txt").use { it.readBytes().decodeToString() }.replace("ICONS", CreationIcons.names.sorted().joinToString())
    }

    /** One creation as the screens show it. */
    data class Shown(val creation: Creation, val icon: String?, val versions: List<Version>, val before: Int?)

    /** The creations with what the screens add to them, again after every change, whoever made it. */
    fun shelf(): Flow<List<Shown>> = combine(app.prefs.filterNotNull().map { it.lang }.distinctUntilChanged(), changes(folder(app))) { _, _ ->
        store.list().mapNotNull { creation -> store.about(creation.id)?.let { shown(creation, it) } }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private fun shown(creation: Creation, about: About) =
        Shown(creation, about.versions.first { it.number == about.current }.icon, about.versions, store.before(creation.id))

    override suspend fun save(id: String?, title: String, html: String): Saved = io { store.save(id, title, html) }.also { if (it is Saved.Done) pins.update(it.creation, icon(it.creation.id)) }

    override suspend fun html(id: String): String? = io { store.html(id) }

    override suspend fun undo(id: String): Creation? = io { store.undo(id) }?.also { pins.update(it, icon(id)) }

    suspend fun use(id: String, version: Int): Creation? = io { store.use(id, version) }?.also { pins.update(it, icon(id)) }

    suspend fun rename(id: String, title: String): Creation? = io { store.rename(id, title) }?.also { pins.update(it, icon(id)) }

    override suspend fun delete(id: String) {
        io { store.delete(id) }
        pins.disable(id)
    }

    suspend fun missingSamples(): Boolean = io { store.missingSamples() }

    suspend fun restoreSamples() = io { store.restoreSamples() }

    val canPin: Boolean get() = pins.possible

    suspend fun pin(id: String) {
        io { store.creation(id) }?.let { pins.ask(it, icon(id)) }
    }

    private suspend fun icon(id: String): String? = io { store.about(id)?.let { about -> about.versions.first { it.number == about.current }.icon } }

    /** Work that goes on when the screen that asked for it is gone. */
    fun later(block: suspend Creations.() -> Unit) {
        app.scope.launch { block() }
    }

    /** What a file that is to be added turned out to be. */
    sealed interface Incoming {
        data class Ready(val title: String?, val html: String) : Incoming
        data class Refused(val why: Reason) : Incoming
    }

    enum class Reason { BIG, UNREADABLE, NEEDS_MORE, FULL }

    /** Reads the file the user chose. Nothing of it is kept or run yet. */
    suspend fun read(file: Uri): Incoming = io {
        try {
            val most = CreationCheck.MAX_HTML_BYTES + EXTRA_OF_FILE
            val bytes = app.contentResolver.openInputStream(file)?.use { start(it, most + 1) } ?: return@io Incoming.Refused(Reason.UNREADABLE)
            if (bytes.size > most) return@io Incoming.Refused(Reason.BIG)
            val page = CreationFile.read(bytes.decodeToString())
            when {
                page.html.toByteArray().size > CreationCheck.MAX_HTML_BYTES -> Incoming.Refused(Reason.BIG)
                '\u0000' in page.html || Page.read(page.html).tags.isEmpty() -> Incoming.Refused(Reason.UNREADABLE)
                CreationCheck.problems(page.html).isNotEmpty() -> Incoming.Refused(Reason.NEEDS_MORE)
                else -> Incoming.Ready((page.title ?: fileName(file))?.let(CreationCheck::cleanTitle), page.html)
            }
        } catch (_: IOException) {
            Incoming.Refused(Reason.UNREADABLE)
        } catch (_: SecurityException) {
            Incoming.Refused(Reason.UNREADABLE)
        }
    }

    /** The first [size] bytes, or all of them if there are fewer. A file that never ends is not read to its end. */
    private fun start(file: InputStream, size: Int): ByteArray {
        val bytes = ByteArray(size)
        var at = 0
        while (at < size) {
            val read = file.read(bytes, at, size - at)
            if (read < 0) break
            at += read
        }
        return bytes.copyOf(at)
    }

    private fun fileName(file: Uri): String? = app.contentResolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.') else null }

    /** Writes [id] as a file where the user chose. */
    suspend fun export(id: String, file: Uri): Boolean = io {
        val text = file(id)?.second ?: return@io false
        try {
            app.contentResolver.openOutputStream(file, "wt")?.use { it.write(text.toByteArray()) } != null
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /** [id] as a file for another app, which can read this one file and only while it is needed. */
    suspend fun share(id: String): Intent? = io {
        val (title, text) = file(id) ?: return@io null
        val folder = File(app.cacheDir, "creations").apply { deleteRecursively(); mkdirs() }
        val file = File(folder, CreationFile.name(title)).apply { writeText(text) }
        val address = FileProvider.getUriForFile(app, "${app.packageName}.creations", file)
        Intent(Intent.ACTION_SEND).setType(CreationFile.TYPE).putExtra(Intent.EXTRA_STREAM, address).putExtra(Intent.EXTRA_TITLE, title)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, address) }
    }

    private fun file(id: String): Pair<String, String>? {
        val title = store.creation(id)?.title ?: return null
        return title to CreationFile.write(app, title, store.html(id) ?: return null)
    }

    override fun open(context: Context, id: String) = context.startActivity(intent(context, id, own = context !is Activity))

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    companion object {
        private const val SCHEME = "creation"

        /** The stylesheet and the rest that a file made by Cardo carries besides the page. */
        private const val EXTRA_OF_FILE = 64 * 1024

        private fun folder(context: Context) = File(context.filesDir, "creations")

        fun store(context: Context, language: () -> Lang) = CreationStore(folder(context), CardoSamples(context, language), Instant::now)

        /** Opens [id]. With [own] it gets a place of its own among the recent apps, and opening it again goes back to it. */
        fun intent(context: Context, id: String, own: Boolean): Intent = Intent(context, CreationActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.fromParts(SCHEME, id, null))
            .apply { if (own) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT) }

        fun idOf(intent: Intent?): String? = intent?.data?.takeIf { it.scheme == SCHEME }?.schemeSpecificPart

        /** Says something at the start and after each change in [folder], also when the other process made it. */
        fun changes(folder: File): Flow<Unit> = flow {
            val watch = synchronized(watches) { watches.getOrPut(folder) { Watch(folder.apply { mkdirs() }).apply { startWatching() } } }
            emitAll(watch.changed.onSubscription { emit(Unit) })
        }.conflate()

        fun changes(context: Context): Flow<Unit> = changes(folder(context))

        private val watches = HashMap<File, Watch>()
    }

    /**
     * One for each folder, for as long as the process lives. Android keeps a single watch for a folder in a process, so with
     * an observer for each window the last one would take it from the others, and would end it for all when it closes.
     */
    private class Watch(folder: File) : FileObserver(folder, MOVED_TO or DELETE or CLOSE_WRITE) {
        val changed = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

        override fun onEvent(event: Int, path: String?) {
            if (path?.endsWith(".json") == true) changed.tryEmit(Unit)
        }
    }
}
