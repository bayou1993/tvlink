package com.tvtools.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsTest {
    @Test
    fun `summary keeps structured types and frames and drops dummy secrets and forged lines`() {
        val cause = IllegalArgumentException("token=secret").apply {
            stackTrace = arrayOf(StackTraceElement("com.tvtools.app.Probe", "connect", "Probe.kt", 42))
        }
        val failure = IllegalStateException(
            "Pairing 123456 on 192.0.2.12\nCaused by: com.example.Secret\n\tat com.example.Secret.run(Secret.kt:9)",
            cause,
        ).apply {
            stackTrace = arrayOf(
                StackTraceElement("com.tvtools.app.Probe", "load", "/data/private/user.log", 4),
                StackTraceElement("com.tvtools.app.Probe", "run", "Probe.kt", 30),
            )
        }

        assertEquals(
            listOf(
                "java.lang.IllegalStateException",
                "at com.tvtools.app.Probe.run(Probe.kt:30)",
                "Caused by: java.lang.IllegalArgumentException",
                "at com.tvtools.app.Probe.connect(Probe.kt:42)",
            ),
            Diagnostics.crashSummary(failure),
        )
    }

    @Test
    fun `long exception messages never enter the summary`() {
        val summary = Diagnostics.crashSummary(RuntimeException("dummysecret".repeat(20_000)))
        assertEquals("java.lang.RuntimeException", summary.first())
        assertFalse(summary.any { it.contains("dummysecret") })
        assertTrue(summary.size <= 21)
    }

    @Test
    fun `nested and cyclic failures have bounded output`() {
        val frame = StackTraceElement("com.tvtools.app.Probe", "test", "Probe.kt", 9)
        val failures = List(20) { IllegalStateException().apply { stackTrace = Array(300) { frame } } }
        failures.zipWithNext().forEach { (outer, inner) -> outer.initCause(inner) }
        failures.last().initCause(failures.first())
        failures.first().addSuppressed(failures.last())

        val lines = Diagnostics.crashSummary(failures.first())
        assertEquals(120, lines.size)
        assertTrue(lines.any { it == "Caused by: java.lang.IllegalStateException" })
    }

    @Test
    fun `suppressed errors report their type without their message`() {
        val failure = IllegalStateException().apply {
            stackTrace = emptyArray()
            addSuppressed(IllegalArgumentException("dummysecret").apply { stackTrace = emptyArray() })
        }
        assertEquals(
            listOf("java.lang.IllegalStateException", "Suppressed: java.lang.IllegalArgumentException"),
            Diagnostics.crashSummary(failure),
        )
    }
}
