package com.tvlink.bridge

import android.app.Application
import android.util.Base64
import com.tvlink.TvLink
import com.tvlink.adb.AdbSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 输入桥部署与发送（手机侧）：
 * - ensureDeployed：push assets/tvlink-ime.apk → `pm install -r -d` →
 *   `ime enable` + `ime set com.tvlink.bridge/.TvlinkIme`，并记住电视原输入法；
 * - sendText：Base64 UTF-8 → `am broadcast` → 桥进程 commitText（中文无损）。
 */
class ImeBridge(private val app: Application) {

    @Volatile
    private var deployed = false

    /** 幂等部署。成功缓存；失败下次再试。 */
    suspend fun ensureDeployed(s: AdbSession): Boolean = withContext(Dispatchers.IO) {
        if (deployed) return@withContext true
        runCatching {
            val assetDir = File(app.cacheDir, "bridge").apply { mkdirs() }
            val apk = File(assetDir, "tvlink-ime.apk")
            app.assets.open("tvlink-ime.apk").use { input ->
                apk.outputStream().use { input.copyTo(it, 16 * 1024) }
            }
            val pushed = s.push(apk, "/data/local/tmp/tvlink-ime.apk")
            if (!pushed) return@runCatching false
            val installOut = s.shell("pm install -r -d /data/local/tmp/tvlink-ime.apk", 60_000)
            s.shell("rm /data/local/tmp/tvlink-ime.apk")
            if (!installOut.contains("Success", ignoreCase = true)) return@runCatching false
            // 记住电视原输入法（restoreIme 用）
            val prev = s.shell("settings get secure default_input_method").trim()
            if (prev.isNotBlank() && prev != "null") TvLink.prefs.savedIme = prev
            s.shell("ime enable com.tvlink.bridge/.TvlinkIme")
            s.shell("ime set com.tvlink.bridge/.TvlinkIme")
            deployed = true
            true
        }.getOrDefault(false)
    }

    /** 含中文/特殊字符的文本：Base64 广播 → 桥 IME commitText。 */
    suspend fun sendText(s: AdbSession, text: String): Boolean {
        if (!ensureDeployed(s)) return false
        val b64 = Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val out = s.shell(
            "am broadcast -a com.tvlink.bridge.ACTION_INPUT " +
                "--es b64 '$b64' -n com.tvlink.bridge/.InputBridgeReceiver",
            20_000,
        )
        return out.isNotBlank()
    }

    /** 把电视输入法还原到部署前的那个（设置页用）。 */
    suspend fun restoreIme(s: AdbSession): Boolean {
        val prev = TvLink.prefs.savedIme ?: return false
        if (prev == "null" || prev.isBlank()) return false
        val out = s.shell("ime set $prev")
        return out.isNotBlank() && !out.contains("error", ignoreCase = true)
    }
}