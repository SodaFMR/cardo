package io.github.sodafmr.cardo.voice.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class OnnxRuntimeTest {
    @Test
    fun `the runtime is only created where its usage reports are turned off`() {
        val users = File("src/main/kotlin").walk().filter { it.isFile && "OrtEnvironment.getEnvironment" in it.readText() }.toList()
        assertEquals(listOf("VoiceFiles.kt"), users.map { it.name })
        assertEquals(1, Regex("""getEnvironment\(\)\.apply \{ setTelemetry\(false\) \}""").findAll(users.single().readText()).count())
    }
}
