package com.tvtools.app.ui.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.annotation.StringRes
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.TvToolsApp
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.data.BackupManager
import com.tvtools.app.data.TvApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class AppSort { NAME, SIZE, UPDATED }

internal enum class DestructiveAppAction(@StringRes val label: Int) {
    Uninstall(R.string.uninstall),
    ClearData(R.string.clear_data),
    Disable(R.string.disable),
}

internal data class DestructiveAppRequest(
    val action: DestructiveAppAction,
    val selection: AdbClient.DeviceSelection,
    val apps: List<TvApp>,
)

data class AppsUiState(
    val apps: List<TvApp> = emptyList(),
    val loading: Boolean = true,
    val search: String = "",
    val sort: AppSort = AppSort.NAME,
    val onlyRunning: Boolean = false,
    val runningPkgs: Set<String> = emptySet(),
    /** APK modification time per package (epoch seconds) — used by the "Updated" sort. */
    val updatedAt: Map<String, Long> = emptyMap(),
    val busyPkg: String? = null,
    val busyLabel: String? = null,
    val selection: Set<String> = emptySet(),
    val iconsLoaded: Int = 0,
    val iconsTotal: Int = 0,
) {
    /** True when the list is narrowed by a search term or the running-only filter. */
    val filtering: Boolean get() = search.isNotBlank() || onlyRunning

    val visible: List<TvApp>
        get() {
            var list = apps
            if (onlyRunning) list = list.filter { it.packageName in runningPkgs }
            if (search.isNotBlank()) {
                val q = search.trim().lowercase()
                list = list.filter {
                    (it.label ?: "").lowercase().contains(q) || it.packageName.lowercase().contains(q)
                }
            }
            return when (sort) {
                AppSort.NAME -> list.sortedBy { (it.label ?: it.packageName).lowercase() }
                AppSort.SIZE -> list.sortedByDescending { it.sizeBytes }
                AppSort.UPDATED -> list.sortedByDescending { updatedAt[it.packageName] ?: 0L }
            }
        }
}

/** A single reversible app action, captured before the change is applied. */
data class AppUndo(val label: String, val packageName: String, val reEnable: Boolean)

class AppsViewModel : ViewModel() {

    private val context: Context get() = TvToolsApp.instance
    private val adb = AppServices.adb

    private val _ui = MutableStateFlow(AppsUiState())
    val ui: StateFlow<AppsUiState> = _ui.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _undo = MutableStateFlow<AppUndo?>(null)
    val undo: StateFlow<AppUndo?> = _undo.asStateFlow()

    private val backupManager = BackupManager(context)
    private val iconDir = File(context.cacheDir, "app_icons").apply { mkdirs() }
    private val apkTmpDir = File(context.cacheDir, "apk_tmp").apply { mkdirs() }

    private var listedOn: AdbClient.DeviceSelection? = null
    private var listJob: Job? = null
    private var enrichJob: Job? = null
    private var iconJob: Job? = null
    private var detailWorker: Job? = null

    /** Bumped by every (re)load so a stale background job can tell it is obsolete. */
    private var loadGeneration = 0

    /** One APK's stat output: size in bytes plus last-modified time (epoch seconds). */
    private data class ApkStat(val sizeBytes: Long, val updated: Long)

    /** In-memory decoded icons: pkg -> (iconFile, mtime) */
    private val iconIndex = HashMap<String, Pair<File, Long>>()
    private val versionLookups = HashSet<String>()

    // Version lookups are queued: one dumpsys in flight, a gap between them, capped per load.
    private val detailQueue = ArrayDeque<String>()
    private val detailLock = Any()
    private var detailBudget = 0

    // Icons are pulled only for rows on screen, smallest first, one at a time.
    private val iconTracked = LinkedHashSet<String>()
    private val iconAttempted = HashSet<String>()

