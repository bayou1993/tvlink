package com.tvtools.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebloatSafetyTest {

    @Test
    fun `protects core Android packages`() {
        val core = listOf(
            "android", "com.android.systemui", "com.android.settings",
            "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.android.shell", "com.android.bluetooth", "com.android.phone",
            "com.android.providers.settings", "com.google.android.gms", "com.google.android.gsf",
        )
        core.forEach { pkg ->
            assertTrue("$pkg must be protected", DebloatSafety.isProtected(pkg))
            assertEquals("$pkg must be CORE", DebloatRisk.CORE, DebloatSafety.riskOf(pkg))
        }
        assertEquals(13, core.size)
    }

    @Test
    fun `treats known launchers as home and protected`() {
        val launchers = listOf(
            "com.google.android.tvlauncher",
            "com.google.android.apps.tv.launcherx",
            "com.google.android.leanbacklauncher",
            "com.mitv.tvhome",
            "com.droidlogic.mboxlauncher",
            "com.iwedia.ui.rjio.launcher.reliance",
        )
        launchers.forEach { pkg ->
            assertEquals("$pkg must be HOME", DebloatRisk.HOME, DebloatSafety.riskOf(pkg))
            assertTrue("$pkg must be protected", DebloatSafety.isProtected(pkg))
        }
        assertEquals(6, launchers.size)
    }

    @Test
    fun `flags setup input remote tuner and vending packages as caution`() {
        val caution = listOf(
            "com.example.launcherx", "com.example.setupwizard",
            "com.example.inputmethod", "com.example.keyboard",
            "com.example.remoteservice", "com.example.bluetooth",
            "com.example.audiofx", "com.example.tvinput",
            "com.example.tuner", "com.example.settings", "com.example.vending",
        )
        caution.forEach { pkg ->
            assertEquals("$pkg must be CAUTION", DebloatRisk.CAUTION, DebloatSafety.riskOf(pkg))
            assertFalse("$pkg is not protected", DebloatSafety.isProtected(pkg))
        }
        assertEquals(11, caution.size)
    }

    @Test
    fun `leaves ordinary vendor bloat as safe and unprotected`() {
        val safe = listOf("com.jio.stbadservice", "com.amazon.tv.acr", "com.miui.tv.analytics")
        safe.forEach { pkg ->
            assertEquals("$pkg must be SAFE", DebloatRisk.SAFE, DebloatSafety.riskOf(pkg))
            assertFalse(DebloatSafety.isProtected(pkg))
        }
    }

    @Test
    fun `exposes a distinct reason for every risk level`() {
        val reasons = DebloatRisk.values().map { risk ->
            val pkg = when (risk) {
                DebloatRisk.SAFE -> "com.jio.stbadservice"
                DebloatRisk.CAUTION -> "com.example.setupwizard"
                DebloatRisk.CORE -> "com.android.systemui"
                DebloatRisk.HOME -> "com.google.android.tvlauncher"
            }
            DebloatSafety.reasonFor(pkg)
        }
        assertEquals(4, reasons.toSet().size)
        assertNotEquals(reasons[0], reasons[1])
        assertNotEquals(reasons[1], reasons[2])
        assertNotEquals(reasons[2], reasons[3])
    }

    private fun record(
        pkg: String,
        action: String,
        success: Boolean,
        host: String? = null,
    ) = DebloatRecord(
        packageName = pkg,
        label = null,
        listId = "jio-stb-c200a",
        action = action,
        atMs = 1L,
        success = success,
        host = host,
    )

    @Test
    fun `restore set uses the last action and skips failures`() {
        val history = listOf(
            record("com.a", "DISABLED", true),
            record("com.a", "ENABLED", true),
            record("com.b", "DISABLED", false),
            record("com.b", "DISABLED", true),
            record("com.c", "DISABLED", false),
            record("com.d", "DISABLED", true),
            record("com.d", "ENABLED", false),
        )
        // com.d stays disabled even though the re-enable failed.
        assertEquals(listOf("com.b", "com.d"), packagesToRestore(history))
        assertTrue(packagesToRestore(emptyList()).isEmpty())
    }

    @Test
    fun `the live home package is protected whatever its name`() {
        assertTrue(isHomePackage("com.vendor.launcher", "com.vendor.launcher"))
        assertFalse(isHomePackage("com.vendor.launcher", "com.other.launcher"))
        assertFalse(isHomePackage("com.vendor.launcher", null))
        assertFalse(isHomePackage("com.vendor.launcher", "  "))
    }

    @Test
    fun `history is scoped to the current TV`() {
        val records = listOf(
            record("com.a", "DISABLED", true, host = "tv-a"),
            record("com.b", "DISABLED", true, host = "tv-b"),
            record("com.c", "DISABLED", true, host = null),
        )
        assertEquals(
            listOf("com.b", "com.c"),
            recordsForHost(records, "tv-b").map { it.packageName },
        )
        assertEquals(
            listOf("com.a", "com.c"),
            recordsForHost(records, "tv-a").map { it.packageName },
        )
    }

    @Test
    fun `restore set keeps successful disables in their first seen order`() {
        val history = listOf(
            record("com.first", "DISABLED", true),
            record("com.second", "DISABLED", true),
            record("com.first", "DISABLED", true),
        )
        assertEquals(listOf("com.first", "com.second"), packagesToRestore(history))
    }
}
