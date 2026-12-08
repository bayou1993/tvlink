package com.tvtools.app.ui.tools

/** One finished install, shown in the compact "Recent installs" list. */
data class InstallRecord(
    val title: String,
    val packageName: String?,
    val versionName: String?,
    val totalBytes: Long,
    val succeeded: Boolean,
    val finishedAtMs: Long,
)

/** How many finished installs the Tools tab keeps in memory. */
internal const val RECENT_INSTALL_LIMIT = 8

/**
 * Newest-first list of finished installs with the newest [record] on top.
 *
 * Repeating an install of the same package (a retry, or a second attempt after
 * fixing the TV) replaces the older entry instead of growing the list twice.
 * Falls back to the title when `pm` never reported a package, so a failed copy
 * still only occupies one row.
 */
internal fun withInstallRecord(
    current: List<InstallRecord>,
    record: InstallRecord,
    limit: Int = RECENT_INSTALL_LIMIT,
): List<InstallRecord> {
    val key = record.packageName ?: record.title
    val previous = current.filterNot { (it.packageName ?: it.title) == key }
    return (listOf(record) + previous).take(limit.coerceAtLeast(1))
}

internal enum class InstallAgeUnit { JUST_NOW, MINUTES, HOURS, DAYS }

internal data class InstallAge(val unit: InstallAgeUnit, val count: Long)

/** Rounded age of an install, for the relative-time label. Clock skew is clamped to now. */
internal fun installAge(nowMs: Long, thenMs: Long): InstallAge {
    val elapsed = (nowMs - thenMs).coerceAtLeast(0L)
    val minutes = elapsed / 60_000L
    val hours = elapsed / 3_600_000L
    val days = elapsed / 86_400_000L
    return when {
        minutes < 1L -> InstallAge(InstallAgeUnit.JUST_NOW, 0)
        minutes < 60L -> InstallAge(InstallAgeUnit.MINUTES, minutes)
        hours < 24L -> InstallAge(InstallAgeUnit.HOURS, hours)
        else -> InstallAge(InstallAgeUnit.DAYS, days)
    }
}
