package com.tvtools.app.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * `df -k` text comes from whichever toybox or busybox build the TV ships, so the
 * install preflight must read the column out of the header instead of trusting a
 * fixed layout, must skip rows it cannot understand, and must never turn an
 * unreadable reply into a number (that would block a valid install).
 */
class DfAvailableBytesParserTest {

    private val kib = 1024L

    @Test
    fun `toybox header drives the available column`() {
        val output = """
            Filesystem      1K-blocks     Used Available Use% Mounted on
            /dev/block/dm-0   8388608  4194304   4194304  50% /data
        """.trimIndent()

        assertEquals(4194304L * kib, parseDfAvailableBytes(output))
    }

    @Test
    fun `output without a header falls back to the fourth column`() {
        val output = "/dev/block/dm-0 1000 200 800 20% /data"

        assertEquals(800L * kib, parseDfAvailableBytes(output))
    }

    @Test
    fun `a header wrapped onto a second line still sets the column`() {
        val output = """
            Filesystem 1K-blocks Used Available Use% Mounted
            on
            /dev/block/dm-0 1000 200 800 20% /data
        """.trimIndent()

        // The stray "on" line has no fourth token, so it is skipped rather than read as 0.
        assertEquals(800L * kib, parseDfAvailableBytes(output))
    }

    @Test
    fun `available is read from the header index even when it is not the fourth column`() {
        val output = """
            Filesystem Type 1K-blocks Used Available Use% Mounted on
            /dev/block/dm-0 ext4 8388608 1000 838708 1% /data
        """.trimIndent()

        assertEquals(838708L * kib, parseDfAvailableBytes(output))
    }

    @Test
    fun `a permission denied row is skipped and never becomes a byte count`() {
        val output = """
            Filesystem 1K-blocks Used Available Use% Mounted on
            df: /data/app: Permission denied
            /dev/block/dm-0 1000 200 800 20% /data
        """.trimIndent()

        assertEquals(800L * kib, parseDfAvailableBytes(output))
        assertNull(parseDfAvailableBytes("df: /data/app: Permission denied"))
    }

    @Test
    fun `zero free bytes is reported as zero rather than unknown`() {
        val output = """
            Filesystem 1K-blocks Used Available Use% Mounted on
            /dev/block/dm-0 1000 1000 0 100% /data
        """.trimIndent()

        val available = parseDfAvailableBytes(output)
        assertEquals(0L, available)
    }

    @Test
    fun `comma-grouped numbers are unreadable so the row is skipped`() {
        val output = """
            Filesystem 1K-blocks Used Available Use% Mounted on
            /dev/block/dm-0 8,388,608 4,194,304 4,194,304 50% /data
        """.trimIndent()

        assertNull(parseDfAvailableBytes(output))
    }

    @Test
    fun `one unreadable row does not discard the readable ones`() {
        val output = """
            Filesystem 1K-blocks Used Available Use% Mounted on
            /dev/block/dm-0 8,388,608 4,194,304 4,194,304 50% /data
            /dev/block/dm-1 2097152 1048576 1048576 50% /data
        """.trimIndent()

        assertEquals(1048576L * kib, parseDfAvailableBytes(output))
    }

    @Test
    fun `empty and blank output is unknown`() {
        assertNull(parseDfAvailableBytes(""))
        assertNull(parseDfAvailableBytes("\n\n   \n"))
    }

    @Test
    fun `several paths report the smallest available figure`() {
        val output = """
            Filesystem 1K-blocks Used Available Use% Mounted on
            /dev/block/dm-0 8388608 4194304 8388608 50% /data
            /dev/block/dm-1 2097152 1048576 1048576 50% /data
            /dev/block/dm-2 4096000 1000 4095000 1% /data/local/tmp
        """.trimIndent()

        // The largest row comes first: the answer is the minimum, not the first or last.
        assertEquals(1048576L * kib, parseDfAvailableBytes(output))
    }

    @Test
    fun `windows line endings are parsed`() {
        val output = "Filesystem 1K-blocks Used Available Use% Mounted on\r\n" +
            "/dev/block/dm-0 1000 200 800 20% /data\r\n"

        assertEquals(800L * kib, parseDfAvailableBytes(output))
    }

    @Test
    fun `impossible block counts are skipped`() {
        val output = """
            Filesystem 1K-blocks Used Available Use% Mounted on
            /dev/block/dm-0 1000 200 9007199254740992 0% /data
            /dev/block/dm-1 1000 200 -1 0% /data
            /dev/block/dm-2 1000 200 1024 0% /data
        """.trimIndent()

        // 9007199254740992 KiB would overflow when multiplied by 1024, and -1 is not a size.
        assertEquals(1024L * kib, parseDfAvailableBytes(output))
    }
}
