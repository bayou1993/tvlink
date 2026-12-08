package com.tvtools.app.ui.tools

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.TvToolsApp
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.data.ScreenshotStore
import com.tvtools.app.ui.common.formatBytes
import com.tvtools.app.ui.common.isTransferFileName
import com.tvtools.app.ui.common.transferErrorDetail
import com.tvtools.app.ui.common.withStagedUpload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException

data class ToolsUiState(
    val screenshot: ImageBitmap? = null,
    val screenshotLoading: Boolean = false,
    val busyLabel: String? = null,
    val progress: Float = -1f, // -1 = indeterminate/none
    val install: InstallProgress? = null,
    /** True while the last install can be started again from its remembered source. */
    val canRetryInstall: Boolean = false,
)

data class PhoneAppItem(
    val label: String,
    val packageName: String,
    val icon: android.graphics.drawable.Drawable?,
    val apkPaths: List<String>,
)

class ToolsViewModel : ViewModel() {

    private val context: Context get() = TvToolsApp.instance
    private val adb = AppServices.adb

    private val _ui = MutableStateFlow(ToolsUiState())
    val ui: StateFlow<ToolsUiState> = _ui.asStateFlow()

    /** Kept so a failed install can be retried without picking the APK again. */
    private var lastInstallUri: Uri? = null

    /** Kept so a failed phone-app install can be retried without picking it again. */
    private var lastPhoneApp: PhoneAppItem? = null

    /** Live install so only PREPARING/SENDING can be cancelled, never `pm install`. */
    private var installJob: Job? = null
    @Volatile private var installCancelled = false

    /** Newest-first history of finished installs for this session (never persisted). */
    private val _installHistory = MutableStateFlow<List<InstallRecord>>(emptyList())
    val installHistory: StateFlow<List<InstallRecord>> = _installHistory.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _phoneApps = MutableStateFlow<List<PhoneAppItem>>(emptyList())
    val phoneApps: StateFlow<List<PhoneAppItem>> = _phoneApps.asStateFlow()

    private val _phoneAppsLoading = MutableStateFlow(false)
    val phoneAppsLoading: StateFlow<Boolean> = _phoneAppsLoading.asStateFlow()

