package com.tvtools.app.ui.debloat

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.TvToolsApp
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.data.DebloatEntry
import com.tvtools.app.data.DebloatIndex
import com.tvtools.app.data.DebloatRisk
import com.tvtools.app.data.DebloatProfile
import com.tvtools.app.data.DebloatRecord
import com.tvtools.app.data.DebloatSafety
import com.tvtools.app.data.DebloatSource
import com.tvtools.app.data.DebloatSource.labelFor
import com.tvtools.app.data.DebloatSource.normalizeBaseUrl
import com.tvtools.app.data.DebloatSourceConfig
import com.tvtools.app.data.DebloatStore
import com.tvtools.app.data.isHomePackage
import com.tvtools.app.data.matchProfile
import com.tvtools.app.data.parseDebloatList
import com.tvtools.app.data.packagesToRestore
import com.tvtools.app.data.recordsForHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One bundled list entry as shown on screen. */
data class DebloatRow(
    val packageName: String,
    val group: String?,
    val note: String?,
    val risk: DebloatRisk,
    val installed: Boolean,
    val alreadyDisabled: Boolean,
    val selected: Boolean = false,
    /** The TV's live Home app, protected even when its package is not in the static list. */
    val protectedByHome: Boolean = false,
) {
    val canDisable: Boolean
        get() = installed && !alreadyDisabled && !protectedByHome &&
            !DebloatSafety.isProtected(packageName)

    /** A package that is already off on the TV and that this screen may turn back on. */
    val canEnable: Boolean
        get() = installed && alreadyDisabled && !protectedByHome &&
            !DebloatSafety.isProtected(packageName)
}

data class DebloatUiState(
    val loading: Boolean = true,
    val sourceLabel: String = DebloatSource.BUNDLED_LABEL,
    val sourceUrl: String? = null,
    val listError: String? = null,
    val usedCache: Boolean = false,
    val connected: Boolean = false,
    val identity: AdbClient.DeviceIdentity? = null,
    val profile: DebloatProfile? = null,
    val profiles: List<DebloatProfile> = emptyList(),
    val rows: List<DebloatRow> = emptyList(),
    val busy: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val error: String? = null,
    val message: String? = null,
    val history: List<DebloatRecord> = emptyList(),
    val showProfilePicker: Boolean = false,
    val query: String = "",
    /** Off by default: only packages currently installed on this TV are listed. */
    val showNotInstalled: Boolean = false,
)

/** Drives the debloat screen. All package changes go through `pm` and are recorded. */
class DebloatViewModel : ViewModel() {

    private val context: Context get() = TvToolsApp.instance
    private val adb = AppServices.adb
    private val store = DebloatStore.from(TvToolsApp.instance.filesDir)
    private val currentHost: String? get() = adb.connectedDevice?.preferencesHost

    private val _ui = MutableStateFlow(DebloatUiState())
    val ui: StateFlow<DebloatUiState> = _ui.asStateFlow()

    private var actionJob: Job? = null
    private var actionGeneration = 0
    private var sourceConfig: DebloatSourceConfig =
        DebloatSourceConfig(null, DebloatSource.BUNDLED_LABEL)

    /** Read the active catalog, detect the TV and build the initial selection. */
    fun load() = loadInternal(null)

    /** Re-read the catalog, keeping the chosen list when it still exists. */
    fun refreshIndex() = loadInternal(_ui.value.profile?.id)