    /**
     * Auto icon budget: only small APKs are pulled automatically. TV Wi-Fi is slow, so an
     * APK above this stays on the manual "Load icon" action.
     */
    private val autoIconSizeLimit = 48L * 1024 * 1024
    private val iconFailures = HashMap<String, Int>()
    private val iconDebounceMs = 250L
    private val iconGapMs = 80L
    private val detailGapMs = 90L
    private val perLoadDetailBudget = 30

    init {
        viewModelScope.launch {
            AppServices.prefs.loadAppSort()?.let { saved ->
                runCatching { AppSort.valueOf(saved) }.getOrNull()?.let { sort ->
                    _ui.update { it.copy(sort = sort) }
                }
            }
            adb.connections.collect { loadApps() }
        }
    }

    /**
     * The spinner covers the listing only: `pm list packages -f` goes out, the rows are
     * published with placeholder labels, and sizes / running state / icons arrive after.
     */
    private fun loadApps() {
        val generation = ++loadGeneration
        // Nothing from the previous load may keep using the same ADB link.
        listJob?.cancel()
        enrichJob?.cancel()
        iconJob?.cancel()
        detailWorker?.cancel()
        iconTracked.clear()
        iconAttempted.clear()
        iconFailures.clear()
        synchronized(detailLock) {
            detailQueue.clear()
            versionLookups.clear()
            detailBudget = perLoadDetailBudget
        }

        val selection = adb.deviceSelection
        listedOn = null
        _ui.value = _ui.value.copy(
            apps = emptyList(),
            loading = selection != null,
            selection = emptySet(),
            updatedAt = emptyMap(),
            iconsLoaded = 0,
            iconsTotal = 0,
        )
        if (selection == null) return
        listJob = viewModelScope.launch {
            try {
                // NOTE: APK paths on modern Android contain '=' chars (/data/app/~~xxx==/...),
                // so parse in Kotlin and split at the LAST '=' — never in shell.
                val listing = adb.withDeviceSession(selection) {
                    adb.exec("pm list packages -f", timeoutMs = 60_000, detachOnTimeout = false)
                }
                val apps = parsePackageListing(listing).map { (pkg, path) ->
                    TvApp(
                        packageName = pkg,
                        apkPath = path,
                        // Unknown until the background stat pass answers; the row says so.
                        sizeBytes = 0L,
                        isSystemApp = isSystemApkPath(path),
                        // Readable placeholder so the list is useful before any APK is read.
                        label = prettyLabel(pkg),
                    )
                }
                listedOn = selection
                _ui.value = _ui.value.copy(apps = attachCachedIcons(apps), loading = false)
                startEnrichment(selection, generation)
            } catch (e: CancellationException) {
                throw e
            } catch (_: AdbClient.SelectedSessionLost) {
                _ui.value = _ui.value.copy(loading = false)
                _messages.emit(context.getString(R.string.network_changed))
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(loading = false)
                _messages.emit(context.getString(R.string.load_apps_failed, e.message.orEmpty()))
            }
        }
    }

    /** Cached icons are already on disk, so attaching them costs no round trip. */
    private fun attachCachedIcons(apps: List<TvApp>): List<TvApp> = apps.map { app ->
        val f = File(iconDir, "${app.packageName}.png")
        if (f.exists()) app.copy(iconPath = f.absolutePath) else app
    }

    /**
     * Everything the listing itself does not need: running packages (one round trip) and
     * then APK sizes (a few chunked `stat` calls). Both publish as they land.
     */
    private fun startEnrichment(selection: AdbClient.DeviceSelection, generation: Int) {
        enrichJob?.cancel()
        enrichJob = viewModelScope.launch {
            try {
                try {
                    refreshRunningPkgs(selection)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // the running filter simply stays empty
                }
                try {
                    streamSizes(selection)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // sizes degrade to "unknown"; the listing itself is unaffected
                }
            } finally {
                if (generation == loadGeneration) {
                    enrichJob = null
                    // Sizes are what the icon budget is measured against, so icons wait.
                    startIconWorker()
                }
            }
        }
    }

