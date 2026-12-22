package io.github.sodafmr.cardo.net

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class NetHostTest {
    @Test
    fun `the build check reads the same hosts`() {
        val listed = File(checkNotNull(System.getProperty("cardo.hosts.file"))).readLines().filter { it.isNotBlank() }
        assertEquals(listed, NetHost.entries.map { it.host }.sorted())
    }
}
