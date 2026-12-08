package com.tvtools.app.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallProgressTest {

    @Test fun `percent covers the whole range and clamps oversized progress`() {
        assertEquals(0, installPercent(0, 100))
        assertEquals(50, installPercent(50, 100))
        assertEquals(100, installPercent(100, 100))
        assertEquals(100, installPercent(250, 100))
    }

    @Test fun `percent is zero without a known size`() {
        assertEquals(0, installPercent(10, 0))
        assertEquals(0, installPercent(-5, 100))
    }

    @Test fun `speed uses elapsed time and ignores empty samples`() {
        assertEquals(0, installBytesPerSecond(0, 1_000))
        assertEquals(0, installBytesPerSecond(100, 0))
        assertEquals(2_000, installBytesPerSecond(2_000, 1_000))
    }

    @Test fun `eta rounds up and disappears when finished`() {
        assertEquals(10L, installEtaSeconds(total = 1_000, done = 0, bytesPerSecond = 100))
        assertEquals(1L, installEtaSeconds(total = 1_000, done = 999, bytesPerSecond = 100))
        assertNull(installEtaSeconds(total = 1_000, done = 1_000, bytesPerSecond = 100))
        assertNull(installEtaSeconds(total = 0, done = 0, bytesPerSecond = 100))
        assertNull(installEtaSeconds(total = 1_000, done = 10, bytesPerSecond = 0))
    }

    @Test fun `finished stages stop the active install`() {
        val sending = InstallProgress("App", totalBytes = 100, doneBytes = 25, stage = InstallStage.SENDING)
        assertFalse(sending.isFinished)
        assertEquals(25, sending.percent)

        assertTrue(sending.copy(stage = InstallStage.DONE).isFinished)
        assertTrue(sending.copy(stage = InstallStage.FAILED).isFinished)
    }
}
