package com.tvtools.app.adb

/** Transport timers and transfer leases are serialized by AdbClient's session lock. */
internal class AdbSessionLiveness {
    private var transfers = 0
    private var missedHeartbeats = 0

    val hasTransfer: Boolean get() = transfers > 0

    fun startTransfer() {
        transfers++
        missedHeartbeats = 0
    }

    fun endTransfer() {
        check(transfers > 0)
        transfers--
    }

    fun shouldDisconnectAfterHeartbeat(replied: Boolean): Boolean {
        if (replied || hasTransfer) {
            missedHeartbeats = 0
            return false
        }
        return ++missedHeartbeats >= 2
    }
}
