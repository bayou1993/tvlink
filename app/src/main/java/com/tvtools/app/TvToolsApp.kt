package com.tvtools.app

import android.app.Application
import com.tvtools.app.data.Diagnostics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TvToolsApp : Application() {
    /** 进程级作用域：TvToasts 延迟清除等全局异步任务使用（对齐 tvlink 的 TvLink.scope）。 */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val processScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        instance = this
        Diagnostics.install(this)
        AppServices.init(this)
        // 皮肤 × 明暗偏好（DataStore "tvtools_theme"），与 tvlink 的启动时机对齐。
        com.tvtools.app.ui.theme.ThemeStore.init(this)
        Diagnostics.record(
            "startup",
            "TV Tools ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        )
        // Connection changes and their reasons are the first thing a report needs.
        processScope.launch {
            AppServices.adb.connections.collect { device ->
                Diagnostics.record(
                    "adb",
                    if (device == null) {
                        "disconnected"
                    } else {
                        "connected ${device.host}:${device.port}"
                    },
                )
            }
        }
        processScope.launch {
            AppServices.recovery.status.collect { status ->
                Diagnostics.record("adb", "status ${status.name}")
            }
        }
    }

    companion object {
        lateinit var instance: TvToolsApp
            private set
    }
}