    /** IDs of the tools pinned to the quick grid. */
    private val _favorites = MutableStateFlow(ToolCatalog.defaultIds)
    val favorites: StateFlow<List<String>> = _favorites.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = AppServices.prefs.loadToolFavorites()
            if (saved == ToolCatalog.legacyDefaultIds) {
                // Never customised on an older build: adopt the 2.2.5 grid once.
                _favorites.value = ToolCatalog.defaultIds
                AppServices.prefs.saveToolFavorites(ToolCatalog.defaultIds)
            } else {
                _favorites.value = saved?.let(ToolCatalog::normalized) ?: ToolCatalog.defaultIds
            }
        }
    }

    fun setFavorites(ids: List<String>) {
        val clean = ToolCatalog.normalized(ids)
        _favorites.value = clean
        viewModelScope.launch { AppServices.prefs.saveToolFavorites(clean) }
    }

    fun toggleFavorite(id: String) {
        val current = _favorites.value
        setFavorites(if (id in current) current - id else current + id)
    }

    fun resetFavorites() = setFavorites(ToolCatalog.defaultIds)

    fun selectAllFavorites() = setFavorites(ToolCatalog.all.map { it.id })

    private var deviceName: String = "TV"

    private val _uploadPath = MutableStateFlow("/sdcard/Download")
    val uploadPath: StateFlow<String> = _uploadPath.asStateFlow()

    private val _folderBrowser = MutableStateFlow<FolderBrowserState?>(null)
    val folderBrowser: StateFlow<FolderBrowserState?> = _folderBrowser.asStateFlow()

    /** Set by the Tools tab so captures are filed per TV. */
    fun setDevice(name: String) {
        if (name.isNotBlank()) deviceName = name
        val host = adb.connectedDevice?.preferencesHost ?: return
        viewModelScope.launch {
            AppServices.prefs.loadUploadPath(host)?.let { _uploadPath.value = it }
        }
    }

    fun openUploadDestination() {
        browseUploadFolder(_uploadPath.value)
    }

    fun closeUploadDestination() {
        _folderBrowser.value = null
    }

    fun browseUploadFolder(path: String) {
        val clean = path.trim().trimEnd('/').ifBlank { "/sdcard" }
        _folderBrowser.value = FolderBrowserState(path = clean, loading = true)
        viewModelScope.launch {
            try {
                val session = adb.deviceSelection
                    ?: throw java.io.IOException(context.getString(R.string.network_no_session))
                val out = adb.withDeviceSession(session) {
                    adb.exec("ls -p ${shellQuote(clean)} 2>/dev/null", timeoutMs = 15_000)
                }
                val folders = out.replace("\r\n", "\n").lineSequence()
                    .map { it.trim() }
                    .filter { it.endsWith("/") }
                    .map { it.removeSuffix("/") }
                    .filter { it.isNotBlank() && it != "." && it != ".." }
                    .sortedWith(String.CASE_INSENSITIVE_ORDER)
                    .toList()
                _folderBrowser.value = FolderBrowserState(clean, folders)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _folderBrowser.value = FolderBrowserState(
                    path = clean,
                    error = context.getString(
                        R.string.upload_destination_failed,
                        context.transferErrorDetail(e),
                    ),
                )
            }
        }
    }

    fun createUploadFolder(name: String) {
        val state = _folderBrowser.value ?: return
        val safe = name.trim().replace("/", "").take(64)
        if (safe.isBlank()) return
        viewModelScope.launch {
            runCatching { adb.mkdir(state.path.trimEnd('/') + "/" + safe) }
            browseUploadFolder(state.path)
        }
    }

    fun useUploadFolder() {
        val path = _folderBrowser.value?.path?.trimEnd('/')?.ifBlank { "/sdcard/Download" }
            ?: return
        if (!path.startsWith("/")) return
        _uploadPath.value = path
        _folderBrowser.value = null
        val host = adb.connectedDevice?.preferencesHost
        viewModelScope.launch {
            runCatching { adb.mkdir(path) }
            if (host != null) AppServices.prefs.saveUploadPath(host, path)
        }
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    val screenshotFile: File
        get() = File(File(context.cacheDir, "share/screenshot"), "tv_screenshot.png")

    private suspend fun captureScreenshotFile() {
        val file = screenshotFile
        file.parentFile?.mkdirs()
        adb.screencap(file)
    }

    private suspend fun captureWithReconnect() {
        if (!adb.isConnected && adb.reconnect() != AdbClient.ConnectResult.Success) {
            throw java.io.IOException(context.getString(R.string.network_no_session))
        }
        try {
            withContext(Dispatchers.IO) { captureScreenshotFile() }
        } catch (e: Exception) {
            // A silent drop can surface as "connect() must be called first"; retry once.
            if (adb.reconnect() != AdbClient.ConnectResult.Success) throw e
            withContext(Dispatchers.IO) { captureScreenshotFile() }
        }
    }

    fun onApkDocumentSelected(uri: Uri) {
        viewModelScope.launch {
            // The picker can outlive the ADB session. Check before copying a
            // potentially large APK, so the failure is immediate and specific.
            val preflight = ensureInstallSession()
            if (preflight != null) {
                com.tvtools.app.data.Diagnostics.record("install", "picker blocked: $preflight")
                _messages.emit(preflight)
                return@launch
            }
            if (DocumentsContract.isDocumentUri(context, uri)) {
                try {
                    // The URI is a picker hint. Installing uses only the current read grant.
                    AppServices.prefs.saveLastApkDocument(uri)
                } catch (_: IOException) {
                    // A preference write failure should not prevent installing the selected APK.
                }
            }
            installApk(uri)
        }
    }

    fun takeScreenshot() {
        if (_ui.value.screenshotLoading) return
        _ui.value = _ui.value.copy(screenshotLoading = true)
        viewModelScope.launch {
            try {
                val preferencesHost = adb.connectedDevice?.preferencesHost
                captureWithReconnect()
                val bmp = BitmapFactory.decodeFile(screenshotFile.absolutePath)
                if (bmp != null) {
                    // Save into the local gallery and honour the retention setting.
                    ScreenshotStore.save(context, screenshotFile, deviceName)
                    ScreenshotStore.prune(
                        context,
                        AppServices.settings.state.value.screenshotLimit,
                    )
                    // Home shows the last explicit capture instead of polling the TV.
                    (preferencesHost ?: adb.connectedDevice?.preferencesHost)?.let { host ->
                        runCatching {
                            val dir = File(context.filesDir, "tvthumbs").apply { mkdirs() }
                            screenshotFile.copyTo(File(dir, "${host.hashCode()}.png"), overwrite = true)
                        }
                    }
                    _ui.value = _ui.value.copy(screenshot = bmp.asImageBitmap(), screenshotLoading = false)
                } else {
                    _ui.value = _ui.value.copy(screenshotLoading = false)
                    _messages.emit(context.getString(R.string.couldnt_decode_the_screenshot))
                }
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(screenshotLoading = false)
                val detail = e.message.orEmpty()
                _messages.emit(
                    if (detail.contains("connect()", true) || detail.contains("offline", true)) {
                        context.getString(R.string.screenshot_failed_the_tv_connection_dropped_go)
                    } else {
                        context.getString(R.string.screenshot_failed, detail)
                    }
                )
            }
        }
    }

    // ---------------- install phone apps to TV ----------------

    fun loadPhoneApps() {
        if (_phoneAppsLoading.value) return
        _phoneAppsLoading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val pm = context.packageManager
                val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
                    addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                }
                @Suppress("DEPRECATION")
                val resolved = pm.queryIntentActivities(intent, 0)
                val seen = HashSet<String>()
                val list = resolved.mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (!seen.add(pkg)) return@mapNotNull null
                    val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@mapNotNull null
                    val paths = ArrayList<String>()
                    ai.sourceDir?.let { paths.add(it) }
                    ai.splitSourceDirs?.forEach { paths.add(it) }
                    PhoneAppItem(
                        label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkg),
                        packageName = pkg,
                        icon = runCatching { pm.getApplicationIcon(pkg) }.getOrNull(),
                        apkPaths = paths,
                    )
                }.sortedBy { it.label.lowercase() }
                _phoneApps.value = list
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.phone_apps_list_failed, e.message.orEmpty()))
            } finally {
                _phoneAppsLoading.value = false
            }
        }
    }

    fun installPhoneApp(item: PhoneAppItem) {
        if (_ui.value.busyLabel != null || installActive()) return
        lastInstallUri = null
        lastPhoneApp = item
        val localInfo = runCatching {
            context.packageManager.getPackageInfo(item.packageName, 0)
        }.getOrNull()
        val versionName = localInfo?.versionName
        val versionCode = localInfo?.let(::packageVersionCode)
        _ui.value = _ui.value.copy(
            canRetryInstall = true,
            install = InstallProgress(
                title = item.label,
                packageName = item.packageName,
                versionName = versionName,
                stage = InstallStage.PREPARING,
                startedAtMs = System.currentTimeMillis(),
            ),
        )
        val previous = installJob
        installJob = viewModelScope.launch {
            // A cancelled install can still be unwinding; let it finish before this one
            // reuses the cache paths or the shared cancellation flag.
            previous?.join()
            installCancelled = false
            val copied = ArrayList<File>()
            try {
                withContext(Dispatchers.IO) {
                    item.apkPaths.forEachIndexed { i, path ->
                        val src = File(path)
                        if (!src.exists() || !src.canRead()) throw java.io.IOException(context.getString(R.string.phone_blocks_reading_this_apps_apk))
                        val dst = File(context.cacheDir, "phone_${item.packageName}_$i.apk")
                        // Track before copying so a mid-copy failure still cleans up.
                        copied.add(dst)
                        src.inputStream().use { input -> dst.outputStream().use { input.copyTo(it) } }
                    }
                }
                val sessionProblem = ensureInstallSession()
                if (sessionProblem != null) {
                    failInstall(sessionProblem)
                    _messages.emit(sessionProblem)
                    return@launch
                }
                if (applyInstallKind(item.packageName, versionCode)) return@launch
                val total = copied.sumOf { it.length() }.coerceAtLeast(1)
                val spaceProblem = installSpaceProblem(total)
                if (spaceProblem != null) {
                    failInstall(spaceProblem)
                    _messages.emit(spaceProblem)
                    return@launch
                }
                _ui.value = _ui.value.copy(install = _ui.value.install?.copy(totalBytes = total, stage = InstallStage.SENDING))
                val result = if (copied.size > 1) {
                    adb.installSplitApk(
                        copied,
                        onProgress = { done -> updateInstall(done, InstallStage.SENDING) },
                        onInstalling = { updateInstall(total, InstallStage.INSTALLING) },
                    )
                } else {
                    adb.installApk(
                        copied.first(),
                        onProgress = { done -> updateInstall(done, InstallStage.SENDING) },
                        onInstalling = { updateInstall(total, InstallStage.INSTALLING) },
                    )
                }
                if (result.contains("Success", true)) {
                    finishInstall(total)
                    _messages.emit(context.getString(R.string.installed_named_app, item.label))
                } else {
                    val failure = installFailureText(result)
                    failInstall(failure)
                    _messages.emit(failure)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (installCancelled) return@launch
                val failure = installFailureText(context.transferErrorDetail(e))
                failInstall(failure)
                _messages.emit(context.getString(R.string.install_error, failure))
            } finally {
                copied.forEach { it.delete() }
            }
        }
    }

    // ---------------- multi-file / folder upload ----------------

    fun uploadFiles(uris: List<Uri>) {
        if (uris.isEmpty() || _ui.value.busyLabel != null) return
        val session = uploadSession() ?: return
        val base = _uploadPath.value.trimEnd('/')
        com.tvtools.app.data.Diagnostics.record(
            "upload",
            "start ${uris.size} file(s) -> $base",
        )
        _ui.value = _ui.value.copy(busyLabel = context.getString(R.string.upload_start, uris.size), progress = 0f)
        viewModelScope.launch {
            var ok = 0
            var failure: Exception? = null
            try {
                for ((index, uri) in uris.withIndex()) {
                    _ui.value = _ui.value.copy(busyLabel = context.getString(R.string.upload_progress, index + 1, uris.size))
                    try {
                        val name = queryDisplayName(uri) ?: "file_${System.currentTimeMillis()}"
                        requireUploadName(name)
                        withStagedUpload(context, uri) { temporary ->
                            adb.withDeviceSession(session) {
                                adb.mkdir(base)
                                adb.pushFile(temporary, "$base/$name")
                            }
                        }
                        ok++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failure = e
                        if (e is AdbClient.SelectedSessionLost) break
                    }
                }
                val summary = context.getString(R.string.files_uploaded_progress, ok, uris.size)
                _messages.emit(uploadSummary(summary, failure))
            } finally {
                _ui.value = _ui.value.copy(busyLabel = null, progress = -1f)
            }
        }
    }

    fun uploadFolder(treeUri: Uri) {
        if (_ui.value.busyLabel != null) return
        val session = uploadSession() ?: return
        val base = _uploadPath.value.trimEnd('/')
        com.tvtools.app.data.Diagnostics.record("upload", "start folder -> $base")
        _ui.value = _ui.value.copy(busyLabel = context.getString(R.string.scanning_folder), progress = -1f)
        viewModelScope.launch {
            try {
                val root = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, treeUri)
                    ?: throw java.io.IOException(context.getString(R.string.cannot_open_folder))
                val files = ArrayList<Pair<androidx.documentfile.provider.DocumentFile, String>>()
                fun walk(dir: androidx.documentfile.provider.DocumentFile, rel: String) {
                    if (files.size > 300) return
                    dir.listFiles().forEach { f ->
                        val name = f.name?.takeIf(::isTransferFileName) ?: return@forEach
                        if (f.isDirectory) walk(f, "$rel/$name")
                        else files.add(f to "$rel/$name")
                    }
                }
                withContext(Dispatchers.IO) { walk(root, root.name?.takeIf(::isTransferFileName) ?: "folder") }

                var ok = 0
                var failure: Exception? = null
                for ((index, item) in files.withIndex()) {
                    val (doc, relPath) = item
                    _ui.value = _ui.value.copy(busyLabel = context.getString(R.string.upload_named_progress, index + 1, files.size, doc.name.orEmpty()))
                    try {
                        val target = base + "/" + relPath.trimStart('/')
                        val dir = target.substringBeforeLast('/')
                        withStagedUpload(context, doc.uri) { temporary ->
                            adb.withDeviceSession(session) {
                                adb.mkdir(dir)
                                adb.pushFile(temporary, target)
                            }
                        }
                        ok++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failure = e
                        if (e is AdbClient.SelectedSessionLost) break
                    }
                }
                _messages.emit(uploadSummary(context.getString(R.string.uploaded_from_folder, ok), failure))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.folder_upload_failed, context.transferErrorDetail(e)))
            } finally {
                _ui.value = _ui.value.copy(busyLabel = null)
            }
        }
    }

    // ---------------- screen recording ----------------

    fun screenRecord(seconds: Int) {
        if (_ui.value.busyLabel != null) return
        _ui.value = _ui.value.copy(busyLabel = context.getString(R.string.recording_seconds, seconds), progress = -1f)
        viewModelScope.launch {
            val remote = "/data/local/tmp/tvtools_rec.mp4"
            try {
                withContext(Dispatchers.IO) {
                    adb.exec("screenrecord --time-limit $seconds $remote", timeoutMs = seconds * 1000L + 25_000)
                }
                _ui.value = _ui.value.copy(busyLabel = context.getString(R.string.saving_recording))
                val local = File(context.cacheDir, "tv_record_${System.currentTimeMillis()}.mp4")
                withContext(Dispatchers.IO) { adb.pullFile(remote, local) }
                try { adb.exec("rm -f $remote", timeoutMs = 15_000) } catch (_: Exception) {}
                saveVideoToGallery(local)
                _messages.emit(context.getString(R.string.recording_saved_to_movies_tv_tools))
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.screen_record_failed, e.message.orEmpty()))
            } finally {
                _ui.value = _ui.value.copy(busyLabel = null)
            }
        }
    }

    private fun saveVideoToGallery(file: File) {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(
                android.provider.MediaStore.Video.Media.RELATIVE_PATH,
                "${android.os.Environment.DIRECTORY_MOVIES}/TV Tools"
            )
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw java.io.IOException(context.getString(R.string.mediastore_insert_failed))
        resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
    }

    fun saveScreenshotToDownloads() {
        viewModelScope.launch {
            try {
                val name = "tv_screenshot_${System.currentTimeMillis()}.png"
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                        "${android.os.Environment.DIRECTORY_PICTURES}/TV Tools")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
                ) ?: throw java.io.IOException(context.getString(R.string.mediastore_insert_failed))
                withContext(Dispatchers.IO) {
                    resolver.openOutputStream(uri)?.use { out ->
                        screenshotFile.inputStream().use { it.copyTo(out) }
                    } ?: throw java.io.IOException(context.getString(R.string.cannot_open_destination))
                }
                _messages.emit(context.getString(R.string.saved_to_pictures_tv_tools))
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.save_failed, e.message.orEmpty()))
            }
        }
    }

    private fun copyUriToCache(uri: Uri, hint: String): File? {
        val name = queryDisplayName(uri) ?: "file_${System.currentTimeMillis()}$hint"
        val out = File(context.cacheDir, name)
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: run {
                out.delete()
                return null
            }
            input.use { source -> out.outputStream().use { source.copyTo(it) } }
            out
        } catch (e: Exception) {
            out.delete()
            null
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }.getOrNull()

    fun installApk(uri: Uri) {
        if (_ui.value.busyLabel != null || installActive()) return
        com.tvtools.app.data.Diagnostics.record(
            "install",
            "picked ${queryDisplayName(uri) ?: uri.lastPathSegment ?: "APK"}",
        )
        lastInstallUri = uri
        lastPhoneApp = null
        _ui.value = _ui.value.copy(
            canRetryInstall = true,
            install = InstallProgress(
                title = context.getString(R.string.installing),
                stage = InstallStage.PREPARING,
                startedAtMs = System.currentTimeMillis(),
            ),
        )
        val previous = installJob
        installJob = viewModelScope.launch {
            // A cancelled install can still be unwinding; let it finish before this one
            // reuses the cache paths or the shared cancellation flag.
            previous?.join()
            installCancelled = false
            var apksToDelete = emptyList<java.io.File>()
            var pickedToDelete: java.io.File? = null
            try {
                val picked = withContext(Dispatchers.IO) { copyUriToCache(uri, ".apk") }
                pickedToDelete = picked
                if (picked == null) {
                    // The grant may be gone; keep the card so Retry can be tried once
                    // the picker is used again, but do not log an install attempt.
                    com.tvtools.app.data.Diagnostics.record("install", "could not read the picked APK")
                    _ui.update {
                        it.copy(
                            install = it.install?.copy(
                                stage = InstallStage.FAILED,
                                error = context.getString(R.string.transfer_couldnt_read_apk),
                            ),
                        )
                    }
                    _messages.emit(context.getString(R.string.transfer_couldnt_read_apk))
                    return@launch
                }
                // The system file picker can leave the ADB session dead; recover before
                // spending time reading the APK or asking the TV about its version.
                val sessionProblem = ensureInstallSession()
                if (sessionProblem != null) {
                    failInstall(sessionProblem)
                    _messages.emit(sessionProblem)
                    return@launch
                }
                val name = picked.name.lowercase()
                if (name.endsWith(".apks") || name.endsWith(".xapk") || name.endsWith(".zip")) {
                    val dir = java.io.File(context.cacheDir, "split_${System.currentTimeMillis()}")
                    val apks = withContext(Dispatchers.IO) { unzipApks(picked, dir) }
                    picked.delete()
                    apksToDelete = apks
                    if (apks.isEmpty()) {
                        _ui.update {
                            it.copy(
                                install = it.install?.copy(
                                    stage = InstallStage.FAILED,
                                    error = context.getString(R.string.no_apk_files_found_in_the_archive),
                                ),
                            )
                        }
                        _messages.emit(context.getString(R.string.no_apk_files_found_in_the_archive))
                        return@launch
                    }
                    // The largest APK is the base; split payloads carry no manifest.
                    val info = readApkInfo(apks.maxByOrNull { it.length() } ?: apks.first())
                    if (applyInstallKind(info.packageName, info.versionCode)) return@launch
                    val total = apks.sumOf { it.length() }.coerceAtLeast(1)
                    val spaceProblem = installSpaceProblem(total)
                    if (spaceProblem != null) {
                        failInstall(spaceProblem)
                        _messages.emit(spaceProblem)
                        return@launch
                    }
                    _ui.update { state ->
                        state.copy(
                            install = state.install?.copy(
                                title = info.label,
                                packageName = info.packageName,
                                versionName = info.versionName,
                                totalBytes = total,
                                stage = InstallStage.SENDING,
                                startedAtMs = System.currentTimeMillis(),
                            ),
                        )
                    }
                    val result = adb.installSplitApk(
                        apks,
                        onProgress = { done -> updateInstall(done, InstallStage.SENDING) },
                        onInstalling = { updateInstall(total, InstallStage.INSTALLING) },
                    )
                    if (result.contains("Success", ignoreCase = true)) {
                        finishInstall(total)
                        _messages.emit(context.getString(R.string.installed_split_apks, apks.size))
                    } else {
                        val failure = installFailureText(result)
                        com.tvtools.app.data.Diagnostics.record("install", "split failed: ${result.take(200)}")
                        failInstall(failure)
                        _messages.emit(failure)
                    }
                } else {
                    val info = readApkInfo(picked)
                    if (applyInstallKind(info.packageName, info.versionCode)) return@launch
                    val total = picked.length().coerceAtLeast(1)
                    val spaceProblem = installSpaceProblem(total)
                    if (spaceProblem != null) {
                        failInstall(spaceProblem)
                        _messages.emit(spaceProblem)
                        return@launch
                    }
                    _ui.update { state ->
                        state.copy(
                            install = state.install?.copy(
                                title = info.label,
                                packageName = info.packageName,
                                versionName = info.versionName,
                                totalBytes = total,
                                stage = InstallStage.SENDING,
                                startedAtMs = System.currentTimeMillis(),
                            ),
                        )
                    }
                    val result = adb.installApk(
                        picked,
                        onProgress = { done -> updateInstall(done, InstallStage.SENDING) },
                        onInstalling = { updateInstall(total, InstallStage.INSTALLING) },
                    )
                    picked.delete()
                    if (result.contains("Success", ignoreCase = true)) {
                        finishInstall(total)
                        _messages.emit(context.getString(R.string.installed_successfully))
                    } else {
                        val failure = installFailureText(result)
                        com.tvtools.app.data.Diagnostics.record("install", "failed: ${result.take(200)}")
                        failInstall(failure)
                        _messages.emit(failure)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (installCancelled) return@launch
                com.tvtools.app.data.Diagnostics.record(
                    "install",
                    "exception ${e.javaClass.simpleName}: ${e.message.orEmpty().take(180)}",
                )
                val failure = installFailureText(context.transferErrorDetail(e))
                failInstall(failure)
                _messages.emit(context.getString(R.string.install_error, failure))
            } finally {
                pickedToDelete?.delete()
                apksToDelete.forEach { it.parentFile?.deleteRecursively() }
            }
        }
    }

    /** Cancel the upload, never an in-progress `pm install`. Retry stays available. */
    fun cancelInstall() {
        val stage = _ui.value.install?.stage
        if (stage != InstallStage.PREPARING && stage != InstallStage.SENDING) return
        val job = installJob ?: return
        installCancelled = true
        val message = context.getString(R.string.transfer_cancelled)
        job.cancel(CancellationException(message))
        _ui.update { state ->
            state.copy(install = state.install?.copy(stage = InstallStage.FAILED, error = message))
        }
    }

    /**
     * The SAF picker can tear down the ADB session. Recover before an upload so a
     * doomed transfer does not spend minutes pushing bytes to a dead socket.
     */
    private suspend fun ensureInstallSession(): String? {
        if (adb.ping()) return null
        val reconnected = withTimeoutOrNull(20_000) {
            AppServices.recovery.reconnectManually() != null
        } == true
        if (!reconnected || !adb.ping()) {
            return context.getString(R.string.transfer_tv_disconnected)
        }
        return null
    }

    /**
     * Fill the preview on the visible card. Returns true when the install is
     * blocked because the TV already holds a newer version of the same package.
     */
    private suspend fun applyInstallKind(packageName: String?, versionCode: Long?): Boolean {
        if (packageName.isNullOrBlank()) return false
        val installedCode = adb.installedVersionCode(packageName)
        val kind = classifyInstallKind(installedCode, versionCode)
        // The display name costs another read; only fetch it where the label uses it.
        val installedName = if (kind == InstallKind.UPDATE) {
            withTimeoutOrNull(6_000) { adb.installedVersionName(packageName) }
        } else null
        _ui.update { state ->
            state.copy(
                install = state.install?.copy(
                    kind = kind,
                    installedVersionCode = installedCode,
                    installedVersionName = installedName,
                ),
            )
        }
        if (kind != InstallKind.DOWNGRADE) return false
        val version = installedName ?: installedCode?.toString().orEmpty()
        val message = context.getString(R.string.install_kind_downgrade_blocked, version)
        failInstall(message)
        _messages.emit(message)
        return true
    }

    private fun packageVersionCode(info: android.content.pm.PackageInfo): Long? =
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION") info.versionCode.toLong()
        }

    fun dismissInstallStatus() {
        _ui.update { it.copy(install = null) }
    }

    fun retryInstall() {
        if (_ui.value.busyLabel != null || installActive()) return
        val uri = lastInstallUri
        if (uri != null) {
            installApk(uri)
            return
        }
        val phoneApp = lastPhoneApp
        if (phoneApp != null) {
            installPhoneApp(phoneApp)
            return
        }
        _ui.update { it.copy(canRetryInstall = false) }
        _messages.tryEmit(context.getString(R.string.transfer_retry_unavailable))
    }

    /**
     * Free-space preflight: a user-facing message when the TV is known to be too
     * full, or null when there is room or the TV cannot report free space.
     */
    private suspend fun installSpaceProblem(bytes: Long): String? {
        val free = adb.installFreeSpaceBytes() ?: return null
        if (installHasRoom(bytes, free)) return null
        return context.getString(
            R.string.transfer_install_no_space,
            formatBytes(installRequiredBytes(bytes)),
            formatBytes(free),
        )
    }

    /** Actionable explanation for a failed install, keeping the raw reply for support. */
    private fun installFailureText(raw: String): String {
        val detail = raw.replace(Regex("\\s+"), " ").trim().take(240)
        val friendly = when (classifyInstallFailure(raw)) {
            InstallFailureKind.STORAGE -> context.getString(R.string.transfer_install_error_storage)
            InstallFailureKind.SIGNATURE -> context.getString(R.string.transfer_install_error_signature)
            InstallFailureKind.DOWNGRADE -> context.getString(R.string.transfer_install_error_downgrade)
            InstallFailureKind.INVALID_APK -> context.getString(R.string.transfer_install_error_invalid_apk)
            InstallFailureKind.CONFLICT -> context.getString(R.string.transfer_install_error_conflict)
            InstallFailureKind.UNKNOWN -> null
        }
        return when {
            friendly == null -> detail.ifBlank { context.getString(R.string.install_failed) }
            detail.isBlank() -> friendly
            else -> context.getString(R.string.transfer_install_error_detail, friendly, detail)
        }
    }

    private fun installActive(): Boolean {
        val stage = _ui.value.install?.stage ?: return false
        return stage != InstallStage.DONE && stage != InstallStage.FAILED
    }

    private fun updateInstall(done: Long, stage: InstallStage) {
        // A progress callback can still be in flight on the IO thread when the user
        // cancels. Never let it move a finished or cancelled card back to SENDING.
        if (installCancelled) return
        _ui.update { state ->
            val current = state.install ?: return@update state
            if (current.stage == InstallStage.DONE || current.stage == InstallStage.FAILED) state
            else state.copy(install = current.copy(doneBytes = done, stage = stage))
        }
    }

    private fun finishInstall(total: Long) {
        val progress = _ui.value.install
        _ui.update { state ->
            state.copy(
                canRetryInstall = false,
                install = state.install?.copy(doneBytes = total, stage = InstallStage.DONE, error = null),
            )
        }
        progress?.let { addInstallRecord(it, total, succeeded = true) }
    }

    private fun failInstall(reason: String) {
        val progress = _ui.value.install
        _ui.update { state ->
            state.copy(install = state.install?.copy(stage = InstallStage.FAILED, error = reason))
        }
        progress?.let { addInstallRecord(it, it.totalBytes, succeeded = false) }
    }

    private fun addInstallRecord(progress: InstallProgress, bytes: Long, succeeded: Boolean) {
        val record = InstallRecord(
            title = progress.title,
            packageName = progress.packageName,
            versionName = progress.versionName,
            totalBytes = if (bytes > 0L) bytes else progress.totalBytes,
            succeeded = succeeded,
            finishedAtMs = System.currentTimeMillis(),
        )
        _installHistory.update { withInstallRecord(it, record) }
    }

    private data class ApkInfo(
        val label: String,
        val packageName: String?,
        val versionName: String?,
        val versionCode: Long?,
    )

    private fun readApkInfo(file: File): ApkInfo {
        val info = runCatching {
            context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        }.getOrNull()
        val label = runCatching {
            info?.applicationInfo?.let { application ->
                application.sourceDir = file.absolutePath
                application.publicSourceDir = file.absolutePath
                context.packageManager.getApplicationLabel(application).toString()
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
        return ApkInfo(
            label,
            info?.packageName,
            info?.versionName,
            info?.let(::packageVersionCode),
        )
    }

    private fun unzipApks(archive: java.io.File, dir: java.io.File): List<java.io.File> {
        dir.mkdirs()
        try {
            java.util.zip.ZipInputStream(archive.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                var count = 0
                while (entry != null && count < 50) {
                    if (!entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)) {
                        val out = java.io.File(dir, "split_${count++}.apk")
                        out.outputStream().use { zis.copyTo(it) }
                    }
                    entry = zis.nextEntry
                }
            }
        } catch (_: Exception) {
        }
        return dir.listFiles { f -> f.extension.equals("apk", true) }?.toList() ?: emptyList()
    }

    private fun uploadSession(): AdbClient.DeviceSelection? = adb.deviceSelection.also { session ->
        if (session == null) _messages.tryEmit(context.getString(R.string.network_no_session))
    }

    private fun requireUploadName(name: String) {
        if (!isTransferFileName(name)) throw IOException(context.getString(R.string.couldnt_read_the_selected_file))
    }

    private fun uploadSummary(summary: String, failure: Exception?): String =
        failure?.let { context.transferErrorDetail(it).takeIf(String::isNotBlank) }
            ?.let { "$summary\n$it" } ?: summary

    fun clearCache() {
        if (_ui.value.busyLabel != null) return
        _ui.value = _ui.value.copy(busyLabel = context.getString(R.string.clearing_caches), progress = -1f)
        viewModelScope.launch {
            try {
                // pm trim-caches exists on Android 8..15+; it asks the system to evict app caches.
                val out = adb.exec("pm trim-caches 32G 2>&1", timeoutMs = 120_000)
                if (out.contains("Unknown command", true) || out.trimStart().startsWith("Error")) {
                    _messages.emit(context.getString(R.string.cache_trim_unsupported, out.trim().take(120)))
                } else {
                    _messages.emit(context.getString(R.string.caches_trimmed))
                }
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.cache_clear_failed, e.message.orEmpty()))
            } finally {
                _ui.value = _ui.value.copy(busyLabel = null)
            }
        }
    }
}
