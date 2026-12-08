package com.tvtools.app.adb

/** Flat cadence for automatic recovery attempts while the link is unavailable. */
internal const val RECONNECT_RETRY_MS = 5_000L

/** Consecutive pairing refusals after which the TV is treated as logged out. */
internal const val AUTHORIZATION_HOLD_FAILURES = 2

/**
 * Only an unavailable link with auto-connect on and no authorization hold earns another
 * automatic attempt. Other statuses wait for a foreground, topology or manual change.
 */
internal fun shouldAutoRetry(
    status: ConnectionStatus,
    autoConnect: Boolean,
    authorizationHold: Boolean,
): Boolean = autoConnect && !authorizationHold && status == ConnectionStatus.UNAVAILABLE

/** A successful connection or a plain error ends a run of consecutive pairing refusals. */
internal fun nextAuthFailureCount(previous: Int, pairingRequired: Boolean, connected: Boolean): Int = when {
    connected -> 0
    pairingRequired -> previous + 1
    else -> 0
}
