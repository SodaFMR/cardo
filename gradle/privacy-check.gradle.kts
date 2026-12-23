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
//  provePrivacyRules          the same for each way around the rules in gradle/privacy/fixtures.
//  verifyNoKeys               reads the sources, and `verifyApkPrivacy` the finished APK, for anything with the shape of a
//                             key, a token or a client secret. Whoever uses an AI brings their own account.
//  proveKeyShapes             runs those shapes on the made-up examples in gradle/privacy/key-shapes.txt.
//
// "Cardo" can show a page in one place: the box of the creations, package creations.box, which answers every request of
// the page itself. Only that package may use the classes of the web engine, and only those in `typesOfBox`.
//
// It reads names: of classes, methods, native functions and the ones written in strings. Code that puts a name together
// while it runs is out of reach of any such check. Against that, every library is pinned to a hash
// (gradle/verification-metadata.xml), and "Cardo Offline" does not have the permission, whatever its code tries.

import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

val privacyLists = rootProject.file("gradle/privacy")

/** The shape of the keys, tokens and secrets of the services Cardo can use, and of the most common ones besides. */
object KeyShapes {
    /** All keys of a kind begin with one of [starts], which is quick to look for in a large file. The [shape] decides. */
    private class Kind(val name: String, val starts: List<String>, shape: String) {
        val shape = Regex("(?<![A-Za-z0-9])(?:$shape)")
    }

    private val kinds = listOf(
        Kind("OpenAI key", listOf("sk-"), "sk-(?:proj|svcacct|admin)-[A-Za-z0-9_-]{20,}|sk-[A-Za-z0-9]{32,}"),
        Kind("Claude key", listOf("sk-ant-"), "sk-ant-[A-Za-z0-9]+-[A-Za-z0-9_-]{20,}"),
        Kind("OpenRouter key", listOf("sk-or-"), "sk-or-(?:v\\d+-)?[A-Za-z0-9]{32,}"),
        Kind("Google key", listOf("aiza"), "AIza[A-Za-z0-9_-]{35}"),
        Kind("Google client secret", listOf("gocspx-"), "GOCSPX-[A-Za-z0-9_-]{20,}"),
        Kind("GitHub token", listOf("ghp_", "gho_", "ghu_", "ghs_", "ghr_", "github_pat_"), "gh[pousr]_[A-Za-z0-9]{36,}|github_pat_[A-Za-z0-9_]{30,}"),
        Kind("AWS key", listOf("akia", "asia"), "(?:AKIA|ASIA)[A-Z0-9]{16}"),
        Kind("Slack token", listOf("xox"), "xox[abeoprs]-[A-Za-z0-9-]{20,}"),
        Kind("signed token", listOf("eyj"), "eyJ[A-Za-z0-9_-]{10,}\\.eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{16,}"),
        Kind("private key", listOf("-----begin "), "-----BEGIN (?:[A-Z]+ )*PRIVATE KEY-----"),
        Kind("client secret", listOf("client"), "(?i:client[_-]?secret)[\"']?\\s*[:=,]\\s*[\"'][^\"'\\s$\\{<]{12,}[\"']"),
        Kind("token in a header", listOf("bearer "), "Bearer [A-Za-z0-9_.-]{32,}"),
    )

    /** For each byte, the kinds that can begin with it. */
    private val byFirst = Array(256) { byte -> kinds.filter { kind -> kind.starts.any { it[0].code == small(byte.toByte()) } }.takeIf { it.isNotEmpty() } }

    /** More letters than any of these keys has. */
    private const val LONGEST = 4096

    /** The kinds of key in [text]. Never the text itself, because the output of a build is public. */
    fun find(text: String): List<String> = kinds.filter { it.shape.containsMatchIn(text) }.map { it.name }

    /** The same in a binary file, with one or two bytes for each letter. The models of the voice have hundreds of millions, so only what begins like a key is read closely. */
    fun find(bytes: ByteArray): List<String> {
        val found = linkedSetOf<String>()
        for (at in bytes.indices) {
            val possible = byFirst[bytes[at].toInt() and 0xff] ?: continue
            for (step in 1..2) for (kind in possible) {
                if (kind.starts.any { begins(bytes, at, step, it) } && kind.shape.containsMatchIn(letters(bytes, at, step))) found += kind.name
            }
        }
        return found.toList()
    }

