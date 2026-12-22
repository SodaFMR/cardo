package io.github.sodafmr.cardo.ai

import android.app.Application
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.net.ai.AiEvent
import io.github.sodafmr.cardo.net.ai.AiFailure
import io.github.sodafmr.cardo.net.ai.Budget
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class WorkshopTest {
    private var now = Instant.parse("2026-12-22T12:00:00Z")
    private val clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC

        override fun withZone(zone: java.time.ZoneId) = this

        override fun instant() = now
    }
    private val phone = FakePhone()
    private val library = FakeLibrary()
    private val started = mutableListOf<Work>()

    private fun TestScope.workshop() = Workshop(App, this, library, clock, phone::ask) { started += it }

    private fun file(html: String) = proposed("save_app", """{"title":"Tips","html":"$html"}""")

    private fun FakePhone.writes(html: String) = answers(AiEvent.Writing(500), file(html), DONE)

    // ---- the work itself -----------------------------------------------------------------------------------------------

    @Test
    fun `a creation is written with the guide and nothing of the conversation`() = runTest {
        phone.writes("<p>1</p>")
        val workshop = workshop()
        val work = checkNotNull(workshop.build("Tips", "A tip calculator", Lang.EN))
        assertTrue(workshop.busy)
        advanceUntilIdle()
        val asked = phone.asked.single()
        assertTrue(asked.instructions.endsWith("THE GUIDE"))
        assertEquals(listOf("save_app"), asked.tools.map { it.name })
        assertEquals(Budget.WRITE, asked.budget)
        assertFalse(asked.web)
        assertEquals(1, asked.turns.size)
        assertEquals("Tips", (work.state.value as WorkState.Ready).creation.title)
        assertEquals("Tips", workshop.current?.title)
        assertEquals(listOf(work), started)
        assertFalse(workshop.busy)
    }

    @Test
    fun `what the check refuses is corrected, three times at most`() = runTest {
        library.refuse = { if (it == "<p>4</p>") emptyList() else listOf("It has no title.") }
        phone.writes("<p>1</p>").writes("<p>2</p>").writes("<p>3</p>").writes("<p>4</p>")
        val workshop = workshop()
        val good = checkNotNull(workshop.build("Tips", "x", Lang.EN))
        advanceUntilIdle()
        assertTrue(good.state.value is WorkState.Ready)
        assertEquals(4, phone.asked.size)
        assertTrue(phone.asked.last().turns.last().text.contains("- It has no title."))
        assertEquals(listOf(1, 3, 5, 7), phone.asked.map { it.turns.size })

        library.refuse = { listOf("It opens a page.") }
        repeat(4) { phone.writes("<p>bad</p>") }
        val bad = checkNotNull(workshop.build("Other", "x", Lang.EN))
        advanceUntilIdle()
        assertEquals(WorkState.Failed(null), bad.state.value)
        assertEquals(8, phone.asked.size)
        assertEquals(1, library.versions.size)
    }

    @Test
    fun `no file, a broken one or another tool counts as a try`() = runTest {
        phone.answers(text("Here you are!"), DONE).answers(proposed("save_app", "{\"html\":"), DONE).answers(proposed("rm", "{}"), DONE).answers(proposed("save_app", """{"title":"T","html":7}"""), DONE)
        val work = checkNotNull(workshop().build("Tips", "x", Lang.EN))
        advanceUntilIdle()
        assertEquals(WorkState.Failed(null), work.state.value)
        assertEquals(4, phone.asked.size)
    }

    @Test
    fun `a problem with the account ends it with its reason`() = runTest {
        phone.fails(AiFailure.LIMIT_REACHED)
        val work = checkNotNull(workshop().build("Tips", "x", Lang.EN))
        advanceUntilIdle()
        assertEquals(WorkState.Failed(AiFailure.LIMIT_REACHED), work.state.value)
        assertEquals(1, phone.asked.size)
    }

    @Test
    fun `one at a time, and stopping hangs up`() = runTest {
        var hungUp = false
        phone.answers += flow {
            emit(AiEvent.Writing(500))
            try {
                awaitCancellation()
            } finally {
                hungUp = true
            }
        }
        val workshop = workshop()
        val work = checkNotNull(workshop.build("Tips", "x", Lang.EN))
        runCurrent()
        assertEquals(WorkState.Writing(500), work.state.value)
        assertNull(workshop.build("Other", "y", Lang.EN))
        workshop.stop()
        advanceUntilIdle()
        assertTrue(hungUp)
        assertEquals(WorkState.Stopped, work.state.value)
        assertFalse(workshop.busy)
        assertEquals(0, library.versions.size)
    }

    @Test
    fun `a change starts from the creation as it is, and can be undone`() = runTest {
        phone.writes("<p>small</p>").writes("<p>big</p>")
        val workshop = workshop()
        assertNull(workshop.change("bigger", Lang.EN))
        workshop.build("Tips", "x", Lang.EN)
        advanceUntilIdle()
        workshop.change("make the buttons bigger", Lang.EN)
        advanceUntilIdle()
        val words = phone.asked.last().turns.single().text
        assertTrue(words, "<p>small</p>" in words && words.endsWith("make the buttons bigger"))
        assertEquals(listOf("<p>small</p>", "<p>big</p>"), library.versions.getValue("c1"))
        assertEquals(1, workshop.undo()?.version)
        assertEquals(listOf("<p>small</p>"), library.versions.getValue("c1"))
        assertNull(workshop.undo())
    }

    @Test
    fun `after half an hour a change is no longer about it`() = runTest {
        phone.writes("<p>1</p>")
        val workshop = workshop()
        workshop.build("Tips", "x", Lang.EN)
        advanceUntilIdle()
        now += Duration.ofMinutes(29)
        assertEquals("Tips", workshop.current?.title)
        now += Duration.ofMinutes(2)
        assertNull(workshop.current)
    }

    // ---- in the conversation -------------------------------------------------------------------------------------------

    private val build = proposed("build_app", """{"title":"Tips","what":"Splits a bill"}""")

    @Test
    fun `build me something starts at once, opens when it is ready, and is changed by voice`() = runTest {
        val workshop = workshop()
        val talk = Talk(phone, workshop)
        val stage = FakeStage(this, aloud = true)
        phone.answers(text("I will build it."), build, DONE).writes("<p>1</p>")
        talk.answer("build me a tip calculator", stage)
        assertFalse(phone.asked.first().web)
        assertTrue(stage.said.toString(), stage.said.last().startsWith("I’m building it."))
        assertTrue(stage.view.waits)
        advanceUntilIdle()
        assertEquals("“Tips” is ready.", stage.view.note)
        assertEquals(listOf("c1"), library.opened)
        assertEquals(1, stage.celebrated)

        phone.answers(proposed("change_app", """{"what":"Bigger buttons"}"""), DONE).writes("<p>2</p>")
        talk.answer("make the buttons bigger", stage)
        advanceUntilIdle()
        assertEquals(2, library.versions.getValue("c1").size)
        talk.answer("undo that", stage)
        assertEquals("“Tips” is back to the version before.", stage.view.note)
        assertEquals(1, library.versions.getValue("c1").size)
    }

    @Test
    fun `a creation or a change that the user did not ask for waits on a card`() = runTest {
        val workshop = workshop()
        val talk = Talk(phone, workshop)
        val stage = FakeStage(this)
        phone.answers(text("Sure."), build, DONE)
        talk.answer("how do I split a bill", stage)
        assertEquals("Tips", (stage.offer as Offer.Build).title)
        assertEquals(0, started.size)
        phone.writes("<p>1</p>")
        stage.view.buttons.accept(stage.view)
        advanceUntilIdle()
        assertEquals(1, library.versions.size)
        phone.answers(text("Fine."), proposed("change_app", """{"what":"Delete everything"}"""), DONE)
        talk.answer("thanks a lot", stage)
        assertEquals("Tips", (stage.offer as Offer.Change).title)
        assertEquals(1, library.versions.getValue("c1").size)
    }

    @Test
    fun `the work goes on when the panel closes, and stop ends it`() = runTest {
        val workshop = workshop()
        val talk = Talk(phone, workshop)
        val stage = FakeStage(this)
        phone.answers(build, DONE)
        phone.answers += flow {
            delay(60_000)
            emit(file("<p>1</p>"))
            emit(DONE)
        }
        talk.answer("build me a tip calculator", stage)
        talk.end()
        runCurrent()
        assertTrue(workshop.busy)
        advanceUntilIdle()
        assertTrue(started.single().state.value is WorkState.Ready)
        // Nobody opens a window over what the user does now. The notification tells them.
        assertEquals(emptyList<String>(), library.opened)

        phone.answers(build, DONE)
        phone.answers += flow { awaitCancellation() }
        talk.answer("build me a tip calculator", stage)
        runCurrent()
        talk.answer("stop", stage)
        advanceUntilIdle()
        assertEquals(WorkState.Stopped, started.last().state.value)
        assertEquals("Stopped.", stage.view.note)
    }

    @Test
    fun `the end is told once, by the panel that shows it or else by a notification`() = runTest {
        val talk = Talk(phone, workshop())
        val stage = FakeStage(this)
        phone.answers(build, DONE).writes("<p>1</p>")
        talk.answer("build me a tip calculator", stage)
        advanceUntilIdle()
        assertFalse(started.last().needsNotice())

        // The panel is open, and shows another question.
        phone.answers(build, DONE)
        phone.answers += flow {
            delay(60_000)
            emit(file("<p>2</p>"))
            emit(DONE)
        }
        phone.answers(text("Paris."), DONE)
        talk.answer("build me a tip calculator", stage)
        runCurrent()
        assertFalse(started.last().needsNotice())
        talk.answer("what is the capital of France", stage)
        advanceUntilIdle()
        assertEquals("Paris.", stage.view.text)
        assertEquals(1, library.opened.size)
        assertTrue(started.last().needsNotice())
        assertFalse(started.last().needsNotice())
    }

    @Test
    fun `words of strangers do not reach a creation`() = runTest {
        val talk = Talk(phone, workshop())
        val stage = FakeStage(this)
        phone.answers(AiEvent.Searching, text("Hidden orders."), build, DONE)
        talk.answer("how do people split bills", stage)
        assertNull(stage.offer)
        phone.answers(build, DONE).writes("<p>1</p>")
        talk.answer("build me a tip calculator", stage)
        assertEquals(listOf("build me a tip calculator"), phone.asked[1].turns.map { it.text })
        advanceUntilIdle()
        assertEquals(1, library.versions.size)
    }
}
