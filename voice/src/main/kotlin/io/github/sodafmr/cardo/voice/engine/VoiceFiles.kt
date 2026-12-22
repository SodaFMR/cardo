package io.github.sodafmr.cardo.voice.engine

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.res.AssetManager
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * ONNX Runtime with its usage reports turned off. The app also removes the component that would send them, so nothing leaves the phone
 * even if one of the two fails.
 */
internal fun onnxRuntime(): OrtEnvironment = OrtEnvironment.getEnvironment().apply { setTelemetry(false) }

/** A file that is not compressed in the APK, outside the memory of the virtual machine. */
internal fun readInPlace(assets: AssetManager, path: String): ByteBuffer = assets.openFd(path).use { fd ->
    FileInputStream(fd.fileDescriptor).use { file ->
        val mapped = file.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length)
        ByteBuffer.allocateDirect(mapped.capacity()).put(mapped).apply { flip() }
    }
}

internal fun voiceOptions(threads: Int) = OrtSession.SessionOptions().apply {
    setIntraOpNumThreads(threads)
    setInterOpNumThreads(1)
    // Threads that wait in a loop would use the battery between pieces.
    addConfigEntry("session.intra_op.allow_spinning", "0")
}

/**
 * What a voice says in one go: as many whole sentences of [text] as [fit], because each one sounds better after the one before. A
 * sentence that does not fit is cut at commas or, at worst, between words.
 */
internal fun sentences(text: String, fit: (String) -> Boolean): List<String> = text.split(SENTENCE_END).filter { it.isNotBlank() }
    .flatMap { cut(it.trim(), fit) }
    .map { line -> FIRST_LETTER.replace(line) { it.value.uppercase() }.let { if (it.last().isLetterOrDigit()) "$it." else it } }
    .fold(emptyList()) { said, next ->
        val together = said.lastOrNull()?.let { "$it $next" }
        if (together != null && fit(together)) said.dropLast(1) + together else said + next
    }

private fun cut(text: String, fit: (String) -> Boolean): List<String> {
    if (fit(text)) return listOf(text)
    val middle = text.length / 2
    val at = Regex("[,;:] ").findAll(text).map { it.range.last }.minByOrNull { kotlin.math.abs(it - middle) }
        ?: text.indices.filter { text[it] == ' ' }.minByOrNull { kotlin.math.abs(it - middle) }
        ?: return listOf(text)
    return cut(text.take(at).trim(), fit) + cut(text.substring(at).trim(), fit)
}

private val FIRST_LETTER = Regex("^[¿¡]?\\p{Ll}")
private val SENTENCE_END = Regex("(?<=[.!?…])\\s+|\n+")