    /** Switch between the bundled CleanYourTV lists and a custom HTTPS raw folder. */
    fun setSource(baseUrl: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val normalized = baseUrl?.let(::normalizeBaseUrl)
            if (baseUrl != null && normalized == null) {
                _ui.update { it.copy(listError = context.getString(R.string.debloat_source_invalid_url)) }
                return@launch
            }
            DebloatSource.saveBaseUrl(context, normalized)
            sourceConfig = DebloatSourceConfig(
                baseUrl = normalized,
                label = normalized?.let(::labelFor) ?: DebloatSource.BUNDLED_LABEL,
            )
            _ui.update {
                it.copy(
                    sourceLabel = sourceConfig.label,
                    sourceUrl = normalized ?: DebloatSource.BUNDLED_SOURCE_URL,
                    listError = null, usedCache = false,
                    profile = null, profiles = emptyList(), rows = emptyList(),
                    showProfilePicker = false,
                )
            }
            load()
        }
    }

    private fun loadInternal(keepProfileId: String?) {
        _ui.update { it.copy(loading = true, connected = false, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            // Show and restore only the current TV's changes; legacy host-less records
            // stay visible so an upgrade does not lose the previous history.
            val history = recordsForHost(store.load(), currentHost)
            if (!adb.isConnected) {
                _ui.update {
                    it.copy(loading = false, connected = false, history = history,
                        error = context.getString(R.string.debloat_no_tv))
                }
                return@launch
            }
            try {
                val identity = adb.deviceIdentity()
                val config = DebloatSource.load(context)
                val loaded = DebloatSource.loadIndexWithCache(context, config)
                var catalog = loaded.index
                var listError = loaded.error
                var usedCache = loaded.usedCache
                var activeConfig = config
                if (catalog == null) {
                    // A broken custom source must not disable the feature: use the
                    // bundled catalog and tell the user why on screen.
                    val bundled = DebloatSourceConfig(null, DebloatSource.BUNDLED_LABEL)
                    val fallback = DebloatSource.loadIndexWithCache(context, bundled)
                    catalog = fallback.index
                    listError = loaded.error ?: fallback.error
                    usedCache = false
                    activeConfig = bundled
                }
                if (catalog == null) {
                    _ui.update {
                        it.copy(
                            loading = false, connected = true, identity = identity,
                            history = history, profiles = emptyList(), profile = null,
                            rows = emptyList(), listError = listError, usedCache = false,
                            error = context.getString(
                                R.string.debloat_profile_load_failed,
                                listError.orEmpty(),
                            ),
                        )
                    }
                    return@launch
                }
                sourceConfig = activeConfig
                val sourceLabel = activeConfig.label
                val sourceUrl = sourceUrlOf(catalog, activeConfig)
                val matched = keepProfileId?.let { id ->
                    catalog.devices.firstOrNull { it.id == id }
                } ?: matchProfile(
                    catalog, identity.model, identity.manufacturer, identity.device, identity.android,
                )
                if (matched == null) {
                    // Do not show an arbitrary first list. Open the picker filtered to
                    // the TV's manufacturer so the user chooses the right model.
                    _ui.update {
                        it.copy(
                            loading = false, connected = true, identity = identity,
                            history = history, profiles = catalog.devices, profile = null,
                            rows = emptyList(), showProfilePicker = true,
                            query = if (keepProfileId == null) identity.manufacturer else "",
                            error = context.getString(R.string.debloat_profile_unmatched),
                            sourceLabel = sourceLabel, sourceUrl = sourceUrl,
                            listError = listError, usedCache = usedCache,
                        )
                    }
                    return@launch
                }
                val rows = buildRows(matched)
                _ui.update {
                    it.copy(
                        loading = false, connected = true, identity = identity,
                        profiles = catalog.devices, profile = matched, rows = rows,
                        history = history, showProfilePicker = false, error = null,
                        sourceLabel = sourceLabel, sourceUrl = sourceUrl,
                        listError = listError, usedCache = usedCache,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update {
                    it.copy(loading = false, connected = true, history = history,
                        error = context.getString(R.string.debloat_load_failed, messageOf(e)))
                }
            }
        }
    }

    /** Rebuild the list after the user picks a different profile. */
    fun chooseProfile(id: String) {
        val profile = _ui.value.profiles.firstOrNull { it.id == id } ?: return
        _ui.update {
            it.copy(loading = true, showProfilePicker = false, query = "", error = null, message = null)
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val rows = buildRows(profile)
                _ui.update { it.copy(loading = false, profile = profile, rows = rows) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update {
                    it.copy(loading = false,
                        error = context.getString(R.string.debloat_profile_load_failed, messageOf(e)))
                }
            }
        }
    }

    fun openProfilePicker() = _ui.update { it.copy(showProfilePicker = true) }

    fun dismissProfilePicker() = _ui.update { it.copy(showProfilePicker = false) }

    fun setQuery(query: String) = _ui.update { it.copy(query = query) }

    fun setShowNotInstalled(show: Boolean) = _ui.update { it.copy(showNotInstalled = show) }

    fun toggle(packageName: String) = _ui.update { state ->
        state.copy(rows = state.rows.map { row ->
            if (row.packageName == packageName && row.canDisable) {
                row.copy(selected = !row.selected)
            } else row
        })
    }

    fun selectAll() = _ui.update { state ->
        state.copy(rows = state.rows.map { if (it.canDisable) it.copy(selected = true) else it })
    }

    fun clearSelection() = _ui.update { state ->
        state.copy(rows = state.rows.map { if (it.selected) it.copy(selected = false) else it })
    }

    /** Empty group means the ungrouped entries. */
    fun selectGroup(group: String) = _ui.update { state ->
        state.copy(rows = state.rows.map { row ->
            val matches = if (group.isEmpty()) row.group == null else row.group == group
            if (matches && row.canDisable) row.copy(selected = true) else row
        })
    }

    /** Disable the selected, installed, non-protected packages one at a time. */
    fun disableSelected() {
        if (_ui.value.busy) return
        val targets = _ui.value.rows.filter { it.selected && it.canDisable }
        if (targets.isEmpty()) {
            _ui.update { it.copy(message = context.getString(R.string.debloat_disable_none)) }
            return
        }
        val generation = ++actionGeneration
        _ui.update {
            it.copy(busy = true, progressDone = 0, progressTotal = targets.size,
                error = null, message = null)
        }
        actionJob = viewModelScope.launch(Dispatchers.IO) {
            if (generation != actionGeneration) return@launch
            var ok = 0
            var failed = 0
            try {
                for (row in targets) {
                    currentCoroutineContext().ensureActive()
                    val succeeded = try {
                        val output = adb.disableApp(row.packageName)
                        (output.contains("new state: disabled", ignoreCase = true) ||
                            output.contains("disabled-user", ignoreCase = true)) &&
                            !output.contains("error", ignoreCase = true) &&
                            !output.contains("cannot", ignoreCase = true) &&
                            !output.contains("exception", ignoreCase = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                    if (succeeded) ok++ else failed++
                    val record = DebloatRecord(
                        packageName = row.packageName,
                        label = null,
                        listId = _ui.value.profile?.id,
                        action = "DISABLED",
                        atMs = System.currentTimeMillis(),
                        success = succeeded,
                        host = currentHost,
                    )
                    // A history write failure must not abort the package changes.
                    try { store.append(record) } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // A history write failure must not abort the package changes.
                    }
                    _ui.update { state ->
                        state.copy(
                            progressDone = state.progressDone + 1,
                            history = (state.history + record).takeLast(MAX_HISTORY),
                            rows = state.rows.map { existing ->
                                if (existing.packageName == row.packageName) {
                                    existing.copy(alreadyDisabled = succeeded, selected = false)
                                } else existing
                            },
                        )
                    }
                }
            } catch (e: CancellationException) {
                _ui.update { it.copy(message = context.getString(R.string.debloat_cancelled)) }
            } finally {
                _ui.update { state ->
                    state.copy(
                        busy = false, progressDone = 0, progressTotal = 0,
                        message = state.message
                            ?: context.getString(R.string.debloat_disable_result, ok, failed),
                    )
                }
            }
        }
    }

    /**
     * Turn a single package back on, for one that was already disabled when the list
     * loaded. It is recorded as an enable, so "Undo" never re-disables it.
     */
    fun enable(pkg: String) {
        if (_ui.value.busy) return
        val row = _ui.value.rows.firstOrNull { it.packageName == pkg } ?: return
        if (!row.canEnable) return
        val generation = ++actionGeneration
        _ui.update {
            it.copy(busy = true, progressDone = 0, progressTotal = 1, message = null, error = null)
        }
        actionJob = viewModelScope.launch(Dispatchers.IO) {
            if (generation != actionGeneration) return@launch
            try {
                currentCoroutineContext().ensureActive()
                val succeeded = enableOne(pkg)
                recordEnable(pkg, succeeded)
                _ui.update {
                    it.copy(
                        message = context.getString(
                            if (succeeded) R.string.debloat_225_enable_one_done
                            else R.string.debloat_225_enable_one_failed,
                            pkg,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                _ui.update { it.copy(message = context.getString(R.string.debloat_cancelled)) }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(error = context.getString(R.string.debloat_load_failed, messageOf(e)))
                }
            } finally {
                _ui.update { it.copy(busy = false, progressDone = 0, progressTotal = 0) }
            }
        }
    }

    /** Re-enable the last successful disable, if it is still disabled on the TV. */
    fun undoLast() {
        if (_ui.value.busy) return
        val last = recordsForHost(_ui.value.history, currentHost)
            .lastOrNull { it.action == "DISABLED" && it.success }
        if (last == null) {
            _ui.update { it.copy(message = context.getString(R.string.debloat_undo_none)) }
            return
        }
        val generation = ++actionGeneration
        _ui.update {
            it.copy(busy = true, progressDone = 0, progressTotal = 1, message = null, error = null)
        }
        actionJob = viewModelScope.launch(Dispatchers.IO) {
            if (generation != actionGeneration) return@launch
            var ok = 0
            var failed = 0
            try {
                currentCoroutineContext().ensureActive()
                if (last.packageName !in adb.disabledPackageNames()) {
                    _ui.update {
                        it.copy(message = context.getString(R.string.debloat_not_disabled))
                    }
                    return@launch
                }
                val succeeded = enableOne(last.packageName)
                if (succeeded) ok++ else failed++
                recordEnable(last.packageName, succeeded)
            } catch (e: CancellationException) {
                _ui.update { it.copy(message = context.getString(R.string.debloat_cancelled)) }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(error = context.getString(R.string.debloat_load_failed, messageOf(e)))
                }
            } finally {
                _ui.update { state ->
                    state.copy(
                        busy = false, progressDone = 0, progressTotal = 0,
                        message = state.message
                            ?: context.getString(R.string.debloat_enable_result, ok, failed),
                    )
                }
            }
        }
    }

    /** Re-enable every package whose latest recorded change was a successful disable. */
    fun restoreAll() {
        if (_ui.value.busy) return
        val packages = packagesToRestore(recordsForHost(_ui.value.history, currentHost))
            .filterNot { DebloatSafety.isProtected(it) }
            .distinct()
        if (packages.isEmpty()) {
            _ui.update { it.copy(message = context.getString(R.string.debloat_restore_none)) }
            return
        }
        val generation = ++actionGeneration
        _ui.update {
            it.copy(busy = true, progressDone = 0, progressTotal = packages.size,
                message = null, error = null)
        }
        actionJob = viewModelScope.launch(Dispatchers.IO) {
            if (generation != actionGeneration) return@launch
            var ok = 0
            var failed = 0
            try {
                for (pkg in packages) {
                    currentCoroutineContext().ensureActive()
                    val succeeded = enableOne(pkg)
                    if (succeeded) ok++ else failed++
                    recordEnable(pkg, succeeded)
                }
            } catch (e: CancellationException) {
                _ui.update { it.copy(message = context.getString(R.string.debloat_cancelled)) }
            } finally {
                _ui.update { state ->
                    state.copy(
                        busy = false, progressDone = 0, progressTotal = 0,
                        message = state.message
                            ?: context.getString(R.string.debloat_enable_result, ok, failed),
                    )
                }
            }
        }
    }

    fun cancel() {
        // Bump the generation first: a coroutine that has not started yet must not run.
        actionGeneration++
        actionJob?.cancel()
        actionJob = null
        _ui.update {
            it.copy(
                busy = false, progressDone = 0, progressTotal = 0,
                message = context.getString(R.string.debloat_cancelled),
            )
        }
    }

    /** Re-read installed/disabled packages without throwing away the chosen list. */
    fun refreshPackages() {
        if (_ui.value.busy) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val installed = adb.installedPackageNames()
                val disabled = adb.disabledPackageNames()
                _ui.update { state ->
                    state.copy(rows = state.rows.map { row ->
                        row.copy(installed = row.packageName in installed,
                            alreadyDisabled = row.packageName in disabled)
                    })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update {
                    it.copy(error = context.getString(R.string.debloat_load_failed, messageOf(e)))
                }
            }
        }
    }

    private suspend fun buildRows(profile: DebloatProfile): List<DebloatRow> {
        val text = DebloatSource.loadListText(context, sourceConfig, profile.file).getOrThrow()
        val installed = adb.installedPackageNames()
        val disabled = adb.disabledPackageNames()
        val home = adb.currentHomePackage()
        return parseDebloatList(text).map { entry: DebloatEntry ->
            val liveHome = isHomePackage(entry.packageName, home)
            DebloatRow(
                packageName = entry.packageName,
                group = entry.group,
                note = entry.note,
                risk = if (liveHome) DebloatRisk.HOME else entry.risk,
                installed = entry.packageName in installed,
                alreadyDisabled = entry.packageName in disabled,
                protectedByHome = liveHome,
            )
        }
    }

    private suspend fun enableOne(pkg: String): Boolean = try {
        val output = adb.enableApp(pkg)
        output.contains("new state: enabled", ignoreCase = true) &&
            !output.contains("cannot", ignoreCase = true) &&
            !output.contains("error", ignoreCase = true) &&
            !output.contains("exception", ignoreCase = true)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private suspend fun recordEnable(pkg: String, succeeded: Boolean) {
        val record = DebloatRecord(
            packageName = pkg,
            label = null,
            listId = _ui.value.profile?.id,
            action = "ENABLED",
            atMs = System.currentTimeMillis(),
            success = succeeded,
            host = currentHost,
        )
        try {
            store.append(record)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The UI history still updates even if the file write fails.
        }
        _ui.update { state ->
            state.copy(
                progressDone = state.progressDone + 1,
                history = (state.history + record).takeLast(MAX_HISTORY),
                rows = state.rows.map { row ->
                    if (row.packageName == pkg && succeeded) row.copy(alreadyDisabled = false) else row
                },
            )
        }
    }

    /** Attribution link: the index wins, then the folder URL, then the bundled project. */
    private fun sourceUrlOf(index: DebloatIndex, config: DebloatSourceConfig): String? =
        index.sourceUrl.takeIf { it.startsWith("https://", ignoreCase = true) }
            ?: config.baseUrl ?: DebloatSource.BUNDLED_SOURCE_URL

    private fun messageOf(error: Exception): String =
        error.localizedMessage?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName

    private companion object {
        const val MAX_HISTORY = 500
    }
}
