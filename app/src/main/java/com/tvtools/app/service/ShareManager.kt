package com.tvtools.app.service

import android.content.Context
import com.tvtools.app.AppServices
import com.tvtools.app.util.Net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 局域网共享管理：
 * - Mode A：NanoHTTPD :8080 网页传包（免 Root，电视浏览器直接下载 APK + QR 扫码）；
 * - Mode B：JVM SMB :4445 + Root `iptables 445→4445 REDIRECT`（老电视「媒体中心-添加共享设备」）。
 */
class ShareManager(private val app: Context) {

    /** 共享目录 = 应用外部私有目录/share（电视侧可见「APK」都扔这）。 */
    val shareDir: File by lazy {
        File(app.getExternalFilesDir(null) ?: app.filesDir, "share").apply { mkdirs() }
    }

    private val _httpActive = MutableStateFlow(false)
    val httpActive: StateFlow<Boolean> = _httpActive.asStateFlow()

    private val _smbActive = MutableStateFlow(false)
    val smbActive: StateFlow<Boolean> = _smbActive.asStateFlow()

    private val _httpUrl = MutableStateFlow("")
    val httpUrl: StateFlow<String> = _httpUrl.asStateFlow()

    private val _fileCount = MutableStateFlow(0)
    val fileCount: StateFlow<Int> = _fileCount.asStateFlow()

    private var httpServer: HttpShareServer? = null
    private var smbServer: SmbServer? = null

    init {
        refreshFileCount()
    }

    fun refreshFileCount() {
        _fileCount.value = shareDir.listFiles()?.size ?: 0
    }

    suspend fun startHttp(port: Int = 8080): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            stopHttpLocked()
            val srv = HttpShareServer(shareDir, port)
            srv.start()
            httpServer = srv
            _httpUrl.value = "http://${Net.localIp()}:$port"
            _httpActive.value = true
            true
        }.getOrDefault(false)
    }

    suspend fun stopHttp() = withContext(Dispatchers.IO) { stopHttpLocked() }

    private fun stopHttpLocked() {
        runCatching { httpServer?.stop() }
        httpServer = null
        _httpActive.value = false
    }

    suspend fun startSmb(port: Int = 4445): Boolean = withContext(Dispatchers.IO) {
        if (!AppServices.root.isRooted) {
            // 启动时探测可能早于 Magisk 弹窗授权 → 点开关时再探一次
            AppServices.root.reprobe()
        }
        if (!AppServices.root.isRooted) {
            android.util.Log.w("tvlink", "smb start: not rooted")
            return@withContext false
        }
        if (!AppServices.root.ensureDnat445()) {
            android.util.Log.w("tvlink", "smb start: dnat445 failed")
            return@withContext false
        }
        runCatching {
            stopSmbLocked()
            val srv = SmbServer(shareDir, port, AppServices.prefs.smbUser, AppServices.prefs.smbPass)
            srv.start()
            smbServer = srv
            _smbActive.value = true
            true
        }.getOrElse {
            android.util.Log.w("tvlink", "smb start err=${'$'}{it.javaClass.simpleName}:${'$'}{it.message}")
            false
        }
    }

    suspend fun stopSmb() = withContext(Dispatchers.IO) {
        stopSmbLocked()
        AppServices.root.removeDnat445()
    }

    private fun stopSmbLocked() {
        runCatching { smbServer?.stop() }
        smbServer = null
        _smbActive.value = false
    }

    /** 把手机里的 APK 发布到共享目录（供电视浏览器/SMB 取）。 */
    suspend fun publish(file: File): File? = withContext(Dispatchers.IO) {
        runCatching {
            val target = File(shareDir, file.name)
            file.copyTo(target, overwrite = true)
            refreshFileCount()
            target
        }.getOrNull()
    }
}