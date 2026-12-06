package com.tvlink

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class TvLinkApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        com.tvlink.ui.theme.ThemeStore.init(this)
    }

    companion object {
        lateinit var instance: TvLinkApp private set
        lateinit var appScope: CoroutineScope private set
    }
}

/**
 * 手工依赖定位器（无 Hilt）：进程级单例，CompositionLocal / Screen 直接取。
 * 全部 lazy —— 首次用到才构建（例如 SMB/HTTP 服务器只在开启共享时启动）。
 */
object TvLink {
    val app: Application get() = TvLinkApp.instance
    val scope: CoroutineScope get() = TvLinkApp.appScope

    val prefs: com.tvlink.core.AppPrefs by lazy { com.tvlink.core.AppPrefs(app) }
    val root: com.tvlink.core.RootManager by lazy { com.tvlink.core.RootManager(app) }
    val adb: com.tvlink.adb.AdbRepository by lazy { com.tvlink.adb.AdbRepository(app, scope) }
    val scanner: com.tvlink.data.ApkScannerRepository by lazy { com.tvlink.data.ApkScannerRepository(app) }
    val share: com.tvlink.service.ShareManager by lazy { com.tvlink.service.ShareManager(app) }
    val brands: com.tvlink.data.BrandKnowledge by lazy { com.tvlink.data.BrandKnowledge(app) }
    val ime: com.tvlink.bridge.ImeBridge by lazy { com.tvlink.bridge.ImeBridge(app) }

    /** SEND/VIEW intent 送进来的 APK Uri（应用推送页消费后置 null）。 */
    val pendingApkUri: kotlinx.coroutines.flow.MutableStateFlow<android.net.Uri?> = kotlinx.coroutines.flow.MutableStateFlow(null)
}