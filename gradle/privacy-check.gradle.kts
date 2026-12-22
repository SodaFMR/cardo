// Cardo's core promise: the voice, contacts, messages and calendar never leave the phone. "Cardo Offline"
// cannot reach the network at all. "Cardo" can, but only through `:net` and only to the hosts in
// gradle/privacy/hosts.txt.
//
// Applied from app/build.gradle.kts, which feeds in the artifacts of each variant through
// `extra["registerPrivacyCheck"]`. A script plugin cannot see the AGP classes, so the variant-API glue lives
// in app/build.gradle.kts and everything else lives here.
//
//  verifyPrivacy<Variant>     runs before packaging: application ID, permissions, manifest components,
//                             manifest-merger report, libraries, classes, native libraries and allowed hosts.
//  verifyApkPrivacy<Variant>  reads the finished release APK: dex, resources and native libraries.
//  provePrivacyCheck          runs the offline rules on the online variant and expects them to fail, so a check
//                             that stopped finding anything does not pass unnoticed.

import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

val privacyLists = rootProject.file("gradle/privacy")

/** What both checks look for, shared as plain task inputs. */
abstract class PrivacyRulesTask : DefaultTask() {
    @get:Input abstract val variantName: Property<String>

    /** True for the APK that must not be able to use the network. */
    @get:Input abstract val offline: Property<Boolean>

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val hostsFile: RegularFileProperty

    @get:Internal val hosts: List<String> get() = hostsFile.get().asFile.readLines().filter { it.isNotBlank() }

    /** Classes that open a connection, load a page, or hand audio or text to another app that may send it. */
    @get:Internal
    val networkTypes = listOf(
        "java/net/HttpURLConnection", "java/net/URLConnection", "java/net/Socket", "java/net/DatagramSocket",
        "java/net/ServerSocket", "java/nio/channels/SocketChannel", "java/nio/channels/DatagramChannel",
        "javax/net/", "android/net/http/", "android/webkit/", "android/app/DownloadManager", "okhttp3/",
    )

    @get:Internal
    val handOffTypes = listOf("android/speech/SpeechRecognizer", "android/speech/tts/TextToSpeech")

    /** What `:net` itself uses. */
    @get:Internal
    val typesOfNet = setOf("java/net/HttpURLConnection", "java/net/URLConnection", "javax/net/ssl/HttpsURLConnection")

    @get:Internal
    val networkCalls = setOf("java/net/URL.openConnection", "java/net/URL.openStream")

    @get:Internal
    val socketSymbols = setOf(
        "socket", "connect", "bind", "send", "sendto", "sendmsg", "recv", "recvfrom", "recvmsg", "getaddrinfo",
        "gethostbyname", "android_getaddrinfofornetwork",
    )

    fun isForbidden(type: String) = (networkTypes + handOffTypes).any { if (it.endsWith("/")) type.startsWith(it) else type == it }

    /** Network functions an ELF library imports. Both ABIs we ship are 64-bit and little-endian. */
    fun importedSockets(bytes: ByteArray): List<String> {
        val elf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(bytes.size > 64 && elf.getInt(0) == 0x464c457f && bytes[4].toInt() == 2) { "not a 64-bit ELF file" }
        val sections = elf.getLong(0x28).toInt()
        val size = elf.getShort(0x3a).toInt()
        val count = elf.getShort(0x3c).toInt()
        val found = mutableListOf<String>()
        var symbolTables = 0
        for (section in 0 until count) {
            val header = sections + section * size
            if (elf.getInt(header + 4) != 11) continue // SHT_DYNSYM
            symbolTables++
            val symbols = elf.getLong(header + 24).toInt()
            val names = elf.getLong(sections + elf.getInt(header + 40) * size + 24).toInt()
            for (symbol in symbols until symbols + elf.getLong(header + 32).toInt() step 24) {
                if (elf.getShort(symbol + 6).toInt() != 0) continue // Defined here, not imported.
                val start = names + elf.getInt(symbol)
                var end = start
                while (bytes[end].toInt() != 0) end++
                String(bytes, start, end - start, Charsets.US_ASCII).takeIf { it in socketSymbols }?.let(found::add)
            }
        }
        require(symbolTables == 1) { "found $symbolTables dynamic symbol tables" }
        return found
    }

