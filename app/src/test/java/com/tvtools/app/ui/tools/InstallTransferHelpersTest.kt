package com.tvtools.app.ui.tools

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The install preflight, the `pm install` failure explainer and the in-memory
 * "recent installs" list. These sit between a user tapping Install and the TV
 * either accepting or rejecting the APK, so the boundaries here decide whether a
 * good install is blocked and whether a failure is explained correctly.
 */
class InstallTransferHelpersTest {

    // ---------------- space preflight ----------------

    @Test
    fun `required space is the apk plus the default headroom`() {
        assertEquals(32L * 1024L * 1024L, INSTALL_SPACE_MARGIN_BYTES)
        assertEquals(2000L + INSTALL_SPACE_MARGIN_BYTES, installRequiredBytes(1000L))
    }

    @Test
    fun `required space takes an explicit margin`() {
        assertEquals(250L, installRequiredBytes(100L, 50L))
        assertEquals(200L, installRequiredBytes(100L, 0L))
        assertEquals(0L, installRequiredBytes(0L, 0L))
    }

    @Test
    fun `negative sizes never drag the requirement below zero`() {
        assertEquals(0L, installRequiredBytes(-10L, 0L))
        assertEquals(0L, installRequiredBytes(-10L, -5L))
        assertEquals(20L, installRequiredBytes(10L, -5L))
    }

    @Test
    fun `unknown free space never blocks an install`() {
        // A TV that cannot report `df` must not turn a good install into a refusal.
        assertTrue(installHasRoom(500L, null))
        assertTrue(installHasRoom(Long.MAX_VALUE, null))
        assertTrue(installHasRoom(500L, null, margin = 0L))
    }

    @Test
    fun `exactly the required free space is enough`() {
        assertTrue(installHasRoom(100L, 200L, margin = 0L))
        assertFalse(installHasRoom(100L, 199L, margin = 0L))
    }

    @Test
    fun `the default margin is part of the boundary`() {
        val required = installRequiredBytes(100L)

        assertTrue(installHasRoom(100L, required))
        assertFalse(installHasRoom(100L, required - 1))
    }

    @Test
    fun `negative free space blocks while a zero-byte apk needs nothing`() {
        assertTrue(installHasRoom(0L, 0L, margin = 0L))
        assertFalse(installHasRoom(0L, -1L, margin = 0L))
        assertFalse(installHasRoom(100L, -1L))
        assertTrue(installHasRoom(-100L, 0L, margin = 0L))
    }

    // ---------------- failure classification ----------------

    @Test
    fun `storage failures are recognised in every shell spelling`() {
        assertEquals(
            InstallFailureKind.STORAGE,
            classifyInstallFailure("Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]"),
        )
        assertEquals(
            InstallFailureKind.STORAGE,
            classifyInstallFailure("cp: write error: No space left on device"),
        )
        assertEquals(
            InstallFailureKind.STORAGE,
            classifyInstallFailure("java.io.IOException: not enough space to stage the apk"),
        )
    }

    @Test
    fun `signature failures are recognised`() {
        listOf(
            "Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package com.example.app]",
            "Failure [INSTALL_FAILED_INCONSISTENT_CERTIFICATES]",
            "Failure [INSTALL_FAILED_SHARED_USER_INCOMPATIBLE]",
            "Package com.example.app signatures do not match previously installed version",
            "signature mismatch for com.example.app",
        ).forEach { raw ->
            assertEquals(raw, InstallFailureKind.SIGNATURE, classifyInstallFailure(raw))
        }
    }

    @Test
    fun `downgrade failures are recognised`() {
        listOf(
            "Failure [INSTALL_FAILED_VERSION_DOWNGRADE]",
            "Downgrade detected: new version 5 is older than installed 6",
        ).forEach { raw ->
            assertEquals(raw, InstallFailureKind.DOWNGRADE, classifyInstallFailure(raw))
        }
    }

    @Test
    fun `invalid apk failures are recognised`() {
        listOf(
            "Failure [INSTALL_FAILED_INVALID_APK]",
            "Failure [INSTALL_PARSE_FAILED_NOT_APK]",
            "Failure [INSTALL_FAILED_INVALID_APK: Failed to parse /data/local/tmp/app.apk]",
            "Error: invalid file: /data/local/tmp/app.apk",
        ).forEach { raw ->
            assertEquals(raw, InstallFailureKind.INVALID_APK, classifyInstallFailure(raw))
        }
    }

