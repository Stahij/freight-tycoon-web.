package com.serverhost.core

import com.serverhost.core.monitoring.FindingSeverity
import com.serverhost.core.monitoring.HostHealthAnalyzer
import com.serverhost.core.monitoring.HostMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HostHealthAnalyzerTest {
    private val analyzer = HostHealthAnalyzer()

    @Test
    fun healthyHostProducesNoFindings() {
        val findings = analyzer.evaluate(
            HostMetrics(1L, 2_000, 4_000, 100, 512, 8_000, 16_000, 12.0, true, true)
        )
        assertTrue(findings.isEmpty())
    }

    @Test
    fun lowMemoryAndStoppedServerAreReported() {
        val findings = analyzer.evaluate(
            HostMetrics(2L, 100, 4_000, 100, 512, 2_000, 16_000, 10.0, false, false)
        )
        assertEquals(setOf("system_memory_low", "server_not_running"), findings.map { it.code }.toSet())
        assertTrue(findings.any { it.code == "server_not_running" && it.severity == FindingSeverity.CRITICAL })
    }

    @Test
    fun lowStorageAndHighCpuAreReported() {
        val findings = analyzer.evaluate(
            HostMetrics(3L, 2_000, 4_000, 100, 512, 64, 16_000, 97.0, true, false)
        )
        assertTrue(findings.any { it.code == "storage_low" && it.severity == FindingSeverity.CRITICAL })
        assertTrue(findings.any { it.code == "process_cpu_high" })
    }
}
