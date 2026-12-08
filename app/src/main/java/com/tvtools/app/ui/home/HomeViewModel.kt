package com.tvtools.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.TvToolsApp
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.adb.DeviceInfoProvider
import com.tvtools.app.data.DeviceProto
import com.tvtools.app.data.DeviceStats
import com.tvtools.app.data.Macro
import com.tvtools.app.data.NowPlaying
import com.tvtools.app.data.TvDevice
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * The default Home filter keeps every pairing advert unless the same TV also has a
 * connect advert, so a TV that only broadcasts _adb-tls-pairing is never hidden.
 * [showAll] keeps the duplicate pairing/connect pair and every other advert.
 */
internal fun shouldShowDevice(
    device: TvDevice,
    showAll: Boolean,
    nonPairingIds: Set<String> = emptySet(),
): Boolean = showAll || !device.pairing || device.discoveryId == null ||
    device.discoveryId !in nonPairingIds

data class HomeUiState(
    val devices: List<TvDevice> = emptyList(),
    val savedDevices: List<TvDevice> = emptyList(),
    val scanning: Boolean = true,
    val lastConnected: TvDevice? = null,
    val connectingTo: TvDevice? = null,
    val showAll: Boolean = false,
    val lastThumbPath: String? = null,
    val batchStatus: Map<String, BatchState> = emptyMap(),
    val pinnedHost: String? = null,
    val nowPlaying: NowPlaying? = null,
    val macros: List<Macro> = emptyList(),
    val previewBusy: Boolean = false,
    /** All three mDNS advert types failed to start; Add by IP is the reliable path. */
    val mdnsFailed: Boolean = false,
    /** The phone has no Wi-Fi/Ethernet link, so no LAN scan could have run. */
    val networkUnavailable: Boolean = false,
) {
    val visibleDevices: List<TvDevice>
        get() {
            val nonPairingIds = devices.filter { !it.pairing }.mapNotNull { it.discoveryId }.toSet()
            return devices.filter { shouldShowDevice(it, showAll, nonPairingIds) }
        }

    /** Pinned TV wins; otherwise fall back to the last connected one. */
    val heroDevice: TvDevice?
        get() = savedDevices.firstOrNull { it.host == pinnedHost } ?: lastConnected
}

sealed interface HomeEvent {
    data class Connected(val device: TvDevice) : HomeEvent
    data class Error(val message: String, val connectionFailure: HomeConnectionFailure? = null) : HomeEvent
    data class Message(val text: String) : HomeEvent
    data class PairingRequested(val device: TvDevice) : HomeEvent
}

enum class HomeConnectionFailure { CONNECT, PAIR, PAIRED_NEEDS_PORT, PAIRED_CONNECT }

/** Resource snapshot for the Home card, including a measured network rate. */
data class HomeResources(
    val stats: DeviceStats,
    val bytesPerSecond: Long,
)

/** Result of the last batch check for a saved TV. */
enum class BatchState { CHECKING, ONLINE, OFFLINE }

class HomeViewModel : ViewModel() {

    private val context get() = TvToolsApp.instance
    private val adb = AppServices.adb
    private val prefs = AppServices.prefs
    private val discovery = AppServices.discovery

    private val _ui = MutableStateFlow(HomeUiState())
    val ui: StateFlow<HomeUiState> = _ui.asStateFlow()

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()
    private val _connectionOutcome = MutableStateFlow<HomeEvent?>(null)
    internal val connectionOutcome = _connectionOutcome.asStateFlow()

    private var discoveryJob: Job? = null
    private var probeJob: Job? = null
    private val probedDevice = MutableStateFlow<TvDevice?>(null)
    internal val connectionStatus = AppServices.recovery.status
    internal val initialConnection = AppServices.recovery.initialConnection

    /** Live ADB selection for the Home status chip and quick actions (no polling). */
    val liveDevice: StateFlow<AdbClient.ConnectedDevice?> = adb.connections

