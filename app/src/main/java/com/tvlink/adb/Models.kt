package com.tvlink.adb

/** ADB 传输类型。 */
enum class TransportKind { NETWORK, USB }

/** 设备连接状态机。 */
enum class DeviceState { DISCOVERED, CONNECTING, CONNECTED, UNAUTHORIZED, FAILED }

/**
 * 一台电视/盒子。id 规则：网络 = "ip:5555"，USB = "usb:<serialNumber>"。
 * brand/model/androidVersion 在连接成功后用 getprop 补齐。
 */
data class TvDevice(
    val id: String,
    val transport: TransportKind,
    val label: String,
    val brand: String? = null,
    val model: String? = null,
    val androidVersion: String? = null,
    val state: DeviceState = DeviceState.DISCOVERED,
)

/** 电视上已安装的应用（pm list packages -f 的产物）。 */
data class TvApp(
    val packageName: String,
    /** 全部 APK 路径（split 安装时 base 在前）。 */
    val paths: List<String>,
    val versionName: String? = null,
    val isSystem: Boolean = false,
    /** 显示名（从 APK 解析；未解析时为 null，界面回退到包名）。 */
    val label: String? = null,
)

/** 静默推送安装的结果。 */
data class InstallOutcome(val success: Boolean, val message: String)

/** 共享目录里的一个文件。 */
data class ShareFile(val name: String, val size: Long, val isDir: Boolean, val modified: Long)