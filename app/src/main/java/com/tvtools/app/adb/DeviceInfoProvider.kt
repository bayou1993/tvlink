package com.tvtools.app.adb

import com.tvtools.app.data.DeviceStats
import kotlinx.coroutines.delay

private const val MARK_PROPS = "__PROPS__"
private const val MARK_MEM = "__MEM__"
private const val MARK_DF = "__DF__"
private const val MARK_CPU1 = "__CPU1__"
private const val MARK_CPU2 = "__CPU2__"
private const val MARK_NET = "__NET__"
private const val MARK_UP = "__UP__"

private val SECTION_MARKERS = listOf(MARK_PROPS, MARK_MEM, MARK_DF, MARK_CPU1, MARK_CPU2, MARK_NET, MARK_UP)

/** One shell round-trip, including both CPU samples for the usage delta. */
private const val STATS_COMMAND =
    "echo __PROPS__; getprop ro.product.model; getprop ro.product.brand; " +
        "getprop ro.build.version.release; getprop ro.product.cpu.abi; " +
        "echo __MEM__; cat /proc/meminfo; " +
        "echo __DF__; df -k /sdcard 2>/dev/null || df -k /data; " +
        "echo __CPU1__; head -1 /proc/stat; sleep 0.2; " +
        "echo __CPU2__; head -1 /proc/stat; " +
        "echo __NET__; cat /proc/net/dev; " +
        "echo __UP__; cat /proc/uptime"

private const val PROPS_COMMAND =
    "getprop ro.product.model; getprop ro.product.brand; " +
        "getprop ro.build.version.release; getprop ro.product.cpu.abi"

/** Collects and parses device statistics from shell commands. */
class DeviceInfoProvider(private val adb: AdbClient) {

    private var lastCpuLine: String? = null

    suspend fun getStats(): DeviceStats {
        val output = adb.exec(STATS_COMMAND, timeoutMs = 20_000)
        val lines = output.replace("\r\n", "\n").lines()
        // Older shells may not echo the markers at all; keep the original path there.
        if (lines.none { it.trim() in SECTION_MARKERS }) return legacyStats()
        return parseStatsOutput(output)
    }

    /** The old sequential path, reserved for shells without marker support. */
    private suspend fun legacyStats(): DeviceStats {
        val props = adb.exec(PROPS_COMMAND).replace("\r\n", "\n").split("\n")
        val (ramTotal, ramAvail) = parseMeminfo(adb.exec("cat /proc/meminfo"))
        val (storageTotal, storageUsed) = parseDf(adb.exec("df -k /sdcard 2>/dev/null || df -k /data"))
        val cpu = readCpuUsage()
        val (rx, tx) = parseNetDev(adb.exec("cat /proc/net/dev"))
        val uptime = adb.exec("cat /proc/uptime").trim().substringBefore(' ').toDoubleOrNull()?.toLong() ?: 0L
        return assemble(props, ramTotal, ramAvail, storageTotal, storageUsed, cpu, rx, tx, uptime)
    }

    private suspend fun readCpuUsage(): Int {
        val line = adb.exec("cat /proc/stat").replace("\r\n", "\n")
            .lineSequence().firstOrNull { it.startsWith("cpu ") } ?: return 0
        val prev = lastCpuLine
        lastCpuLine = line
        if (prev == null) {
            delay(400)
            val line2 = adb.exec("cat /proc/stat").replace("\r\n", "\n")
                .lineSequence().firstOrNull { it.startsWith("cpu ") } ?: return 0
            return cpuDelta(prev = line, curr = line2).also { lastCpuLine = line2 }
        }
        return cpuDelta(prev, line)
    }
}

/**
 * Pure parser for the marked single-call output. Missing or blank sections,
 * CRLF line endings and bad CPU samples all yield defaults rather than throwing.
 */