    fun nativeProblem(name: String, bytes: ByteArray): String? =
        importedSockets(bytes).ifEmpty { null }?.let { "native: $name imports ${it.joinToString()}" }

    fun fail(problems: List<String>) {
        if (problems.isNotEmpty()) {
            throw GradleException(
                "Privacy check failed for ${variantName.get()}:\n" + problems.joinToString("\n") { "  - $it" },
            )
        }
    }
}

abstract class VerifyPrivacyTask : PrivacyRulesTask() {
    @get:Input abstract val applicationId: Property<String>

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val mergedManifest: RegularFileProperty

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val mergerReport: RegularFileProperty

    /** One permission per line, `${applicationId}` for the ID and ` maxSdk=N` where the manifest limits it. */
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val permissionsFile: RegularFileProperty

    /** The offline list, to assert that the online one adds INTERNET and nothing else. */
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val offlinePermissionsFile: RegularFileProperty

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val networkSecurityConfig: RegularFileProperty

    /** `group:name:version|absolute path`, or `project :name|absolute path`, of every library on the runtime classpath. */
    @get:Input abstract val libraries: ListProperty<String>

    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val libraryFiles: ConfigurableFileCollection

    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val projectJars: ListProperty<RegularFile>

    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val projectDirectories: ListProperty<Directory>

    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val nativeLibraries: DirectoryProperty

    /** Rules that must report something; empty for a normal check. */
    @get:Input abstract val expectedFailures: SetProperty<String>

    @get:Internal
    val forbiddenPermissions = listOf(
        "ACCESS_NETWORK_STATE", "ACCESS_WIFI_STATE", "CHANGE_NETWORK_STATE", "CHANGE_WIFI_STATE",
        "ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION", "ACCESS_BACKGROUND_LOCATION",
    ).map { "android.permission.$it" }

    @get:Internal
    val telemetryPattern = Regex("(?i)(telemetry|analytics|crashlytics|firebase|sentry|bugsnag|appcenter)")

    /** group:artifact whose own request for INTERNET is known, with the reason. */
    @get:Internal
    val permissionAllowlist = mapOf(
        "com.microsoft.onnxruntime:onnxruntime-android" to "asks for INTERNET only for its telemetry client, which we remove",
    )

    /**
     * Class prefixes that may mention network types, by library, each with its reason. They are only about the libraries
     * as they come: the release build drops this code, and `verifyApkPrivacy` allows none of it in the finished APK.
     */
    @get:Internal
    val classAllowlist = mapOf(
        "com.microsoft.onnxruntime:onnxruntime-android" to mapOf(
            // The library asks for four of its methods to be kept, so an empty shell of them stays in the APK.
            "ai/onnxruntime/telemetry/" to "telemetry client; it is never started",
        ),
        "org.jetbrains.kotlin:kotlin-stdlib" to mapOf(
            "kotlin/io/" to "URL.readBytes and URL.readText; nobody calls them",
        ),
        "org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm" to mapOf(
            "kotlinx/coroutines/internal/FastServiceLoader" to "reads service files packed in the app itself",
        ),
        "androidx.core:core" to mapOf(
            "androidx/core/content/FileProvider" to "MimeTypeMap, a table of file types; no page is loaded",
            "androidx/core/net/DatagramSocketWrapper" to "labels a socket somebody else opened; nobody does",
            "androidx/core/text/util/LinkifyCompat" to "WebView.findAddress, which looks for addresses in a text",
        ),
    )

    @get:Internal
    val httpLibraries = listOf(
        "com.squareup.okhttp", "com.squareup.retrofit", "io.ktor", "com.android.volley", "org.chromium.net",
        "org.apache.httpcomponents", "com.google.android.gms", "com.google.firebase", "com.koushikdutta",
        "com.github.kittinunf.fuel", "io.sentry", "com.microsoft.appcenter", "androidx.webkit", "androidx.browser",
    )