    /**
     * Give an in-flight transfer the link. False means it is still busy, and the caller
     * must not run a shell command: `exec` detaches the session on timeout, which would
     * kill the transfer.
     */
    private suspend fun awaitLinkIdle(maxWaitMs: Long = 2_000L): Boolean {
        var waited = 0L
        while (adb.isTransferActive && waited < maxWaitMs) {
            delay(150L)
            waited += 150L
        }
        return !adb.isTransferActive
    }

    /**
     * `stat` APK paths in small chunks and apply each chunk to the UI as it lands, so
     * sizes and the size/updated sorts fill in progressively. Chunking matters: some TV
     * adbd builds choke on long shell service strings.
     */
    private suspend fun streamSizes(selection: AdbClient.DeviceSelection) {
        val paths = _ui.value.apps.map { it.apkPath }
        if (paths.isEmpty()) return
        val seen = HashSet<String>()
        for (chunk in paths.chunked(20)) {
            if (!awaitLinkIdle()) return
            val stats = adb.withDeviceSession(selection) {
                statChunk(chunk).also { adb.requireDeviceSession() }
            }
            if (stats.isNotEmpty()) {
                seen += stats.keys
                applySizes(stats)
            }
        }
        // Fallback: single-file stat for anything a chunk missed (some adbd builds choke
        // on batched args). Bounded twice so a `stat` that does not work at all cannot
        // spin: at most 60 paths, and stop after 3 failures in a row.
        var consecutiveFailures = 0
        for (path in paths.filter { it !in seen }.take(60)) {
            if (!awaitLinkIdle()) return
            val stat = adb.withDeviceSession(selection) { statOne(path) }
            if (stat == null) {
                if (++consecutiveFailures >= 3) break
            } else {
                consecutiveFailures = 0
                applySizes(mapOf(path to stat))
            }
        }
    }

    /** One batched `stat` → path -> {size, mtime}. A failed command yields no entries. */
    private suspend fun statChunk(paths: List<String>): Map<String, ApkStat> {
        if (paths.isEmpty()) return emptyMap()
        val quoted = paths.joinToString(" ") { "'" + it.replace("'", "'\\''") + "'" }
        val out = try {
            adb.exec("stat -c '%s %Y %n' $quoted 2>/dev/null", timeoutMs = 30_000, detachOnTimeout = false)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return emptyMap() // try the remaining chunks anyway
        }
        val result = HashMap<String, ApkStat>(paths.size)
        out.replace("\r\n", "\n").lineSequence().forEach { line ->
            val size = line.substringBefore(' ').toLongOrNull() ?: return@forEach
            val rest = line.substringAfter(' ', "")
            val updated = rest.substringBefore(' ').toLongOrNull() ?: 0L
            val path = rest.substringAfter(' ', "").trim()
            if (path.isNotEmpty()) result[path] = ApkStat(size, updated)
        }
        return result
    }

