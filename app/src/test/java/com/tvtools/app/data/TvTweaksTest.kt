package com.tvtools.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the pure parsers and shell contracts used by the TV tweaks screen. */
class TvTweaksTest {

    private val marked = """
        __TVT_DNS__
        hostname
        __TVT_HOST__
        dns.adguard-dns.com
        __TVT_ANIM__
        0.5
        0.5
        0.5
        __TVT_ANDROID__
        11
    """.trimIndent()

    @Test
    fun `marked output yields dns host fast animations and android version`() {
        val dns = parsePrivateDns(marked)
        val animation = parseAnimationScales(marked)

        assertTrue(dns.first)
        assertEquals("dns.adguard-dns.com", dns.second)
        assertTrue(animation.first)
        assertEquals(Triple(0.5f, 0.5f, 0.5f), animation.second)
        assertEquals(11, parseAndroidMajor(marked))
    }

    @Test
    fun `CRLF from toybox is accepted`() {
        val output = marked.replace("\n", "\r\n")

        assertTrue(parsePrivateDns(output).first)
        assertEquals(Triple(0.5f, 0.5f, 0.5f), parseAnimationScales(output).second)
        assertEquals(11, parseAndroidMajor(output))
    }

    @Test
    fun `only hostname mode means private dns is on`() {
        assertFalse(parsePrivateDns(marked.replace("hostname", "off")).first)
        assertFalse(parsePrivateDns(marked.replace("hostname", "opportunistic")).first)
        assertFalse(parsePrivateDns(marked.replace("hostname", "automode")).first)
        assertTrue(parsePrivateDns(marked.replace("hostname", "HOSTNAME")).first)
    }

    @Test
    fun `blank or missing specifier falls back to the ad blocker host`() {
        val blankHost = marked.replace("dns.adguard-dns.com", "")
        assertEquals(true to "dns.adguard-dns.com", parsePrivateDns(blankHost))

        val missingSection = marked.substringBefore("__TVT_HOST__") + "__TVT_ANIM__\n0.5\n"
        assertEquals(true to "dns.adguard-dns.com", parsePrivateDns(missingSection))
    }

    @Test
    fun `plain sequential output still parses mode and host`() {
        val dns = parsePrivateDns("off\nsecurity.example.net\n")
        assertEquals(false to "security.example.net", dns)
        assertEquals(true to "dns.adguard-dns.com", parsePrivateDns("hostname\n"))
        assertEquals(false to "dns.adguard-dns.com", parsePrivateDns("\n\nopportunistic\n"))
    }

    @Test
    fun `blank lines between values do not shift the animation scales`() {
        val output = "__TVT_ANIM__\r\n\r\n0.5\r\n\r\n0.5\r\n0.5\r\n__TVT_ANDROID__\r\n10\r\n"

        assertTrue(parseAnimationScales(output).first)
        assertEquals(Triple(0.5f, 0.5f, 0.5f), parseAnimationScales(output).second)
        assertEquals(10, parseAndroidMajor(output))
    }

    @Test
    fun `normal and mixed scales are not reported as fast`() {
        val normal = parseAnimationScales("__TVT_ANIM__\n1.0\n1.0\n1.0\n")
        assertFalse(normal.first)
        assertEquals(Triple(1f, 1f, 1f), normal.second)

        val mixed = parseAnimationScales("__TVT_ANIM__\n0.5\n1.0\n0.5\n")
        assertFalse(mixed.first)
        assertEquals(Triple(0.5f, 1f, 0.5f), mixed.second)

        val partial = parseAnimationScales("__TVT_ANIM__\n0.5\n\n\n")
        assertFalse(partial.first)
        assertEquals(Triple(0.5f, 1f, 1f), partial.second)
    }

    @Test
    fun `garbage and missing scale lines default to normal speed`() {
        val garbage = parseAnimationScales("__TVT_ANIM__\nBad key\nnull\nxyz\n")
        assertFalse(garbage.first)
        assertEquals(Triple(1f, 1f, 1f), garbage.second)

        val empty = parseAnimationScales("__TVT_ANIM__\n\n")
        assertFalse(empty.first)
        assertEquals(Triple(1f, 1f, 1f), empty.second)
    }

    @Test
    fun `android major tolerates point releases and bad values`() {
        assertEquals(10, parseAndroidMajor("__TVT_ANDROID__\n10.1\n"))
        assertEquals(9, parseAndroidMajor("9\n"))
        assertNull(parseAndroidMajor("__TVT_ANDROID__\n\n"))
        assertNull(parseAndroidMajor("__TVT_ANDROID__\nunknown\n"))
    }

    @Test
    fun `shell commands stay exact`() {
        assertEquals("settings get global private_dns_mode", TvTweaks.READ_DNS_MODE)
        assertEquals("settings get global private_dns_specifier", TvTweaks.READ_DNS_SPECIFIER)
        assertEquals(
            "settings put global private_dns_specifier dns.adguard-dns.com; " +
                "settings put global private_dns_mode hostname",
            TvTweaks.SET_DNS_ON,
        )
        assertEquals("settings put global private_dns_mode off", TvTweaks.SET_DNS_OFF)
        assertEquals(
            "settings put global window_animation_scale 0.5; " +
                "settings put global transition_animation_scale 0.5; " +
                "settings put global animator_duration_scale 0.5",
            TvTweaks.SET_ANIMATIONS_ON,
        )
        assertEquals(
            "settings put global window_animation_scale 1.0; " +
                "settings put global transition_animation_scale 1.0; " +
                "settings put global animator_duration_scale 1.0",
            TvTweaks.SET_ANIMATIONS_OFF,
        )
        assertEquals("pm trim-caches 32G", TvTweaks.TRIM_CACHES)
        assertEquals("input keyevent KEYCODE_SLEEP", TvTweaks.SLEEP)
        assertEquals("reboot", TvTweaks.REBOOT)
        assertTrue(TvTweaks.READ_COMMAND.contains("__TVT_ANIM__"))
    }
}