    /** Classes and methods a class file refers to, read from its constant pool. */
    fun references(classFile: ByteArray): Pair<Set<String>, Set<String>> {
        val input = DataInputStream(classFile.inputStream())
        require(input.readInt() == 0xCAFEBABE.toInt()) { "not a class file" }
        input.skipBytes(4)
        val size = input.readUnsignedShort()
        val texts = arrayOfNulls<String>(size)
        val classNames = IntArray(size)
        val nameAndTypes = IntArray(size)
        val members = mutableListOf<Pair<Int, Int>>()
        var index = 1
        while (index < size) {
            when (val tag = input.readUnsignedByte()) {
                1 -> texts[index] = input.readUTF()
                3, 4, 17, 18 -> input.skipBytes(4)
                5, 6 -> { input.skipBytes(8); index++ }
                7 -> classNames[index] = input.readUnsignedShort()
                8, 16, 19, 20 -> input.skipBytes(2)
                9, 10, 11 -> members += input.readUnsignedShort() to input.readUnsignedShort()
                12 -> { nameAndTypes[index] = input.readUnsignedShort(); input.skipBytes(2) }
                15 -> input.skipBytes(3)
                else -> error("unknown constant $tag")
            }
            index++
        }
        val types = classNames.filter { it != 0 }.mapNotNull { texts[it]?.removePrefix("[L")?.removeSuffix(";") }.toSet()
        val calls = members.map { (owner, member) -> texts[classNames[owner]] + "." + texts[nameAndTypes[member]] }.toSet()
        return types to calls
    }

    private class Hit(val component: String, val className: String, val what: String)

    private fun scan(component: String, name: String, bytes: ByteArray): List<Hit> {
        val (types, calls) = references(bytes)
        return (types.filter(::isForbidden) + calls.filter { it in networkCalls })
            .map { Hit(component, name.removeSuffix(".class"), it) }
    }

    private fun scanJar(component: String, jar: File): List<Hit> = ZipFile(jar).use { zip ->
        zip.entries().asSequence()
            .filter { it.name.endsWith(".class") && !it.name.startsWith("META-INF/") && it.name != "module-info.class" }
            .flatMap { scan(component, it.name, zip.getInputStream(it).readBytes()) }
            .toList()
    }

    private fun applicationIdProblems(): List<String> {
        val id = applicationId.get()
        return if (id.endsWith(".offline") == offline.get()) emptyList() else listOf("id: application ID is $id")
    }

    private fun permissionProblems(manifest: Element): List<String> {
        val found = manifest.childElements().filter { it.tagName.startsWith("uses-permission") }.map {
            val limit = it.getAttribute("android:maxSdkVersion")
            it.getAttribute("android:name").replace(applicationId.get(), "\${applicationId}") +
                if (limit.isEmpty()) "" else " maxSdk=$limit"
        }.toSortedSet()
        val listed = permissionsFile.get().asFile.readLines().filter { it.isNotBlank() }.toSortedSet()
        val offlineList = offlinePermissionsFile.get().asFile.readLines().filter { it.isNotBlank() }.toSet()
        val problems = mutableListOf<String>()
        (found - listed).forEach { problems += "permission: $it is in the manifest and not in ${permissionsFile.get().asFile.name}" }
        (listed - found).forEach { problems += "permission: $it is in ${permissionsFile.get().asFile.name} and not in the manifest" }
        found.filter { it.substringBefore(' ') in forbiddenPermissions }.forEach { problems += "permission: $it is never allowed" }
        val extra = if (offline.get()) emptySet() else setOf("android.permission.INTERNET")
        if (listed != offlineList + extra) problems += "permission: the lists differ in something other than INTERNET"
        return problems
    }

