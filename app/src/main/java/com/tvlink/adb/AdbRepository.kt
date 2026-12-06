package com.tvlink.adb

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/**
 * ADB 仓库：设备发现/连接、shell、应用管理、静默推送安装、图标缓存。
 * 单连接语义：同一时刻只持有一个 [AdbSession]（电视通常只接一台）。
 */
class AdbRepository(private val app: Application, private val scope: CoroutineScope) {

    // ── 状态 ──
    private val _devices = MutableStateFlow<List<TvDevice>>(emptyList())
    val devices: StateFlow<List<TvDevice>> = _devices.asStateFlow()

    private val _usbDevices = MutableStateFlow<List<UsbDevice>>(emptyList())
    val usbDevices: StateFlow<List<UsbDevice>> = _usbDevices.asStateFlow()

    private val _connected = MutableStateFlow<TvDevice?>(null)
    val connected: StateFlow<TvDevice?> = _connected.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _tvApps = MutableStateFlow<List<TvApp>>(emptyList())
    val tvApps: StateFlow<List<TvApp>> = _tvApps.asStateFlow()

    private val _installing = MutableStateFlow<String?>(null)
    val installing: StateFlow<String?> = _installing.asStateFlow()

    private var session: AdbSession? = null
    private val iconCache = LruCache<String, Bitmap>(24)

    val usbManager: UsbManager? = app.getSystemService(Context.USB_SERVICE) as? UsbManager

    init {
        refreshUsbDevices()
    }

    fun refreshUsbDevices() {
        _usbDevices.value = usbManager?.deviceList?.values?.toList().orEmpty()
    }

    // ═══════════════════ 扫描 / 连接 ═══════════════════

    suspend fun scanNetwork() {
        _scanning.value = true
        try {
            val (ip, prefixLen) = com.tvlink.core.Net.primaryIpv4WithMask() ?: return
            val hosts = com.tvlink.core.Net.subnetHosts(ip, prefixLen)
            val found = NetScanner.probeSubnet(hosts) { foundIp -> upsertDiscovered(foundIp) }
            val hints = NetScanner.ssdpBrands()
            found.forEach { ip ->
                hints[ip]?.let { upsertDiscovered(ip, it) }
            }
        } finally {
            _scanning.value = false
        }
    }

    private fun upsertDiscovered(ip: String, brandHint: String? = null) {
        val id = "$ip:5555"
        _devices.update { list ->
            val existing = list.firstOrNull { it.id == id }
            if (existing?.state == DeviceState.CONNECTED) list
            else {
                val dev = TvDevice(
                    id = id,
                    transport = TransportKind.NETWORK,
                    label = brandHint ?: "电视 $ip",
                    brand = brandHint,
                    state = DeviceState.DISCOVERED,
                )
                if (existing == null) list + dev else list.map { if (it.id == id) dev else it }
            }
        }
    }

    suspend fun connectDevice(dev: TvDevice): TvDevice? = when (dev.transport) {
        TransportKind.NETWORK -> {
            val (ip, port) = dev.id.substringBefore(":") to (dev.id.substringAfter(":", "5555").toIntOrNull() ?: 5555)
            connectNetwork(ip, port)
        }
        TransportKind.USB -> {
            val usb = usbManager?.deviceList?.values?.firstOrNull { d ->
                "usb:${d.serialNumber ?: d.deviceName}" == dev.id
            } ?: return null
            connectUsb(usb)
        }
    }

