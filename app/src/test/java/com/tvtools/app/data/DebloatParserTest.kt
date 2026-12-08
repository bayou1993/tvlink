package com.tvtools.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebloatParserTest {

    @Test
    fun `parses groups and inline notes`() {
        val entries = parseDebloatList(
            listOf(
                "# Jio ads, telemetry and tracking",
                "com.jio.stbadservice",
                "com.jio.systemstats       # background sync",
                "",
                "# Background daemons and task killers",
                "com.jio.appoptimizer # persistent, keeps running",
            ).joinToString("\n"),
        )
        assertEquals(3, entries.size)
        assertEquals("com.jio.stbadservice", entries[0].packageName)
        assertEquals("Jio ads, telemetry and tracking", entries[0].group)
        assertNull(entries[0].note)
        assertEquals(DebloatRisk.SAFE, entries[0].risk)
        assertEquals("com.jio.systemstats", entries[1].packageName)
        assertEquals("background sync", entries[1].note)
        assertEquals("Jio ads, telemetry and tracking", entries[1].group)
        assertEquals("persistent, keeps running", entries[2].note)
        assertEquals("Background daemons and task killers", entries[2].group)
    }

    @Test
    fun `ignores prose comments and script instructions`() {
        val entries = parseDebloatList(
            listOf(
                "# Apply: TV_HOST=<ip> tools/disable.sh examples/x/debloat.txt",
                "# Undo: TV_HOST=<ip> tools/restore.sh examples/x/debloat.txt",
                "# Everything is DISABLED, not uninstalled.",
                "# Known quirks on this firmware:",
                "# Status: applied and rebooted",
                "# Kept on purpose (load-bearing, checked with dumpsys package)",
                "# Protected on this build (pm disable-user refuses)",
                "# What was tested after the reboot",
                "# Note: check the launcher first",
                "# Second unit: Xiaomi TV F Pro 32",
                "# Rebooted and checked twice",
                "# On the TV, open Settings",
                "# ! this line is a warning, not a heading",
                "# This is a long heading but still under sixty four characters",
                "com.example.kept",
            ).joinToString("\n"),
        )
        assertEquals(1, entries.size)
        assertEquals("com.example.kept", entries[0].packageName)
        assertEquals("This is a long heading but still under sixty four characters", entries[0].group)
    }

    @Test
    fun `skips invalid lines duplicates and blanks`() {
        val entries = parseDebloatList(
            listOf(
                "com.example.first",
                "com.example.first  # duplicate",
                "not a package",
                "9com.example.bad",
                "com..double.dot",
                "com",
                "   ",
                "#",
                "com.example.under_score",
                "com.example.second # note",
            ).joinToString("\n"),
        )
        assertEquals(3, entries.size)
        assertEquals("com.example.first", entries[0].packageName)
        assertEquals("com.example.under_score", entries[1].packageName)
        assertEquals("com.example.second", entries[2].packageName)
    }

    @Test
    fun `normalizes CRLF and trims whitespace`() {
        val text = "  # Ads  \r\n  com.example.ads \t # inline\r\n\r\ncom.example.other\r\n"
        val entries = parseDebloatList(text)
        assertEquals(2, entries.size)
        assertEquals("Ads", entries[0].group)
        assertEquals("inline", entries[0].note)
        assertEquals("com.example.other", entries[1].packageName)
        assertNull(entries[1].note)
    }

    @Test
    fun `empty and comment only files produce no entries`() {
        assertTrue(parseDebloatList("").isEmpty())
        assertTrue(parseDebloatList("   \n\r\n").isEmpty())
        assertTrue(parseDebloatList("# only a heading\n# Apply: whatever").isEmpty())
    }

    @Test
    fun `a bare hash is a section break and clears the group`() {
        val entries = parseDebloatList("# Ads\ncom.example.a\n#\ncom.example.b")
        assertEquals("Ads", entries[0].group)
        assertNull(entries[1].group)
    }

    @Test
    fun `a commented out package is data, not a heading`() {
        val entries = parseDebloatList(
            "# Ads\n# com.example.off # kept by the owner\ncom.example.on",
        )
        assertEquals("com.example.on", entries[0].packageName)
        assertNull(entries[0].group)
    }

    @Test
    fun `a long prose comment clears a stale heading`() {
        val long = "x".repeat(80)
        val entries = parseDebloatList("# Ads\n# $long\ncom.example.a")
        assertNull(entries[0].group)
    }

    @Test
    fun `assigns risks from the safety policy`() {
        val entries = parseDebloatList(
            listOf(
                "com.jio.stbadservice",
                "com.example.remoteservice",
                "com.android.settings",
                "com.google.android.tvlauncher",
            ).joinToString("\n"),
        )
        assertEquals(4, entries.size)
        assertEquals(DebloatRisk.SAFE, entries[0].risk)
        assertEquals(DebloatRisk.CAUTION, entries[1].risk)
        assertEquals(DebloatRisk.CORE, entries[2].risk)
        assertEquals(DebloatRisk.HOME, entries[3].risk)
    }
}
