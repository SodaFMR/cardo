// Applied from settings.gradle.kts. Fetches every artifact in artifacts.lock.json into place before
// project evaluation (AGP resolves `files(...)` AAR dependencies at configuration time), verifying
// each against its pinned SHA-256. Verified downloads are cached in ~/.cache/cardo-artifacts/<sha256>.
//
// An entry with "files" is an archive (.zip, .tar, .tar.bz2 or .tar.gz) whose "dest" is a folder. "files" maps each name wanted in
// that folder to its path in the archive and its own SHA-256. Nothing else is unpacked.

import groovy.json.JsonSlurper
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest

fun sha256Of(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

fun download(name: String, url: String, target: File) {
    val connection = java.net.URI(url).toURL().openConnection()
    connection.connectTimeout = 30_000
    connection.readTimeout = 120_000
    try {
        connection.getInputStream().use { Files.copy(it, target.toPath(), REPLACE_EXISTING) }
    } catch (e: java.io.IOException) {
        throw GradleException("Failed to download $name from $url: ${e.message}", e)
    }
}

fun fetchArtifact(name: String, url: String, sha256: String, dest: File, cacheDir: File) {
    if (dest.isFile && sha256Of(dest) == sha256) return

    val cached = File(cacheDir, sha256)
    // Unique per process and call, so concurrent builds never write the same temp file.
    val unique = ".part-${ProcessHandle.current().pid()}-${System.nanoTime()}"
    val temp = File(dest.parentFile, dest.name + unique)
    try {
        dest.parentFile.mkdirs()
        var fromCache = false
        if (cached.isFile) {
            cached.copyTo(temp, overwrite = true)
            if (sha256Of(temp) == sha256) {
                fromCache = true
            } else {
                // A corrupt cache entry must not wedge the build: drop it and download once.
                logger.warn("Cached copy of $name does not match its checksum; deleting it and re-downloading")
                cached.delete()
                temp.delete()
            }
        }
        if (!fromCache) {
            logger.lifecycle("Downloading $name from $url")
            download(name, url, temp)
            val actual = sha256Of(temp)
            if (actual != sha256) {
                throw GradleException("Checksum mismatch for $name: expected $sha256, got $actual")
            }
            // An archive goes straight to the cache. Its temp file already has the name of the copy, and copying it over itself deletes it.
            if (dest != cached) {
                cacheDir.mkdirs()
                val cacheTemp = File(cacheDir, "$sha256$unique")
                try {
                    temp.copyTo(cacheTemp, overwrite = true)
                    Files.move(cacheTemp.toPath(), cached.toPath(), REPLACE_EXISTING)
                } finally {
                    cacheTemp.delete()
                }
            }
        }
        Files.move(temp.toPath(), dest.toPath(), REPLACE_EXISTING)
    } catch (e: java.io.IOException) {
        throw GradleException("Failed to fetch $name: ${e.message}", e)
    } finally {
        temp.delete()
    }
}

/** Unpacks the pinned [files] (name -> path in the archive, SHA-256) of [archive] into [dest], checking each one. */
fun unpackArtifact(name: String, archive: () -> File, files: Map<String, Pair<String, String>>, dest: File) {
    val root = dest.canonicalFile
    val targets = files.mapValues { (file, _) ->
        File(root, file).canonicalFile.also {
            // A path with ".." or a link in the way must not write outside the folder.
            if (!it.toPath().startsWith(root.toPath()) || it == root) throw GradleException("$name: '$file' leaves $dest")
        }
    }
    if (files.all { (file, pin) -> targets.getValue(file).let { it.isFile && sha256Of(it) == pin.second } }) return

    val source = archive()
    root.mkdirs()
    val work = Files.createTempDirectory(root.toPath(), ".part-").toFile()
    try {
        val paths = files.values.map { it.first }
        val zip = source.inputStream().use { it.readNBytes(2) }.contentEquals("PK".toByteArray())
        val command = if (zip) listOf("unzip", "-q", source.path) + paths + listOf("-d", work.path)
        else listOf("tar", "-xf", source.path, "-C", work.path) + paths
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        if (process.waitFor() != 0) throw GradleException("Failed to unpack $name: $output")
        for ((file, pin) in files) {
            val (path, sha256) = pin
            val member = File(work, path).toPath()
            if (!Files.isRegularFile(member, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                throw GradleException("$name: '$path' is not a plain file")
            }
            val actual = sha256Of(member.toFile())
            if (actual != sha256) throw GradleException("Checksum mismatch for $name/$file: expected $sha256, got $actual")
            val target = targets.getValue(file)
            target.parentFile.mkdirs()
            Files.move(member, target.toPath(), REPLACE_EXISTING)
        }
    } catch (e: java.io.IOException) {
        throw GradleException("Failed to unpack $name: ${e.message}", e)
    } finally {
        work.deleteRecursively()
    }
}

val artifactsRoot = settingsDir
val artifactsCache = File(System.getProperty("user.home"), ".cache/cardo-artifacts")
val artifactsLock = JsonSlurper().parse(File(artifactsRoot, "artifacts.lock.json")) as Map<*, *>
for (entry in artifactsLock["artifacts"] as List<*>) {
    val artifact = entry as Map<*, *>
    val name = artifact["name"] as String
    val sha256 = artifact["sha256"] as String
    val dest = File(artifactsRoot, artifact["dest"] as String)
    val fetch = { target: File -> fetchArtifact(name, artifact["url"] as String, sha256, target, artifactsCache) }
    val files = artifact["files"] as Map<*, *>?
    if (files == null) {
        fetch(dest)
    } else {
        // The archive itself stays in the cache; only the pinned files reach the project.
        val pins = files.entries.associate { (file, pin) ->
            val value = pin as Map<*, *>
            file as String to ((value["path"] as String) to (value["sha256"] as String))
        }
        unpackArtifact(name, { File(artifactsCache, sha256).also(fetch) }, pins, dest)
    }
}
