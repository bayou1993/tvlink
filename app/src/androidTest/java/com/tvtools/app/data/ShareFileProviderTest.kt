package com.tvtools.app.data

import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShareFileProviderTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val authority = "${context.packageName}.fileprovider"

    @Test
    fun intentionalSharePathsHaveUris() {
        val paths = mapOf(
            File(context.cacheDir, "share/qr-camera/sample.jpg") to "qr-camera",
            File(context.cacheDir, "share/screenshot/sample.png") to "screenshot-share",
            File(context.cacheDir, "share/backup-export/sample.tvtools") to "backup-export",
            File(context.filesDir, "screenshots/sample.png") to "screenshots",
        )
        for ((file, root) in paths) {
            val uri = FileProvider.getUriForFile(context, authority, file)
            assertEquals(authority, uri.authority)
            assertEquals(root, uri.pathSegments.first())
        }
    }

    @Test
    fun privatePathsFallOutsideShareRoots() {
        val paths = listOf(
            File(context.cacheDir, "updates/candidate.apk"),
            File(context.cacheDir, "share/screenshot/../../sibling.txt"),
            File(context.filesDir, "diagnostics/last-crash-summary-v1.txt"),
            File(context.filesDir, "adbkeys/adb_key.pk8"),
            File(context.noBackupFilesDir, "diagnostic-exports/report.zip"),
        )
        for (file in paths) {
            assertThrows(IllegalArgumentException::class.java) {
                FileProvider.getUriForFile(context, authority, file)
            }
        }
        val provider = checkNotNull(context.packageManager.resolveContentProvider(authority, 0))
        assertFalse(provider.exported)
        assertTrue(provider.grantUriPermissions)
    }
}
