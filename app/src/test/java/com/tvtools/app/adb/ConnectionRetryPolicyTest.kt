package com.tvtools.app.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionRetryPolicyTest {
    @Test
    fun unavailableRetriesWhileForegroundAutoConnectIsEnabled() {
        assertTrue(shouldAutoRetry(ConnectionStatus.UNAVAILABLE, autoConnect = true, authorizationHold = false))
    }

    @Test
    fun authorizationHoldBlocksUnavailable() {
        assertFalse(shouldAutoRetry(ConnectionStatus.UNAVAILABLE, autoConnect = true, authorizationHold = true))
    }

    @Test
    fun noNetworkAndIdleNeverRetry() {
        for (status in listOf(ConnectionStatus.NO_NETWORK, ConnectionStatus.IDLE)) {
            assertFalse(shouldAutoRetry(status, autoConnect = true, authorizationHold = false))
        }
    }

    @Test
    fun otherNonUnavailableStatusesNeverRetry() {
        for (status in listOf(
            ConnectionStatus.NETWORK_CHANGED,
            ConnectionStatus.RECONNECTING,
            ConnectionStatus.AUTHORIZATION_REQUIRED,
            ConnectionStatus.CONNECTED,
        )) {
            assertFalse(shouldAutoRetry(status, autoConnect = true, authorizationHold = false))
        }
    }

    @Test
    fun disabledAutoConnectNeverRetries() {
        assertFalse(shouldAutoRetry(ConnectionStatus.UNAVAILABLE, autoConnect = false, authorizationHold = false))
    }

    @Test
    fun onePairingFailureDoesNotHold() {
        val failures = nextAuthFailureCount(0, pairingRequired = true, connected = false)
        assertEquals(1, failures)
        assertTrue(failures < AUTHORIZATION_HOLD_FAILURES)
    }

    @Test
    fun twoPairingFailuresThenSuccessResets() {
        var failures = nextAuthFailureCount(0, pairingRequired = true, connected = false)
        failures = nextAuthFailureCount(failures, pairingRequired = true, connected = false)
        assertEquals(AUTHORIZATION_HOLD_FAILURES, failures)

        failures = nextAuthFailureCount(failures, pairingRequired = false, connected = true)
        assertEquals(0, failures)
    }

    @Test
    fun aPlainErrorBreaksTheConsecutiveRefusalStreak() {
        val failures = nextAuthFailureCount(0, pairingRequired = true, connected = false)
        assertEquals(0, nextAuthFailureCount(failures, pairingRequired = false, connected = false))
    }

    @Test
    fun retryCadenceIsFiveSeconds() {
        assertEquals(5_000L, RECONNECT_RETRY_MS)
    }
}
