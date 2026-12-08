package com.tvtools.app.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import com.tvtools.app.R
import com.tvtools.app.data.DeviceProto
import com.tvtools.app.data.TvDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import kotlin.coroutines.resume

/** Shared, network-scoped ADB service discovery and bounded legacy port scan. */
@OptIn(ExperimentalCoroutinesApi::class)
class DeviceDiscovery internal constructor(
    private val context: Context,
    private val networks: LanNetworkMonitor,
    foreground: StateFlow<Boolean>,
    scope: CoroutineScope,
) {
    data class DiscoveryEvent(val devices: List<TvDevice>, val scanning: Boolean)

    private data class Snapshot(
        val network: LanNetwork? = null,
        val devices: List<TvDevice> = emptyList(),
        val scanning: Boolean = false,
    )

    private val currentLan = combine(networks.current, foreground) { lan, active -> lan.takeIf { active } }
    private val scans = MutableStateFlow(0)
    private val sharing = SharingStarted.WhileSubscribed(replayExpirationMillis = 0)
    private val _mdnsFailed = MutableStateFlow(false)
    /** True only when every advertised service type failed to start, including unbound fallbacks. */
    val mdnsFailed: StateFlow<Boolean> = _mdnsFailed.asStateFlow()
    private val mdns = currentLan.flatMapLatest { lan ->
        if (lan == null) {
            _mdnsFailed.value = false
            flowOf(Snapshot())
        } else browse(lan)
    }.shareIn(scope, sharing, replay = 1)
    private val subnet = combine(currentLan, scans) { lan, _ -> lan }.flatMapLatest { lan ->
        if (lan == null) flowOf(Snapshot()) else scan(lan)
    }.shareIn(scope, sharing, replay = 1)

    fun refreshSubnet() = scans.update { it + 1 }

    /**
     * Best-effort TCP reachability check for the last known endpoint. mDNS can be
     * unavailable on a VPN-owned or stale network handle, but a direct socket to the
     * last port still tells us the TV is there.
     */
    suspend fun probe(host: String, port: Int, timeoutMs: Int = 700): Boolean =
        withContext(Dispatchers.IO) {
            val bound = runCatching {
                networks.current.value?.handle?.socketFactory?.createSocket()
            }.getOrNull()
            val candidates = listOfNotNull(bound, runCatching { java.net.Socket() }.getOrNull())
            candidates.any { socket ->
                runCatching {
                    socket.use { it.connect(InetSocketAddress(host, port), timeoutMs) }
                    true
                }.getOrDefault(false)
            }
        }

    fun discover(scanSubnetToo: Boolean = true): Flow<DiscoveryEvent> = if (scanSubnetToo) {
        combine(mdns, subnet, currentLan) { advertised, probed, lan ->
            val mdnsSnapshot = advertised.takeIf { it.network == lan } ?: Snapshot()
            val subnetSnapshot = probed.takeIf { it.network == lan } ?: Snapshot()
            DiscoveryEvent(
                (mdnsSnapshot.devices + subnetSnapshot.devices)
                    .distinctBy { listOf(it.host, it.port, it.proto, it.pairing) }
                    .sortedWith(compareBy({ it.pairing }, { it.name })),
                mdnsSnapshot.scanning || subnetSnapshot.scanning,
            )
        }
    } else {
        combine(mdns, currentLan) { snapshot, lan ->
            snapshot.takeIf { it.network == lan }?.let { DiscoveryEvent(it.devices, it.scanning) }
                ?: DiscoveryEvent(emptyList(), lan != null)
        }
    }

    private fun scan(lan: LanNetwork): Flow<Snapshot> = channelFlow {
        trySend(Snapshot(lan, scanning = true))
        val targets = lan.ipv4Subnets.flatMap { it.scanHosts() }.distinct().take(254)
        Log.d(TAG, "subnet scan ${lan.interfaceName} ${lan.ipv4Subnets} targets=${targets.size}")
        val discovered = Channel<TvDevice>(Channel.UNLIMITED)
        // At most 24 probes are concurrently running, even on a large link prefix.
        val scanJob = launch(Dispatchers.IO) {
            for (batch in targets.chunked(24)) {
                val probes = batch.map { host ->
                    launch {
                        if (probeHost(lan, host)) {
                            Log.d(TAG, "subnet found $host")
                            discovered.trySend(TvDevice(host, host, 5555, DeviceProto.TCP))
                        }
                    }
                }
                probes.forEach { it.join() }
            }
        }
        scanJob.invokeOnCompletion { discovered.close() }
        val found = mutableListOf<TvDevice>()
        for (device in discovered) {
            found.add(device)
            trySend(Snapshot(lan, found.toList(), scanning = true))
        }
        trySend(Snapshot(lan, found.toList()))
    }

    /**
     * Probe one host. A bound socket is preferred, but a VPN or a stale network handle
     * can make `Network.socketFactory` unreachable; fall back to the default route.
     */
    private suspend fun probeHost(lan: LanNetwork, host: String): Boolean = withContext(Dispatchers.IO) {
        fun connect(socket: java.net.Socket): Boolean = runCatching {
            socket.use { it.connect(InetSocketAddress(host, 5555), 350) }
            true
        }.getOrDefault(false)
        val bound = runCatching { lan.handle.socketFactory.createSocket() }.getOrNull()
        if (bound != null && connect(bound)) return@withContext true
        connect(java.net.Socket())
    }

    @Suppress("DEPRECATION")
    private fun browse(lan: LanNetwork): Flow<Snapshot> = callbackFlow {
        val nsd = context.getSystemService(NsdManager::class.java)
        if (nsd == null) {
            Log.w(TAG, "NsdManager unavailable, mDNS discovery cannot start")
            _mdnsFailed.value = true
            trySend(Snapshot(lan))
            close()
            return@callbackFlow
        }
        // Some phones drop multicast mDNS packets without a lock even when
        // CHANGE_WIFI_MULTICAST_STATE is granted. Non-reference-counted so the
        // awaitClose block below is the single owner of the lock's lifetime.
        val multicastLock = try {
            context.getSystemService(WifiManager::class.java)
                ?.createMulticastLock("TvToolsNsd")
                ?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Multicast lock unavailable", e)
            null
        }
        val guard = Any()
        val results = mutableMapOf<Pair<String, String>, TvDevice>()
        val visible = mutableMapOf<Pair<String, String>, NsdServiceInfo>()
        val pending = Channel<Pair<String, NsdServiceInfo>>(Channel.BUFFERED)
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()
        val triedUnbound = mutableSetOf<String>()
        val failedTypes = mutableSetOf<String>()
        var scanning = true

        fun emit() = trySend(Snapshot(lan, results.values.toList(), scanning))

        fun markFailed(type: String) {
            failedTypes += type
            _mdnsFailed.value = failedTypes.containsAll(listOf(TLS_CONNECT, TCP, TLS_PAIR))
        }

        fun startNsd(type: String, unbound: Boolean = false): Unit {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) {
                    Log.d(TAG, "NSD started: $serviceType (unbound=$unbound)")
                    // One working advert type is enough to call discovery healthy.
                    synchronized(guard) { failedTypes.clear() }
                    _mdnsFailed.value = false
                }

                override fun onDiscoveryStopped(serviceType: String) {
                    Log.d(TAG, "NSD stopped: $serviceType")
                }

                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.w(TAG, "NSD start failed: $serviceType (unbound=$unbound, error=$errorCode)")
                    if (Build.VERSION.SDK_INT >= 33 && !unbound) {
                        // A stale or VPN-owned Network handle can make bound discovery
                        // fail silently. Retry this type once on the default network.
                        // The set below prevents a callback loop or a second fallback
                        // listener; visible/results keys are shared by both attempts.
                        val retry = synchronized(guard) {
                            if (type in triedUnbound) false else {
                                triedUnbound += type
                                true
                            }
                        }
                        if (retry) {
                            runCatching { nsd.stopServiceDiscovery(this) }
                            startNsd(type, unbound = true)
                            return
                        }
                    }
                    synchronized(guard) { markFailed(type) }
                }

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.w(TAG, "NSD stop failed: $serviceType (error=$errorCode)")
                }

                override fun onServiceFound(service: NsdServiceInfo) {
                    Log.d(TAG, "NSD found $type ${service.serviceName}")
                    synchronized(guard) {
                        val key = type to service.serviceName
                        if (key !in visible) {
                            if (pending.trySend(type to service).isSuccess) visible[key] = service
                        }
                    }
                }

                override fun onServiceLost(service: NsdServiceInfo) {
                    synchronized(guard) {
                        val key = type to service.serviceName
                        visible.remove(key)
                        results.remove(key)
                        emit()
                    }
                }
            }
            val registered = try {
                if (Build.VERSION.SDK_INT >= 33 && !unbound) {
                    nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, lan.handle, context.mainExecutor, listener)
                } else {
                    nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
                }
                true
            } catch (e: RuntimeException) {
                Log.w(TAG, "NSD unavailable for $type (unbound=$unbound)", e)
                false
            }
            if (registered) {
                synchronized(guard) { listeners += listener }
                return
            }
            // discoverServices can also throw synchronously on an unusable handle.
            val retry = if (Build.VERSION.SDK_INT >= 33 && !unbound) synchronized(guard) {
                if (type in triedUnbound) false else {
                    triedUnbound += type
                    true
                }
            } else false
            if (retry) startNsd(type, unbound = true)
            else synchronized(guard) { markFailed(type) }
        }

        synchronized(guard) { emit() }
        for (type in listOf(TLS_CONNECT, TCP, TLS_PAIR)) startNsd(type)
        launch {
            delay(if (synchronized(guard) { listeners.isEmpty() }) 0 else 7_000)
            synchronized(guard) {
                scanning = false
                emit()
            }
        }
        // Android versions that allow only one resolution at a time still get all three service types.
        launch {
            for ((type, service) in pending) {
                val key = type to service.serviceName
                if (synchronized(guard) { visible[key] !== service }) continue
                val resolved = withTimeoutOrNull(2_500) { resolve(nsd, service) }
                val addresses = if (Build.VERSION.SDK_INT >= 34) resolved?.hostAddresses.orEmpty()
                else listOfNotNull(resolved?.host)
                val address = addresses.sortedBy { it.address.size }.firstOrNull { candidate ->
                    lan.contains(candidate) && lan.addresses.none { it.first == candidate }
                }
                val host = address?.hostAddress
                if (host == null) {
                    Log.d(TAG, "NSD resolve rejected ${service.serviceName}: " +
                        "addresses=${addresses.map { it.hostAddress }} lan=${lan.addresses.map { it.first.hostAddress }}")
                }
                synchronized(guard) {
                    if (visible[key] !== service) return@synchronized
                    if (resolved == null || host == null) {
                        visible.remove(key)
                        return@synchronized
                    }
                    val name = service.serviceName.removeSuffix(".$type").ifBlank { host }
                    val friendly = if (name.startsWith("adb-")) context.getString(R.string.network_default_tv_name) else name
                    results[key] = TvDevice(
                        friendly, host, resolved.port,
                        if (type == TCP) DeviceProto.TCP else DeviceProto.TLS,
                        pairing = type == TLS_PAIR,
                        discoveryId = name,
                    )
                    emit()
                }
            }
        }
        awaitClose {
            pending.close()
            for (listener in synchronized(guard) { listeners.toList() }) {
                runCatching { nsd.stopServiceDiscovery(listener) }
            }
            multicastLock?.let { lock ->
                runCatching { if (lock.isHeld) lock.release() }
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(nsd: NsdManager, service: NsdServiceInfo): NsdServiceInfo? =
        suspendCancellableCoroutine { continuation ->
            val listener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    continuation.resume(null)
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    continuation.resume(serviceInfo)
                }
            }
            try {
                nsd.resolveService(service, listener)
                if (Build.VERSION.SDK_INT >= 34) {
                    continuation.invokeOnCancellation { runCatching { nsd.stopServiceResolution(listener) } }
                }
            } catch (_: RuntimeException) {
                continuation.resume(null)
            }
        }

    private companion object {
        const val TAG = "TvToolsDiscovery"
        const val TLS_CONNECT = "_adb-tls-connect._tcp."
        const val TCP = "_adb._tcp."
        const val TLS_PAIR = "_adb-tls-pairing._tcp."
    }
}