    private fun componentProblems(manifest: Element): List<String> =
        listOf("provider", "service", "receiver", "activity", "activity-alias", "meta-data").flatMap { tag ->
            val nodes = manifest.getElementsByTagName(tag)
            (0 until nodes.length).map { (nodes.item(it) as Element).getAttribute("android:name") }
                .filter(telemetryPattern::containsMatchIn)
                .map { "component: <$tag> $it looks like telemetry" }
        }

    /**
     * Which libraries asked for a network permission. The merger drops what we mark with `tools:node="remove"`
     * without a word, which would hide a new library that wants the network.
     *
     * Report layout: an unindented element header such as `uses-permission#android.permission.INTERNET`, then
     * unindented `ADDED from [lib] path`, `MERGED from ...` and `REJECTED from ...` lines. Our own manifests
     * have no `[lib]`.
     */
    private fun mergerProblems(): List<String> {
        val problems = mutableListOf<String>()
        var permission: String? = null
        for (line in mergerReport.get().asFile.readLines()) {
            if (line.isEmpty() || line[0].isWhitespace()) continue
            val origin = Regex("^(ADDED|MERGED|REJECTED|INJECTED) from (?:\\[([^]]+)])?").find(line)
            if (origin == null) {
                permission = Regex("^uses-permission[^#]*#(.+)$").find(line)?.groupValues?.get(1)
                    ?.takeIf { it == "android.permission.INTERNET" || it in forbiddenPermissions }
                continue
            }
            val asked = permission ?: continue
            val (action, library) = origin.destructured
            val known = library.split(':').take(2).joinToString(":") in permissionAllowlist
            val ours = library == ":net" && asked == "android.permission.INTERNET" && !offline.get()
            when {
                library.isEmpty() -> if (action != "ADDED" || (asked == "android.permission.INTERNET" && !offline.get())) {
                    problems += "merger: our own manifest touches $asked: $line"
                }
                ours -> Unit
                !known -> problems += "merger: $library asks for $asked"
                action != "REJECTED" && (offline.get() || asked != "android.permission.INTERNET") ->
                    problems += "merger: $asked from $library was not removed"
            }
        }
        return problems
    }

    private fun libraryProblems(): List<String> = libraries.get().map { it.substringBefore('|') }.distinct().mapNotNull { name ->
        when {
            httpLibraries.any(name::startsWith) -> "library: $name is a network library"
            name == "project :net" && offline.get() -> "library: $name is on the classpath"
            else -> null
        }
    }

    private fun classProblems(): List<String> {
        val hits = libraries.get().flatMap {
            val (component, path) = it.split('|', limit = 2)
            if (File(path).isFile) scanJar(component, File(path)) else emptyList()
        } + projectJars.get().flatMap { scanJar("app", it.asFile) } + projectDirectories.get().flatMap { directory ->
            directory.asFile.walkTopDown().filter { it.extension == "class" }
                .flatMap { scan("app", it.relativeTo(directory.asFile).invariantSeparatorsPath, it.readBytes()) }
        }
        val problems = hits.filterNot { hit ->
            val allowed = classAllowlist[hit.component.split(':').take(2).joinToString(":")].orEmpty().keys
            when {
                allowed.any(hit.className::startsWith) -> true
                hit.component == "project :net" && !offline.get() -> hit.what in typesOfNet || hit.what in networkCalls
                else -> false
            }
        }.map { "class: ${it.className} (${it.component}) uses ${it.what}" }.toMutableList()

        val openers = hits.filter { it.what in networkCalls && (it.component == "app" || it.component.startsWith("project ")) }
        val wanted = if (offline.get()) 0 else 1
        if (openers.size != wanted) {
            problems += "class: expected $wanted classes that open a connection, found ${openers.map { it.className }}"
        }
        return problems
    }

    private fun nativeProblems(): List<String> = nativeLibraries.get().asFile.walkTopDown()
        .filter { it.extension == "so" }.mapNotNull { nativeProblem("${it.parentFile.name}/${it.name}", it.readBytes()) }.toList()