    private fun begins(bytes: ByteArray, at: Int, step: Int, start: String): Boolean =
        at + (start.length - 1) * step < bytes.size && start.indices.all { small(bytes[at + it * step]) == start[it].code }

    /** From the letter before [at], which says whether a word begins there. */
    private fun letters(bytes: ByteArray, at: Int, step: Int): String = buildString {
        var next = if (at >= step) at - step else at
        while (next < bytes.size && length < LONGEST) {
            append((bytes[next].toInt() and 0xff).toChar())
            next += step
        }
    }

    private fun small(byte: Byte): Int = if (byte in 'A'.code..'Z'.code) byte + 32 else byte.toInt()
}

/** Reads every text file of the repository. */
abstract class VerifyNoKeysTask : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection

    @get:Internal abstract val root: DirectoryProperty

    @get:OutputFile abstract val done: RegularFileProperty

    @TaskAction
    fun verify() {
        val problems = sources.files.sorted().flatMap { file ->
            KeyShapes.find(file.readText(Charsets.ISO_8859_1)).map { "  - ${file.relativeTo(root.get().asFile).invariantSeparatorsPath} holds the shape of: $it" }
        }
        if (problems.isNotEmpty()) throw GradleException("No key, token or client secret may be in the repository:\n" + problems.joinToString("\n"))
        done.get().asFile.writeText("${sources.files.size} files\n")
    }
}

/** The examples have no real shape until they are read: `{24}` stands for that many letters and digits. */
abstract class ProveKeyShapesTask : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val examples: RegularFileProperty

    @TaskAction
    fun verify() {
        val (found, passed) = examples.get().asFile.readLines().filter { it.isNotBlank() && !it.startsWith("#") }
            .partition { it.startsWith("key ") }.let { (keys, others) -> keys.map { it.removePrefix("key ") } to others.map { it.removePrefix("not ") } }
        require(found.size >= 12 && passed.size >= 5) { "only ${found.size} examples of keys and ${passed.size} of other texts" }
        fun real(example: String) = Regex("\\{(\\d+)}").replace(example) { size -> LETTERS.repeat(9).take(size.groupValues[1].toInt()) }
        val problems = found.map(::real).flatMap { text ->
            listOfNotNull(
                "a key passed: ${text.take(12)}…".takeIf { KeyShapes.find("val x = \"$text\"").isEmpty() },
                "a key in an APK passed: ${text.take(12)}…".takeIf { KeyShapes.find("\u0001$text\u0000".toByteArray(Charsets.UTF_16LE)).isEmpty() },
                "a key in a file of an APK passed: ${text.take(12)}…".takeIf { KeyShapes.find("\u0001$text\u0000".toByteArray(Charsets.ISO_8859_1)).isEmpty() },
                "a key at the very end passed: ${text.take(12)}…".takeIf { KeyShapes.find(text.toByteArray(Charsets.ISO_8859_1)).isEmpty() },
            )
        } + passed.map(::real).filter { (KeyShapes.find(it) + KeyShapes.find(it.toByteArray(Charsets.ISO_8859_1))).isNotEmpty() }.map { "not a key: $it" }
        if (problems.isNotEmpty()) throw GradleException(problems.joinToString("\n"))
    }

    private companion object {
        const val LETTERS = "A1B2C3D4E5F6G7H8"
    }
}

