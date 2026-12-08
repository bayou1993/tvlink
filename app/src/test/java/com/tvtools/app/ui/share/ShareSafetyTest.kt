package com.tvtools.app.ui.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareSafetyTest {
    @Test
    fun `ordinary file names keep their spaces and extensions`() {
        assertEquals("Holiday clip.mp4", safeSharedName("Holiday clip.mp4"))
        assertEquals("Demo App.APK", safeSharedName("Demo App.APK"))
    }

    @Test
    fun `only the final name survives provider path separators`() {
        assertEquals("clip.mp4", safeSharedName("Movies/clip.mp4"))
        assertEquals("clip.mp4", safeSharedName("Movies\\clip.mp4"))
        assertEquals("shared-file", safeSharedName("Movies/"))
    }

    @Test
    fun `control and punctuation characters are excluded from the outgoing name`() {
        assertEquals("clip_1.mp4", safeSharedName("clip#1!.mp4"))
        assertEquals("clip_1.mp4", safeSharedName("clip\n1.mp4"))
        assertEquals("shared-file", safeSharedName("..."))
        assertEquals("shared-file", safeSharedName(null))
    }

    @Test
    fun `long names retain a bounded extension`() {
        val name = safeSharedName("x".repeat(400) + ".mp4")
        assertEquals(120, name.length)
        assertTrue(name.endsWith(".mp4"))
        assertEquals("shared-file.mp4", safeSharedName("परीक्षण.mp4"))
    }

    @Test
    fun `only simple normalized MIME values are sent to the TV`() {
        assertEquals("video/mp4", safeSharedMime("Video/MP4"))
        assertEquals("application/vnd.android.package-archive",
            safeSharedMime("application/vnd.android.package-archive"))
        assertNull(safeSharedMime("video/mp4; charset=UTF-8"))
        assertNull(safeSharedMime("video/mp4\n"))
        assertNull(safeSharedMime("video"))
        assertNull(safeSharedMime(null))
    }
}
