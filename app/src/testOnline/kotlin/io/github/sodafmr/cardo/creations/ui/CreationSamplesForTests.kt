package io.github.sodafmr.cardo.creations.ui

import io.github.sodafmr.cardo.creations.Creation
import io.github.sodafmr.cardo.creations.Creations
import io.github.sodafmr.cardo.creations.Sample
import io.github.sodafmr.cardo.creations.Version
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.text
import java.time.Duration
import java.time.Instant

/** A shelf around the day the screens are pinned to. */
internal object Shelf {
    private fun ago(hours: Long): Instant = ScreenSamples.clock.instant().minus(Duration.ofHours(hours))

    fun one(id: String, title: String, icon: String, version: Int = 1, hours: Long = 1, sample: Boolean = false): Creations.Shown {
        val versions = List(version) { Version(it + 1, ago(hours + (version - 1 - it) * 7L), it.takeIf { from -> from > 0 }, icon) }
        return Creations.Shown(Creation(id, title, version, versions.last().at, sample), icon, versions, (version - 1).takeIf { it > 0 })
    }

    fun samples() = Sample.entries.map {
        val version = Version(1, Instant.EPOCH, null, it.icon)
        Creations.Shown(Creation(it.id, text(it.title), 1, Instant.EPOCH, true), it.icon, listOf(version), null)
    }

    fun own(spanish: Boolean) = if (spanish) {
        listOf(one("a", "Turnos de limpieza", "home", 4, 2), one("b", "Medicinas de la abuela y sus horarios", "medicine", 2, 26), one("c", "Dados", "dice", 1, 90))
    } else {
        listOf(one("a", "Cleaning rota", "home", 4, 2), one("b", "Grandma’s medicines and their times", "medicine", 2, 26), one("c", "Dice", "dice", 1, 90))
    }
}

internal class RecordingCreations : CreationsCallbacks {
    val calls = mutableListOf<String>()
    override fun open(id: String) { calls += "open $id" }
    override fun use(id: String, version: Int) { calls += "use $id $version" }
    override fun rename(id: String, title: String) { calls += "rename $id $title" }
    override fun pin(id: String) { calls += "pin $id" }
    override fun share(id: String) { calls += "share $id" }
    override fun export(id: String, title: String) { calls += "export $id $title" }
    override fun delete(id: String) { calls += "delete $id" }
    override fun chooseFile() { calls += "choose" }
    override fun add(title: String?, html: String) { calls += "add $title" }
    override fun forgetFile() { calls += "forget" }
    override fun restoreSamples() { calls += "restore" }
    override fun failureSeen() { calls += "seen" }
}