    private val _resources = MutableStateFlow<HomeResources?>(null)
    val resources: StateFlow<HomeResources?> = _resources.asStateFlow()
    private var resourcesJob: Job? = null

    /**
     * Poll the connected TV for storage, RAM, CPU and network while Home is visible.
     * Paused during transfers so the stats never compete with the single ADB stream.
     */
    fun startResourcesPolling() {
        if (resourcesJob?.isActive == true) return
        resourcesJob = viewModelScope.launch(Dispatchers.IO) {
            val provider = DeviceInfoProvider(adb)
            var lastTotal = -1L
            var lastAt = 0L
            while (isActive) {
                if (adb.isConnected && !adb.isTransferActive) {
                    runCatching { provider.getStats() }.onSuccess { stats ->
                        val total = stats.netRxBytes + stats.netTxBytes
                        val now = System.currentTimeMillis()
                        val rate = if (lastTotal >= 0 && now > lastAt) {
                            ((total - lastTotal).coerceAtLeast(0) * 1000 / (now - lastAt))
                        } else {
                            0L
                        }
                        lastTotal = total
                        lastAt = now
                        _resources.value = HomeResources(stats, rate)
                    }
                }
                delay(5_000)
            }
        }
    }

    fun stopResourcesPolling() {
        resourcesJob?.cancel()
        resourcesJob = null
    }

    init {
        viewModelScope.launch {
            discovery.mdnsFailed.collect { failed ->
                _ui.value = _ui.value.copy(mdnsFailed = failed)
            }
        }
        viewModelScope.launch {
            AppServices.networks.current.collect { lan ->
                _ui.value = _ui.value.copy(networkUnavailable = lan == null)
            }
        }
        viewModelScope.launch {
            val last = prefs.loadLastDevice()
            val saved = prefs.loadDevices()
            val pinned = prefs.loadPinnedHost()
            val hero = saved.firstOrNull { it.host == pinned } ?: last
            _ui.value = _ui.value.copy(
                lastConnected = last,
                savedDevices = saved,
                pinnedHost = pinned,
                macros = prefs.loadMacros(),
                lastThumbPath = hero?.let { thumbFile(it.host)?.takeIf { f -> f.exists() }?.absolutePath },
            )
        }
    }

    fun reconnectLast() {
        if (_ui.value.connectingTo != null) return
        viewModelScope.launch {
            val device = AppServices.recovery.reconnectManually() ?: return@launch
            if (acceptInitialConnection(device)) _events.emit(HomeEvent.Connected(device))
        }
    }

    internal suspend fun acceptInitialConnection(device: TvDevice): Boolean {
        if (adb.connectedDevice?.preferencesHost != device.host) return false
        applyDeviceAccent(device.host)
        return adb.connectedDevice?.preferencesHost == device.host
    }

    /** Remove a saved TV from the dashboard (does not affect the last-connected card). */
    fun removeSavedDevice(host: String) {
        viewModelScope.launch {
            prefs.removeDevice(host)
            _ui.value = _ui.value.copy(savedDevices = prefs.loadDevices())
        }
    }

    /** Pin a TV to the dashboard hero card. Pass null to clear the pin. */
    fun pinDevice(host: String?) {
        viewModelScope.launch {
            prefs.savePinnedHost(host)
            val saved = prefs.loadDevices()
            val hero = saved.firstOrNull { it.host == host } ?: prefs.loadLastDevice()
            _ui.value = _ui.value.copy(
                pinnedHost = host,
                savedDevices = saved,
                lastThumbPath = hero?.let { thumbFile(it.host)?.takeIf { f -> f.exists() }?.absolutePath },
                nowPlaying = null,
            )
        }
    }

    /** Move a saved TV left (-1) or right (+1) in the dashboard order. */
    fun moveSavedDevice(host: String, delta: Int) {
        viewModelScope.launch {
            prefs.moveSavedDevice(host, delta)
            _ui.value = _ui.value.copy(savedDevices = prefs.loadDevices())
        }
    }

