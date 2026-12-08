package com.tvtools.app.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallKindTest {

    @Test
    fun `a package that is not installed is a new install`() {
        assertEquals(InstallKind.NEW, classifyInstallKind(null, 10L))
        assertEquals(InstallKind.NEW, classifyInstallKind(null, null))
    }

    @Test
    fun `the same version code is a reinstall`() {
        assertEquals(InstallKind.REINSTALL, classifyInstallKind(10L, 10L))
    }

    @Test
    fun `a higher incoming version is an update`() {
        assertEquals(InstallKind.UPDATE, classifyInstallKind(10L, 11L))
        assertEquals(InstallKind.UPDATE, classifyInstallKind(0L, 1L))
    }

    @Test
    fun `a lower incoming version is a downgrade`() {
        assertEquals(InstallKind.DOWNGRADE, classifyInstallKind(11L, 10L))
        assertEquals(InstallKind.DOWNGRADE, classifyInstallKind(1L, 0L))
    }

    @Test
    fun `an unknown version code never blocks an install`() {
        assertEquals(InstallKind.UPDATE, classifyInstallKind(10L, null))
    }

    // ---------------- progress throttle ----------------

    @Test
    fun `the first progress report is always emit`() {
        val throttle = ProgressThrottle(1_000L, now = { 0L })

        assertTrue(throttle.shouldEmit(0L))
    }

    @Test
    fun `small changes inside the window are suppressed`() {
        var clock = 0L
        val throttle = ProgressThrottle(100L * 1024L * 1024L * 1024L, now = { clock })
        assertTrue(throttle.shouldEmit(0L))

        clock = 119L
        assertFalse(throttle.shouldEmit(1L))
        clock = 120L
        assertTrue(throttle.shouldEmit(1L))
    }

    @Test
    fun `a whole percent change emits immediately`() {
        var clock = 0L
        val throttle = ProgressThrottle(1_000L, now = { clock })
        assertTrue(throttle.shouldEmit(0L))

        assertTrue(throttle.shouldEmit(10L))
        assertFalse(throttle.shouldEmit(10L))
        assertTrue(throttle.shouldEmit(20L))
    }

    @Test
    fun `a megabyte of new bytes emits immediately`() {
        var clock = 0L
        val throttle = ProgressThrottle(100L * 1024L * 1024L * 1024L, now = { clock })
        assertTrue(throttle.shouldEmit(0L))

        assertFalse(throttle.shouldEmit(1024L * 1024L - 1))
        assertTrue(throttle.shouldEmit(1024L * 1024L))
    }

    @Test
    fun `force always emits the final count and stays quiet afterwards`() {
        var clock = 0L
        val total = 100L * 1024L * 1024L * 1024L
        val throttle = ProgressThrottle(total, now = { clock })
        assertTrue(throttle.shouldEmit(0L))

        assertTrue(throttle.force(total))
        assertFalse(throttle.shouldEmit(total))
    }
}
