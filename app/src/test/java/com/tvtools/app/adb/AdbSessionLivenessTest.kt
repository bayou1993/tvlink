package com.tvtools.app.adb

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbSessionLivenessTest {
    @Test
    fun aSingleMissCannotCloseTheSession() {
        val session = AdbSessionLiveness()
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        assertTrue(session.shouldDisconnectAfterHeartbeat(replied = false))
    }

    @Test
    fun aSuccessfulHeartbeatClearsAnEarlierMiss() {
        val session = AdbSessionLiveness()
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = true))
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
    }

    @Test
    fun aTransferKeepsAPreexistingSlowProbeFromClosingItsTransport() {
        val session = AdbSessionLiveness()
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        session.startTransfer()
        session.startTransfer()
        session.endTransfer()
        assertTrue(session.hasTransfer)
        repeat(3) { assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false)) }
        session.endTransfer()
        assertFalse(session.hasTransfer)
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        assertTrue(session.shouldDisconnectAfterHeartbeat(replied = false))
    }
}
