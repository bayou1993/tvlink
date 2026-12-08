package com.tvtools.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DiagnosticsRedactionTest {

    @Test
    fun `masks the last octet of every IPv4 address`() {
        assertEquals(
            "connected 192.168.29.x:5555",
            Diagnostics.redactForReport("connected 192.168.29.240:5555"),
        )
    }

    @Test
    fun `masks every address in a line, not only the first`() {
        assertEquals(
            "from 10.0.0.x to 192.168.1.x",
            Diagnostics.redactForReport("from 10.0.0.5 to 192.168.1.44"),
        )
    }

    @Test
    fun `masks MAC addresses`() {
        assertEquals(
            "mac xx:xx:xx:xx:xx:xx",
            Diagnostics.redactForReport("mac aa:bb:cc:dd:ee:ff"),
        )
    }

    @Test
    fun `keeps package names, versions and ports`() {
        assertEquals(
            "install com.gathin.tvhome 3.4 on port 5555",
            Diagnostics.redactForReport("install com.gathin.tvhome 3.4 on port 5555"),
        )
    }
}
