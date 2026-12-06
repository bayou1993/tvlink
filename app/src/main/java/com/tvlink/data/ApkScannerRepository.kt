package com.tvlink.data

import android.app.Application
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 手机 APK 扫描仓库：
 * 1. MediaStore.Files（.apk / .apk.1，按 DATE_MODIFIED DESC）；
 * 2. 公共目录 Download/WeiXin/ 与 Download/ 直接扫（MediaStore 在部分机型漏 .apk.1）；
 * 3. Root 深扫微信私有目录（开关 + root 才生效）；
 * 4. 异步 getPackageArchiveInfo 补包名/版本/显示名。
 */
class ApkScannerRepository(private val app: Application) {

    private val _apks = MutableStateFlow<List<ScannedApk>>(emptyList())
    val apks: StateFlow<List<ScannedApk>> = _apks.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private var lastScanAt = 0L

    /** 静默重扫（ON_RESUME）；force=true 时绕过 8s 防抖。 */
    suspend fun rescan(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastScanAt < 8_000) return
        _scanning.value = true
        try {
            val list = withContext(Dispatchers.IO) { doScan() }
            // 保留手动/公网导入的条目（cache 目录不在扫描范围），否则 ON_RESUME 重扫会抹掉
            _apks.value = (
                list + _apks.value.filter { it.source == ScannedApk.Source.IMPORTED }
                ).distinctBy { it.path }.sortedByDescending { it.modified }
            lastScanAt = System.currentTimeMillis()
        } finally {
            _scanning.value = false
        }
    }

    private suspend fun doScan(): List<ScannedApk> {
        val byPath = LinkedHashMap<String, ScannedApk>()
        scanMediaStore(byPath)
        scanDir(File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "WeiXin"), ScannedApk.Source.MEDIASTORE, byPath)
        scanDir(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), ScannedApk.Source.MEDIASTORE, byPath)
        if (com.tvlink.TvLink.root.isRooted && com.tvlink.TvLink.prefs.deepScanWechat) {
            scanRootDeep(byPath)
        }
        return enrichMeta(byPath.values.toList()).sortedByDescending { it.modified }
    }

    private fun scanMediaStore(byPath: LinkedHashMap<String, ScannedApk>) {
        val cutoff = System.currentTimeMillis() - 5 * 60 * 1000L
        runCatching {
            val uri = MediaStore.Files.getContentUri("external")
            val proj = arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DATA,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.SIZE,
            )
            val sel = "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ? OR ${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?"
            val args = arrayOf("%.apk", "%.apk.1")
            app.contentResolver.query(uri, proj, sel, args, "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC")?.use { c ->
                while (c.moveToNext() && byPath.size < 200) {
                    val data = c.getString(1) ?: continue
                    val name = c.getString(2) ?: continue
                    if (!name.endsWith(".apk") && !name.endsWith(".apk.1")) continue
                    val f = File(data)
                    if (!f.exists() || !f.canRead()) continue
                    val modified = c.getLong(3) * 1000L // DATE_MODIFIED 是秒
                    byPath[f.absolutePath] = ScannedApk(
                        path = f.absolutePath,
                        displayName = name.removeSuffix(".apk.1").removeSuffix(".apk"),
                        sizeBytes = c.getLong(4).coerceAtLeast(f.length()),
                        modified = modified,
                        source = ScannedApk.Source.MEDIASTORE,
                        recent = modified > cutoff,
                    )
                }
            }
        }
    }

    private fun scanDir(dir: File, source: ScannedApk.Source, byPath: LinkedHashMap<String, ScannedApk>) {
        if (!dir.isDirectory) return
        val cutoff = System.currentTimeMillis() - 5 * 60 * 1000L
        runCatching {
            dir.listFiles()?.forEach { f ->
                if (!f.isFile) return@forEach
                val name = f.name
                if (!name.endsWith(".apk") && !name.endsWith(".apk.1")) return@forEach
                if (byPath.containsKey(f.absolutePath)) return@forEach
                byPath[f.absolutePath] = ScannedApk(
                    path = f.absolutePath,
                    displayName = name.removeSuffix(".apk.1").removeSuffix(".apk"),
                    sizeBytes = f.length(),
                    modified = f.lastModified(),
                    source = source,
                    recent = f.lastModified() > cutoff,
                )
            }
        }
    }

    /** su find 微信私有目录最近 3 天的包（root-only 路径，应用不可直接读）。 */
    private suspend fun scanRootDeep(byPath: LinkedHashMap<String, ScannedApk>) {
        val out = com.tvlink.TvLink.root.suExec(
            "find /storage/emulated/0/Android/data/com.tencent.mm/MicroMsg " +
                "\\( -name '*.apk' -o -name '*.apk.1' \\) -mtime -3 2>/dev/null",
            12_000,
        ) ?: return
        val cutoff = System.currentTimeMillis() - 5 * 60 * 1000L
        out.stdout.lineSequence().forEach { line ->
            val p = line.trim()
            if (p.isBlank() || byPath.containsKey(p)) return@forEach
            val f = File(p)
            if (!f.exists()) return@forEach
            byPath[p] = ScannedApk(
                path = p,
                displayName = f.name.removeSuffix(".apk.1").removeSuffix(".apk"),
                sizeBytes = f.length(),
                modified = f.lastModified(),
                source = ScannedApk.Source.ROOT_DEEP,
                recent = f.lastModified() > cutoff,
            )
        }
    }

    /** getPackageArchiveInfo 补包名/版本/显示名（最多 40 个，串行即可）。 */
    private fun enrichMeta(apks: List<ScannedApk>): List<ScannedApk> {
        val pm = app.packageManager
        val result = apks.toMutableList()
        result.take(40).forEachIndexed { idx, apk ->
            val f = File(apk.path)
            if (!f.canRead()) return@forEachIndexed
            runCatching {
                val ai = pm.getPackageArchiveInfo(f.absolutePath, 0) ?: return@runCatching
                val appInfo = ai.applicationInfo
                appInfo.sourceDir = f.absolutePath
                appInfo.publicSourceDir = f.absolutePath
                val pkg = ai.packageName
                val ver = runCatching {
                    pm.getPackageInfo(pkg, 0).versionName
                }.getOrNull()
                val label = runCatching { appInfo.loadLabel(pm).toString() }.getOrNull()
                result[idx] = apk.copy(
                    packageName = pkg,
                    versionName = ver,
                    displayName = label?.takeIf { it.isNotBlank() } ?: apk.displayName,
                )
            }
        }
        return result
    }

    // ═══════════════════ intent / SAF 导入 ═══════════════════

    /**
     * 外部 Uri → 流拷贝到 cacheDir/inbox/（.apk.1 命名自动还原为 .apk）。
     * 微信「用其他应用打开」与文件管理器 VIEW 都走这里。
     */
    suspend fun importFromUri(uri: Uri): ScannedApk? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(app.cacheDir, "inbox").apply { mkdirs() }
            val fileName = uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.let { it.removeSuffix(".apk.1").removeSuffix(".apk") }
                ?.ifBlank { null }
                ?: "wechat-import"
            val target = File(dir, "${fileName}-${System.currentTimeMillis() % 100000}.apk")
            app.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output, 16 * 1024)
                }
            } ?: return@runCatching null
            if (target.length() < 1024) return@runCatching null // 太小心是占位
            val apk = ScannedApk(
                path = target.absolutePath,
                displayName = fileName,
                sizeBytes = target.length(),
                modified = target.lastModified(),
                source = ScannedApk.Source.IMPORTED,
                recent = true,
            )
            val enriched = enrichMeta(mutableListOf(apk)).first()
            ingest(enriched)
            enriched
        }.getOrNull()
    }

    /** 公网链接下载进度：-1 空闲，0..100 下载中。 */
    private val _fetchProgress = MutableStateFlow(-1)
    val fetchProgress: StateFlow<Int> = _fetchProgress.asStateFlow()

    private fun ingest(enriched: ScannedApk) {
        _apks.update { old ->
            (listOf(enriched) + old.filter { it.path != enriched.path }).sortedByDescending { it.modified }
        }
    }

    /**
     * 公网链接（http/https）的 .apk → 流拷贝到 cacheDir/inbox/，跟随重定向并回报进度。
     */
    suspend fun fetchUrl(url: String): ScannedApk? = withContext(Dispatchers.IO) {
        _fetchProgress.value = 0
        runCatching {
            val dir = File(app.cacheDir, "inbox").apply { mkdirs() }
            fun open(u: String) = (java.net.URL(u).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
            }
            var conn = open(url)
            var hops = 0
            while (conn.responseCode in listOf(301, 302, 303, 307, 308) && hops < 5) {
                val loc = conn.getHeaderField("Location") ?: break
                conn = open(loc)
                hops++
            }
            if (conn.responseCode !in 200..299) return@runCatching null
            val total = conn.contentLength.toLong().coerceAtLeast(0)
            val lastSeg = java.net.URL(url).path.substringAfterLast('/').substringBefore('?')
            val base = lastSeg.removeSuffix(".apk.1").removeSuffix(".apk").ifBlank { "net-import" }
            val target = File(dir, "${'$'}{base}-${'$'}{System.currentTimeMillis() % 100000}.apk")
            var done = 0L
            conn.getInputStream().use { input ->
                target.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) _fetchProgress.value = ((done * 100) / total).toInt().coerceIn(0, 100)
                    }
                }
            }
            if (target.length() < 1024) { target.delete(); return@runCatching null }
            val apk = ScannedApk(
                path = target.absolutePath,
                displayName = base,
                sizeBytes = target.length(),
                modified = target.lastModified(),
                source = ScannedApk.Source.IMPORTED,
                recent = true,
            )
            val enriched = enrichMeta(mutableListOf(apk)).first()
            ingest(enriched)
            enriched
        }.getOrNull().also { if (it == null) _fetchProgress.value = -1 }
    }

    /**
     * 安装前取「可读副本」：root 深扫路径应用读不了 → su cat 到 cacheDir。
     * 返回可直接 push 的路径。
     */
    suspend fun readableCopy(apk: ScannedApk): String = withContext(Dispatchers.IO) {
        val f = File(apk.path)
        if (f.canRead()) return@withContext f.absolutePath
        if (!com.tvlink.TvLink.root.isRooted) return@withContext f.absolutePath
        val dir = File(app.cacheDir, "inbox").apply { mkdirs() }
        val target = File(dir, "deep-${f.name.removeSuffix(".apk.1").removeSuffix(".apk")}.apk")
        val res = com.tvlink.TvLink.root.suExec("cat '${apk.path}'", 30_000)
        if (res != null && res.stdout.isNotEmpty()) {
            target.writeBytes(res.stdout.toByteArray(Charsets.UTF_8))
            target.absolutePath
        } else {
            f.absolutePath
        }
    }
}