val verifyNoKeys = tasks.register("verifyNoKeys", VerifyNoKeysTask::class.java) {
    group = "verification"
    description = "Fails if the repository holds anything with the shape of a key"
    root.set(rootProject.layout.projectDirectory)
    sources.from(
        rootProject.fileTree(rootProject.projectDir) {
            exclude("**/build/**", "**/.git/**", "**/.git", "**/.gradle/**", "**/.kotlin/**", "**/.idea/**", "local.properties")
            exclude("**/*.onnx", "**/*.so", "**/*.png", "**/*.jpg", "**/*.webp", "**/*.wav", "**/*.ogg", "**/*.ttf", "**/*.otf", "**/*.jar", "**/*.keystore", "**/*.jks")
        }.filter { it.length() < 4 * 1024 * 1024 }, // Models and voices are data for the phone, and `verifyApkPrivacy` reads them in the APK.
    )
    done.set(layout.buildDirectory.file("no-keys.txt"))
}
val proveKeyShapes = tasks.register("proveKeyShapes", ProveKeyShapesTask::class.java) {
    group = "verification"
    description = "Runs the shapes of keys on made-up examples and fails if one passes"
    examples.set(privacyLists.resolve("key-shapes.txt"))
}
tasks.matching { it.name == "check" }.configureEach { dependsOn(verifyNoKeys, proveKeyShapes) }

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
        "java/net/ServerSocket", "java/net/MulticastSocket", "java/net/InetAddress", "java/net/Inet4Address",
        "java/net/Inet6Address", "java/net/InetSocketAddress", "java/net/URLClassLoader", "java/net/http/",
        "java/nio/channels/SocketChannel", "java/nio/channels/ServerSocketChannel", "java/nio/channels/DatagramChannel",
        "java/nio/channels/AsynchronousSocketChannel", "java/nio/channels/AsynchronousServerSocketChannel",
        "javax/net/", "android/net/http/", "android/net/Network", "android/net/SSLCertificateSocketFactory", "android/net/nsd/",
        "android/net/wifi/p2p/", "android/webkit/", "android/widget/VideoView", "android/app/DownloadManager", "okhttp3/",
    )

    @get:Internal
    val handOffTypes = listOf("android/speech/SpeechRecognizer", "android/speech/tts/TextToSpeech")

    /** What `:net` itself uses. */
    @get:Internal
    val typesOfNet = setOf("java/net/HttpURLConnection", "java/net/URLConnection", "javax/net/ssl/HttpsURLConnection").let { types ->
        // The compiler writes the name of a type into the message of a failed cast.
        types + types.mapNotNull(::forbiddenName).map { "the name $it" }
    }

    /** The one package that may show a page, in the app that has the internet. The other app has no such package. */
    @get:Internal
    val boxPackage = "io/github/sodafmr/cardo/creations/box/"

    /** What the box needs of the web engine, inner classes included. It holds nothing that downloads or keeps files. */
    @get:Internal
    val typesOfBox = listOf(
        "ConsoleMessage", "CookieManager", "GeolocationPermissions", "JsPromptResult", "JsResult", "PermissionRequest",
        "RenderProcessGoneDetail", "ServiceWorkerController", "ServiceWorkerWebSettings", "ValueCallback", "WebChromeClient", "WebMessage",
        "WebMessagePort", "WebResourceRequest", "WebResourceResponse", "WebSettings", "WebView", "WebViewClient", "WebViewRenderProcess",
    ).map { "android/webkit/$it" }.toSet()

    /** Methods of the web engine that would open a second door between a page and Cardo, or let a page have an origin or a file. */
    @get:Internal
    val doorsOfPages = Regex(
        "[^.]*\\.(addJavascriptInterface|loadData|loadDataWithBaseURL|postUrl|saveWebArchive|setDownloadListener|setAllowFileAccessFromFileURLs" +
            "|setAllowUniversalAccessFromFileURLs)",
    )

    fun isForTheBox(className: String, what: String, offline: Boolean) = !offline && className.startsWith(boxPackage) && what.substringBefore('$') in typesOfBox

    /** The one class that may hand a text to Google's text-to-speech app, for the voice the user can turn off in both apps. */
    fun isForTheVoice(className: String, what: String) =
        className.substringBefore('$') == "io/github/sodafmr/cardo/voice/engine/GoogleVoice" && what == "android/speech/tts/TextToSpeech"

    /** The one class that may listen for the answer of a sign-in in the browser, and the types it needs for that. */
    @get:Internal
    val loopbackClass = "io/github/sodafmr/cardo/net/ai/Loopback"

    @get:Internal
    val loopbackTypes = setOf("java/net/ServerSocket", "java/net/Socket", "java/net/InetAddress")

    /**
     * All it may do with them: listen on an address written as numbers, and read and answer who comes. There is no way in
     * here to call anybody or to look up a name, in that class or in any other.
     */
    @get:Internal
    val loopbackCalls = setOf(
        "java/net/ServerSocket.<init>(IILjava/net/InetAddress;)", "java/net/ServerSocket.accept()", "java/net/ServerSocket.close()",
        "java/net/ServerSocket.isClosed()", "java/net/ServerSocket.getLocalPort()", "java/net/InetAddress.getByAddress([B)",
        "java/net/Socket.getInputStream()", "java/net/Socket.getOutputStream()", "java/net/Socket.setSoTimeout(I)", "java/net/Socket.close()",
    )

    /** What `:net` may do in the class [name]. Opening an address is counted apart. */
    fun allowedInNet(name: String, what: String) = what in typesOfNet || (name == loopbackClass && what in loopbackTypes)

    @get:Internal
    val networkCalls = setOf("java/net/URL.openConnection", "java/net/URL.openStream", "java/net/URL.getContent")

    /** Harmless with a file of the app, a connection with an address: only in the forms that take one. */
    @get:Internal
    val addressCalls = Regex(
        "android/media/Media(Player|Extractor|MetadataRetriever)\\.(setDataSource|create)\\(.*(Ljava/lang/String;|Landroid/net/Uri;).*" +
            "|kotlin/io/TextStreamsKt[^.]*\\.read(Bytes|Text)(\\\$default)?\\(Ljava/net/URL;.*",
    )

    /** Ways to reach a class without naming it in the code. Our own code has no use for them. */
    @get:Internal
    val reflection = Regex(
        "java/lang/Class\\.forName|java/lang/ClassLoader\\.loadClass|java/lang/reflect/Method\\.invoke" +
            "|java/lang/invoke/MethodHandles.*|dalvik/system/.*",
    )

    @get:Internal
    val socketSymbols = setOf(
        "socket", "connect", "bind", "send", "sendto", "sendmsg", "recv", "recvfrom", "recvmsg", "getaddrinfo",
        "gethostbyname", "android_getaddrinfofornetwork",
    )

    /** Functions that reach any other one, or another program. */
    @get:Internal
    val loaderSymbols = setOf(
        "syscall", "dlopen", "dlsym", "android_dlopen_ext", "popen", "system", "fork", "vfork", "execve", "execv", "execl", "execvp",
        "posix_spawn", "posix_spawnp",
    )

    /** `libname.so: symbol symbol`: the [loaderSymbols] each library we ship is known to import. */
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val nativeAllowFile: RegularFileProperty

    /** Library name to the loader symbols it may import. */
    protected open fun nativeAllowed(): Map<String, Set<String>> = nativeAllowFile.get().asFile.readLines()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .associate { line -> line.substringBefore(':') to line.substringAfter(':').trim().split(' ').toSet() }

    fun isForbidden(type: String) = (networkTypes + handOffTypes).any { if (it.endsWith("/")) type.startsWith(it) else type == it }

    /** [call] is `owner.name(parameters)`. */
    fun isForbiddenCall(call: String) = call.substringBefore('(') in networkCalls || addressCalls.matches(call) ||
        (call.substringBefore('.') in loopbackTypes && call.substringBefore(')') + ")" !in loopbackCalls)

    /** A class we look for, written in a text, in either spelling: what `Class.forName` would need. */
    fun forbiddenName(text: String): String? = text.replace('.', '/').let { t -> networkTypes.firstOrNull { it in t } }

    /** The functions we look for that an ELF library imports. Both ABIs we ship are 64-bit and little-endian. */
    fun imports(bytes: ByteArray): List<String> {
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
                String(bytes, start, end - start, Charsets.US_ASCII).takeIf { it in socketSymbols || it in loaderSymbols }?.let(found::add)
            }
        }
        require(symbolTables == 1) { "found $symbolTables dynamic symbol tables" }
        return found
    }

    fun nativeProblem(name: String, bytes: ByteArray): String? =
        (imports(bytes) - nativeAllowed()[name.substringAfterLast('/')].orEmpty()).ifEmpty { null }?.let { "native: $name imports ${it.joinToString()}" }

    /** Classes, calls (`owner.name(parameters)`) and texts of a class file, read from its constant pool. */
    class References(val types: Set<String>, val calls: Set<String>, val texts: Set<String>)

    fun references(classFile: ByteArray): References {
        val input = DataInputStream(classFile.inputStream())
        require(input.readInt() == 0xCAFEBABE.toInt()) { "not a class file" }
        input.skipBytes(4)
        val size = input.readUnsignedShort()
        val texts = arrayOfNulls<String>(size)
        val classNames = IntArray(size)
        val nameAndTypes = arrayOfNulls<Pair<Int, Int>>(size)
        val members = mutableListOf<Pair<Int, Int>>()
        val strings = mutableListOf<Int>()
        var index = 1
        while (index < size) {
            when (val tag = input.readUnsignedByte()) {
                1 -> texts[index] = input.readUTF()
                3, 4, 17, 18 -> input.skipBytes(4)
                5, 6 -> { input.skipBytes(8); index++ }
                7 -> classNames[index] = input.readUnsignedShort()
                8 -> strings += input.readUnsignedShort()
                16, 19, 20 -> input.skipBytes(2)
                9, 10, 11 -> members += input.readUnsignedShort() to input.readUnsignedShort()
                12 -> nameAndTypes[index] = input.readUnsignedShort() to input.readUnsignedShort()
                15 -> input.skipBytes(3)
                else -> error("unknown constant $tag")
            }
            index++
        }
        val types = classNames.filter { it != 0 }.mapNotNull { texts[it]?.removePrefix("[L")?.removeSuffix(";") }.toSet()
        val calls = members.map { (owner, member) ->
            val (name, type) = nameAndTypes[member]!!
            texts[classNames[owner]] + "." + texts[name] + texts[type]
        }.toSet()
        return References(types, calls, strings.mapNotNull { texts[it] }.toSet())
    }

    /** What a class file does that it must not. [ours] is for the app's own code, which has stricter rules. */
    fun findings(classFile: ByteArray, ours: Boolean): List<String> {
        val found = references(classFile)
        return found.types.filter(::isForbidden) + found.calls.filter(::isForbiddenCall).map { it.substringBefore('(') } +
            found.texts.mapNotNull(::forbiddenName).map { "the name $it" } +
            if (ours) (found.types + found.calls.map { it.substringBefore('(') }).filter { reflection.matches(it) || doorsOfPages.matches(it) } else emptyList()
    }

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

    /** The offline list, to assert that the online one adds only [onlineOnly]. */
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

    /** What only the app that can go online asks for: the network, and to go on with a creation of the user's AI while its panel is closed. */
    @get:Internal
    val onlineOnly = setOf("android.permission.INTERNET", "android.permission.FOREGROUND_SERVICE_DATA_SYNC")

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
            "kotlin/io/TextStreamsKt" to "URL.readBytes and URL.readText; calls to them are refused",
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

    private class Hit(val component: String, val className: String, val what: String)

    private fun scan(component: String, name: String, bytes: ByteArray): List<Hit> =
        findings(bytes, ours = component == "app" || component.startsWith("project ")).map { Hit(component, name.removeSuffix(".class"), it) }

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
        val extra = if (offline.get()) emptySet() else onlineOnly
        if (listed != offlineList + extra) problems += "permission: the lists differ in something other than ${onlineOnly.joinToString()}"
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
                hit.component == "project :net" && !offline.get() -> allowedInNet(hit.className, hit.what) || hit.what in networkCalls
                hit.component == "project :voice" -> isForTheVoice(hit.className, hit.what)
                hit.component == "app" -> isForTheBox(hit.className, hit.what, offline.get())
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

    /** The proof runs without the list, so the libraries we ship show that the check can read them. */
    override fun nativeAllowed() = if (expectedFailures.get().isEmpty()) super.nativeAllowed() else emptyMap()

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

    /** Which class uses what is checked before packaging. In the finished app only the names are left, so this is the closed list of them. */
    private fun isKnown(what: String) = what == "android/speech/tts/TextToSpeech" || !offline.get() &&
        (allowedInNet(loopbackClass, what) || what == "java/net/URL.openConnection" || what.substringBefore('$') in typesOfBox || what == TABLE_OF_FILE_TYPES)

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
        fun parameters(prototype: Int): String {
            val list = file.getInt(file.getInt(0x4c) + prototype * 12 + 8)
            return if (list == 0) "" else (0 until file.getInt(list)).joinToString("") { types[file.getShort(list + 4 + it * 2).toInt() and 0xffff] }
        }
        val calls = List(file.getInt(0x58)) {
            val method = file.getInt(0x5c) + it * 8
            names[file.getShort(method).toInt() and 0xffff] + "." + string(file.getInt(method + 4)) + "(" + parameters(file.getShort(method + 2).toInt() and 0xffff) + ")"
        }
        val texts = (0 until file.getInt(0x38)).map(::string) - types.toSet()
        return (names.filter(::isForbidden) + calls.filter(::isForbiddenCall).map { it.substringBefore('(') } + texts.mapNotNull(::forbiddenName).map { "the name $it" }).distinct()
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
                val bytes = zip.getInputStream(entry).readBytes()
                KeyShapes.find(bytes).forEach { problems += "key: ${apk.name} holds the shape of a key in ${entry.name}: $it" }
                if (!dex && !library && !entry.name.startsWith("res/") && entry.name != "resources.arsc") continue
                if (dex) {
                    forbiddenInDex(bytes).filterNot(::isKnown).forEach { problems += "dex: ${apk.name} uses $it" }
                }
                if (library) nativeProblem(entry.name, bytes)?.let(problems::add)
                if (!library) foundHosts += hosts.filter { bytes.holds(it.toByteArray()) || bytes.holds(it.toByteArray(Charsets.UTF_16LE)) }
            }
            if (offline.get()) foundHosts.forEach { problems += "host: ${apk.name} holds the name $it" }
            if (!offline.get() && foundHosts != hosts.toSet()) problems += "host: ${apk.name} holds only $foundHosts"
        }
        fail(problems)
    }

    private companion object {
        /** androidx's FileProvider looks the type of a shared file up in it. */
        const val TABLE_OF_FILE_TYPES = "android/webkit/MimeTypeMap"
    }
}