    fun refreshMacros() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(macros = prefs.loadMacros())
        }
    }

    /**
     * Manual live preview for the hero card: connect if needed, grab one frame,
     * read the media session, then restore the previously connected TV.
     */
    fun refreshOverview(device: TvDevice) {
        if (_ui.value.previewBusy) return
        _ui.value = _ui.value.copy(previewBusy = true)
        viewModelScope.launch {
            val origin = adb.connectedDevice
            val switched = origin?.host != device.host
            val result = runCatching {
                if (switched) {
                    val connected = adb.connect(device.host, device.port)
                    if (connected != AdbClient.ConnectResult.Success) {
                        error(context.getString(R.string.home_tv_offline))
                    }
                }
                val file = thumbFile(device.host) ?: error(context.getString(R.string.home_preview_cache_unavailable))
                adb.screencap(file)
                val track = runCatching { adb.nowPlaying() }.getOrNull()
                file to track
            }
            if (switched && origin != null) {
                runCatching { adb.connect(origin.host, origin.port) }
            }
            result.onSuccess { (file, track) ->
                _ui.value = _ui.value.copy(
                    lastThumbPath = file.absolutePath,
                    nowPlaying = track,
                    previewBusy = false,
                )
            }.onFailure { error ->
                _ui.value = _ui.value.copy(previewBusy = false)
                val detail = error.message ?: context.getString(R.string.unknown_result)
                _events.emit(HomeEvent.Error(context.getString(R.string.home_preview_failed, detail)))
            }
        }
    }

    /** Replay a macro on the connected TV. */
    fun runMacro(macro: Macro) {
        viewModelScope.launch {
            if (!adb.isConnected) {
                _events.emit(HomeEvent.Error(context.getString(R.string.connect_before_running_macro)))
                return@launch
            }
            runCatching {
                for (step in macro.steps) {
                    if (step.delayMs > 0) kotlinx.coroutines.delay(step.delayMs)
                    adb.keyEventExact(step.keyCode)
                }
            }.onSuccess {
                _events.emit(HomeEvent.Message(context.getString(R.string.home_macro_ran, macro.name)))
            }.onFailure {
                val detail = it.message ?: context.getString(R.string.unknown_result)
                _events.emit(HomeEvent.Error(context.getString(R.string.home_macro_failed, detail)))
            }
        }
    }

    /** Wake the TV (WOL if a MAC is stored) and retry connecting for ~25s. */
    fun wakeAndReconnect() {
        if (_ui.value.connectingTo != null) return
        viewModelScope.launch {
            val last = prefs.loadLastDevice()
            if (last == null) {
                _events.emit(HomeEvent.Error(context.getString(R.string.home_connect_once)))
                return@launch
            }
            val mac = prefs.loadLastMac()
            if (mac != null) com.tvtools.app.util.Wol.send(mac)
            _ui.value = _ui.value.copy(connectingTo = last)
            repeat(8) { attempt ->
                kotlinx.coroutines.delay(if (attempt == 0) 1500 else 3000)
                if (adb.isConnected) {
                    val friendly = friendlyName(last)
                    prefs.saveLastDevice(friendly)
                    _ui.value = _ui.value.copy(connectingTo = null, lastConnected = friendly)
                    _events.emit(HomeEvent.Connected(friendly))
                    return@launch
                }
                when (adb.connect(last.host, last.port)) {
                    AdbClient.ConnectResult.Success -> {
                        val friendly = friendlyName(last)
                        prefs.saveLastDevice(friendly)
                        _ui.value = _ui.value.copy(connectingTo = null, lastConnected = friendly)
                        _events.emit(HomeEvent.Connected(friendly))
                        return@launch
                    }
                    AdbClient.ConnectResult.PairingRequired -> {
                        _ui.value = _ui.value.copy(connectingTo = null)
                        _events.emit(HomeEvent.Error(context.getString(R.string.home_pair_again)))
                        return@launch
                    }
                    is AdbClient.ConnectResult.Error -> Unit
                }
            }
            _ui.value = _ui.value.copy(connectingTo = null)
            _events.emit(HomeEvent.Error(context.getString(R.string.network_tv_unreachable)))
        }
    }

    /** Wake the last TV with a Wake-on-LAN magic packet. */
    fun wakeLastTv() {
        viewModelScope.launch {
            val mac = prefs.loadLastMac()
            if (mac == null) {
                _events.emit(HomeEvent.Error(context.getString(R.string.no_mac_saved_yet_connect_to_the)))
                return@launch
            }
            val ok = com.tvtools.app.util.Wol.send(mac)
            _events.emit(
                HomeEvent.Error(
                    if (ok) context.getString(R.string.home_wake_packet_sent, mac)
                    else context.getString(R.string.home_wake_packet_failed)
                )
            )
        }
    }

    fun startDiscovery() {
        if (discoveryJob?.isActive == true) {
            discovery.refreshSubnet()
            return
        }
        _ui.value = _ui.value.copy(devices = emptyList(), scanning = true)
        probeJob?.cancel()
        probedDevice.value = null
        // mDNS and the /24 scan can both miss a TV on a VPN or an unusual prefix.
        // Show the last endpoint as soon as it answers a TCP probe.
        probeJob = viewModelScope.launch {
            val last = prefs.loadLastDevice() ?: return@launch
            val reachable = discovery.probe(last.host, last.port)
            if (!isActive) return@launch
            probedDevice.value = last.takeIf { reachable }
            if (reachable) {
                _ui.update { it.copy(devices = mergeDevices(it.devices, last)) }
            }
        }
        discoveryJob = viewModelScope.launch {
            discovery.discover(scanSubnetToo = true)
                .catch { _ui.value = _ui.value.copy(scanning = false) }
                .collect { event ->
                    _ui.value = _ui.value.copy(
                        devices = mergeDevices(event.devices, probedDevice.value),
                        scanning = event.scanning,
                    )
                    // Remember advertised pairing ports so re-pairing only needs the code.
                    event.devices.filter { it.pairing }.forEach { advert ->
                        val key = "${advert.host}:${advert.port}"
                        if (pairingPortsSaved.add(key)) {
                            viewModelScope.launch { prefs.savePairingPort(advert.host, advert.port) }
                        }
                    }
                }
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        probeJob?.cancel()
        probeJob = null
        probedDevice.value = null
        _ui.value = _ui.value.copy(devices = emptyList(), scanning = false)
    }

    private fun mergeDevices(discovered: List<TvDevice>, extra: TvDevice?): List<TvDevice> =
        (discovered + listOfNotNull(extra))
            .distinctBy { listOf(it.host, it.port, it.proto, it.pairing) }

    private val pairingPortsSaved = mutableSetOf<String>()

    fun setShowAll(showAll: Boolean) {
        _ui.value = _ui.value.copy(showAll = showAll)
    }

    fun connect(device: TvDevice) {
        android.util.Log.i(
            "TvToolsHome",
            "connect enter host=${device.host} port=${device.port} busy=${_ui.value.connectingTo?.host}",
        )
        if (_ui.value.connectingTo != null) return
        if (device.pairing) {
            val request = HomeEvent.PairingRequested(device)
            _connectionOutcome.value = request
            _events.tryEmit(request)
            return
        }
        _ui.value = _ui.value.copy(connectingTo = device)
        viewModelScope.launch {
            when (val result = adb.connect(device.host, device.port)) {
                AdbClient.ConnectResult.Success -> {
                    android.util.Log.i("TvToolsHome", "connect success ${device.host}:${device.port}")
                    completeConnection(device)
                }
                AdbClient.ConnectResult.PairingRequired -> {
                    android.util.Log.i("TvToolsHome", "connect pairing-required ${device.host}")
                    _ui.value = _ui.value.copy(connectingTo = null)
                    publishConnectionOutcome(HomeEvent.PairingRequested(findPairingAdvert(device.host) ?: device))
                }
                is AdbClient.ConnectResult.Error -> {
                    android.util.Log.w("TvToolsHome", "connect error ${device.host}: ${result.message}")
                    _ui.value = _ui.value.copy(connectingTo = null)
                    publishConnectionOutcome(HomeEvent.Error(result.message, HomeConnectionFailure.CONNECT))
                }
            }
        }
    }

    fun connectManual(host: String, port: Int, proto: DeviceProto = DeviceProto.TCP) {
        val device = TvDevice(name = host, host = host, port = port, proto = proto)
        connect(device)
    }

    /**
     * Probes every saved TV, connects to the responsive ones in turn (so names and
     * ports refresh) and leaves the last responsive TV connected. One ADB socket
     * means simultaneous sessions aren't possible, but this gives a live status
     * map of the whole house in one tap.
     */
    fun connectAllSaved() {
        val devices = _ui.value.savedDevices
        if (devices.isEmpty()) {
            _events.tryEmit(HomeEvent.Error(context.getString(R.string.home_connect_once)))
            return
        }
        viewModelScope.launch {
            _ui.value = _ui.value.copy(batchStatus = devices.associate { it.host to BatchState.CHECKING })
            var online = 0
            var lastOnline: TvDevice? = null
            for (device in devices) {
                val reachable = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    tcpProbe(device.host, device.port)
                }
                if (!reachable) {
                    _ui.value = _ui.value.copy(
                        batchStatus = _ui.value.batchStatus + (device.host to BatchState.OFFLINE)
                    )
                    continue
                }
                online++
                val result = adb.connect(device.host, device.port)
                if (result == AdbClient.ConnectResult.Success) {
                    val friendly = friendlyName(device)
                    prefs.saveLastDevice(friendly)
                    prefs.saveDevice(friendly)
                    lastOnline = friendly
                    _ui.value = _ui.value.copy(
                        batchStatus = _ui.value.batchStatus + (device.host to BatchState.ONLINE),
                        lastConnected = friendly,
                        savedDevices = prefs.loadDevices(),
                    )
                } else {
                    _ui.value = _ui.value.copy(
                        batchStatus = _ui.value.batchStatus + (device.host to BatchState.OFFLINE)
                    )
                }
            }
            val text = if (lastOnline == null) {
                context.getString(R.string.home_no_saved_tv_answered)
            } else {
                context.getString(R.string.home_tv_connection_summary, online, lastOnline.name)
            }
            _events.emit(HomeEvent.Message(text))
        }
    }

    private fun tcpProbe(host: String, port: Int): Boolean = try {
        java.net.Socket().use { it.connect(java.net.InetSocketAddress(host, port), 900) }
        true
    } catch (_: Exception) {
        false
    }

    /** Find the advertised pairing port for a host (if the TV is broadcasting one). */
    fun findPairingAdvert(host: String): TvDevice? =
        _ui.value.devices.firstOrNull { it.host == host && it.pairing }

    /** Find the advertised TLS connect port for a host (available after pairing). */
    fun findConnectAdvert(host: String): TvDevice? =
        _ui.value.devices.firstOrNull { it.host == host && !it.pairing && it.proto == DeviceProto.TLS }

    fun pairThenConnect(host: String, pairingPort: Int, code: String, connectionPort: Int? = null) {
        if (_ui.value.connectingTo != null) return
        _ui.value = _ui.value.copy(connectingTo = TvDevice(host, host, pairingPort, DeviceProto.TLS))
        viewModelScope.launch {
            val pairResult = adb.pair(host, pairingPort, code)
            if (pairResult.isFailure) {
                _ui.value = _ui.value.copy(connectingTo = null)
                val detail = pairResult.exceptionOrNull()?.message ?: context.getString(R.string.wrong_pairing_code)
                publishConnectionOutcome(HomeEvent.Error(
                    context.getString(R.string.home_pairing_failed, detail), HomeConnectionFailure.PAIR,
                ))
                return@launch
            }
            // Paired! Remember the port so re-pairing is one tap next time.
            prefs.savePairingPort(host, pairingPort)
            // Find the connect port via mDNS (may take a moment to appear).
            var target = if (connectionPort == null) {
                findConnectAdvert(host)
            } else {
                findConnectAdvert(host)?.takeIf { it.port == connectionPort }
                    ?: TvDevice(host, host, connectionPort, DeviceProto.TLS)
            }
            var waited = 0
            while (target == null && waited < 6_000) {
                kotlinx.coroutines.delay(500)
                waited += 500
                target = findConnectAdvert(host)
            }
            if (target == null) {
                _ui.value = _ui.value.copy(connectingTo = null)
                publishConnectionOutcome(HomeEvent.Error(
                    context.getString(R.string.home_paired_no_connection_port),
                    HomeConnectionFailure.PAIRED_NEEDS_PORT,
                ))
                return@launch
            }
            when (val result = adb.connect(target.host, target.port)) {
                AdbClient.ConnectResult.Success -> completeConnection(target)
                else -> {
                    _ui.value = _ui.value.copy(connectingTo = null)
                    publishConnectionOutcome(HomeEvent.Error(
                        context.getString(R.string.home_paired_connect_failed),
                        HomeConnectionFailure.PAIRED_CONNECT,
                    ))
                }
            }
        }
    }

    internal fun acknowledgeConnectionOutcome(event: HomeEvent) {
        _connectionOutcome.compareAndSet(event, null)
    }

    private suspend fun publishConnectionOutcome(event: HomeEvent) {
        _connectionOutcome.value = event
        _events.emit(event)
    }

    private suspend fun completeConnection(device: TvDevice) {
        val friendly = friendlyName(device)
        if (adb.connectedDevice?.let { it.host == device.host && it.port == device.port } != true) {
            _ui.value = _ui.value.copy(connectingTo = null)
            publishConnectionOutcome(HomeEvent.Error(
                context.getString(R.string.network_tv_unreachable), HomeConnectionFailure.CONNECT,
            ))
            return
        }
        prefs.saveLastDevice(friendly)
        prefs.saveDevice(friendly)
        applyDeviceAccent(device.host)
        _ui.value = _ui.value.copy(
            connectingTo = null,
            lastConnected = friendly,
            savedDevices = prefs.loadDevices(),
        )
        publishConnectionOutcome(HomeEvent.Connected(friendly))
    }

    private suspend fun applyDeviceAccent(host: String) {
        prefs.loadDeviceAccent(host)?.let { name ->
            runCatching { com.tvtools.app.data.Accent.valueOf(name) }
                .getOrNull()?.let { AppServices.settings.setAccent(it) }
        }
    }

    /** Cached live thumbnail file for a TV. */
    fun thumbFile(host: String): File? {
        return try {
            val dir = File(TvToolsApp.instance.filesDir, "tvthumbs").apply { mkdirs() }
            File(dir, "${host.hashCode()}.png")
        } catch (_: Exception) {
            null
        }
    }

    /** Ask the freshly connected TV for its model name, e.g. "SmartTV". */
    private suspend fun friendlyName(device: TvDevice): TvDevice {
        val identified = if (device.discoveryId == null) {
            _ui.value.devices.firstOrNull {
                !it.pairing && it.host == device.host && it.port == device.port && it.discoveryId != null
            }?.let { device.copy(proto = it.proto, discoveryId = it.discoveryId) } ?: device
        } else device
        val model = try {
            adb.exec("getprop ro.product.model", timeoutMs = 10_000).trim()
        } catch (_: Exception) {
            ""
        }
        return if (model.isNotBlank() && model != "unknown") identified.copy(name = model) else identified
    }

    override fun onCleared() {
        stopDiscovery()
        super.onCleared()
    }
}
