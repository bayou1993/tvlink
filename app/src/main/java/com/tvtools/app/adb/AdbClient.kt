package com.tvtools.app.adb

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.tvtools.app.R
import com.tvtools.app.ui.tools.ProgressThrottle
import io.github.muntashirakon.adb.AdbAuthenticationFailedException
import io.github.muntashirakon.adb.AdbConnection
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * High-level, coroutine-friendly API over [TvAdbConnectionManager].
 * Every blocking call runs on [Dispatchers.IO].
 */
class AdbClient internal constructor(context: Context, private val networks: LanNetworkMonitor) {

    private val appContext = context.applicationContext
    private val manager = TvAdbConnectionManager.getInstance(appContext)

    data class ConnectedDevice(val host: String, val port: Int, val preferencesHost: String = host)

    /** Four getprop values used to pick a matching debloat list. */
    data class DeviceIdentity(val model: String, val manufacturer: String, val device: String, val android: String)

    internal class DeviceSelection(val device: ConnectedDevice)

    private data class ProbedEndpoint(val remote: String, val source: InetAddress)

    private class Session(
        val device: ConnectedDevice,
        val network: LanNetwork?,
        val source: InetAddress,
        val transport: AdbConnection,
    ) {
        val selection = DeviceSelection(device)
        // libadb's stream ID allocator is not thread-safe.
        val opening = Mutex()
        val liveness = AdbSessionLiveness()
        val heartbeatWorker = Semaphore(1)
        @Volatile var screenSize: Pair<Int, Int>? = null
    }

