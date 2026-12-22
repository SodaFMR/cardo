package io.github.sodafmr.cardo.creations

import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.RandomAccessFile
import java.security.SecureRandom
import java.time.Instant
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** One text of a creation. [from] is the version it was made from, which is where undo goes back to, and [icon] the sign it asks for. */
internal data class Version(val number: Int, val at: Instant, val from: Int?, val icon: String?)

/** What is known about a creation besides its text. [title] is null for a sample that has not been renamed. */
internal data class About(val title: String?, val versions: List<Version>, val current: Int, val removed: Boolean = false)

/** A creation that comes with Cardo. Its first version is in the app and not in the store. */
internal interface Samples {
    val ids: List<String>
    fun title(id: String): String
    fun icon(id: String): String
    fun html(id: String): String
}

/**
 * The creations on disk, in private storage that no backup takes:
 *
 *     <id>.json          what is known about it, written last, so a change is there whole or not at all
 *     <id>/<n>.html      its versions
 *     <id>/data.json     what it saved itself
 *
 * Cardo and the box are two processes that use it at once. Files are replaced in one step, so a reader needs no lock, and
 * whoever changes something holds the lock of the folder.
 */
internal class CreationStore(private val root: File, private val samples: Samples, private val now: () -> Instant = Instant::now) {
    init {
        root.mkdirs()
    }

    fun list(): List<Creation> {
        val own = root.listFiles { file -> file.extension == "json" }.orEmpty().map { it.nameWithoutExtension }.filter { it !in samples.ids }
        return (own + samples.ids).mapNotNull(::creation).sortedWith(compareBy(Creation::sample).thenByDescending(Creation::changedAt))
    }

    fun creation(id: String): Creation? = about(id)?.let { about ->
        val version = about.versions.first { it.number == about.current }
        Creation(id, about.title ?: samples.title(id), about.current, version.at, sample = id in samples.ids && about.current == FIRST)
    }

    /** Null when there is no such creation, also when its sample was removed. */
    fun about(id: String): About? = stored(id)?.takeUnless { it.removed }

    fun html(id: String, version: Int? = null): String? {
        val about = about(id) ?: return null
        val number = version ?: about.current
        if (about.versions.none { it.number == number }) return null
        return read(page(id, number)) ?: if (number == FIRST && id in samples.ids) samples.html(id) else null
    }

    fun save(id: String?, title: String, html: String): Saved = change {
        val problems = CreationCheck.problems(html).toMutableList()
        val name = CreationCheck.cleanTitle(title)
        if (name == null) problems += "Give the creation a name."
        val before = id?.let(::about)
        if (id != null && before == null) problems += "That creation is no longer there. Save it as a new one."
        if (id == null && list().count { !it.sample } >= MAX_CREATIONS) problems += "There are already $MAX_CREATIONS creations. Delete one before making another."
        if (problems.isEmpty() && size() + html.toByteArray().size > MAX_TOTAL_BYTES) problems += "The creations take up all the room they can have. Delete one before making another."
        if (problems.isNotEmpty()) return@change Saved.Refused(problems)

        val key = id ?: newId()
        val number = (before?.versions?.maxOf { it.number } ?: 0) + 1
        val versions = before?.versions.orEmpty() + Version(number, now(), before?.current, Page.read(html).icon?.takeIf(CreationIcons.names::contains))
        val kept = versions.takeLast(MAX_VERSIONS)
        try {
            write(page(key, number), html)
            // A sample keeps following the language of Cardo until somebody gives it another name.
            write(key, About(name.takeUnless { key in samples.ids && it == samples.title(key) && before?.title == null }, kept, number))
        } catch (_: IOException) {
            page(key, number).delete()
            return@change Saved.Refused(listOf("The phone has no room left to keep it. Nothing is wrong with the page."))
        }
        (versions - kept.toSet()).forEach { page(key, it.number).delete() }
        Saved.Done(creation(key)!!)
    }

    /** Back to the version the current one was made from. The one left behind is still kept. */
    fun undo(id: String): Creation? = before(id)?.let { use(id, it) }

    /** Where [undo] would go. */
    fun before(id: String): Int? {
        val about = about(id) ?: return null
        val from = about.versions.first { it.number == about.current }.from
        return from?.takeIf { number -> about.versions.any { it.number == number } }
    }

    /** Makes [version] the current one. */
    fun use(id: String, version: Int): Creation? = change {
        val about = about(id) ?: return@change null
        if (about.versions.none { it.number == version }) return@change null
        write(id, about.copy(current = version))
        creation(id)
    }