    private fun hostProblems(manifest: Element): List<String> {
        val application = manifest.childElements().single { it.tagName == "application" }
        if (application.getAttribute("android:networkSecurityConfig") != "@xml/network_security_config") {
            return listOf("host: the manifest does not use network_security_config")
        }
        val config = parse(networkSecurityConfig.get().asFile)
        val domains = config.getElementsByTagName("domain")
        val listed = (0 until domains.length).map { (domains.item(it) as Element).textContent.trim() }.sorted()
        val expected = if (offline.get()) emptyList() else hosts.sorted()
        val base = config.childElements().single { it.tagName == "base-config" }
        val problems = mutableListOf<String>()
        if (listed != expected) problems += "host: network_security_config allows $listed, expected $expected"
        if (base.getElementsByTagName("certificates").length > 0) problems += "host: base-config trusts a certificate"
        val open = listOf(config).plus(config.childElements()).any { it.getAttribute("cleartextTrafficPermitted") == "true" }
        if (open) problems += "host: network_security_config allows traffic without encryption"
        return problems
    }

    private fun parse(file: File): Element = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement

    private fun Element.childElements(): List<Element> =
        (0 until childNodes.length).map(childNodes::item).filterIsInstance<Element>()

    @TaskAction
    fun verify() {
        val manifest = parse(mergedManifest.get().asFile)
        val problems = applicationIdProblems() + permissionProblems(manifest) + componentProblems(manifest) +
            mergerProblems() + libraryProblems() + classProblems() + nativeProblems() + hostProblems(manifest)
        val expected = expectedFailures.get()
        if (expected.isEmpty()) return fail(problems)
        val silent = expected - problems.map { it.substringBefore(':') }.toSet()
        if (silent.isNotEmpty()) {
            throw GradleException("The offline rules found nothing wrong with ${variantName.get()} in: ${silent.joinToString()}")
        }
    }
}

abstract class VerifyApkPrivacyTask : PrivacyRulesTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val apkDirectory: DirectoryProperty

    private fun forbiddenInDex(dex: ByteArray): List<String> {
        val file = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        fun string(index: Int): String {
            var at = file.getInt(file.getInt(0x3c) + index * 4)
            while (dex[at++] < 0) Unit // Length in LEB128, not needed.
            var end = at
            while (dex[end].toInt() != 0) end++
            return String(dex, at, end - at, Charsets.UTF_8)
        }
        val types = List(file.getInt(0x40)) { string(file.getInt(file.getInt(0x44) + it * 4)) }
        val names = types.map { it.trimStart('[').removePrefix("L").removeSuffix(";") }
        val calls = List(file.getInt(0x58)) {
            val method = file.getInt(0x5c) + it * 8
            names[file.getShort(method).toInt() and 0xffff] + "." + string(file.getInt(method + 4))
        }
        return (names.filter(::isForbidden) + calls.filter { it in networkCalls }).distinct()
    }

    private fun ByteArray.holds(text: ByteArray): Boolean =
        (0..size - text.size).any { start -> this[start] == text[0] && text.indices.all { this[start + it] == text[it] } }

    @TaskAction
    fun verify() {
        val problems = mutableListOf<String>()
        val apks = apkDirectory.get().asFile.listFiles { file -> file.extension == "apk" }.orEmpty()
        if (apks.isEmpty()) problems += "no APK in ${apkDirectory.get().asFile}"
        for (apk in apks) ZipFile(apk).use { zip ->
            val foundHosts = mutableSetOf<String>()
            for (entry in zip.entries().asSequence().filterNot { it.isDirectory }) {
                val dex = entry.name.endsWith(".dex")
                val library = entry.name.endsWith(".so")
                if (!dex && !library && !entry.name.startsWith("res/") && entry.name != "resources.arsc") continue
                val bytes = zip.getInputStream(entry).readBytes()
                if (dex) {
                    forbiddenInDex(bytes).filterNot { !offline.get() && (it in typesOfNet || it == "java/net/URL.openConnection") }
                        .forEach { problems += "dex: ${apk.name} uses $it" }
                }
                if (library) nativeProblem(entry.name, bytes)?.let(problems::add)
                if (!library) foundHosts += hosts.filter { bytes.holds(it.toByteArray()) || bytes.holds(it.toByteArray(Charsets.UTF_16LE)) }
            }
            if (offline.get()) foundHosts.forEach { problems += "host: ${apk.name} holds the name $it" }
            if (!offline.get() && foundHosts != hosts.toSet()) problems += "host: ${apk.name} holds only $foundHosts"
        }
        fail(problems)
    }
}

