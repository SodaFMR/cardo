package io.github.sodafmr.cardo.ui.theme

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The screens share one type scale, one spacing scale and one corner scale. This reads their sources and fails when a
 * screen brings a size of its own, so the three scales stay the only ones.
 */
class ScaleGuardTest {
    private val screens = File("src/main/kotlin").walkTopDown()
        .filter { it.extension == "kt" && "/ui/" in it.path && "/ui/theme/" !in it.path && "/ui/icons/" !in it.path }
        .toList()

    /** Every line with a match of [pattern] that [allowed] does not accept. */
    private fun offenders(pattern: Regex, allowed: (MatchResult) -> Boolean = { false }): List<String> = screens.flatMap { file ->
        file.readLines().mapIndexedNotNull { i, line ->
            if (pattern.findAll(line).any { !allowed(it) }) "${file.name}:${i + 1} ${line.trim()}" else null
        }
    }

    @Test
    fun theScreensAreRead() = assertTrue("only ${screens.size} files found", screens.size > 40)

    @Test
    fun textSizesComeFromTheTypeScale() = assertEquals(emptyList<String>(), offenders(Regex("""\b\d+(\.\d+)?\.sp\b""")))

    @Test
    fun cornersComeFromTheCornerScale() = assertEquals(emptyList<String>(), offenders(Regex("""RoundedCornerShape\([^)]*?\d+\.dp""")))

    /** Written out, a gap is a step of [Space], or 1 dp to line a glyph up with its text. */
    @Test
    fun gapsComeFromTheSpacingScale() {
        val steps = setOf(0, 1, 2, 4, 8, 12, 16, 20, 24, 32, 48)
        val gap = Regex("""(?:padding|spacedBy|PaddingValues|Spacer\(Modifier\.(?:height|width|size))\(([^()]*)\)""")
        val dp = Regex("""\b(\d+)\.dp""")
        assertEquals(emptyList<String>(), offenders(gap) { call -> dp.findAll(call.groupValues[1]).all { it.groupValues[1].toInt() in steps } })
    }
}