/**
 * Every class in gradle/privacy/fixtures is a way to the network that once passed, or could. Each must be found, by the
 * rules of both apps. The ones named `Allowed…` are what the box of the creations does: only the rules of the app that has
 * creations let them pass, and only in that package.
 */
abstract class ProvePrivacyRulesTask : PrivacyRulesTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val fixtures: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        val classes = mutableMapOf<String, ByteArray>()
        fixtures.asFileTree.visit { if (name.endsWith(".class")) classes[path.removeSuffix(".class")] = file.readBytes() }
        require(classes.size >= 16) { "only ${classes.size} fixtures were compiled" }
        val problems = mutableListOf<String>()
        for ((name, bytes) in classes) {
            val found = findings(bytes, ours = true)
            val allowed = name.substringAfterLast('/').startsWith("Allowed")
            if (found.isEmpty()) problems += "proof: $name passed"
            // Once as code of the app, and once as code of `:net`. Each may do something of its own.
            if (found.all { allowedInNet(name, it) }) problems += "proof: $name passed in :net"
            if (found.any { isForTheVoice(name, it) }) problems += "proof: $name passed as the voice"
            val left = found.filterNot { isForTheBox(name, it, offline = false) }
            if (allowed && left.isNotEmpty()) problems += "proof: $name is allowed and was refused for $left"
            if (!allowed && left.isEmpty()) problems += "proof: $name passed with the rules of the box"
            if (found.any { isForTheBox(name, it, offline = true) }) problems += "proof: $name passed in the app without creations"
        }
        require(classes.keys.any { it.substringAfterLast('/').startsWith("Allowed") }) { "no fixture shows what the box may do" }
        // The class that may listen, doing two things it may not.
        val missed = setOf("java/net/Socket.<init>", "java/net/InetAddress.getByName") -
            findings(classes.getValue(loopbackClass), ours = true).filterNot { allowedInNet(loopbackClass, it) }.toSet()
        fail(problems + missed.map { "proof: $it passed in $loopbackClass" })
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
        nativeAllowFile.set(privacyLists.resolve("native-allow.txt"))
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
        .configureEach { dependsOn(verify, verifyNoKeys) }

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
        val proof = register("provePrivacyCheck", true, setOf("id", "permission", "merger", "library", "class", "native", "host"))
        proof.configure { description = "Runs the offline rules on $name and fails if they find nothing" }
        val compiled = tasks.register("compilePrivacyFixtures", JavaCompile::class.java) {
            source(privacyLists.resolve("fixtures"))
            classpath = value<FileCollection>("fixtureClasspath")
            destinationDirectory.set(layout.buildDirectory.dir("privacy-fixtures"))
            sourceCompatibility = "17"
            targetCompatibility = "17"
        }
        val rules = tasks.register("provePrivacyRules", ProvePrivacyRulesTask::class.java) {
            rules(true)
            description = "Runs the rules on known ways around them and fails if one passes"
            fixtures.from(compiled)
        }
        tasks.named("check") { dependsOn(proof, rules) }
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
