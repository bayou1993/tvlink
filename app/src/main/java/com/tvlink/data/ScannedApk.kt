package com.tvlink.data

import java.io.File

/** 手机里扫到的一个安装包。 */
data class ScannedApk(
    val path: String,
    val displayName: String,
    val packageName: String? = null,
    val versionName: String? = null,
    val sizeBytes: Long,
    val modified: Long,
    val source: Source,
    /** 5 分钟内新增/更新（微信「保存到手机」刚产生的包 → UI 高亮置顶）。 */
    val recent: Boolean = false,
) {
    enum class Source {
        /** MediaStore 扫描（Download/、Download/WeiXin/ 等公共目录）。 */
        MEDIASTORE,

        /** Root 深扫微信私有目录 Android/data/com.tencent.mm/MicroMsg/。 */
        ROOT_DEEP,

        /** SEND/VIEW intent 或 SAF 导入（微信「用其他应用打开」/ 文件选择器）。 */
        IMPORTED,
    }

    val sizeLabel: String
        get() = if (sizeBytes >= 1024 * 1024) "%.1f MB".format(sizeBytes / 1048576.0) else "${sizeBytes / 1024} KB"

    val dirLabel: String
        get() {
            val parent = File(path).parentFile ?: return "手机"
            return when {
                path.contains("/Download/WeiXin/") -> "Download/WeiXin"
                path.contains("/Download/") -> "Download"
                else -> parent.name.ifBlank { "手机" }
            }
        }
}