    suspend fun connectNetwork(ip: String, port: Int): TvDevice? {
        android.util.Log.w("tvlink", "connectNetwork enter $ip:$port")
        val id = "$ip:$port"
        com.tvlink.TvLink.prefs.lastNetworkTarget = id
        markConnecting(id)
        val res = runCatching {
            val transport = openTcpTransport(ip, port)
            val keys = withContext(Dispatchers.IO) { AdbKeys.loadOrCreate(app) }
            android.util.Log.w("tvlink", "pubkey=" + android.util.Base64.encodeToString(keys.publicKey.encoded, android.util.Base64.NO_WRAP))
            val s = AdbSession(TvDevice(id, TransportKind.NETWORK, "电视 $ip"), transport, keys)
            when (s.handshake()) {
                AdbSession.HandshakeResult.CONNECTED -> {
                    session = s
                    enrichDevice(s)
                    val dev = s.device.copy(state = DeviceState.CONNECTED)
                    upsert(dev)
                    _connected.value = dev
                    loadApps()
                    dev
                }
                AdbSession.HandshakeResult.UNAUTHORIZED -> {
                    s.close()
                    val dev = TvDevice(id, TransportKind.NETWORK, "电视 $ip", state = DeviceState.UNAUTHORIZED)
                    upsert(dev)
                    dev
                }
                AdbSession.HandshakeResult.FAILED -> {
                    s.close()
                    val dev = TvDevice(id, TransportKind.NETWORK, "电视 $ip", state = DeviceState.FAILED)
                    upsert(dev)
                    dev
                }
            }
        }.getOrElse { e ->
            android.util.Log.w("tvlink", "connectNetwork failed: ${e.javaClass.simpleName}: ${e.message}")
            val dev = TvDevice(id, TransportKind.NETWORK, "电视 $ip", state = DeviceState.FAILED)
            upsert(dev)
            dev
        }
        return res
    }

    suspend fun connectUsb(usb: UsbDevice): TvDevice? {
        val serial = usb.serialNumber ?: usb.deviceName
        val id = "usb:$serial"
        markConnecting(id)
        return runCatching {
            val conn = usbManager?.openDevice(usb) ?: return@runCatching null
            val transport = UsbTransport.open(usb, conn)
                ?: run { conn.close(); return@runCatching null }
            val keys = withContext(Dispatchers.IO) { AdbKeys.loadOrCreate(app) }
            val s = AdbSession(TvDevice(id, TransportKind.USB, usb.productName ?: "USB 设备"), transport, keys)
            when (s.handshake()) {
                AdbSession.HandshakeResult.CONNECTED -> {
                    session = s
                    enrichDevice(s)
                    val dev = s.device.copy(state = DeviceState.CONNECTED)
                    upsert(dev)
                    _connected.value = dev
                    loadApps()
                    dev
                }
                AdbSession.HandshakeResult.UNAUTHORIZED -> {
                    s.close()
                    TvDevice(id, TransportKind.USB, usb.productName ?: "USB 设备", state = DeviceState.UNAUTHORIZED)
                        .also { upsert(it) }
                }
                AdbSession.HandshakeResult.FAILED -> {
                    s.close()
                    TvDevice(id, TransportKind.USB, usb.productName ?: "USB 设备", state = DeviceState.FAILED)
                        .also { upsert(it) }
                }
            }
        }.getOrNull()
    }

    private fun markConnecting(id: String) {
        _devices.update { list ->
            val dev = list.firstOrNull { it.id == id }
                ?: TvDevice(id, TransportKind.NETWORK, "电视")
            list.map { if (it.id == id) it.copy(state = DeviceState.CONNECTING) else it }
        }
    }

    private fun upsert(dev: TvDevice) {
        _devices.update { list ->
            val existing = list.firstOrNull { it.id == dev.id }
            if (existing == null) list + dev
            else list.map { if (it.id == dev.id) dev else it }
        }
    }