    private class OperationSession(val session: Session) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<OperationSession>
    }

    private val connectionMutex = Mutex()
    private val connectionWorker = Semaphore(1)
    private val pairingWorker = Semaphore(1)
    private val sessionGuard = Any()

    @Volatile private var session: Session? = null
    @Volatile private var lastDevice: ConnectedDevice? = null
    @Volatile private var lastNetwork: LanNetwork? = null
    private var lastSource: InetAddress? = null
    @Volatile private var resumeSavedDevice = true
    private val revision = MutableStateFlow(0L)
    private val _connections = MutableStateFlow<ConnectedDevice?>(null)
    internal val connections = _connections.asStateFlow()
    internal val recoveryRevision: Long get() = revision.value
    internal val mayResumeSavedDevice: Boolean get() = resumeSavedDevice
    internal val previousDevice: ConnectedDevice? get() = lastDevice
    internal val previousNetwork: LanNetwork? get() = lastNetwork

    val connectedDevice: ConnectedDevice?
        get() = currentSession()?.device

    @Volatile
    var lastConnectMs: Long = 0
        private set

    val isConnected: Boolean get() = connectedDevice != null

    /** True while an upload or download holds the current session's transfer lease. */
    val isTransferActive: Boolean
        get() = synchronized(sessionGuard) { currentSession()?.liveness?.hasTransfer == true }

    sealed class ConnectResult {
        data object Success : ConnectResult()
        data object PairingRequired : ConnectResult()
        data class Error(val message: String) : ConnectResult()
    }

    suspend fun pair(host: String, port: Int, code: String): Result<Unit> {
        val request = revision.updateAndGet { it + 1 }
        connectionMutex.lock()
        return try {
            val network = networks.current.value
            whileCurrent(network, request) {
                val paired = runConnectionWork(timeoutMs = 15_000, workerSlot = pairingWorker) {
                    runInterruptible {
                        val endpoint = probe(host, port, network, authorizedOnly = false)
                        manager.pair(endpoint.remote, port, code.trim())
                    }
                }
                when (paired) {
                    true -> Result.success(Unit)
                    false -> Result.failure(IOException(message(R.string.network_pairing_rejected)))
                    null -> Result.failure(IOException(message(R.string.network_handshake_timeout)))
                }
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            Result.failure(IOException(message(R.string.network_changed)))
        } catch (_: AdbIdentityUnavailableException) {
            Result.failure(IOException(message(R.string.adb_identity_unavailable)))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connectionMutex.unlock()
        }
    }

    suspend fun connect(host: String, port: Int): ConnectResult =
        establish(ConnectedDevice(host, port), authorizedOnly = false, expectedRevision = null)

    internal suspend fun connectKnown(
        device: ConnectedDevice,
        expectedRevision: Long,
        authorizedOnly: Boolean = true,
    ): ConnectResult = establish(device, authorizedOnly, expectedRevision)

    private suspend fun establish(
        device: ConnectedDevice,
        authorizedOnly: Boolean,
        expectedRevision: Long?,
    ): ConnectResult {
        val request = expectedRevision ?: revision.updateAndGet { it + 1 }
        if (expectedRevision == null) connectionMutex.lock()
        else if (!connectionMutex.tryLock()) return ConnectResult.Error(message(R.string.network_busy))
        try {
            if (revision.value != request) return ConnectResult.Error(message(R.string.network_changed))

            val network = networks.current.value
            connectedDevice?.let { current ->
                if (current == device || (
                    expectedRevision == null && current.host == device.host && current.port == device.port
                )) return ConnectResult.Success
                // Recovery may resume an absent session. It may not replace a live selection.
                if (expectedRevision != null) return ConnectResult.Error(message(R.string.network_changed))
            }
            val started = SystemClock.elapsedRealtime()
            android.util.Log.i(
                "TvToolsAdb",
                "establish start ${device.host}:${device.port} authorizedOnly=$authorizedOnly",
            )
            val replaced = detach()
            if (replaced != null) withTimeoutOrNull(500) { closeTransport(replaced.transport, "replace").join() }
            val transport = AtomicReference<AdbConnection?>()
            var installed = false
            return try {
                whileCurrent(network, request) {
                    val connectedEndpoint = runConnectionWork(if (authorizedOnly) 8_000 else 15_000) {
                        try {
                            runInterruptible {
                                val endpoint = probe(device.host, device.port, network, authorizedOnly)
                                val candidate = manager.createConnection(endpoint.remote, device.port)
                                transport.set(candidate)
                                if (candidate.connect(if (authorizedOnly) 5 else 12, TimeUnit.SECONDS, authorizedOnly)) {
                                    endpoint
                                } else null
                            }
                        } finally {
                            if (!currentCoroutineContext().isActive) {
                                transport.getAndSet(null)?.let(::closeTransport)
                            }
                        }
                    }
                    if (connectedEndpoint == null) {
                        android.util.Log.w(
                            "TvToolsAdb",
                            "establish handshake timeout ${device.host}:${device.port}",
                        )
                        return@whileCurrent ConnectResult.Error(message(R.string.network_handshake_timeout))
                    }
                    // Clear abandoned fast-input handles after closing their transport.
                    fastMutex.withLock { closeFastShellLocked() }
                    inputServerMutex.withLock { closeInputServerState() }
                    synchronized(sessionGuard) {
                        if (networks.current.value != network || revision.value != request) {
                            return@synchronized ConnectResult.Error(message(R.string.network_changed))
                        }
                        session = Session(device, network, connectedEndpoint.source, checkNotNull(transport.get()))
                        lastDevice = device
                        lastNetwork = network
                        lastSource = connectedEndpoint.source
                        resumeSavedDevice = true
                        lastConnectMs = SystemClock.elapsedRealtime() - started
                        installed = true
                        _connections.value = device
                        ConnectResult.Success
                    }
                }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                ConnectResult.Error(message(R.string.network_changed))
            } catch (_: AdbPairingRequiredException) {
                ConnectResult.PairingRequired
            } catch (_: AdbAuthenticationFailedException) {
                ConnectResult.PairingRequired
            } catch (e: AdbIdentityUnavailableException) {
                android.util.Log.w("TvToolsAdb", "identity unavailable: ${e.cause}")
                ConnectResult.Error(message(R.string.adb_identity_unavailable))
            } catch (e: Exception) {
                android.util.Log.w(
                    "TvToolsAdb",
                    "establish fail ${device.host}: ${e.javaClass.simpleName}: ${e.message}",
                )
                ConnectResult.Error(message(R.string.network_tv_unreachable))
            } finally {
                if (!installed) transport.getAndSet(null)?.let(::closeTransport)
            }
        } finally {
            connectionMutex.unlock()
        }
    }

    /** libadb opens TCP before its own handshake timer and cannot accept a Network socket. */
    private fun probe(host: String, port: Int, network: LanNetwork?, authorizedOnly: Boolean): ProbedEndpoint {
        val endpoint = InetSocketAddress(host, port)
        return Socket().use { socket ->
            socket.connect(endpoint, 1_500)
            if (authorizedOnly && network?.addresses?.none { it.first == socket.localAddress } != false) {
                throw IOException(message(R.string.network_changed))
            }
            ProbedEndpoint(endpoint.address?.hostAddress ?: host, socket.localAddress)
        }
    }

    private fun message(id: Int): String = appContext.getString(id)

    // Do not let a blocking libadb constructor hold the caller or accumulate worker threads.
    private suspend fun <T> runConnectionWork(
        timeoutMs: Long, workerSlot: Semaphore = connectionWorker, operation: suspend () -> T,
    ): T? {
        if (!workerSlot.tryAcquire()) throw IOException(message(R.string.network_busy))
        val worker = fastScope.async { operation() }
        worker.invokeOnCompletion { workerSlot.release() }
        return try {
            withTimeoutOrNull(timeoutMs) { worker.await() }
        } finally {
            worker.cancel()
        }
    }

    private suspend fun <T> whileCurrent(
        network: LanNetwork?, request: Long, operation: suspend () -> T,
    ): T = coroutineScope {
        val work = async { operation() }
        val changed = launch {
            combine(networks.current, revision) { current, id -> current != network || id != request }
                .first { it }
            work.cancel()
        }
        try {
            work.await()
        } finally {
            changed.cancel()
        }
    }

    private fun Session.usableOn(lan: LanNetwork?): Boolean {
        if (!transport.isConnected || !transport.isConnectionEstablished) return false
        return network == lan || (network != null && lan?.retainsRouteFrom(network, source) == true)
    }

    private fun currentSession(): Session? = session?.takeIf { it.usableOn(networks.current.value) }

    private suspend fun operationSession(): Session {
        val active = currentSession()
        val expected = currentCoroutineContext()[OperationSession]?.session
        if (expected != null && expected !== active) throw IOException(message(R.string.network_changed))
        return active ?: throw IOException(message(R.string.network_no_session))
    }

    private suspend fun <T> onSession(operation: suspend () -> T): T =
        withContext(Dispatchers.IO + OperationSession(operationSession())) { operation() }

    internal class SelectedSessionLost : IOException()

    internal val deviceSelection: DeviceSelection? get() = currentSession()?.selection

    /** Use the same transport the user saw when confirming an action. */
    internal suspend fun <T> withDeviceSession(selection: DeviceSelection, operation: suspend () -> T): T {
        val active = currentSession()?.takeIf { it.selection === selection } ?: throw SelectedSessionLost()
        return onSelectedSession(active, operation)
    }

    /** Pin a compound action to the current transport of a chosen saved TV. */
    internal suspend fun <T> withDeviceSession(preferencesHost: String, operation: suspend () -> T): T {
        val active = currentSession()?.takeIf { it.device.preferencesHost == preferencesHost }
            ?: throw SelectedSessionLost()
        return onSelectedSession(active, operation)
    }

    private suspend fun <T> onSelectedSession(active: Session, operation: suspend () -> T): T {
        val expected = currentCoroutineContext()[OperationSession]?.session
        if (expected != null && expected !== active) throw SelectedSessionLost()
        return withContext(Dispatchers.IO + OperationSession(active)) {
            try {
                operation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (currentSession() !== active) throw SelectedSessionLost()
                throw e
            }
        }
    }

    internal suspend fun requireDeviceSession() {
        val expected = currentCoroutineContext()[OperationSession]?.session
        if (expected == null || currentSession() !== expected) throw SelectedSessionLost()
    }

    /** Pin the transfer and keep the watchdog's unrelated deadlines out of its transport. */
    private suspend fun <T> withTransferSession(operation: suspend (Session) -> T): T {
        val active = operationSession()
        synchronized(sessionGuard) {
            if (currentSession() !== active) throw SelectedSessionLost()
            active.liveness.startTransfer()
        }
        return try {
            withContext(Dispatchers.IO + OperationSession(active)) { operation(active) }
        } finally {
            synchronized(sessionGuard) { active.liveness.endTransfer() }
        }
    }

    private fun detach(expected: Session? = null): Session? = synchronized(sessionGuard) {
        val previous = session ?: return@synchronized null
        if (expected != null && previous !== expected) return@synchronized null
        session = null
        _connections.value = null
        previous
    }

    private fun closeTransport(transport: AdbConnection, reason: String = "?"): Job {
        android.util.Log.i("TvToolsAdb", "closeTransport reason=$reason")
        return closeTransportInner(transport)
    }

    private fun closeTransportInner(transport: AdbConnection): Job =
        fastScope.launch { runCatching { transport.close() } }

    private fun closeOnDeadline(active: Session, timeoutMs: Long): Job = fastScope.launch {
        delay(timeoutMs)
        closeAfterCommandTimeout(active)
    }

    private fun closeAfterCommandTimeout(active: Session) {
        val obsolete = synchronized(sessionGuard) {
            if (active.liveness.hasTransfer && currentSession() === active) null else detach(active)
        }
        obsolete?.let { closeTransport(it.transport, "cmd-timeout") }
    }

    internal fun dropUnhealthyConnection() {
        val obsolete = synchronized(sessionGuard) {
            val active = session ?: return
            val lan = networks.current.value
            if (active.usableOn(lan)) {
                // Keep the actual route snapshot available for a subsequent recovery.
                lastNetwork = lan
                null
            } else detach(active)
        }
        obsolete?.let { closeTransport(it.transport, "unhealthy") }
    }

    suspend fun disconnect() {
        revision.updateAndGet { it + 1 }
        resumeSavedDevice = false
        connectionMutex.withLock {
            val obsolete = synchronized(sessionGuard) {
                lastDevice = null
                lastNetwork = null
                lastSource = null
                detach()
            }
            obsolete?.let { closeTransport(it.transport, "disconnect") }
        }
    }

    /**
     * Drop the live transport but keep the saved-device resume armed: Mi TV's
     * adbd hands out a single LAN connection at a time, so a backgrounded phone
     * must release its slot for the other phone. ConnectionRecovery reconnects
     * on resume because [previousDevice] stays populated.
     */
    suspend fun yieldTransport() {
        revision.updateAndGet { it + 1 }
        connectionMutex.withLock {
            val obsolete = synchronized(sessionGuard) { detach() }
            obsolete?.let { closeTransport(it.transport, "yield") }
        }
    }

    /** Retry the last active endpoint, without prompting to authorize an unknown TV. */
    suspend fun reconnect(): ConnectResult? {
        val request = recoveryRevision
        val device = synchronized(sessionGuard) {
            val previous = lastDevice ?: return null
            if (!mayResumeSavedDevice) return null
            val current = networks.current.value
            val old = lastNetwork
            if (old != current && !(old != null && current != null &&
                    lastSource?.let { current.retainsRouteFrom(old, it) } == true)
            ) {
                return ConnectResult.Error(message(R.string.network_changed))
            }
            previous
        }
        return connectKnown(device, request)
    }

    internal fun canRecoverOn(lan: LanNetwork): Boolean = synchronized(sessionGuard) {
        val old = lastNetwork ?: return true
        lan.isSameLanAs(old) || lastSource?.let { lan.retainsRouteFrom(old, it) } == true
    }

    /** Check foreground liveness without tearing down streams on a single slow probe. */
    suspend fun ping(): Boolean {
        val active = currentSession() ?: return false
        if (synchronized(sessionGuard) { active.liveness.hasTransfer }) return currentSession() === active
        val alive = try {
            // A socket write during open or close can outlast coroutine cancellation. Bound the
            // watchdog independently and cap this session at one unfinished heartbeat.
            runConnectionWork(timeoutMs = 5_000, workerSlot = active.heartbeatWorker) {
                withContext(OperationSession(active)) {
                    exec("printf tvtools-heartbeat", timeoutMs = 4_000, detachOnTimeout = false) == "tvtools-heartbeat"
                }
            } == true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        val obsolete = synchronized(sessionGuard) {
            if (currentSession() !== active) return false
            if (active.liveness.shouldDisconnectAfterHeartbeat(alive)) detach(active) else null
        }
        obsolete?.let { closeTransport(it.transport, "heartbeat") }
        return obsolete == null
    }

    private suspend fun openStream(
        destination: String,
        timeoutMs: Long = 5_000,
        detachOnTimeout: Boolean = true,
    ): AdbStream {
        val active = operationSession()
        val deadline = if (detachOnTimeout) closeOnDeadline(active, timeoutMs) else null
        val stream = try {
            withTimeoutOrNull(timeoutMs) {
                active.opening.withLock {
                    if (currentSession() !== active) throw IOException(message(R.string.network_changed))
                    runInterruptible(Dispatchers.IO) { active.transport.open(destination) }
                }
            }
        } finally {
            deadline?.cancel()
        }
        if (stream == null) {
            if (detachOnTimeout) closeAfterCommandTimeout(active)
            throw IOException(message(R.string.network_stream_timeout))
        }
        if (currentSession() !== active) {
            runCatching { stream.close() }
            throw IOException(message(R.string.network_changed))
        }
        return stream
    }

    // ---------------- fast input channel ----------------
    //
    // Every `input` key press used to open a brand-new ADB shell (stream setup +
    // shell spawn), which made the remote feel sluggish on cheap TVs. Inputs now
    // go through one long-lived shell. Commands are written and forgotten, so the
    // UI never waits for the TV to finish; a DONE marker bounds the queue while a
    // key is held so a long hold can't leave a backlog after release.

    // One thread keeps key presses in the exact order the user pressed them.
    private val fastDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "tvtools-input").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val fastScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fastMutex = Mutex()
    private var fastStream: AdbStream? = null
    private var fastOut: OutputStream? = null
    private var fastDrain: Job? = null
    private val fastPending = AtomicInteger(0)
    private val fastMarker = "__TVT_DONE__"

    // Persistent TV-side injector. A tiny jar runs under app_process as the shell
    // user and calls InputManager.injectInputEvent directly. That removes the
    // per-key `input`/ART process spawn, which is the main remaining latency on
    // older TVs. If it cannot start, every key falls back to the input shell.
    private val inputServerMutex = Mutex()
    private var inputServer: AdbStream? = null
    private var inputServerOut: OutputStream? = null
    private var inputServerDrain: Job? = null

    @Volatile
    private var inputServerReady = false

    @Volatile
    private var pendingSince = 0L

    @Volatile
    private var lastKeyCode = -1

    @Volatile
    private var lastKeyAt = 0L

    /** Uptime of the last input sent to the TV — used to pause status polling. */
    @Volatile
    var lastInputAt: Long = 0L
        private set

    /** True when the remote was used within [withinMs]. */
    fun recentlyInteracted(withinMs: Long = 2_500): Boolean =
        lastInputAt > 0 && SystemClock.elapsedRealtime() - lastInputAt < withinMs

    private suspend fun ensureFastShell(): AdbStream {
        fastStream?.let { return it }
        val stream = openStream("shell:")
        fastStream = stream
        fastOut = stream.openOutputStream()
        fastPending.set(0)
        fastDrain = fastScope.launch {
            val buf = ByteArray(8 * 1024)
            val tail = StringBuilder()
            try {
                val input = stream.openInputStream()
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n == 0) continue
                    tail.append(String(buf, 0, n, Charsets.UTF_8))
                    var index = tail.indexOf(fastMarker)
                    while (index >= 0) {
                        fastPending.updateAndGet { (it - 1).coerceAtLeast(0) }
                        tail.delete(0, index + fastMarker.length)
                        index = tail.indexOf(fastMarker)
                    }
                    // Never let unread chatter grow without bound.
                    if (tail.length > 4_096) tail.delete(0, tail.length - 1_024)
                }
            } catch (_: Exception) {
            } finally {
                if (fastStream === stream) {
                    fastStream = null
                    fastOut = null
                    fastPending.set(0)
                }
            }
        }
        return stream
    }

    /** Assumes [fastMutex] is held. */
    private fun closeFastShellLocked() {
        fastDrain?.cancel()
        fastDrain = null
        try {
            fastOut?.close()
        } catch (_: Exception) {
        }
        fastOut = null
        try {
            fastStream?.close()
        } catch (_: Exception) {
        }
        fastStream = null
        fastPending.set(0)
    }

    /** No mutex required: safe to call from the drain's finally block. */
    private fun closeInputServerState() {
        inputServerDrain?.cancel()
        inputServerDrain = null
        try {
            inputServerOut?.close()
        } catch (_: Exception) {
        }
        inputServerOut = null
        try {
            inputServer?.close()
        } catch (_: Exception) {
        }
        inputServer = null
        inputServerReady = false
    }

    /**
     * Start (or reuse) the persistent TV-side key injector.
     *
     * Pushes a ~2 KB jar to /data/local/tmp and runs it with app_process. It talks
     * over stdin, so no port is exposed. Returns false when the TV blocks the
     * mechanism (old firmware, missing app_process), in which case callers keep
     * using the input shell.
     */
    suspend fun startInputServer(): Boolean = if (!isConnected) false else onSession {
        if (inputServerReady) return@onSession true
        inputServerMutex.withLock {
            if (inputServerReady) return@withLock true
            var stream: AdbStream? = null
            try {
                val jar = File(appContext.cacheDir, "tvtools-input.jar")
                if (!jar.exists() || jar.length() == 0L) {
                    appContext.assets.open("tvtools-input.jar").use { input ->
                        jar.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                val remoteJar = "/data/local/tmp/tvtools-input.jar"
                val remoteSize = try {
                    exec("stat -c %s $remoteJar 2>/dev/null", timeoutMs = 5_000)
                        .trim().toLongOrNull()
                } catch (_: Exception) {
                    null
                }
                if (remoteSize != jar.length()) {
                    pushFile(jar, remoteJar)
                }

                stream = openStream(
                    "shell:CLASSPATH=$remoteJar app_process /system/bin " +
                        "com.tvtools.app.input.InputServer"
                )
                val reader = BufferedReader(InputStreamReader(stream.openInputStream()))
                val first = withTimeoutOrNull(6_000) {
                    runInterruptible(Dispatchers.IO) { reader.readLine() }
                }
                if (first != "TVT_READY") {
                    Log.w("TvToolsInput", "injector did not start: ${first ?: "timeout"}")
                    try {
                        stream.close()
                    } catch (_: Exception) {
                    }
                    return@withLock false
                }

                inputServer = stream
                inputServerOut = stream.openOutputStream()
                inputServerReady = true
                val owned = stream
                inputServerDrain = fastScope.launch {
                    try {
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.startsWith("TVT_FAIL") || line.startsWith("TVT_ERR")) {
                                Log.w("TvToolsInput", line)
                            }
                        }
                    } catch (_: Exception) {
                    } finally {
                        if (inputServer === owned) closeInputServerState()
                    }
                }
                Log.i("TvToolsInput", "persistent injector ready")
                true
            } catch (e: Exception) {
                Log.w("TvToolsInput", "injector unavailable: ${e.message}", e)
                try {
                    stream?.close()
                } catch (_: Exception) {
                }
                closeInputServerState()
                false
            }
        }
    }

    /** Write one or more Android keycodes to the injector, one line at a time. */
    private suspend fun writeInputServer(keys: String): Boolean = withContext(fastDispatcher) {
        inputServerMutex.withLock {
            if (!inputServerReady) return@withLock false
            try {
                val out = inputServerOut ?: return@withLock false
                out.write((keys + "\n").toByteArray(Charsets.UTF_8))
                out.flush()
                lastInputAt = SystemClock.elapsedRealtime()
                true
            } catch (e: Exception) {
                Log.w("TvToolsInput", "injector write failed: ${e.message}")
                closeInputServerState()
                false
            }
        }
    }

    /** Open both fast paths before the first key so the first press feels instant. */
    suspend fun warmUpInput() {
        // Keep the shell warm first: it is the fallback while the injector starts.
        writeFast("true", trackCompletion = false)
        startInputServer()
    }

    private suspend fun writeFast(command: String, trackCompletion: Boolean = true): Boolean =
        withContext(fastDispatcher) {
            fastMutex.withLock {
                try {
                    val stream = ensureFastShell()
                    val out = fastOut ?: stream.openOutputStream().also { fastOut = it }
                    if (trackCompletion && fastPending.getAndIncrement() == 0) {
                        pendingSince = SystemClock.elapsedRealtime()
                    }
                    val payload = if (trackCompletion) {
                        "$command; echo $fastMarker\n"
                    } else {
                        "$command\n"
                    }
                    out.write(payload.toByteArray(Charsets.UTF_8))
                    out.flush()
                    lastInputAt = SystemClock.elapsedRealtime()
                    true
                } catch (_: Exception) {
                    closeFastShellLocked()
                    false
                }
            }
        }

    // ---------------- shell ----------------

    /**
     * Execute a one-shot shell command, returning full stdout as String.
     * Close the underlying transport at the deadline even if libadb is blocked
     * sending a stream close packet.
     */
    suspend fun exec(command: String, timeoutMs: Long = 45_000, detachOnTimeout: Boolean = true): String = onSession {
        val active = operationSession()
        val started = SystemClock.elapsedRealtime()
        val deadline = if (detachOnTimeout) closeOnDeadline(active, timeoutMs) else null
        try {
            val stream = openStream("shell:$command", timeoutMs = minOf(timeoutMs, 5_000), detachOnTimeout = detachOnTimeout)
            try {
                val result = withTimeoutOrNull(timeoutMs) { runInterruptible { readStreamFully(stream) } }
                if (result == null || SystemClock.elapsedRealtime() - started >= timeoutMs) {
                    throw IOException(appContext.getString(R.string.network_command_timeout, timeoutMs / 1000))
                }
                if (currentSession() !== active) throw IOException(message(R.string.network_changed))
                result
            } finally {
                runCatching { stream.close() }
            }
        } finally {
            deadline?.cancel()
        }
    }

    private fun readStreamFully(stream: AdbStream): String {
        val out = ByteArrayOutputStream()
        val input = stream.openInputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = try {
                input.read(buf)
            } catch (e: IOException) {
                // libadb throws "Stream closed." when the remote closes with an empty queue — treat as EOF
                if (e.message?.contains("closed", ignoreCase = true) == true) -1 else throw e
            }
            if (n < 0) break
            if (n > 0) out.write(buf, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    /** Open an interactive shell stream (caller owns it, must close). */
    suspend fun openShell(): AdbStream = withContext(Dispatchers.IO) {
        openStream("shell:")
    }

    /** Run a long-lived command whose stdout is binary (e.g. screenrecord). */
    suspend fun openCommandStream(command: String): AdbStream = withContext(Dispatchers.IO) {
        openStream("shell:$command")
    }

    /**
     * Open a raw ADB `exec:` service. No PTY is allocated, so binary output
     * (H.264, tar, …) is not translated or buffered by a terminal.
     */
    suspend fun openExecStream(command: String): AdbStream = withContext(Dispatchers.IO) {
        openStream("exec:$command")
    }

    /** Read the four identifying properties in a single shell call. */
    suspend fun deviceIdentity(): DeviceIdentity {
        val command = "getprop ro.product.model; getprop ro.product.manufacturer; " +
            "getprop ro.product.device; getprop ro.build.version.release"
        val lines = exec(command).replace("\r\n", "\n").split("\n")
        fun value(index: Int): String = lines.getOrNull(index)?.trim()?.takeUnless { it.isEmpty() } ?: ""
        return DeviceIdentity(value(0), value(1), value(2), value(3))
    }

    /** Package names currently known to the package manager. A failure is surfaced, not hidden. */
    suspend fun installedPackageNames(): Set<String> = withContext(Dispatchers.IO) {
        exec("pm list packages").replace("\r\n", "\n").split("\n")
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    /** Packages disabled for the current user. A failure is surfaced, not hidden. */
    suspend fun disabledPackageNames(): Set<String> = withContext(Dispatchers.IO) {
        exec("pm list packages -d").replace("\r\n", "\n").split("\n")
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    /** Best-effort package that currently owns Home; null when it cannot be read. */
    suspend fun currentHomePackage(): String? = try {
        val output = exec(
            "cmd package resolve-activity --brief -a android.intent.action.MAIN " +
                "-c android.intent.category.HOME",
            timeoutMs = 10_000,
            detachOnTimeout = false,
        )
        output.replace("\r\n", "\n").lineSequence()
            .map { it.trim() }
            .lastOrNull { it.contains('/') }
            ?.substringBefore('/')
            ?.substringAfterLast(' ')
            ?.takeIf { it.contains('.') }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    // ---------------- sync (file ops) ----------------

    private suspend fun <T> withSync(block: (AdbSync) -> T): T {
        val stream = openStream("sync:")
        try {
            return AdbSync(stream, appContext).let(block)
        } finally {
            try {
                stream.close()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun listFiles(path: String): List<AdbSync.RemoteEntry> = withContext(Dispatchers.IO) {
        withSync { it.list(path) }
            .filter { it.name != "." && it.name != ".." }
    }

    suspend fun statFile(path: String): AdbSync.Stat = withContext(Dispatchers.IO) {
        withSync { it.stat(path) }
    }

    suspend fun pullFile(remotePath: String, local: File, expectedSize: Long = -1,
                         onProgress: ((Long) -> Unit)? = null) = withTransferSession {
        withFileTransferStream("sync:") { stream, progress ->
            runInterruptible {
                AdbSync(stream, appContext).pull(remotePath, local, expectedSize) { done ->
                    progress()
                    onProgress?.invoke(done)
                }
            }
        }
    }

    /** Push a file as raw bytes and wait for the TV to confirm it saved the complete file. */
    suspend fun pushFile(local: File, remotePath: String,
                         onProgress: ((Long) -> Unit)? = null) {
        uploadFile(local, remotePath, null, onProgress)
    }

    /** Shares keep any existing destination and use the supplied unique alternate name. */
    internal suspend fun pushSharedFile(
        local: File,
        remotePath: String,
        fallbackPath: String,
        onProgress: (Long) -> Unit,
    ): String = uploadFile(local, remotePath, fallbackPath, onProgress)

    private suspend fun uploadFile(
        local: File,
        remotePath: String,
        fallbackPath: String?,
        onProgress: ((Long) -> Unit)?,
    ): String = withTransferSession { active ->
        val size = local.length()
        val maxPayload = runInterruptible { active.transport.maxData }
        val temporary = File(File(remotePath).parent, ".tvtools-${java.util.UUID.randomUUID()}.part")
        val command = fileUploadCommand(remotePath, temporary.path, size, fallbackPath)
        val throttle = ProgressThrottle(size)
        var savedPath: String? = null
        try {
            local.inputStream().use { input ->
                withFileTransferStream("exec:$command") { stream, progress ->
                    val reader = stream.openInputStream().bufferedReader()
                    val ready = awaitTransferReply(30_000, progress) {
                        runInterruptible { reader.readLine() }
                    }
                    if (ready != FILE_UPLOAD_READY) {
                        throw IOException(message(R.string.network_transfer_size_mismatch))
                    }
                    progress()
                    runInterruptible {
                        copyAdbFilePayload(input, stream.openOutputStream(), size, maxPayload) { done ->
                            // Liveness is per chunk; only UI callbacks are throttled.
                            progress()
                            if (throttle.shouldEmit(done)) onProgress?.invoke(done)
                        }
                    }
                    onProgress?.let { report -> if (throttle.force(size)) report(size) }
                    // Finalising a large file on a slow TV can take much longer than the shell
                    // start-up. Bound the acknowledgement explicitly and keep the idle watchdog
                    // fed while waiting, so a progressing transfer is never mistaken for a stall.
                    val saved = awaitTransferReply(120_000, progress) {
                        runInterruptible { reader.readLine() }
                    }
                    val result = when (saved) {
                        FILE_UPLOAD_SAVED -> remotePath
                        FILE_UPLOAD_SAVED_FALLBACK -> fallbackPath
                            ?: throw IOException(message(R.string.network_transfer_size_mismatch))
                        else -> throw IOException(message(R.string.network_transfer_size_mismatch))
                    }
                    savedPath = result
                    result
                }
            }
        } finally {
            // The TV's EXIT trap normally removes the staging file. A cancelled or dropped
            // shell can leave it behind; clean up without masking the original failure.
            if (savedPath == null) {
                withContext(NonCancellable) {
                    withTimeoutOrNull(5_000) {
                        runCatching {
                            val quoted = temporary.path.replace("'", "'\\''")
                            exec("rm -f '$quoted'", timeoutMs = 4_000, detachOnTimeout = false)
                        }
                    }
                }
            }
        }
    }

    /** Keep a transfer's idle window alive while the TV prepares or finalises a file. */
    private suspend fun <T> awaitTransferReply(
        timeoutMs: Long,
        progress: () -> Unit,
        read: suspend () -> T?,
    ): T? = coroutineScope {
        val ticker = launch {
            while (isActive) {
                delay(10_000)
                progress()
            }
        }
        try {
            withTimeoutOrNull(timeoutMs) { read() }
        } finally {
            ticker.cancel()
        }
    }

    private suspend fun <T> withFileTransferStream(
        destination: String,
        operation: suspend (AdbStream, progress: () -> Unit) -> T,
    ): T {
        val active = operationSession()
        try {
            return withAdbFileTransferTimeout(
                60_000,
                onUnresponsive = { detach(active)?.let { closeTransport(it.transport, "transfer-stall") } },
                onCancel = {},
            ) { progress ->
                val stream = openStream(destination, detachOnTimeout = false)
                try {
                    operation(stream, progress)
                } finally {
                    // libadb can block sending CLSE on the transport's write lock.
                    fastScope.launch { runCatching { stream.close() } }
                }
            }
        } catch (failure: AdbFileTransferStalled) {
            throw IOException(message(R.string.network_transfer_stalled), failure)
        }
    }

    /** Send audio without a terminal or a half-close, with an acknowledgment from the TV. */
    internal suspend fun uploadMusic(
        local: File,
        filename: String,
        token: String,
        sha256: String,
        onProgress: (Long) -> Unit,
    ): String {
        requireDeviceSession()
        return withTransferSession { active ->
            val size = local.length()
            require(size > 0)
            val directory = "/sdcard/Music"
            val maxPayload = runInterruptible { active.transport.maxData }
            val command = musicUploadCommand(directory, filename, token, size, sha256)
            withFileTransferStream("exec:$command") { stream, progress ->
                val reader = stream.openInputStream().bufferedReader()
                val ready = withTimeoutOrNull(30_000) { runInterruptible { reader.readLine() } }
                if (ready?.startsWith("$MUSIC_UPLOAD_SAVED ") == true) {
                    onProgress(size)
                    return@withFileTransferStream "$directory/${ready.removePrefix("$MUSIC_UPLOAD_SAVED ")}"
                }
                if (ready != MUSIC_UPLOAD_READY) throw IOException("TV refused to open the audio destination")
                progress()
                val output = stream.openOutputStream()
                runInterruptible {
                    local.inputStream().use { input ->
                        copyAdbFilePayload(input, output, size, maxPayload) { done ->
                            progress()
                            onProgress(done)
                        }
                    }
                }
                val saved = withTimeoutOrNull(15_000) { runInterruptible { reader.readLine() } }
                val name = saved?.takeIf { it.startsWith("$MUSIC_UPLOAD_SAVED ") }
                    ?.removePrefix("$MUSIC_UPLOAD_SAVED ")
                    ?: throw IOException("TV did not acknowledge the completed audio file")
                "$directory/$name"
            }
        }
    }

    internal suspend fun indexMusic(remotePath: String) {
        val uri = android.net.Uri.fromFile(File(remotePath)).toString()
        exec(
            "am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d ${adbShellQuote(uri)}",
            timeoutMs = 8_000,
            detachOnTimeout = false,
        )
    }

    internal suspend fun playMusic(remotePath: String, mime: String) {
        val path = remotePath.replace("'", "''")
        val where = "_data='$path'"
        val mediaUri = "content://media/external/audio/media"
        val id = try {
            exec(
                "content query --uri $mediaUri --projection _id --where ${adbShellQuote(where)} 2>/dev/null",
                timeoutMs = 8_000,
                detachOnTimeout = false,
            ).let { Regex("\\b_id=(\\d+)").find(it)?.groupValues?.get(1) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            requireDeviceSession()
            null
        }
        val fileUri = android.net.Uri.fromFile(File(remotePath)).toString()
        for (uri in listOfNotNull(id?.let { "$mediaUri/$it" }, fileUri)) {
            val result = exec(
                "am start -W -a android.intent.action.VIEW -d ${adbShellQuote(uri)} -t ${adbShellQuote(mime)} " +
                    "--grant-read-uri-permission 2>&1; printf '\\nTVTOOLS_PLAYER_EXIT=%s\\n' \$?",
                timeoutMs = 20_000,
                detachOnTimeout = false,
            )
            val lines = result.lineSequence().map { it.trim() }
            if (lines.any { it == "TVTOOLS_PLAYER_EXIT=0" } && lines.none {
                    it.startsWith("Error:", ignoreCase = true) || it.equals("Status: timeout", ignoreCase = true)
                }) return
        }
        throw IOException("TV could not open the audio track")
    }

    suspend fun deleteFile(path: String): String = exec("rm -rf '${path.replace("'", "'\\''")}'")

    suspend fun mkdir(path: String): String = exec("mkdir -p '${path.replace("'", "'\\''")}'")

    suspend fun rename(from: String, to: String): String =
        exec("mv '${from.replace("'", "'\\''")}' '${to.replace("'", "'\\''")}'")

    // ---------------- convenience ----------------

    /**
     * Remote-friendly key press. Prefers the persistent injector (a few ms);
     * falls back to the input shell, where repeats are bounded so a long hold
     * cannot leave a backlog after release.
     */
    suspend fun keyEvent(code: Int) {
        if (inputServerReady && writeInputServer(code.toString())) return
        val now = SystemClock.elapsedRealtime()
        val repeat = code == lastKeyCode && now - lastKeyAt in 0..320
        lastKeyCode = code
        lastKeyAt = now
        if (repeat && fastPending.get() >= 2) {
            val stalled = pendingSince > 0 && now - pendingSince > 4_000
            if (!stalled) return
            // The TV stopped answering markers; don't stay stuck forever.
            fastPending.set(0)
            pendingSince = 0
        }
        if (!writeFast("input keyevent $code")) {
            try {
                exec("input keyevent $code", timeoutMs = 15_000)
            } catch (_: Exception) {
            }
        }
    }

    /** Key press that is never dropped — used by macros and timed sequences. */
    suspend fun keyEventExact(code: Int) {
        if (inputServerReady && writeInputServer(code.toString())) return
        if (!writeFast("input keyevent $code")) {
            try {
                exec("input keyevent $code", timeoutMs = 15_000)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Send the same key [count] times in a single `input` invocation.
     * Far cheaper than [count] separate process spawns on the TV.
     */
    suspend fun keyEventRepeated(code: Int, count: Int) {
        if (count <= 0) return
        val batch = count.coerceAtMost(40)
        val keys = List(batch) { code.toString() }.joinToString(" ")
        if (inputServerReady && writeInputServer(keys)) return
        if (!writeFast("input keyevent $keys")) {
            try {
                exec("input keyevent $keys", timeoutMs = 15_000)
            } catch (_: Exception) {
            }
        }
    }

    /** Send text to the TV (spaces escaped for the shell `input` command). */
    suspend fun inputText(text: String) {
        if (text.isBlank()) return
        val escaped = text
            .replace("\\", "\\\\")
            .replace("'", "'\\''")
            .replace(" ", "%s")
        if (!writeFast("input text '$escaped'")) {
            try {
                exec("input text '$escaped'", timeoutMs = 20_000)
            } catch (_: Exception) {
            }
        }
    }

    suspend fun inputTap(x: Int, y: Int) {
        if (!writeFast("input tap $x $y")) {
            try {
                exec("input tap $x $y", timeoutMs = 20_000)
            } catch (_: Exception) {
            }
        }
    }

    suspend fun inputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 250) {
        if (!writeFast("input swipe $x1 $y1 $x2 $y2 $durationMs")) {
            try {
                exec("input swipe $x1 $y1 $x2 $y2 $durationMs", timeoutMs = 25_000)
            } catch (_: Exception) {
            }
        }
    }

    /** TV screen resolution, cached only for the current session. */
    suspend fun getScreenSize(): Pair<Int, Int> = onSession {
        val active = operationSession()
        active.screenSize?.let { return@onSession it }
        val out = exec("wm size", timeoutMs = 15_000)
        val match = Regex("(\\d{3,5})x(\\d{3,5})").find(out)
        val size = if (match != null) {
            match.groupValues[1].toInt() to match.groupValues[2].toInt()
        } else 1920 to 1080
        active.screenSize = size
        size
    }

    /**
     * Wi-Fi (or ethernet) MAC address — needed for Wake-on-LAN.
     * `ip -o link` works on Android TVs where the sysfs address file is restricted
     * or returns the fake 02:00:00:00:00:00 address.
     */
    suspend fun getMacAddress(): String? {
        return try {
            val out = exec(
                "ip -o link show wlan0 2>/dev/null; ip -o link show eth0 2>/dev/null; " +
                    "cat /sys/class/net/wlan0/address 2>/dev/null; cat /sys/class/net/eth0/address 2>/dev/null",
                timeoutMs = 10_000,
            )
            val macRegex = Regex("([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}")
            out.replace("\r\n", "\n").lineSequence()
                .mapNotNull { macRegex.find(it)?.value?.lowercase() }
                .firstOrNull { it != "00:00:00:00:00:00" && it != "02:00:00:00:00:00" && it != "ff:ff:ff:ff:ff:ff" }
        } catch (_: Exception) {
            null
        }
    }

    /** Open a file that already exists on the TV with its default app. */
    suspend fun openFileOnTv(remotePath: String, mimeType: String? = null) {
        val mime = mimeType ?: "*/*"
        exec("am start -a android.intent.action.VIEW -d 'file://$remotePath' -t '$mime'", timeoutMs = 20_000)
    }

    suspend fun rebootTv(): String = exec("reboot", timeoutMs = 20_000)

    /** Take a screenshot: save on device then pull via sync (binary safe). */
    suspend fun screencap(local: File) = onSession {
        val remote = "/data/local/tmp/tvtools_screen.png"
        exec("screencap -p $remote", timeoutMs = 120_000)
        try {
            withSync { it.pull(remote, local) }
        } finally {
            try {
                exec("rm -f $remote", timeoutMs = 15_000)
            } catch (_: Exception) {
            }
        }
    }

    // ---------------- install preflight ----------------

    /**
     * Free bytes on the partitions an install writes to, or null when the TV
     * cannot report them. Unrecognised `df` output, a timeout and a dropped
     * session all resolve to null: a preflight must never block a good install.
     *
     * `/data/local/tmp`, `/data/app` and `/data` are queried together because the
     * staged APK and the unpacked app can land on different mounts; when several
     * rows describe one filesystem the smallest figure wins.
     */
    suspend fun installFreeSpaceBytes(): Long? {
        val output = try {
            // `df` is a single short read. Never let a slow reply tear down a healthy
            // session: a preflight is advisory, so a timeout just skips the check.
            exec(
                "df -k /data/local/tmp /data/app /data 2>/dev/null",
                timeoutMs = 12_000,
                detachOnTimeout = false,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        return parseDfAvailableBytes(output)
    }

    /**
     * Version code of a package already on the TV, or null when it is not installed
     * or the TV cannot answer. One short read: an unknown version must never block
     * an install, so no failure escapes from this preflight.
     */
    suspend fun installedVersionCode(packageName: String): Long? {
        val output = try {
            exec(
                "dumpsys package ${adbShellQuote(packageName)} 2>/dev/null | grep -m1 versionCode=",
                timeoutMs = 8_000,
                detachOnTimeout = false,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        return Regex("""versionCode=(\d+)""").find(output)?.groupValues?.get(1)?.toLongOrNull()
    }

    /** Best-effort display version for the install preview; null on any failure. */
    suspend fun installedVersionName(packageName: String): String? {
        val output = try {
            exec(
                "dumpsys package ${adbShellQuote(packageName)} 2>/dev/null | grep -m1 versionName=",
                timeoutMs = 6_000,
                detachOnTimeout = false,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        return Regex("""versionName=(\S+)""").find(output)?.groupValues?.get(1)
    }

    /** Push an APK and install it. Returns pm output (contains "Success" on success). */
    suspend fun installApk(
        localApk: File,
        onProgress: ((Long) -> Unit)? = null,
        onInstalling: (() -> Unit)? = null,
    ): String = onSession {
        val remote = "/data/local/tmp/tvtools_install_${java.util.UUID.randomUUID()}.apk"
        try {
            // Large APKs stall on some TVs' sync SEND path. Use the acknowledged
            // exec upload that ordinary file transfers already rely on.
            uploadFile(localApk, remote, null, onProgress)
            // Advisory: a TV without `stat -c` must not turn a good install into a failure.
            val verified = exec("stat -c %s '$remote' 2>/dev/null", timeoutMs = 15_000)
                .trim().toLongOrNull()
            if (verified != null && verified != localApk.length()) {
                throw IOException(message(R.string.network_transfer_size_mismatch))
            }
            onInstalling?.invoke()
            val timeout = installTimeoutMs(localApk.length())
            try {
                exec("pm install -r '$remote'", timeoutMs = timeout, detachOnTimeout = false)
            } catch (e: SelectedSessionLost) {
                throw e
            } catch (e: IOException) {
                // Only retry a transient stream/connection failure. A command timeout means
                // `pm` is genuinely slow; retrying would double the wait for no benefit.
                if (!isTransientInstallError(e)) throw e
                // The verified APK is still staged on the TV, so retrying the install
                // does not require another large transfer.
                exec("pm install -r '$remote'", timeoutMs = timeout, detachOnTimeout = false)
            }
        } finally {
            runCatching { exec("rm -f '$remote'", detachOnTimeout = false) }
        }
    }

    /** Large packages take longer to verify and unpack on TV hardware. */
    private fun installTimeoutMs(bytes: Long): Long =
        (60_000L + bytes / (1024L * 1024L) * 1_000L).coerceAtMost(300_000L)

    private fun isTransientInstallError(error: IOException): Boolean {
        val text = error.message.orEmpty()
        return text.contains("closed", ignoreCase = true) ||
            text.contains("connection", ignoreCase = true) ||
            text.contains("reset", ignoreCase = true)
    }

    /** All APK paths of a package (base + splits), in `pm path` order. */
    suspend fun getPackagePaths(pkg: String): List<String> {
        return exec("pm path $pkg", timeoutMs = 15_000)
            .replace("\r\n", "\n").lineSequence()
            .map { it.trim().removePrefix("package:") }
            .filter { it.isNotBlank() }
            .toList()
    }

    /**
     * Install a split APK set (.apks/.xapk contents, or base + split files).
     * Pushes every APK to /data/local/tmp and runs `pm install-multiple`.
     */
    suspend fun installSplitApk(
        apks: List<File>,
        onProgress: ((Long) -> Unit)? = null,
        onInstalling: (() -> Unit)? = null,
    ): String = onSession {
            require(apks.isNotEmpty()) { appContext.getString(R.string.no_apk_files) }
            val remotePaths = ArrayList<String>()
            try {
                var pushed = 0L
                val total = apks.sumOf { it.length() }.coerceAtLeast(1)
                apks.forEachIndexed { index, file ->
                    val remote = "/data/local/tmp/tvtools_split_$index.apk"
                    pushFile(file, remote) { done ->
                        onProgress?.invoke(pushed + done)
                    }
                    pushed += file.length()
                    onProgress?.invoke(pushed)
                    remotePaths.add(remote)
                }
                onInstalling?.invoke()
                exec(
                    "pm install-multiple -r -g ${remotePaths.joinToString(" ")}",
                    timeoutMs = 300_000,
                )
            } finally {
                try {
                    exec("rm -f ${remotePaths.joinToString(" ")} 2>/dev/null", timeoutMs = 20_000)
                } catch (_: Exception) {
                }
            }
        }

    suspend fun uninstallApp(pkg: String): String = exec("pm uninstall $pkg")
    suspend fun forceStopApp(pkg: String): String = exec("am force-stop $pkg")
    suspend fun clearAppData(pkg: String): String = exec("pm clear $pkg")
    suspend fun disableApp(pkg: String): String = exec("pm disable-user --user 0 $pkg")
    suspend fun enableApp(pkg: String): String = exec("pm enable $pkg")
    suspend fun launchApp(pkg: String): String =
        exec("monkey -p $pkg -c android.intent.category.LAUNCHER 1")

    suspend fun openAppSettingsOnTv(pkg: String): String =
        exec("am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:$pkg")

    // ---------------- remote extras ----------------

    /** Send several key codes together (Android's `input keycombination`). */
    suspend fun inputKeyCombo(vararg codes: Int): String {
        return try {
            exec("input keycombination ${codes.joinToString(" ")}", timeoutMs = 15_000)
        } catch (_: Exception) {
            ""
        }
    }

    /** Open the TV's Google Assistant / voice search. */
    suspend fun assistant() {
        val out = try {
            exec("am start -a android.intent.action.VOICE_ASSIST", timeoutMs = 15_000)
        } catch (_: Exception) {
            ""
        }
        if (out.contains("Error", true) || out.contains("Exception", true) || out.isBlank()) {
            keyEvent(219) // KEYCODE_ASSIST
        }
    }

    suspend fun mouseMove(x: Int, y: Int) {
        // Air mouse fires every ~120 ms: never queue stale moves.
        if (fastPending.get() >= 2) return
        if (!writeFast("input motionevent MOVE $x $y")) {
            try {
                exec("input motionevent MOVE $x $y", timeoutMs = 12_000)
            } catch (_: Exception) {
            }
        }
    }

    suspend fun mouseDown(x: Int, y: Int) {
        if (!writeFast("input motionevent DOWN $x $y")) {
            try {
                exec("input motionevent DOWN $x $y", timeoutMs = 12_000)
            } catch (_: Exception) {
            }
        }
    }

    suspend fun mouseUp(x: Int, y: Int) {
        if (!writeFast("input motionevent UP $x $y")) {
            try {
                exec("input motionevent UP $x $y", timeoutMs = 12_000)
            } catch (_: Exception) {
            }
        }
    }

    /** Package currently in the foreground (best effort across Android TV versions). */
    suspend fun foregroundPackage(): String? {
        val out = try {
            exec(
                "dumpsys activity activities 2>/dev/null | grep -E 'mResumedActivity|topResumedActivity|mFocusedApp' | head -5",
                timeoutMs = 12_000,
            )
        } catch (_: Exception) {
            ""
        }
        Regex("([a-zA-Z][\\w.]*)/[\\w.$]+").find(out)?.groupValues?.get(1)?.let { return it }
        return Regex("package=([\\w.]+)").find(out)?.groupValues?.get(1)
    }

    /** Parse the active media session (title, artist, position, duration). */
    suspend fun nowPlaying(detachOnTimeout: Boolean = true): com.tvtools.app.data.NowPlaying? {
        val dump = try {
            exec("dumpsys media_session", timeoutMs = 20_000, detachOnTimeout = detachOnTimeout)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        return com.tvtools.app.data.parseMediaSession(dump, appContext.getString(R.string.unknown_media))
    }

    /** Best-effort seek: players move in ~10 s steps for FF/rewind key events. */
    suspend fun seekRelative(deltaMs: Long) {
        val steps = (kotlin.math.abs(deltaMs) / 10_000).coerceIn(1, 30).toInt()
        val key = if (deltaMs >= 0) 90 else 89
        keyEventRepeated(key, steps)
    }

    /** Set media volume (0–15) on the TV. */
    suspend fun setMediaVolume(level: Int) {
        val safe = level.coerceIn(0, 15)
        try {
            val out = exec("media volume --stream 3 --set $safe 2>&1", timeoutMs = 12_000)
            if (out.contains("Error", true) || out.contains("Unknown", true)) {
                exec("cmd media_session volume --stream 3 --set $safe 2>&1", timeoutMs = 12_000)
            }
        } catch (_: Exception) {
        }
    }

    /** Current media volume (0–15), or null when the TV doesn't report it. */
    suspend fun getMediaVolume(): Int? {
        val outputs = listOf(
            "cmd media_session volume --stream 3 --get 2>&1",
            "media volume --stream 3 --get 2>&1",
        )
        for (command in outputs) {
            val out = try {
                exec(command, timeoutMs = 10_000)
            } catch (_: Exception) {
                ""
            }
            Regex("volume is (\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        }
        return null
    }

    suspend fun mediaCommand(command: String): String =
        exec("cmd media_session dispatch $command", timeoutMs = 15_000)
}

/**
 * Smallest "Available" figure in `df -k` output, in bytes, or null when no row
 * can be understood. Each requested path gets its own row, so the minimum is the
 * conservative answer for an install that may write to any of them.
 *
 * Blocks are read as 1 KiB because the caller passes `-k`. A device whose `df`
 * reports another unit only makes the estimate optimistic, which skips the check
 * rather than blocking a valid install.
 */
internal fun parseDfAvailableBytes(output: String): Long? {
    var column = 3 // Filesystem, 1K-blocks, Used, Available, Use%, Mounted on
    var smallest: Long? = null
    for (raw in output.replace("\r\n", "\n").split('\n')) {
        val tokens = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) continue
        val header = tokens.indexOfFirst { it.equals("Available", true) || it.equals("Avail", true) }
        if (header >= 0) {
            // Some builds wrap the header, others omit it; fall back to the usual column.
            column = header
            continue
        }
        val blocks = tokens.getOrNull(column)?.toLongOrNull() ?: continue
        if (blocks < 0 || blocks > Long.MAX_VALUE / 1024L) continue
        val bytes = blocks * 1024L
        smallest = smallest?.let { minOf(it, bytes) } ?: bytes
    }
    return smallest
}