    @Test
    fun `conflict failures are recognised`() {
        listOf(
            "Failure [INSTALL_FAILED_ALREADY_EXISTS]",
            "Failure [INSTALL_FAILED_CONFLICTING_PROVIDER]",
            "Failure [INSTALL_FAILED_DUPLICATE_PERMISSION]",
            "Failure [INSTALL_FAILED_UID_CHANGED]",
        ).forEach { raw ->
            assertEquals(raw, InstallFailureKind.CONFLICT, classifyInstallFailure(raw))
        }
    }

    @Test
    fun `a signature clash wins over the conflict code reported alongside it`() {
        // A signature clash is also a package conflict; the user needs the signature advice.
        assertEquals(
            InstallFailureKind.SIGNATURE,
            classifyInstallFailure(
                "Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE] (INSTALL_FAILED_ALREADY_EXISTS)",
            ),
        )
        assertEquals(
            InstallFailureKind.CONFLICT,
            classifyInstallFailure("Failure [INSTALL_FAILED_ALREADY_EXISTS]"),
        )
    }

    @Test
    fun `unknown output is unknown`() {
        assertEquals(InstallFailureKind.UNKNOWN, classifyInstallFailure(""))
        assertEquals(InstallFailureKind.UNKNOWN, classifyInstallFailure("Success"))
        assertEquals(
            InstallFailureKind.UNKNOWN,
            classifyInstallFailure("Failure [INSTALL_FAILED_INTERNAL_ERROR]"),
        )
    }

    @Test
    fun `classification ignores case`() {
        listOf(
            "Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]",
            "failure [install_failed_insufficient_storage]",
            "Install_Failed_Insufficient_Storage",
        ).forEach { raw ->
            assertEquals(raw, InstallFailureKind.STORAGE, classifyInstallFailure(raw))
        }
    }