/**
 * Registers the checks of one variant from the values app/build.gradle.kts collects, and returns the tasks that
 * still need the variant's own classes.
 */
val registerPrivacyCheck: (Map<String, Any>) -> List<TaskProvider<out Task>> = { variant ->
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> value(key: String) = variant.getValue(key) as T
    val name = value<String>("name")
    val flavor = value<String>("flavor")
    val cap = name.replaceFirstChar { it.titlecase(Locale.ROOT) }

    fun PrivacyRulesTask.rules(asOffline: Boolean) {
        group = "verification"
        variantName.set(name)
        offline.set(asOffline)
        hostsFile.set(privacyLists.resolve("hosts.txt"))
    }
    fun register(taskName: String, asOffline: Boolean, expected: Set<String>) =
        tasks.register(taskName, VerifyPrivacyTask::class.java) {
            rules(asOffline)
            applicationId.set(value<Provider<String>>("applicationId"))
            mergedManifest.set(value<Provider<RegularFile>>("mergedManifest"))
            // Written by the same manifest-merge task that produces the merged manifest.
            mergerReport.set(layout.buildDirectory.file("outputs/logs/manifest-merger-${value<String>("baseName")}-report.txt"))
            permissionsFile.set(privacyLists.resolve(if (asOffline) "offline.txt" else "online.txt"))
            offlinePermissionsFile.set(privacyLists.resolve("offline.txt"))
            networkSecurityConfig.set(layout.projectDirectory.file("src/$flavor/res/xml/network_security_config.xml"))
            libraries.set(value<Provider<List<String>>>("libraries"))
            libraryFiles.from(value<FileCollection>("libraryFiles"))
            nativeLibraries.set(value<Provider<Directory>>("nativeLibraries"))
            expectedFailures.set(expected)
        }

    val offlineApk = flavor == "offline"
    val verify = register("verifyPrivacy$cap", offlineApk, emptySet())
    verify.configure { description = "Fails if $name could send anything it must not send" }
    tasks.named("check") { dependsOn(verify) }
    // No APK/AAB is produced (nor assembled/installed) unless the check passes.
    tasks.matching { it.name == "package$cap" || it.name == "assemble$cap" || it.name == "bundle$cap" }
        .configureEach { dependsOn(verify) }

    if (value("release")) {
        val verifyApk = tasks.register("verifyApkPrivacy$cap", VerifyApkPrivacyTask::class.java) {
            rules(offlineApk)
            description = "Reads the finished $name APK and fails if it holds network code it must not hold"
            apkDirectory.set(value<Provider<Directory>>("apk"))
        }
        tasks.matching { it.name == "assemble$cap" }.configureEach { dependsOn(verifyApk) }
        tasks.named("check") { dependsOn(verifyApk) }
    }

    if (name == "onlineDebug") {
        val proof = register("provePrivacyCheck", true, setOf("id", "permission", "merger", "library", "class", "host"))
        proof.configure { description = "Runs the offline rules on $name and fails if they find nothing" }
        tasks.named("check") { dependsOn(proof) }
        listOf(verify, proof)
    } else {
        listOf(verify)
    }
}
extra["registerPrivacyCheck"] = registerPrivacyCheck
val projectJarsOf: (Task) -> ListProperty<RegularFile> = { (it as VerifyPrivacyTask).projectJars }
val projectDirectoriesOf: (Task) -> ListProperty<Directory> = { (it as VerifyPrivacyTask).projectDirectories }
extra["projectJarsOf"] = projectJarsOf
extra["projectDirectoriesOf"] = projectDirectoriesOf
