package com.tvtools.app.ui.home

import com.tvtools.app.data.DeviceProto
import com.tvtools.app.data.TvDevice
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceVisibilityTest {

    private val pairingAdvert = TvDevice(
        name = "TV", host = "192.168.1.20", port = 5555,
        proto = DeviceProto.TLS, pairing = true,
    )
    private val connectAdvert = TvDevice(
        name = "TV", host = "192.168.1.20", port = 5556,
        proto = DeviceProto.TLS,
    )

    @Test
    fun `pairing advert is visible in both Home filters`() {
        assertEquals(true, shouldShowDevice(pairingAdvert, showAll = false))
        assertEquals(true, shouldShowDevice(pairingAdvert, showAll = true))
    }

    @Test
    fun `connect advert is visible in both Home filters`() {
        assertEquals(true, shouldShowDevice(connectAdvert, showAll = false))
        assertEquals(true, shouldShowDevice(connectAdvert, showAll = true))
    }

    @Test
    fun `visible devices keep pairing adverts by default`() {
        val state = HomeUiState(devices = listOf(pairingAdvert, connectAdvert))
        assertEquals(listOf(pairingAdvert, connectAdvert), state.visibleDevices)
    }

    @Test
    fun `default filter hides a duplicate pairing advert but All keeps it`() {
        val pairing = pairingAdvert.copy(discoveryId = "adb-1")
        val connect = connectAdvert.copy(discoveryId = "adb-1")
        val state = HomeUiState(devices = listOf(pairing, connect))
        assertEquals(listOf(connect), state.visibleDevices)
        assertEquals(listOf(pairing, connect), state.copy(showAll = true).visibleDevices)
    }

    @Test
    fun `pairing-only TV stays visible in the default filter`() {
        val pairingOnly = pairingAdvert.copy(discoveryId = "adb-only")
        val state = HomeUiState(devices = listOf(pairingOnly))
        assertEquals(listOf(pairingOnly), state.visibleDevices)
    }
}