    @Test
    fun `classification survives a Turkish default locale`() {
        // Turkish maps "I" to a dotless "ı", which would hide every INSTALL_FAILED_* code.
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))

            assertEquals(
                InstallFailureKind.SIGNATURE,
                classifyInstallFailure("Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]"),
            )
            assertEquals(
                InstallFailureKind.INVALID_APK,
                classifyInstallFailure("Failure [INSTALL_FAILED_INVALID_APK]"),
            )
            assertEquals(
                InstallFailureKind.STORAGE,
                classifyInstallFailure("Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]"),
            )
        } finally {
            Locale.setDefault(previous)
        }
    }

    // ---------------- recent installs ----------------

    private fun record(
        title: String,
        packageName: String? = "com.example.$title",
        finishedAtMs: Long = 0L,
        succeeded: Boolean = true,
    ) = InstallRecord(
        title = title,
        packageName = packageName,
        versionName = null,
        totalBytes = 0L,
        succeeded = succeeded,
        finishedAtMs = finishedAtMs,
    )

    @Test
    fun `the newest install goes on top`() {
        val current = listOf(record("first"), record("second"))

        val result = withInstallRecord(current, record("third"))

        assertEquals(listOf("third", "first", "second"), result.map { it.title })
    }

    @Test
    fun `an empty history starts with the new record`() {
        val result = withInstallRecord(emptyList(), record("only"))

        assertEquals(1, result.size)
        assertEquals("only", result.first().title)
    }

    @Test
    fun `retrying a package replaces its old row and moves it to the top`() {
        val old = record("Old title", packageName = "com.example.app", finishedAtMs = 1L)
        val other = record("other", packageName = "com.example.other", finishedAtMs = 2L)
        val retry = record("New title", packageName = "com.example.app", finishedAtMs = 3L, succeeded = false)

        val result = withInstallRecord(listOf(other, old), retry)

        assertEquals(listOf("New title", "other"), result.map { it.title })
        assertEquals(1, result.count { it.packageName == "com.example.app" })
        assertEquals(retry, result.first())
    }

    @Test
    fun `a record without a package falls back to its title`() {
        val failedCopy = record("broken.apk", packageName = null, finishedAtMs = 1L, succeeded = false)
        val kept = record("kept", packageName = "com.example.kept", finishedAtMs = 2L)
        val rebuilt = record("broken.apk", packageName = null, finishedAtMs = 3L, succeeded = true)

        val result = withInstallRecord(listOf(kept, failedCopy), rebuilt)

        assertEquals(listOf("broken.apk", "kept"), result.map { it.title })
        assertTrue("the retry replaces the failed copy", result.first().succeeded)
    }

    @Test
    fun `the history is capped and the oldest install is dropped`() {
        val current = (1..RECENT_INSTALL_LIMIT).map { record("app$it") }

        val result = withInstallRecord(current, record("app9"))

        assertEquals(RECENT_INSTALL_LIMIT, result.size)
        assertEquals(8, result.size)
        assertEquals("app9", result.first().title)
        assertEquals(
            listOf("app9", "app1", "app2", "app3", "app4", "app5", "app6", "app7"),
            result.map { it.title },
        )
    }

    @Test
    fun `a repeated install at the cap does not grow the list`() {
        val current = (1..RECENT_INSTALL_LIMIT).map { record("app$it") }

        val result = withInstallRecord(current, record("app3"))

        assertEquals(RECENT_INSTALL_LIMIT, result.size)
        assertEquals(1, result.count { it.title == "app3" })
        assertEquals("app3", result.first().title)
    }

    @Test
    fun `the limit is never zero or negative`() {
        assertEquals(1, withInstallRecord(emptyList(), record("a"), limit = 0).size)
        assertEquals(
            listOf("b"),
            withInstallRecord(listOf(record("a")), record("b"), limit = 0).map { it.title },
        )
        assertEquals(
            listOf("b"),
            withInstallRecord(listOf(record("a")), record("b"), limit = 1).map { it.title },
        )
        assertEquals(
            listOf("b", "a"),
            withInstallRecord(listOf(record("a")), record("b"), limit = 2).map { it.title },
        )
    }

    // ---------------- relative age ----------------

    private val second = 1_000L
    private val minute = 60 * second
    private val hour = 60 * minute
    private val day = 24 * hour
    private val now = 10 * day + 123_456L

    @Test
    fun `under a minute is just now`() {
        assertEquals(InstallAge(InstallAgeUnit.JUST_NOW, 0), installAge(now, now))
        assertEquals(InstallAge(InstallAgeUnit.JUST_NOW, 0), installAge(now, now - 59 * second))
        assertEquals(InstallAge(InstallAgeUnit.JUST_NOW, 0), installAge(now, now - 999))
    }

    @Test
    fun `one minute is counted in minutes and stops at fifty nine`() {
        assertEquals(InstallAge(InstallAgeUnit.MINUTES, 1), installAge(now, now - 60 * second))
        assertEquals(InstallAge(InstallAgeUnit.MINUTES, 1), installAge(now, now - minute - 59 * second))
        assertEquals(InstallAge(InstallAgeUnit.MINUTES, 59), installAge(now, now - 59 * minute))
        assertEquals(InstallAge(InstallAgeUnit.MINUTES, 59), installAge(now, now - 59 * minute - 59 * second))
    }

    @Test
    fun `an hour rolls over from minutes and stops at twenty three`() {
        assertEquals(InstallAge(InstallAgeUnit.HOURS, 1), installAge(now, now - 60 * minute))
        assertEquals(InstallAge(InstallAgeUnit.HOURS, 23), installAge(now, now - 23 * hour))
        assertEquals(InstallAge(InstallAgeUnit.HOURS, 23), installAge(now, now - 23 * hour - 59 * minute))
    }

    @Test
    fun `a day rolls over from hours`() {
        assertEquals(InstallAge(InstallAgeUnit.DAYS, 1), installAge(now, now - day))
        assertEquals(InstallAge(InstallAgeUnit.DAYS, 3), installAge(now, now - 3 * day - 5 * hour))
    }

    @Test
    fun `a timestamp in the future is clamped to now`() {
        // The TV clock can be ahead of the phone's; a negative age must not show up.
        assertEquals(InstallAge(InstallAgeUnit.JUST_NOW, 0), installAge(now, now + day))
        assertEquals(InstallAge(InstallAgeUnit.JUST_NOW, 0), installAge(0L, Long.MAX_VALUE))
        assertEquals(InstallAge(InstallAgeUnit.JUST_NOW, 0), installAge(now, now + 3 * day))
    }
}
