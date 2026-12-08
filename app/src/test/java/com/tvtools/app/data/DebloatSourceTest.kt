package com.tvtools.app.data

import com.tvtools.app.data.DebloatSource.hasDevicesArray
import com.tvtools.app.data.DebloatSource.isIndexUrl
import com.tvtools.app.data.DebloatSource.labelFor
import com.tvtools.app.data.DebloatSource.normalizeBaseUrl
import com.tvtools.app.data.DebloatSource.safeListFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM checks for the debloat source URL rules. No Android framework is used. */
class DebloatSourceTest {

    @Test
    fun normalizeKeepsAValidHttpsFolder() {
        assertEquals(
            "https://raw.githubusercontent.com/acme/tv-lists/main/debloat/",
            normalizeBaseUrl("https://raw.githubusercontent.com/acme/tv-lists/main/debloat/"),
        )
    }

    @Test
    fun normalizeTrimsWhitespace() {
        assertEquals(
            "https://example.com/lists/",
            normalizeBaseUrl("  https://example.com/lists/  "),
        )
        assertEquals(
            "https://example.com/",
            normalizeBaseUrl("\thttps://example.com\t"),
        )
    }

    @Test
    fun normalizeAppendsMissingTrailingSlash() {
        assertEquals("https://example.com/lists/", normalizeBaseUrl("https://example.com/lists"))
        assertEquals("https://example.com/", normalizeBaseUrl("https://example.com"))
    }

    @Test
    fun normalizeStripsIndexJsonFilename() {
        assertEquals(
            "https://example.com/lists/",
            normalizeBaseUrl("https://example.com/lists/index.json"),
        )
        assertEquals(
            "https://example.com/lists/",
            normalizeBaseUrl("https://example.com/lists/INDEX.JSON"),
        )
    }

    @Test
    fun normalizeIgnoresQueryAndFragmentAfterIndexFile() {
        assertEquals(
            "https://example.com/lists/",
            normalizeBaseUrl("https://example.com/lists/index.json?raw=1#readme"),
        )
    }

    @Test
    fun normalizeRejectsHttp() {
        assertNull(normalizeBaseUrl("http://example.com/lists/"))
        assertNull(normalizeBaseUrl("http://example.com/lists/index.json"))
    }

    @Test
    fun normalizeRejectsBlankInput() {
        assertNull(normalizeBaseUrl(""))
        assertNull(normalizeBaseUrl("   "))
    }

    @Test
    fun normalizeRejectsOtherSchemes() {
        assertNull(normalizeBaseUrl("ftp://example.com/lists/"))
        assertNull(normalizeBaseUrl("file:///sdcard/lists/"))
    }

    @Test
    fun normalizeRejectsMissingHost() {
        assertNull(normalizeBaseUrl("https:///lists/"))
    }

    @Test
    fun normalizeRejectsMalformedHost() {
        assertNull(normalizeBaseUrl("https://bad host/lists/"))
    }

    @Test
    fun normalizeKeepsExplicitPortAndLowercasesScheme() {
        assertEquals(
            "https://example.com:8443/lists/",
            normalizeBaseUrl("https://example.com:8443/lists"),
        )
        assertEquals(
            "https://example.com/lists/",
            normalizeBaseUrl("HTTPS://example.com/lists"),
        )
    }

    @Test
    fun isIndexUrlOnlyMatchesTheIndexFilename() {
        assertTrue(isIndexUrl("https://example.com/lists/index.json"))
        assertTrue(isIndexUrl("https://example.com/lists/INDEX.JSON"))
        assertFalse(isIndexUrl("https://example.com/lists/"))
        assertFalse(isIndexUrl("https://example.com/index.json.bak"))
        assertFalse(isIndexUrl("not a url"))
    }

    @Test
    fun shapeGuardAcceptsMinimalIndexAndRejectsMissingDevices() {
        assertTrue(hasDevicesArray("{\"version\":1,\"devices\":[{\"id\":\"tv\"}]}"))
        assertFalse(hasDevicesArray("{\"version\":1,\"source\":\"Someone\"}"))
    }

    @Test
    fun safeListFileRejectsTraversal() {
        assertTrue(safeListFile("some-tv.txt"))
        assertFalse(safeListFile("../secrets.txt"))
        assertFalse(safeListFile("sub/list.txt"))
        assertFalse(safeListFile(""))
    }

    @Test
    fun labelForUsesTheHost() {
        assertEquals("example.com", labelFor("https://example.com/lists/"))
        assertEquals("raw.githubusercontent.com", labelFor("https://raw.githubusercontent.com/a/b/main/"))
    }
}