    private suspend fun enrichDevice(s: AdbSession) {
        val brand = runCatching { s.shell("getprop ro.product.brand").trim() }.getOrDefault("")
        val model = runCatching { s.shell("getprop ro.product.model").trim() }.getOrDefault("")
        val ver = runCatching { s.shell("getprop ro.build.version.release").trim() }.getOrDefault("")
        val label = listOf(brand, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { s.device.label }
        s.device = s.device.copy(brand = brand.ifBlank { null }, model = model.ifBlank { null }, androidVersion = ver.ifBlank { null }, label = label)
    }

    /** 当前会话（镜像/截图用）；未连接返回 null。 */
    fun sessionOrNull(): AdbSession? = session

    /** 截图：电视端 screencap 落盘 → pull 回本地。 */
    suspend fun captureScreenshot(target: java.io.File): Boolean {
        val s = session ?: return false
        return runCatching {
            val out = s.shell("screencap -p /sdcard/tvlink-shot.png", 12_000)
            out.isBlank() && s.pull("/sdcard/tvlink-shot.png", target)
        }.getOrDefault(false)
    }

    suspend fun disconnect() {
        session?.close()
        session = null
        _connected.value = null
        _tvApps.value = emptyList()
    }

    // ═══════════════════ 遥控 / 输入 ═══════════════════

    suspend fun sendKey(keyCode: Int): Boolean {
        val s = session ?: return false
        return runCatching { s.shell("input keyevent $keyCode"); true }.getOrDefault(false)
    }

    /** ASCII → `input text` 快路径；含中文等 → 输入桥（helper IME + Base64 广播）。 */
    suspend fun sendText(text: String): Boolean {
        val s = session ?: return false
        if (text.all { it.code < 128 }) {
            // sh 单引号包裹；内部单引号用 '\'' 拼接
            val escaped = text.replace("'", "'\\''")
            return runCatching { s.shell("input text '$escaped'"); true }.getOrDefault(false)
        }
        return com.tvlink.TvLink.ime.sendText(s, text)
    }

    // ═══════════════════ 应用管理 ═══════════════════

    suspend fun loadApps(force: Boolean = false): List<TvApp> {
        if (!force && _tvApps.value.isNotEmpty()) return _tvApps.value
        val s = session ?: return emptyList()
        val apps = withContext(Dispatchers.IO) {
            val listed = runCatching { s.shell("pm list packages -f") }.getOrDefault("")
            val dump = runCatching { s.shell("dumpsys package", 30_000) }.getOrDefault("")
            parseApps(listed, dump)
        }
        _tvApps.value = apps
        return apps
    }

    private fun parseApps(listed: String, dump: String): List<TvApp> {
        // 包名 → apk 路径
        val pathByPkg = HashMap<String, MutableList<String>>()
        listed.lineSequence().forEach { line ->
            val m = Regex("""package:(.+)=([\w.\-]+)""").find(line.trim()) ?: return@forEach
            pathByPkg.getOrPut(m.groupValues[2]) { mutableListOf() }.add(m.groupValues[1])
        }
        // dumpsys：versionName / codePath（系统判定）
        var curPkg: String? = null
        val versionByPkg = HashMap<String, String>()
        val codePathByPkg = HashMap<String, String>()
        dump.lineSequence().forEach { raw ->
            val line = raw.trimStart()
            Regex("""^Package \[([\w.\-]+)\]""").find(line)?.let { m ->
                curPkg = m.groupValues[1]
                return@forEach
            }
            val pkg = curPkg ?: return@forEach
            when {
                line.startsWith("versionName=") -> versionByPkg[pkg] = line.removePrefix("versionName=").trim()
                line.startsWith("codePath=") -> codePathByPkg[pkg] = line.removePrefix("codePath=").trim()
            }
        }
        return pathByPkg.entries.mapNotNull { (pkg, paths) ->
            if (paths.isEmpty()) return@mapNotNull null
            val codePath = codePathByPkg[pkg] ?: ""
            val isSystem = codePath.startsWith("/system") || codePath.startsWith("/product") ||
                codePath.startsWith("/vendor") || codePath.startsWith("/oem")
            TvApp(
                packageName = pkg,
                paths = paths.sorted(),
                versionName = versionByPkg[pkg],
                isSystem = isSystem,
            )
        }.sortedWith(compareBy({ it.isSystem }, { it.packageName }))
    }

    /** 静默推送安装：push 到 /data/local/tmp → pm install -r -d → 清理。 */
    suspend fun installApk(localPath: String): InstallOutcome {
        val s = session ?: return InstallOutcome(false, "未连接电视")
        _installing.value = localPath
        try {
            val file = File(localPath)
            if (!file.exists() || !file.canRead()) return InstallOutcome(false, "APK 不可读")
            val remote = "/data/local/tmp/tvlink-install.apk"
            val pushed = s.push(file, remote)
            if (!pushed) return InstallOutcome(false, "推送失败（sync 超时）")
            val out = s.shell("pm install -r -d $remote", 90_000)
            s.shell("rm $remote")
            val ok = out.contains("Success", ignoreCase = true)
            val msg = out.lineSequence().filter { it.isNotBlank() }.joinToString(" ").ifBlank { if (ok) "Success" else "pm install 无输出" }
            return InstallOutcome(ok, msg.take(120))
        } finally {
            _installing.value = null
        }
    }

    suspend fun uninstall(pkg: String): Boolean {
        val s = session ?: return false
        val out = runCatching { s.shell("pm uninstall $pkg") }.getOrDefault("")
        return out.contains("Success", ignoreCase = true)
    }

    suspend fun forceStop(pkg: String): Boolean {
        val s = session ?: return false
        runCatching { s.shell("am force-stop $pkg") }
        return true
    }

    suspend fun clearData(pkg: String): Boolean {
        val s = session ?: return false
        val out = runCatching { s.shell("pm clear $pkg") }.getOrDefault("")
        return out.contains("Success", ignoreCase = true)
    }

    // ═══════════════════ 图标 ═══════════════════

    /** 拉取电视端 base.apk → getPackageArchiveInfo → loadIcon（LRU 缓存）。 */
    suspend fun iconFor(tvApp: TvApp): Bitmap? {
        iconCache[tvApp.packageName]?.let { return it }
        val s = session ?: return null
        val base = tvApp.paths.firstOrNull { it.endsWith("base.apk") } ?: tvApp.paths.firstOrNull() ?: return null
        val tmp = File(app.cacheDir, "icon-${tvApp.packageName}.apk")
        val pulled = runCatching { s.pull(base, tmp) }.getOrDefault(false)
        if (!pulled) return null
        return runCatching {
            val pm = app.packageManager
            val ai = pm.getPackageArchiveInfo(tmp.absolutePath, 0) ?: return@runCatching null
            val appInfo = ai.applicationInfo
            appInfo.sourceDir = tmp.absolutePath
            appInfo.publicSourceDir = tmp.absolutePath
            val d = pm.getApplicationIcon(appInfo)
            val bmp = Bitmap.createBitmap(
                d.intrinsicWidth.coerceAtLeast(1),
                d.intrinsicHeight.coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
            val canvas = Canvas(bmp)
            d.setBounds(0, 0, bmp.width, bmp.height)
            d.draw(canvas)
            iconCache.put(tvApp.packageName, bmp)
            bmp
        }.getOrNull()
    }

    // ═══════════════════ USB 权限 ═══════════════════

    fun requestUsbPermission(usb: UsbDevice) {
        val mi = usbManager ?: return
        val intent = Intent("com.tvlink.USB_PERMISSION")
        val flags = if (android.os.Build.VERSION.SDK_INT >= 31) android.app.PendingIntent.FLAG_IMMUTABLE else 0
        val pi = android.app.PendingIntent.getBroadcast(app, 0, intent, flags)
        mi.requestPermission(usb, pi)
    }

    /** MainActivity 的 USB 权限广播回调。 */
    fun onUsbPermissionResult(usb: UsbDevice, granted: Boolean) {
        if (granted) {
            scope.launch { connectUsb(usb) }
        }
    }
}