    fun rename(id: String, title: String): Creation? = change {
        val about = about(id) ?: return@change null
        val name = CreationCheck.cleanTitle(title) ?: return@change null
        write(id, about.copy(title = name))
        creation(id)
    }

    /** Takes it away with everything it saved. For a sample a note stays that it is not wanted. */
    fun delete(id: String) = change {
        val about = about(id) ?: return@change
        if (id in samples.ids) write(id, about.copy(title = null, versions = listOf(shipped(id)), current = FIRST, removed = true)) else file(id).delete()
        folder(id).deleteRecursively()
    }

    /** Brings back the samples that were deleted, as they came. */
    fun restoreSamples() = change { samples.ids.filter { stored(it)?.removed == true }.forEach { file(it).delete() } }

    fun missingSamples(): Boolean = samples.ids.any { stored(it)?.removed == true }

    /** What the creation saved, as it wrote it. */
    fun data(id: String): String? = about(id)?.let { read(File(folder(id), DATA)) }

    /** Keeps [text] in place of what the creation had saved. False when it is too much or the creation is gone. */
    fun keepData(id: String, text: String): Boolean = change {
        if (text.toByteArray().size > MAX_DATA_BYTES || about(id) == null) return@change false
        try {
            write(File(folder(id), DATA), text)
            true
        } catch (_: IOException) {
            false
        }
    }

    private fun stored(id: String): About? {
        if (!Id.matches(id)) return null
        val sample = id in samples.ids
        val text = read(file(id)) ?: return if (sample) About(null, listOf(shipped(id)), FIRST) else null
        return try {
            val json = JSONObject(text)
            val versions = json.getJSONArray("versions").let { list ->
                (0 until list.length()).map(list::getJSONObject).map {
                    Version(it.getInt("number"), Instant.ofEpochMilli(it.getLong("at")), it.optInt("from").takeIf { from -> from > 0 }, it.optString("icon").ifEmpty { null })
                }
            }
            About(json.optString("title").ifEmpty { null }, versions, json.getInt("current"), json.optBoolean("removed"))
                .takeIf { about -> versions.any { it.number == about.current } && (about.title != null || sample) }
        } catch (_: JSONException) {
            null
        }
    }

    private fun write(id: String, about: About) {
        val versions = JSONArray(about.versions.map { JSONObject().put("number", it.number).put("at", it.at.toEpochMilli()).put("from", it.from ?: 0).put("icon", it.icon.orEmpty()) })
        val json = JSONObject().put("versions", versions).put("current", about.current).put("removed", about.removed)
        about.title?.let { json.put("title", it) }
        write(file(id), json.toString())
    }

    private fun shipped(id: String) = Version(FIRST, Instant.EPOCH, null, samples.icon(id))

    private fun file(id: String) = File(root, "$id.json")

    private fun folder(id: String) = File(root, id)

    private fun page(id: String, version: Int) = File(folder(id), "$version.html")

    private fun size(): Long = root.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    /** Letters and digits only: it is the name of a folder and part of the address of the page. */
    private fun newId(): String = generateSequence { buildString { repeat(ID_LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } } }.first { !file(it).exists() }

    private fun read(file: File): String? = try {
        AtomicFile(file).readFully().decodeToString()
    } catch (_: FileNotFoundException) {
        null
    } catch (_: IOException) {
        null
    }

    private fun write(file: File, text: String) {
        file.parentFile?.mkdirs()
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(text.toByteArray())
            atomic.finishWrite(stream)
        } catch (e: IOException) {
            atomic.failWrite(stream)
            throw e
        }
    }

    /** One change at a time, in this process and in the other one. */
    private fun <T> change(block: () -> T): T = synchronized(Lock) {
        RandomAccessFile(File(root, LOCK), "rw").use { file -> file.channel.lock().use { block() } }
    }

    companion object {
        const val MAX_CREATIONS = 60
        const val MAX_VERSIONS = 20
        const val MAX_DATA_BYTES = 256 * 1024
        const val MAX_TOTAL_BYTES = 64L * 1024 * 1024
        private const val FIRST = 1
        private const val ID_LENGTH = 20
        private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz234567"
        private const val DATA = "data.json"
        private const val LOCK = "lock"
        private val Id = Regex("[a-z0-9]{1,40}")
        private val Lock = Any()
        private val random = SecureRandom()
    }
}
