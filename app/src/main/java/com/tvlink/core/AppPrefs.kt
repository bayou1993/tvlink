package com.tvlink.core

import android.content.Context

/** 轻量 SharedPreferences 包装：SMB 账号、深扫开关、输入法还原记录等。 */
class AppPrefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("tvlink", Context.MODE_PRIVATE)

    var smbUser: String?
        get() = sp.getString("smb_user", null)?.takeIf { it.isNotBlank() }
        set(v) { sp.edit().putString("smb_user", v?.trim()?.ifBlank { null }).apply() }

    var smbPass: String?
        get() = sp.getString("smb_pass", null)?.takeIf { it.isNotBlank() }
        set(v) { sp.edit().putString("smb_pass", v).apply() }

    /** 「深度扫描微信私有目录」开关（需要 Root）。 */
    var deepScanWechat: Boolean
        get() = sp.getBoolean("deep_scan_wechat", false)
        set(v) { sp.edit().putBoolean("deep_scan_wechat", v).apply() }

    /** 部署输入桥前记录的电视默认输入法，用于「还原」。 */
    var savedIme: String?
        get() = sp.getString("saved_ime", null)
        set(v) { sp.edit().putString("saved_ime", v).apply() }

    /** 网络 ADB 手动连接记录（上次用的 ip:port，便于重连）。 */
    var lastNetworkTarget: String?
        get() = sp.getString("last_network_target", null)
        set(v) { sp.edit().putString("last_network_target", v).apply() }
}