package com.tvtools.app.adb

import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks the marker-delimited output of the single-call device-info shell command. */
class DeviceInfoParserTest {

    private val combined = """
        __PROPS__
        SHIELD Android TV
        NVIDIA
        11
        arm64-v8a
        __MEM__
        MemTotal:        3774872 kB
        MemFree:          524288 kB
        MemAvailable:    2097152 kB
        Buffers:           131072 kB
        __DF__
        Filesystem       1K-blocks    Used Available Use% Mounted on
        /dev/block/dm-0    12582912 6291456   6291456  50% /data
        __CPU1__
        cpu  1000 200 300 4000 100 20 30 0 0 0
        __CPU2__
        cpu  1100 220 330 4300 110 22 33 0 0 0
        __NET__
        Inter-|   Receive                                                |  Transmit
         face |bytes    packets errs drop fifo frame compressed multicast|bytes    packets errs drop fifo colls carrier compressed
            lo: 99999999 100 0 0 0 0 0 0 99999999 100 0 0 0 0 0 0
          wlan0: 104857600 5000 0 0 0 0 0 0 52428800 4000 0 0 0 0 0 0
           eth0: 1234 10 0 0 0 0 0 0 5678 20 0 0 0 0 0 0
        __UP__
        12345.67 67890.12
    """.trimIndent()

    @Test
    fun `all sections are parsed from one round-trip`() {
        val s = parseStatsOutput(combined)

        assertEquals("SHIELD Android TV", s.model)
        assertEquals("NVIDIA", s.brand)
        assertEquals("11", s.androidVersion)
        assertEquals("arm64-v8a", s.abi)
        assertEquals(3774872L * 1024, s.ramTotal)
        assertEquals(2097152L * 1024, s.ramAvailable)
        assertEquals(12582912L * 1024, s.storageTotal)
        assertEquals(6291456L * 1024, s.storageUsed)
        // (465 total jiffies - 310 idle) / 465 = 33%
        assertEquals(33, s.cpuUsagePercent)
        assertEquals(104_858_834L, s.netRxBytes)
        assertEquals(52_434_478L, s.netTxBytes)
        assertEquals(12345L, s.uptimeSeconds)
    }

    @Test
    fun `CRLF output from the shell is accepted`() {
        val s = parseStatsOutput(combined.replace("\n", "\r\n"))

        assertEquals("SHIELD Android TV", s.model)
        assertEquals(2097152L * 1024, s.ramAvailable)
        assertEquals(33, s.cpuUsagePercent)
        assertEquals(12345L, s.uptimeSeconds)
    }

    @Test
    fun `blank sections give defaults instead of throwing`() {
        val output = "__PROPS__\r\n\r\n__MEM__\r\n__DF__\r\n__CPU1__\r\n" +
            "__CPU2__\r\n__NET__\r\n__UP__\r\n"
        val s = parseStatsOutput(output)

        assertEquals("Android TV", s.model)
        assertEquals("", s.brand)
        assertEquals(0L, s.ramTotal)
        assertEquals(0L, s.storageTotal)
        assertEquals(0, s.cpuUsagePercent)
        assertEquals(0L, s.netRxBytes)
        assertEquals(0L, s.uptimeSeconds)
    }

    @Test
    fun `unparseable CPU samples yield zero usage`() {
        val identical = combined.replace(
            "cpu  1100 220 330 4300 110 22 33 0 0 0",
            "cpu  1000 200 300 4000 100 20 30 0 0 0",
        )
        assertEquals(0, parseStatsOutput(identical).cpuUsagePercent)

        val garbage = combined
            .replace("cpu  1000 200 300 4000 100 20 30 0 0 0", "cpu  a b c d e f g")
            .replace("cpu  1100 220 330 4300 110 22 33 0 0 0", "cpu  x y z")
        assertEquals(0, parseStatsOutput(garbage).cpuUsagePercent)
    }

    @Test
    fun `df header without a data row produces no storage totals`() {
        val noDfRow = combined.lines()
            .filterNot { it.trimStart().startsWith("/dev/block/dm-0") }
            .joinToString("\n")
        val s = parseStatsOutput(noDfRow)

        assertEquals(0L, s.storageTotal)
        assertEquals(0L, s.storageUsed)
        // A bad df section does not discard the other sections.
        assertEquals("SHIELD Android TV", s.model)
        assertEquals(2097152L * 1024, s.ramAvailable)
    }

    @Test
    fun `missing sections do not discard the ones that arrived`() {
        val s = parseStatsOutput(combined.substringBefore("__NET__"))

        assertEquals(0L, s.netRxBytes)
        assertEquals(0L, s.netTxBytes)
        assertEquals(0L, s.uptimeSeconds)
        assertEquals(33, s.cpuUsagePercent)
        assertEquals("arm64-v8a", s.abi)
    }

    @Test
    fun `output without markers parses as empty stats`() {
        val s = parseStatsOutput("SHIELD Android TV\nMemTotal: 100 kB\n")

        assertEquals("", s.brand)
        assertEquals(0L, s.ramTotal)
        assertEquals(0, s.cpuUsagePercent)
    }

    @Test
    fun `blank property line keeps later props in position`() {
        val s = parseStatsOutput(combined.replace("NVIDIA", ""))

        assertEquals("SHIELD Android TV", s.model)
        assertEquals("", s.brand)
        assertEquals("11", s.androidVersion)
        assertEquals("arm64-v8a", s.abi)
    }

    @Test
    fun `loopback traffic is excluded from network totals`() {
        val s = parseStatsOutput(combined)

        assertEquals(104_858_834L, s.netRxBytes)
        assertEquals(52_434_478L, s.netTxBytes)
    }
}
