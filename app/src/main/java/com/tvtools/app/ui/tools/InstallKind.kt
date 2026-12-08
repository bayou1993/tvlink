package com.tvtools.app.ui.tools

import android.os.SystemClock

/** What an APK would do to the copy already on the TV, shown before the upload. */
enum class InstallKind { NEW, UPDATE, REINSTALL, DOWNGRADE }

/**
 * An unknown version on either side must never block an install: only a known
 * lower incoming version is treated as a downgrade.
 */
internal fun classifyInstallKind(installedVersionCode: Long?, newVersionCode: Long?): InstallKind {
    val installed = installedVersionCode ?: return InstallKind.NEW
    val incoming = newVersionCode ?: return InstallKind.UPDATE
    return when {
        incoming < installed -> InstallKind.DOWNGRADE
        incoming == installed -> InstallKind.REINSTALL
        else -> InstallKind.UPDATE
    }
}

/**
 * Keeps a fast upload from flooding the UI with redraws. Time, whole percent
 * steps and megabyte steps each force an update on their own; [force] emits the
 * final byte count even when none of those thresholds moved.
 */
internal class ProgressThrottle(
    private val totalBytes: Long,
    private val now: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private var lastAt: Long? = null
    private var lastDone = 0L
    private var lastPercent = 0

    /** True when the caller should forward this progress value to onProgress. */
    fun shouldEmit(done: Long): Boolean {
        val percent = if (totalBytes > 0L) {
            ((done.coerceIn(0L, totalBytes) * 100) / totalBytes).toInt()
        } else 0
        val previous = lastAt
        if (previous == null) {
            remember(done, percent)
            return true
        }
        val percentMoved = percent - lastPercent >= 1
        val bytesMoved = done - lastDone >= ONE_MIB
        val timeMoved = now() - previous >= INTERVAL_MS
        if (percentMoved || bytesMoved || timeMoved) {
            remember(done, percent)
            return true
        }
        return false
    }

    /** Always emits, so the UI can finish at exactly 100 percent. */
    fun force(done: Long): Boolean {
        remember(done, if (totalBytes > 0L) 100 else 0)
        return true
    }

    private fun remember(done: Long, percent: Int) {
        lastAt = now()
        lastDone = done
        lastPercent = percent
    }

    private companion object {
        const val INTERVAL_MS = 120L
        const val ONE_MIB = 1024L * 1024L
    }
}
