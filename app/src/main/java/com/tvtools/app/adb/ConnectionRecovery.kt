package com.tvtools.app.adb

import com.tvtools.app.data.Prefs
import com.tvtools.app.data.DeviceProto
import com.tvtools.app.data.SettingsRepository
import com.tvtools.app.data.TvDevice
import com.tvtools.app.util.Wol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.jvm.Volatile

internal enum class ConnectionStatus {
    IDLE, NO_NETWORK, NETWORK_CHANGED, RECONNECTING, UNAVAILABLE, AUTHORIZATION_REQUIRED, CONNECTED,
}

/**
 * Owns the one foreground watchdog and one bounded recovery sequence for the app.
 * A failed sequence retries on a flat 5 s cadence while UNAVAILABLE; two consecutive
 * pairing refusals hold further automatic attempts until an explicit retry or a live
 * connection, so a logged-out TV is not prompted in a loop.
 */
internal class ConnectionRecovery(
    private val adb: AdbClient,
    private val networks: LanNetworkMonitor,
    private val discovery: DeviceDiscovery,
    private val prefs: Prefs,
    settings: SettingsRepository,
    foreground: StateFlow<Boolean>,
    scope: CoroutineScope,
) {
    private val _status = MutableStateFlow(ConnectionStatus.IDLE)
    val status = _status.asStateFlow()
    private val _initialConnection = Channel<TvDevice>(capacity = 1)
    val initialConnection = _initialConnection.receiveAsFlow()

    private val attempt = Mutex()
    private var initialAttempt = true
    @Volatile private var authFailureCount = 0
    @Volatile private var authorizationHold = false

    init {
        scope.launch { networks.current.collect { adb.dropUnhealthyConnection() } }
        scope.launch {
            val options = settings.state.map { Triple(it.onboardingDone, it.autoConnect, it.wakeOnWifi) }
                .distinctUntilChanged()
            combine(foreground, networks.current, options) { active, lan, preferences ->
                Triple(active && preferences.first, lan, preferences.second to preferences.third)
            }.collectLatest { (active, lan, reconnect) ->
                if (active) watch(lan, autoConnect = reconnect.first, wakeOnWifi = reconnect.second)
            }
        }
    }

    private suspend fun watch(lan: LanNetwork?, autoConnect: Boolean, wakeOnWifi: Boolean) {
        var tried = false
        var healthyChecks = 0
        // A busy TV (boot window, encoder warm-up) can time out a single heartbeat;
        // tear the session down only after two consecutive failures.
        var pingFails = 0
        while (true) {
            if (adb.isConnected) {
                initialAttempt = false
                val active = adb.connections.value
                if (adb.ping()) {
                    pingFails = 0
                    // A live session proves authorization, so clear any stale refusal streak.
                    authFailureCount = nextAuthFailureCount(authFailureCount, false, connected = true)
                    authorizationHold = false
                    _status.value = ConnectionStatus.CONNECTED
                    if (++healthyChecks >= 2) tried = false
                    withTimeoutOrNull(15_000) { adb.connections.first { it != active } }
                    continue
                }
                pingFails++
                if (pingFails < 2) {
                    withTimeoutOrNull(RECONNECT_RETRY_MS) { adb.connections.filterNotNull().first() }
                    continue
                }
            }
            adb.dropUnhealthyConnection()
            healthyChecks = 0
            when {
                lan == null -> _status.value = ConnectionStatus.NO_NETWORK
                !adb.mayResumeSavedDevice || (!autoConnect && adb.previousDevice == null) ->
                    _status.value = ConnectionStatus.IDLE
                // The first attempt after activation is not a retry; a refusal hold still blocks it.
                !tried && !authorizationHold -> {
                    tried = true
                    val revision = adb.recoveryRevision
                    val target = target()
                    if (target != null) {
                        val openOnSuccess = initialAttempt && adb.previousDevice == null
                        initialAttempt = false
                        if (recover(target, lan, revision, automatically = true, wakeOnWifi = wakeOnWifi)) {
                            if (openOnSuccess) _initialConnection.trySend(target)
                            continue
                        }
                    } else {
                        _status.value = ConnectionStatus.IDLE
                    }
                }
                _status.value == ConnectionStatus.CONNECTED -> _status.value = ConnectionStatus.UNAVAILABLE
            }
            // Retry on a flat 5 s cadence instead of waiting only for a foreground or topology change.
            // Other statuses still re-evaluate on the same tick, but never touch the TV.
            val awakened = withTimeoutOrNull(RECONNECT_RETRY_MS) { adb.connections.filterNotNull().first() }
            if (awakened == null && shouldAutoRetry(_status.value, autoConnect, authorizationHold)) {
                tried = false
            }
        }
    }

    suspend fun reconnectManually(expectedPreferencesHost: String? = null): TvDevice? {
        // An explicit retry starts a fresh refusal streak and lifts the automatic-retry hold.
        authorizationHold = false
        authFailureCount = 0
        val revision = adb.recoveryRevision
        val lan = networks.current.value
        if (lan == null) {
            _status.value = ConnectionStatus.NO_NETWORK
            return null
        }
        val target = target() ?: return null
        if (expectedPreferencesHost != null && target.host != expectedPreferencesHost) return null
        return target.takeIf { recover(it, lan, revision, automatically = false, wakeOnWifi = false) }
    }

    private suspend fun target(): TvDevice? {
        val previous = adb.previousDevice
        val last = prefs.loadLastDevice()
        if (previous == null || last?.host == previous.preferencesHost) return last
        return prefs.loadDevices().firstOrNull { it.host == previous.preferencesHost }
            ?: TvDevice(previous.preferencesHost, previous.host, previous.port, DeviceProto.TCP)
    }

    private suspend fun recover(
        target: TvDevice,
        lan: LanNetwork,
        revision: Long,
        automatically: Boolean,
        wakeOnWifi: Boolean,
    ): Boolean {
        if (automatically) {
            if (!attempt.tryLock()) return false
        } else {
            // A Retry can race the foreground watchdog. Wait for its result and reuse
            // a successful connection to this TV instead of reporting failure immediately.
            attempt.lock()
        }
        try {
            if (adb.recoveryRevision != revision || networks.current.value != lan) return false
            if (automatically && !adb.mayResumeSavedDevice) return false
            adb.connectedDevice?.let { return it.preferencesHost == target.host }
            val previousLan = adb.previousNetwork
            if (!adb.canRecoverOn(lan)) {
                _status.value = ConnectionStatus.NETWORK_CHANGED
                return false
            }
            val previousEndpoint = adb.previousDevice?.takeIf {
                previousLan?.handle == lan.handle && it.preferencesHost == target.host && lan.containsHost(it.host)
            }
            val directEndpoint = previousEndpoint?.let { target.copy(host = it.host, port = it.port) }
                ?: target.takeIf { lan.containsHost(it.host) }
            _status.value = ConnectionStatus.RECONNECTING
            // Keep the in-sequence retries short so the outer 5 s loop stays close to its
            // cadence instead of waiting ~11 s between attempts.
            val backoff = if (automatically) longArrayOf(600, 1_500) else longArrayOf(0)
            for ((index, waitMs) in backoff.withIndex()) {
                delay(waitMs)
                if (adb.recoveryRevision != revision || networks.current.value != lan) return false
                adb.connectedDevice?.let { return it.preferencesHost == target.host }

                if (index == 1 && wakeOnWifi && directEndpoint != null) {
                    prefs.loadLastMac()?.let { Wol.send(it) }
                }
                // A matching prefix and gateway after rejoin can also describe an unrelated LAN.
                // Only follow a changed mDNS endpoint on the same Android network handle.
                val endpoint = if (previousLan?.handle == lan.handle && target.discoveryId != null) {
                    withTimeoutOrNull(2_000) {
                        discovery.discover(scanSubnetToo = false).map {
                            matchingAdvert(target, it.devices)
                        }.filterNotNull().first()
                    }
                } else null
                val selected = endpoint ?: directEndpoint ?: continue
                val result = adb.connectKnown(
                    AdbClient.ConnectedDevice(selected.host, selected.port, target.host),
                    expectedRevision = revision,
                )
                when (result) {
                    AdbClient.ConnectResult.Success -> {
                        authFailureCount = nextAuthFailureCount(authFailureCount, false, connected = true)
                        authorizationHold = false
                        _status.value = ConnectionStatus.CONNECTED
                        return true
                    }
                    AdbClient.ConnectResult.PairingRequired -> {
                        // Two consecutive refusals look like a logged-out TV: hold instead of prompting again.
                        authFailureCount = nextAuthFailureCount(authFailureCount, true, connected = false)
                        if (authFailureCount >= AUTHORIZATION_HOLD_FAILURES) {
                            authorizationHold = true
                            _status.value = ConnectionStatus.AUTHORIZATION_REQUIRED
                        } else {
                            _status.value = ConnectionStatus.UNAVAILABLE
                        }
                        return false
                    }
                    is AdbClient.ConnectResult.Error ->
                        authFailureCount = nextAuthFailureCount(authFailureCount, false, connected = false)
                }
            }
            _status.value = ConnectionStatus.UNAVAILABLE
            return false
        } finally {
            if (_status.value == ConnectionStatus.RECONNECTING) _status.value = ConnectionStatus.IDLE
            attempt.unlock()
        }
    }
}

internal fun matchingAdvert(target: TvDevice, discovered: List<TvDevice>): TvDevice? {
    val identity = target.discoveryId ?: return null
    return discovered.filter { !it.pairing && it.proto == target.proto && it.discoveryId == identity }
        .distinctBy { it.host to it.port }
        .singleOrNull()
}
