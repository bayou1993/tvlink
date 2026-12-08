package com.tvtools.app.ui.tools

import java.util.Locale
import kotlin.math.max

enum class InstallStage { PREPARING, SENDING, VERIFYING, INSTALLING, DONE, FAILED }

/** State of an APK install shown in the Tools tab. */
data class InstallProgress(
    val title: String,
    val packageName: String? = null,
    val versionName: String? = null,
    /** Previewed before the upload; null until the TV has been asked about the package. */
    val kind: InstallKind? = null,
    val installedVersionCode: Long? = null,
    val installedVersionName: String? = null,
    val totalBytes: Long = 0,
    val doneBytes: Long = 0,
    val stage: InstallStage = InstallStage.PREPARING,
    val startedAtMs: Long = System.currentTimeMillis(),
    val error: String? = null,
) {
    val percent: Int get() = installPercent(doneBytes, totalBytes)
    val bytesPerSecond: Long get() = installBytesPerSecond(doneBytes, System.currentTimeMillis() - startedAtMs)
    val etaSeconds: Long? get() = installEtaSeconds(totalBytes, doneBytes, bytesPerSecond)
    val isFinished: Boolean get() = stage == InstallStage.DONE || stage == InstallStage.FAILED
}

internal fun installPercent(done: Long, total: Long): Int =
    if (total <= 0L) 0 else ((done.coerceIn(0L, total) * 100) / total).toInt().coerceIn(0, 100)

internal fun installBytesPerSecond(done: Long, elapsedMs: Long): Long =
    if (done <= 0L || elapsedMs <= 0L) 0 else max(0L, done * 1000 / elapsedMs)

internal fun installEtaSeconds(total: Long, done: Long, bytesPerSecond: Long): Long? {
    if (total <= 0L || done >= total || bytesPerSecond <= 0L) return null
    val remaining = total - done
    return (remaining + bytesPerSecond - 1) / bytesPerSecond
}

/** Headroom kept free on the TV beyond the APK size so `pm install` can unpack. */
internal const val INSTALL_SPACE_MARGIN_BYTES: Long = 32L * 1024L * 1024L

/**
 * Free bytes an install of [apkBytes] should leave on the TV, margin included.
 * The staged copy in /data/local/tmp and the unpacked copy under /data/app coexist, so
 * the APK is counted twice.
 */
internal fun installRequiredBytes(
    apkBytes: Long,
    margin: Long = INSTALL_SPACE_MARGIN_BYTES,
): Long = apkBytes.coerceAtLeast(0L) * 2 + margin.coerceAtLeast(0L)

/** An unknown [freeBytes] never blocks an install; only a known shortfall does. */
internal fun installHasRoom(
    apkBytes: Long,
    freeBytes: Long?,
    margin: Long = INSTALL_SPACE_MARGIN_BYTES,
): Boolean = freeBytes == null || freeBytes >= installRequiredBytes(apkBytes, margin)

/** Why `pm install` failed, derived from its output so the UI can explain it. */
enum class InstallFailureKind { STORAGE, SIGNATURE, DOWNGRADE, INVALID_APK, CONFLICT, UNKNOWN }

/**
 * Classifies the most common `pm install` failures. Order matters: a signature
 * clash is reported as `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, which is also a
 * package conflict, so it is matched before the conflict codes.
 */
internal fun classifyInstallFailure(rawOutput: String): InstallFailureKind {
    // Locale-independent: a Turkish locale maps "I" to "ı" and would hide the codes.
    val text = rawOutput.lowercase(Locale.ROOT)
    return when {
        text.contains("insufficient_storage") ||
            text.contains("no space left") ||
            text.contains("not enough space") -> InstallFailureKind.STORAGE

        text.contains("inconsistent_certificates") ||
            text.contains("update_incompatible") ||
            text.contains("shared_user_incompatible") ||
            text.contains("signatures do not match") ||
            text.contains("signature mismatch") -> InstallFailureKind.SIGNATURE

        text.contains("version_downgrade") ||
            text.contains("downgrade") -> InstallFailureKind.DOWNGRADE

        text.contains("invalid_apk") ||
            text.contains("parse_failed") ||
            text.contains("not_apk") ||
            text.contains("failed to parse") ||
            text.contains("invalid file") -> InstallFailureKind.INVALID_APK

        text.contains("already_exists") ||
            text.contains("conflicting_provider") ||
            text.contains("duplicate_permission") ||
            text.contains("uid_changed") -> InstallFailureKind.CONFLICT

        else -> InstallFailureKind.UNKNOWN
    }
}