    /** Single-path `stat`, used by the fallback for chunks the device refused. */
    private suspend fun statOne(path: String): ApkStat? {
        val quoted = "'" + path.replace("'", "'\\''") + "'"
        val single = try {
            adb.exec("stat -c '%s %Y' $quoted 2>/dev/null", timeoutMs = 10_000, detachOnTimeout = false).trim()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        val size = single.substringBefore(' ').toLongOrNull() ?: return null
        val updated = single.substringAfter(' ', "").toLongOrNull() ?: 0L
        return ApkStat(size, updated)
    }

    /** Fold one completed chunk into the published rows; the list is never blanked. */
    private fun applySizes(stats: Map<String, ApkStat>) {
        if (stats.isEmpty()) return
        _ui.update { state ->
            if (state.apps.isEmpty()) return@update state
            val updated = if (state.updatedAt.isEmpty()) HashMap() else HashMap(state.updatedAt)
            var touched = false
            val apps = state.apps.map { app ->
                val stat = stats[app.apkPath] ?: return@map app
                touched = true
                if (stat.updated > 0L) updated[app.packageName] = stat.updated
                if (app.sizeBytes == stat.sizeBytes) app else app.copy(sizeBytes = stat.sizeBytes)
            }
            if (!touched) state else state.copy(apps = apps, updatedAt = updated)
        }
    }

    /** Suspending body, pinned to the transport the listing came from. */
    private suspend fun refreshRunningPkgs(selection: AdbClient.DeviceSelection) {
        val ps = adb.withDeviceSession(selection) {
            adb.exec("ps -A -o NAME 2>/dev/null || ps -A", detachOnTimeout = false).also { adb.requireDeviceSession() }
        }
        val running = ps.replace("\r\n", "\n").lineSequence()
            .map { it.trim().substringAfterLast(' ').substringBefore(':') }
            .filter { it.contains('.') }
            .toSet()
        _ui.update { it.copy(runningPkgs = running) }
    }

    private fun loadRunningPkgs() {
        viewModelScope.launch {
            val selection = adb.deviceSelection ?: return@launch
            try {
                refreshRunningPkgs(selection)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Ask for icons for the rows on screen. Safe to call on every scroll: the work is
     * debounced, one worker runs at a time, and only small APKs are pulled.
     */
    fun requestIcons(visible: List<TvApp>) {
        if (visible.isEmpty()) return
        var changed = false
        for (app in visible) if (iconTracked.add(app.packageName)) changed = true
        if (changed) publishIconProgress()
        startIconWorker()
    }

    private fun pendingIconTargets(): List<TvApp> {
        if (iconTracked.isEmpty()) return emptyList()
        val byPackage = HashMap<String, TvApp>()
        for (app in _ui.value.apps) byPackage[app.packageName] = app
        return iconTracked.mapNotNull { byPackage[it] }
            .filter {
                it.iconPath == null &&
                    it.packageName !in iconAttempted &&
                    it.packageName !in iconIndex &&
                    // Unknown sizes are allowed: cheap TVs often fail `stat`, and
                    // gating on a size that never arrives meant no icons at all.
                    (it.sizeBytes <= 0L || it.sizeBytes <= autoIconSizeLimit)
            }
            .sortedBy { if (it.sizeBytes > 0L) it.sizeBytes else Long.MAX_VALUE }
    }

    /**
     * One debounced worker for the visible rows. It waits for sizes (the budget is a byte
     * limit), so an active enrichment job pumps it when it finishes.
     */
    private fun startIconWorker() {
        if (enrichJob?.isActive == true) return
        if (iconJob?.isActive == true) return
        val generation = loadGeneration
        iconJob = viewModelScope.launch {
            try {
                while (true) {
                    delay(iconDebounceMs) // a fast scroll collapses into one batch
                    val batch = pendingIconTargets()
                    if (batch.isEmpty()) break
                    for (app in batch) {
                        if (!awaitLinkIdle()) return@launch
                        if (enrichOne(app, force = false)) {
                            iconAttempted.add(app.packageName)
                        } else {
                            // One transient pull failure must not blacklist the app for
                            // the whole session; give it a second chance, then move on.
                            val failures = (iconFailures[app.packageName] ?: 0) + 1
                            iconFailures[app.packageName] = failures
                            if (failures >= 2) iconAttempted.add(app.packageName)
                        }
                        delay(iconGapMs)
                    }
                }
            } finally {
                if (generation == loadGeneration) iconJob = null
            }
        }
    }

    /** Progress covers the rows the user has actually seen, not the whole package list. */
    private fun publishIconProgress() {
        _ui.update { state ->
            val total = iconTracked.size
            val done = if (total == 0) 0 else state.apps.count {
                it.packageName in iconTracked && (it.iconPath != null || it.packageName in iconAttempted)
            }
            if (state.iconsTotal == total && state.iconsLoaded == done) state
            else state.copy(iconsLoaded = done, iconsTotal = total)
        }
    }

    /** Force icon extraction for one app (any size), used by the "Load icon" action. */
    fun loadIconNow(app: TvApp) {
        if (_ui.value.busyPkg != null) return
        _ui.value = _ui.value.copy(busyPkg = app.packageName)
        viewModelScope.launch {
            try {
                enrichOne(app, force = true)
            } finally {
                _ui.value = _ui.value.copy(busyPkg = null)
            }
        }
    }

    /** @return true when the APK was read, even if it only produced a label or version. */
    private suspend fun enrichOne(app: TvApp, force: Boolean): Boolean {
        // An unknown size (stat failed) is not a reason to skip: the pull itself is the
        // only way to read the icon, and large APKs are capped for automatic loads.
        // Skipped on purpose (too large, or a manual load is needed): treat as done so
        // the retry budget only counts genuine pull/parse failures.
        if (!force && app.sizeBytes > autoIconSizeLimit) return true
        if (iconIndex.containsKey(app.packageName)) return true
        var produced = false

        val tmp = File(apkTmpDir, "${app.packageName}.apk")
        try {
            withContext(Dispatchers.IO) {
                adb.pullFile(app.apkPath, tmp)
            }
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val info = pm.getPackageArchiveInfo(tmp.absolutePath, 0) ?: return false
            val ai = info.applicationInfo ?: return false
            ai.sourceDir = tmp.absolutePath
            ai.publicSourceDir = tmp.absolutePath

            val label = runCatching { ai.loadLabel(pm)?.toString() }.getOrNull()
            val version = info.versionName
            val iconFile = File(iconDir, "${app.packageName}.png")
            runCatching {
                val drawable: Drawable = ai.loadIcon(pm)
                val bmp = drawable.toBitmap(96, 96, Bitmap.Config.ARGB_8888)
                iconFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            iconIndex[app.packageName] = iconFile to tmp.lastModified()
            produced = iconFile.exists() || label != null || version != null

            updateApp(app.packageName) {
                it.copy(
                    label = label ?: it.label,
                    versionName = version ?: it.versionName,
                    iconPath = if (iconFile.exists()) iconFile.absolutePath else it.iconPath,
                )
            }
            publishIconProgress()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // ignore per-app failures
        } finally {
            tmp.delete()
        }
        return produced
    }

    /**
     * Lazily fetch the version name via dumpsys. Rows call this as they appear, but the
     * work is queued: one call in flight, a small gap between lookups, at most
     * [perLoadDetailBudget] packages per load, and nothing while a transfer owns the link.
     * A package that fails is never retried.
     */
    fun ensureDetails(app: TvApp) {
        if (app.versionName != null) return
        val startWorker = synchronized(detailLock) {
            if (detailBudget <= 0) return
            if (detailQueue.size >= perLoadDetailBudget) return
            if (!versionLookups.add(app.packageName)) return
            detailQueue.addLast(app.packageName)
            detailWorker?.isActive != true
        }
        if (startWorker) detailWorker = viewModelScope.launch { drainDetails() }
    }

    private suspend fun drainDetails() {
        while (true) {
            val pkg = synchronized(detailLock) {
                if (detailBudget <= 0) {
                    detailQueue.clear()
                    null
                } else {
                    detailQueue.removeFirstOrNull()
                }
            } ?: return
            val selection = listedOn
            if (selection == null || !awaitLinkIdle()) {
                // Nothing to pin to, or a transfer owns the link: drop it, and let a later
                // scroll ask again.
                synchronized(detailLock) { versionLookups.remove(pkg) }
                return
            }
            delay(detailGapMs)
            val version = try {
                val out = adb.withDeviceSession(selection) {
                    adb.exec(
                        "dumpsys package $pkg 2>/dev/null | grep -m1 versionName",
                        timeoutMs = 15_000,
                        detachOnTimeout = false,
                    )
                }
                out.substringAfter("versionName=", "").trim()
            } catch (e: CancellationException) {
                throw e
            } catch (_: AdbClient.SelectedSessionLost) {
                synchronized(detailLock) { versionLookups.remove(pkg) }
                return
            } catch (_: Exception) {
                // mark as checked so we don't retry constantly
                ""
            }
            synchronized(detailLock) { detailBudget-- }
            updateApp(pkg) { it.copy(versionName = version) }
        }
    }

    private fun updateApp(pkg: String, transform: (TvApp) -> TvApp) {
        _ui.update { state ->
            state.copy(apps = state.apps.map { if (it.packageName == pkg) transform(it) else it })
        }
    }

    /** Remember the inverse of a change, using the app as it was read before the change. */
    private fun rememberUndo(app: TvApp, reEnable: Boolean) {
        _undo.value = AppUndo(
            label = app.label ?: app.packageName,
            packageName = app.packageName,
            reEnable = reEnable,
        )
    }

    // ---------------- filters ----------------

    fun setSearch(q: String) { _ui.value = _ui.value.copy(search = q) }

    fun setSort(sort: AppSort) {
        _ui.value = _ui.value.copy(sort = sort)
        viewModelScope.launch { AppServices.prefs.saveAppSort(sort.name) }
    }

    // ---------------- selection & backup ----------------

    fun toggleSelection(pkg: String) {
        val sel = _ui.value.selection
        _ui.value = _ui.value.copy(selection = if (pkg in sel) sel - pkg else sel + pkg)
    }

    fun clearSelection() {
        _ui.value = _ui.value.copy(selection = emptySet())
    }

    fun backupSelected() {
        val apps = _ui.value.apps.filter { it.packageName in _ui.value.selection }
        if (apps.isEmpty() || _ui.value.busyLabel != null) return
        viewModelScope.launch {
            var ok = 0
            apps.forEachIndexed { index, app ->
                _ui.value = _ui.value.copy(
                    busyLabel = context.getString(R.string.backing_up_app_progress, index + 1, apps.size, app.label ?: app.packageName),
                )
                try {
                    backupManager.create(AppServices.adb, app)
                    ok++
                } catch (e: Exception) {
                    _messages.emit(context.getString(R.string.named_backup_failed, app.packageName, e.message.orEmpty()))
                }
            }
            _ui.value = _ui.value.copy(busyLabel = null)
            clearSelection()
            _messages.emit(context.getString(R.string.app_backups_created, ok))
        }
    }

    fun selectAll() {
        _ui.value = _ui.value.copy(selection = _ui.value.visible.map { it.packageName }.toSet())
    }

    /** External app-data backup (best effort; internal /data/data needs root). */
    fun backupDataSelected() {
        val apps = selectedApps()
        if (apps.isEmpty() || _ui.value.busyLabel != null) return
        viewModelScope.launch {
            var ok = 0
            apps.forEachIndexed { i, app ->
                _ui.value = _ui.value.copy(
                    busyLabel = context.getString(R.string.app_data_backup_progress, i + 1, apps.size, app.label ?: app.packageName),
                )
                try {
                    if (backupManager.createDataBackup(adb, app.packageName)) ok++
                } catch (_: Exception) {
                }
            }
            _ui.value = _ui.value.copy(busyLabel = null)
            _messages.emit(context.getString(R.string.app_data_backups_created, ok, apps.size))
        }
    }

    private fun selectedApps(): List<TvApp> = _ui.value.apps.filter { it.packageName in _ui.value.selection }

    fun forceStopSelected() {
        val apps = selectedApps()
        if (apps.isEmpty() || _ui.value.busyLabel != null) return
        viewModelScope.launch {
            apps.forEachIndexed { i, app ->
                _ui.value = _ui.value.copy(
                    busyLabel = context.getString(R.string.apps_stopping_progress, i + 1, apps.size, app.label ?: app.packageName),
                )
                try { adb.forceStopApp(app.packageName) } catch (_: Exception) {}
            }
            loadRunningPkgs()
            _ui.value = _ui.value.copy(busyLabel = null)
            _messages.emit(context.getString(R.string.apps_force_stopped, apps.size))
        }
    }

    fun downloadSelectedApks() {
        val apps = selectedApps()
        if (apps.isEmpty() || _ui.value.busyLabel != null) return
        viewModelScope.launch {
            val dir = File(context.getExternalFilesDir(null), "apks").apply { mkdirs() }
            // Labels are only a guess until an APK is read, so two apps can share one
            // name ("Google"); keep the batch from overwriting its own files.
            val used = HashSet<String>()
            apps.forEachIndexed { i, app ->
                _ui.value = _ui.value.copy(
                    busyLabel = context.getString(R.string.apps_extracting_progress, i + 1, apps.size, app.label ?: app.packageName),
                )
                try {
                    val base = (app.label ?: app.packageName).replace(Regex("[^A-Za-z0-9._-]"), "_")
                    var safe = base
                    var n = 2
                    while (!used.add(safe)) {
                        safe = "${base}_$n"
                        n++
                    }
                    val out = File(dir, "$safe.apk")
                    withContext(Dispatchers.IO) { adb.pullFile(app.apkPath, out) }
                } catch (_: Exception) {
                }
            }
            _ui.value = _ui.value.copy(busyLabel = null)
            _messages.emit(context.getString(R.string.apks_saved_to_app_storage_documents))
        }
    }

    fun toggleRunning() { _ui.value = _ui.value.copy(onlyRunning = !_ui.value.onlyRunning) }

    // ---------------- actions ----------------

    private fun withBusy(pkg: String, block: suspend () -> String) {
        if (_ui.value.busyPkg != null || _ui.value.busyLabel != null) return
        _ui.value = _ui.value.copy(busyPkg = pkg)
        viewModelScope.launch {
            try {
                val out = block()
                if (out.isNotBlank()) _messages.emit(out.trim())
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.error_detail, e.message.orEmpty()))
            } finally {
                _ui.value = _ui.value.copy(busyPkg = null)
            }
        }
    }

    fun launch(app: TvApp) = withBusy(app.packageName) {
        adb.launchApp(app.packageName)
        context.getString(R.string.launching_named_app, app.label ?: app.packageName)
    }

    fun forceStop(app: TvApp) = withBusy(app.packageName) {
        adb.forceStopApp(app.packageName)
        loadRunningPkgs()
        context.getString(R.string.force_stopped_named_app, app.label ?: app.packageName)
    }

    internal fun prepareDestructiveAction(action: DestructiveAppAction, app: TvApp? = null): DestructiveAppRequest? {
        val selection = adb.deviceSelection
        if (_ui.value.busyLabel != null || _ui.value.busyPkg != null) return null
        if (selection == null || selection !== listedOn) {
            _messages.tryEmit(context.getString(R.string.network_changed))
            if (selection != null && !_ui.value.loading) loadApps()
            return null
        }
        val candidates = if (app == null) selectedApps() else listOf(app)
        val eligible = candidates.filter {
            !it.isSystemApp || action == DestructiveAppAction.ClearData ||
                (app != null && action == DestructiveAppAction.Disable)
        }
        if (eligible.isEmpty()) return null
        return DestructiveAppRequest(action, selection, eligible)
    }

    internal fun confirmDestructiveAction(request: DestructiveAppRequest) {
        if (_ui.value.busyLabel != null || _ui.value.busyPkg != null) return
        if (request.selection !== adb.deviceSelection || request.selection !== listedOn) {
            _messages.tryEmit(context.getString(R.string.network_changed))
            return
        }
        viewModelScope.launch {
            var successes = 0
            try {
                for ((index, app) in request.apps.withIndex()) {
                    val progress = when (request.action) {
                        DestructiveAppAction.Uninstall -> R.string.apps_uninstalling_progress
                        DestructiveAppAction.ClearData -> R.string.apps_clearing_progress
                        DestructiveAppAction.Disable -> R.string.apps_disabling_progress
                    }
                    _ui.value = _ui.value.copy(busyLabel = context.getString(
                        progress, index + 1, request.apps.size, app.label ?: app.packageName,
                    ))
                    val successful = adb.withDeviceSession(request.selection) {
                        val output = when (request.action) {
                            DestructiveAppAction.Uninstall -> adb.uninstallApp(app.packageName)
                            DestructiveAppAction.ClearData -> adb.clearAppData(app.packageName)
                            DestructiveAppAction.Disable -> adb.disableApp(app.packageName)
                        }.trim()
                        when (request.action) {
                            DestructiveAppAction.Disable -> output.endsWith("new state: disabled-user")
                            else -> output.equals("Success", ignoreCase = true)
                        }
                    }
                    if (!successful) continue
                    successes++
                    if (listedOn !== request.selection) continue
                    when (request.action) {
                        DestructiveAppAction.Uninstall -> {
                            _ui.value = _ui.value.copy(
                                apps = _ui.value.apps.filterNot { it.packageName == app.packageName },
                                selection = _ui.value.selection - app.packageName,
                                updatedAt = _ui.value.updatedAt - app.packageName,
                            )
                        }
                        DestructiveAppAction.Disable -> {
                            // Keep only the last successful app so a batch stays one undo.
                            rememberUndo(app, reEnable = true)
                            updateApp(app.packageName) { it.copy(enabled = false) }
                        }
                        DestructiveAppAction.ClearData -> Unit
                    }
                }
                val result = when {
                    successes != request.apps.size -> R.string.app_action_incomplete
                    request.action == DestructiveAppAction.Uninstall -> R.string.apps_uninstalled_count
                    request.action == DestructiveAppAction.ClearData -> R.string.app_data_cleared
                    else -> R.string.apps_disabled
                }
                val message = if (result == R.string.app_action_incomplete) {
                    context.getString(result, successes, request.apps.size)
                } else {
                    context.getString(result, successes)
                }
                _messages.emit(message)
            } catch (error: CancellationException) {
                throw error
            } catch (_: AdbClient.SelectedSessionLost) {
                _messages.emit(context.getString(R.string.network_changed))
            } catch (_: Exception) {
                _messages.emit(context.getString(R.string.app_action_incomplete, successes, request.apps.size))
            } finally {
                _ui.value = _ui.value.copy(busyLabel = null)
            }
        }
    }

    fun enable(app: TvApp) = withBusy(app.packageName) {
        adb.enableApp(app.packageName)
        rememberUndo(app, reEnable = false)
        updateApp(app.packageName) { it.copy(enabled = true) }
        context.getString(R.string.enabled_named_app, app.label ?: app.packageName)
    }

    /** Apply the inverse of the last reversible change. Clearing first prevents a double tap from running twice. */
    fun undoLast() {
        val action = _undo.value ?: return
        // withBusy would silently drop the action; keep it pending instead.
        if (_ui.value.busyPkg != null || _ui.value.busyLabel != null) return
        _undo.value = null
        if (action.reEnable) {
            withBusy(action.packageName) {
                adb.enableApp(action.packageName)
                updateApp(action.packageName) { it.copy(enabled = true) }
                context.getString(R.string.app_enabled_undo, action.label)
            }
        } else {
            withBusy(action.packageName) {
                adb.disableApp(action.packageName)
                updateApp(action.packageName) { it.copy(enabled = false) }
                context.getString(R.string.app_disabled_undo, action.label)
            }
        }
    }

    fun dismissUndo() {
        _undo.value = null
    }

    fun openOnTv(app: TvApp) = withBusy(app.packageName) {
        adb.openAppSettingsOnTv(app.packageName)
        context.getString(R.string.opened_app_info_on_tv)
    }

    /** Pull the APK to the phone's app-specific Download dir and share its path. */
    fun downloadApk(app: TvApp) = withBusy(app.packageName) {
        val dir = File(context.getExternalFilesDir(null), "apks").apply { mkdirs() }
        val safeName = (app.label ?: app.packageName).replace(Regex("[^A-Za-z0-9._-]"), "_")
        val out = File(dir, "$safeName.apk")
        withContext(Dispatchers.IO) { adb.pullFile(app.apkPath, out) }
        context.getString(R.string.apk_saved_path, out.absolutePath)
    }
}