internal fun parseStatsOutput(text: String): DeviceStats {
    val lines = text.replace("\r\n", "\n").lines()

    fun section(marker: String): List<String>? {
        val start = lines.indexOfFirst { it.trim() == marker }
        if (start < 0) return null
        val end = (start + 1 until lines.size).firstOrNull { lines[it].trim() in SECTION_MARKERS } ?: lines.size
        return lines.subList(start + 1, end)
    }

    val props = section(MARK_PROPS) ?: emptyList()
    val (ramTotal, ramAvail) = section(MARK_MEM)?.joinToString("\n")
        ?.let(::parseMeminfo) ?: (0L to 0L)
    val (storageTotal, storageUsed) = section(MARK_DF)?.joinToString("\n")
        ?.let(::parseDf) ?: (0L to 0L)
    val cpu1 = section(MARK_CPU1)?.firstOrNull { it.trim().startsWith("cpu ") }?.trim()
    val cpu2 = section(MARK_CPU2)?.firstOrNull { it.trim().startsWith("cpu ") }?.trim()
    val cpu = if (cpu1 != null && cpu2 != null) cpuDelta(cpu1, cpu2) else 0
    val (rx, tx) = section(MARK_NET)?.joinToString("\n")
        ?.let(::parseNetDev) ?: (0L to 0L)
    val uptime = section(MARK_UP)
        ?.mapNotNull { it.trim().substringBefore(' ').toDoubleOrNull()?.toLong() }
        ?.firstOrNull() ?: 0L

    return assemble(props, ramTotal, ramAvail, storageTotal, storageUsed, cpu, rx, tx, uptime)
}

private fun assemble(
    props: List<String>,
    ramTotal: Long,
    ramAvail: Long,
    storageTotal: Long,
    storageUsed: Long,
    cpu: Int,
    rx: Long,
    tx: Long,
    uptime: Long,
): DeviceStats = DeviceStats(
    model = props.getOrNull(0)?.trim().orEmpty().ifBlank { "Android TV" },
    brand = props.getOrNull(1)?.trim().orEmpty(),
    androidVersion = props.getOrNull(2)?.trim().orEmpty(),
    abi = props.getOrNull(3)?.trim().orEmpty(),
    storageTotal = storageTotal,
    storageUsed = storageUsed,
    ramTotal = ramTotal,
    ramAvailable = ramAvail,
    cpuUsagePercent = cpu,
    netRxBytes = rx,
    netTxBytes = tx,
    uptimeSeconds = uptime,
)

private fun parseMeminfo(text: String): Pair<Long, Long> {
    var total = 0L
    var avail = 0L
    text.replace("\r\n", "\n").lineSequence().forEach { line ->
        val parts = line.split(Regex("\\s+"))
        if (parts.size >= 2) {
            val kb = parts[1].toLongOrNull()?.times(1024) ?: return@forEach
            when {
                line.startsWith("MemTotal") -> total = kb
                line.startsWith("MemAvailable") -> avail = kb
            }
        }
    }
    return total to avail
}

private fun parseDf(text: String): Pair<Long, Long> {
    val line = text.replace("\r\n", "\n").lines().lastOrNull { it.isNotBlank() } ?: return 0L to 0L
    val p = line.split(Regex("\\s+"))
    // Filesystem 1K-blocks Used Available Use% Mounted
    val total = (p.getOrNull(1)?.toLongOrNull() ?: 0L) * 1024
    val used = (p.getOrNull(2)?.toLongOrNull() ?: 0L) * 1024
    return total to used
}

private fun cpuDelta(prev: String, curr: String): Int {
    fun parts(l: String) = l.split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
    val a = parts(prev); val b = parts(curr)
    if (a.size < 4 || b.size < 4) return 0
    val idleA = a.getOrElse(3) { 0 } + a.getOrElse(4) { 0 }
    val idleB = b.getOrElse(3) { 0 } + b.getOrElse(4) { 0 }
    val totalA = a.sum(); val totalB = b.sum()
    val dTotal = totalB - totalA
    val dIdle = idleB - idleA
    if (dTotal <= 0) return 0
    return ((dTotal - dIdle).coerceAtLeast(0) * 100 / dTotal).toInt().coerceIn(0, 100)
}

private fun parseNetDev(text: String): Pair<Long, Long> {
    var rx = 0L
    var tx = 0L
    text.replace("\r\n", "\n").lineSequence().forEach { line ->
        val idx = line.indexOf(':')
        if (idx < 0) return@forEach
        val iface = line.substring(0, idx).trim()
        if (iface == "lo") return@forEach
        val f = line.substring(idx + 1).trim().split(Regex("\\s+"))
        rx += f.getOrNull(0)?.toLongOrNull() ?: 0
        tx += f.getOrNull(8)?.toLongOrNull() ?: 0
    }
    return rx to tx
}
