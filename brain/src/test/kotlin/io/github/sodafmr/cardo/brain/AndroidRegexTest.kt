package io.github.sodafmr.cardo.brain

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** These tests run on Java, whose patterns take a closing brace on its own. Android's do not, and the class that holds one crashes there. */
class AndroidRegexTest {
    private val call = Regex("""(?:Regex|Pattern\.compile)\(\s*("{3}.*?"{3}|"(?:\\.|[^"\\])*")""", RegexOption.DOT_MATCHES_ALL)

    /** What may hold a brace: a template of the source, a character class by name, a repetition, an escaped brace. */
    private val fine = Regex("""\$\{[^}]*\}|\\{1,2}[pP]\{\w+\}|\{\d+(?:,\d*)?\}|\\{1,2}[{}]""")

    private fun bare(pattern: String) = '}' in pattern.replace(fine, "")

    @Test
    fun `no pattern has a bare closing brace`() {
        val sources = listOf("brain", "voice", "actions", "net-api", "net", "app").flatMap { module ->
            File("../$module/src").walk().filter { it.extension == "kt" && "/test/" !in it.path && "/androidTest/" !in it.path }
        }
        assertTrue(sources.size > 100, "the sources were not found")
        val wrong = sources.flatMap { file -> call.findAll(file.readText()).map { it.groupValues[1] }.filter(::bare).map { "${file.name}: $it" } }
        // A set of characters may hold it.
        assertEquals(emptyList<String>(), wrong.filterNot { it.startsWith("SpokenText.kt") })
        assertTrue(bare("""\{(\d)}"""))
    }
}
