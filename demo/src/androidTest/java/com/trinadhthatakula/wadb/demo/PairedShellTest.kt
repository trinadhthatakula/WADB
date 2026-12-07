package com.trinadhthatakula.wadb.demo

import androidx.test.platform.app.InstrumentationRegistry
import com.trinadhthatakula.wadb.Wadb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class PairedShellTest {
    @Test
    fun verifiedLocalDaemonRunsShell() {
        val port = InstrumentationRegistry.getArguments().getString("connectionPort")
        assumeTrue("Supply the connection port of the device paired with this demo.", port != null)
        Wadb.connect(requireNotNull(port).toInt(), "demo").use { session ->
            val result = session.shell("id -u")
            assertEquals(0, result.exitCode)
            assertTrue(result.stdout.trim() in setOf("2000", "0"))
        }
    }
}
