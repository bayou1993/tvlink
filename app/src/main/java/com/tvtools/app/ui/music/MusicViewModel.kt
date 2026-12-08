package com.tvtools.app.ui.music

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.TvToolsApp
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.adb.adbShellQuote
import com.tvtools.app.data.MusicItem
import com.tvtools.app.data.PlaybackState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID

enum class MusicSort(@StringRes val labelRes: Int) {
    NAME(R.string.name),
    SIZE(R.string.sort_size),
}

internal data class MusicUploadProgress(val name: String, val item: Int, val total: Int, val fraction: Float?)

private data class MusicUploadRequest(val uri: Uri, val token: String = UUID.randomUUID().toString())

internal data class MusicUploadSummary(
    val uploaded: Int,
    val total: Int,
    val readFailures: Int = 0,
    val transferFailures: Int = 0,
    val connectionLost: Boolean = false,
)

internal data class MusicUiState(
    val items: List<MusicItem> = emptyList(),
    val loading: Boolean = true,
    val scanningMore: Boolean = false,
    val connected: Boolean = false,
    val reconnecting: Boolean = false,
    val scanFailed: Boolean = false,
    val busy: Boolean = false,
    val busyLabel: String? = null,
    val uploadProgress: MusicUploadProgress? = null,
    val uploadSummary: MusicUploadSummary? = null,
    val query: String = "",
    val sort: MusicSort = MusicSort.NAME,
    val playback: PlaybackState = PlaybackState(),
    val selectedPath: String? = null,
) {
    val visibleItems: List<MusicItem>
        get() {
            val filtered = if (query.isBlank()) {
                items
            } else {
                items.filter {
                    it.title.contains(query, ignoreCase = true) ||
                        it.name.contains(query, ignoreCase = true) ||
                        it.artist.contains(query, ignoreCase = true) ||
                        it.album.contains(query, ignoreCase = true) ||
                        it.folder.contains(query, ignoreCase = true)
                }
            }
            return when (sort) {
                MusicSort.NAME -> filtered.sortedBy { it.title.lowercase() }
                MusicSort.SIZE -> filtered.sortedByDescending { it.size }
            }
        }

    val totalBytes: Long get() = items.sumOf { it.size }
}

/** Lists and manages audio files on the TV and keeps the shared queue in sync. */
class MusicViewModel(savedState: SavedStateHandle) : ViewModel() {

    private val context: Context get() = TvToolsApp.instance
    private val adb = AppServices.adb
    private val playback = AppServices.playback
    private val preferencesHost = savedState.get<String>(MUSIC_TV_KEY)
        ?: (adb.connectedDevice ?: adb.previousDevice)?.preferencesHost?.also { savedState[MUSIC_TV_KEY] = it }

    private val _ui = MutableStateFlow(MusicUiState())
    internal val ui = _ui.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private var scanJob: Job? = null
    private var retryTracks = emptyList<MusicUploadRequest>()

    init {
        observePlayback()
        viewModelScope.launch {
            adb.connections.collect {
                val connected = isBoundTvConnected()
                _ui.update { it.copy(connected = connected) }
                if (!connected) {
                    scanJob?.cancel()
                    _ui.update { it.copy(loading = false, scanningMore = false) }
                } else if (!_ui.value.busy) {
                    scan()
                }
            }
        }
    }

    private fun observePlayback() {
        viewModelScope.launch {
            playback.state.collect { state ->
                _ui.update { it.copy(playback = if (state.preferencesHost == preferencesHost) state else PlaybackState()) }
            }
        }
    }

    fun refreshPlayback() {
        if (isBoundTvConnected()) playback.refreshOnce()
    }

    private fun isBoundTvConnected(): Boolean =
        preferencesHost != null && adb.connectedDevice?.preferencesHost == preferencesHost

    private suspend fun awaitBoundTv(allowManualRecovery: Boolean): String {
        val target = preferencesHost ?: throw AdbClient.SelectedSessionLost()
        val active = adb.connectedDevice
        if (active?.preferencesHost == target) return target
        if (active != null) throw AdbClient.SelectedSessionLost()
        _ui.update { it.copy(reconnecting = true) }
        try {
            // A picker can background the process. Give foreground recovery a chance to install its session.
            withTimeoutOrNull(2_000) { adb.connections.first { it != null && adb.connectedDevice != null } }
            if (allowManualRecovery && adb.connectedDevice == null) {
                AppServices.recovery.reconnectManually(target)
                withTimeoutOrNull(6_000) { adb.connections.first { it != null && adb.connectedDevice != null } }
            }
            if (!isBoundTvConnected()) throw AdbClient.SelectedSessionLost()
            return target
        } finally {
            _ui.update { it.copy(reconnecting = false) }
        }
    }

    fun reconnect() {
        if (_ui.value.reconnecting || _ui.value.busy) return
        viewModelScope.launch {
            try {
                awaitBoundTv(allowManualRecovery = true)
            } catch (_: AdbClient.SelectedSessionLost) {
                _messages.emit(context.getString(R.string.music_connection_lost))
            }
        }
    }

    // ---------------- scanning ----------------

    fun scan() {
        val host = preferencesHost ?: return
        if (!isBoundTvConnected() || _ui.value.busy) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _ui.update { it.copy(loading = it.items.isEmpty(), scanningMore = true, scanFailed = false) }
            try {
                adb.withDeviceSession(host) {
                    val indexed = fetchIndexedTracks()
                    if (indexed.isNotEmpty()) _ui.update { it.copy(items = indexed, loading = false) }
                    val known = indexed.mapTo(mutableSetOf()) { canonicalMusicPath(it.path) }
                    // A populated MediaStore can still omit newly uploaded tracks or files on OEM TVs.
                    val music = fetchTracks("/sdcard/Music", known)
                    _ui.update { it.copy(items = indexed + music, loading = false) }
                    val downloads = fetchTracks("/sdcard/Download", known)
                    _ui.update { it.copy(items = indexed + music + downloads, scanningMore = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, scanningMore = false, scanFailed = true) }
                Log.w("TvToolsMusic", "Scan failed (${e.javaClass.simpleName})")
            }
        }
    }

    private suspend fun fetchIndexedTracks(): List<MusicItem> {
        val out = try {
            adb.exec(
                "content query --uri content://media/external/audio/media " +
                    "--projection _data:_size:title:artist:album:duration 2>/dev/null",
                timeoutMs = 15_000,
                detachOnTimeout = false,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            adb.requireDeviceSession()
            return emptyList()
        }
        return out.lineSequence().mapNotNull { line ->
            fun field(key: String): String = Regex("\\b$key=(.*?)(?=, \\w+=|$)")
                .find(line)?.groupValues?.get(1)?.trim().orEmpty()
            val path = field("_data")
            if (!path.startsWith("/")) return@mapNotNull null
            if (!path.contains("/Music/", true) && !path.contains("/Download/", true)) {
                return@mapNotNull null
            }
            val name = path.substringAfterLast('/')
            if (name.substringAfterLast('.', "").lowercase() !in musicExtensions) return@mapNotNull null
            val size = field("_size").toLongOrNull() ?: 0L
            val duration = field("duration").toLongOrNull() ?: 0L
            MusicItem(
                name = name,
                path = canonicalMusicPath(path),
                size = size,
                title = field("title").ifBlank { name.substringBeforeLast('.', name) },
                artist = field("artist"),
                album = field("album"),
                durationMs = duration,
            )
        }.distinctBy { canonicalMusicPath(it.path) }.toList()
    }

    private suspend fun fetchTracks(dir: String, known: MutableSet<String>): List<MusicItem> {
        val extensions = musicExtensions.joinToString(" -o ") { "-iname '*.$it'" }
        val out = adb.exec(
            "find ${adbShellQuote(dir)} -maxdepth 4 -type f \\( $extensions \\) 2>/dev/null | head -300",
            timeoutMs = 20_000,
            detachOnTimeout = false,
        )
        val paths = out.lineSequence().filter { it.startsWith("$dir/") && known.add(canonicalMusicPath(it)) }.toList()
        if (paths.isEmpty()) return emptyList()
        val sizes = fetchSizes(paths)
        return paths.map { p -> MusicItem(p.substringAfterLast('/'), canonicalMusicPath(p), sizes[p] ?: 0L) }
    }

    private suspend fun fetchSizes(paths: List<String>): Map<String, Long> {
        val result = HashMap<String, Long>()
        for (chunk in paths.chunked(8)) {
            val quoted = chunk.joinToString(" ", transform = ::adbShellQuote)
            val out = adb.exec("stat -c '%s %n' $quoted 2>/dev/null", timeoutMs = 15_000, detachOnTimeout = false)
            for (line in out.lineSequence()) {
                val size = line.substringBefore(' ').toLongOrNull() ?: continue
                result[line.substringAfter(' ')] = size
            }
        }
        return result
    }

    fun setQuery(query: String) {
        _ui.update { it.copy(query = query) }
    }

    fun setSort(sort: MusicSort) {
        _ui.update { it.copy(sort = sort) }
    }

    // ---------------- playback / queue ----------------

    fun playOnTv(item: MusicItem) {
        val host = preferencesHost ?: return
        _ui.update { it.copy(selectedPath = item.path) }
        playback.play(item, _ui.value.visibleItems, host)
    }

    fun shuffle() {
        val host = preferencesHost ?: return
        val tracks = _ui.value.visibleItems.shuffled()
        val first = tracks.firstOrNull() ?: return
        _ui.update { it.copy(selectedPath = first.path) }
        playback.play(first, tracks, host, replaceQueue = true)
    }

    fun playPause() { preferencesHost?.let(playback::toggle) }

    fun next() { preferencesHost?.let(playback::next) }

    fun previous() { preferencesHost?.let(playback::previous) }

    fun addToQueue(item: MusicItem) {
        val host = preferencesHost ?: return
        _ui.update { it.copy(selectedPath = item.path) }
        playback.enqueue(item, host)
        viewModelScope.launch { _messages.emit(context.getString(R.string.queued_named_track, item.title)) }
    }

    fun playNext(item: MusicItem) {
        val host = preferencesHost ?: return
        _ui.update { it.copy(selectedPath = item.path) }
        playback.playNext(item, host)
        viewModelScope.launch { _messages.emit(context.getString(R.string.play_named_track_next, item.title)) }
    }

    fun playQueueItem(path: String) {
        val host = preferencesHost ?: return
        _ui.update { it.copy(selectedPath = path) }
        playback.playAtPath(path, host)
    }

    fun removeFromQueue(path: String) { preferencesHost?.let { playback.removeFromQueue(path, it) } }

    fun clearQueue() { preferencesHost?.let(playback::clearQueue) }

    fun stopPlayback() { preferencesHost?.let(playback::stop) }

    // ---------------- downloads / uploads ----------------

    fun download(item: MusicItem) {
        val host = preferencesHost ?: return
        if (_ui.value.busy || !isBoundTvConnected()) return
        _ui.update { it.copy(
            busy = true,
            busyLabel = context.getString(R.string.sftp_downloading, item.title),
        ) }
        viewModelScope.launch {
            try {
                adb.withDeviceSession(host) {
                    val dir = File(context.getExternalFilesDir(null), "Music").apply { mkdirs() }
                    adb.pullFile(item.path, File(dir, item.name), item.size)
                }
                _messages.emit(context.getString(R.string.saved_in_app_music, item.name))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.download_failed, e.message.orEmpty()))
            } finally {
                _ui.update { it.copy(busy = false, busyLabel = null) }
            }
        }
    }

    fun delete(item: MusicItem) {
        val host = preferencesHost ?: return
        if (_ui.value.busy || !isBoundTvConnected()) return
        _ui.update { it.copy(
            busy = true,
            busyLabel = context.getString(R.string.deleting_named_item, item.title),
        ) }
        viewModelScope.launch {
            try {
                adb.withDeviceSession(host) {
                    val result = adb.exec("rm -f ${adbShellQuote(item.path)} && printf TVTOOLS_REMOVED", detachOnTimeout = false)
                    if (result != "TVTOOLS_REMOVED") throw IOException(context.getString(R.string.music_delete_error))
                }
                playback.removeFromQueue(item.path, host)
                _ui.update { it.copy(items = it.items.filterNot { song -> song.path == item.path }) }
                _messages.emit(context.getString(R.string.deleted_named_item, item.name))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.delete_failed, e.message.orEmpty()))
            } finally {
                _ui.update { it.copy(busy = false, busyLabel = null) }
            }
        }
    }

    fun upload(uris: List<Uri>) = startUpload(uris.distinct().map { MusicUploadRequest(it) })

    private fun startUpload(tracks: List<MusicUploadRequest>) {
        if (tracks.isEmpty() || _ui.value.busy || _ui.value.reconnecting) return
        scanJob?.cancel()
        _ui.update { it.copy(busy = true, scanningMore = false, loading = false, uploadSummary = null) }
        retryTracks = tracks
        viewModelScope.launch {
            try {
                val host = awaitBoundTv(allowManualRecovery = true)
                val outcome = adb.withDeviceSession(host) {
                    uploadMusicBatch(
                        tracks = tracks,
                        isSessionActive = adb::requireDeviceSession,
                        stage = { request, index -> stageMusic(request, index + 1, tracks.size) },
                        transfer = { source, index -> sendMusic(source, index + 1, tracks.size) },
                        discardCache = { it.file.delete() },
                        onError = { failure, error ->
                            Log.w("TvToolsMusic", "Upload $failure (${error.javaClass.simpleName})")
                        },
                    )
                }
                retryTracks = outcome.retry
                _ui.update { it.copy(uploadSummary = MusicUploadSummary(
                    uploaded = tracks.size - outcome.retry.size,
                    total = tracks.size,
                    readFailures = outcome.readFailures,
                    transferFailures = outcome.transferFailures,
                    connectionLost = outcome.connectionLost,
                )) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: AdbClient.SelectedSessionLost) {
                Log.w("TvToolsMusic", "Upload CONNECTION (no selected session after recovery)")
                _ui.update { it.copy(uploadSummary = MusicUploadSummary(0, tracks.size, connectionLost = true)) }
            } catch (e: Exception) {
                Log.w("TvToolsMusic", "Upload TRANSFER (${e.javaClass.simpleName})")
                _ui.update { it.copy(uploadSummary = MusicUploadSummary(0, tracks.size, transferFailures = tracks.size)) }
            } finally {
                _ui.update { it.copy(busy = false, uploadProgress = null) }
            }
        }
    }

    fun retryUpload() = startUpload(retryTracks)

    fun dismissUploadSummary() {
        retryTracks = emptyList()
        _ui.update { it.copy(uploadSummary = null) }
    }

    private suspend fun stageMusic(request: MusicUploadRequest, index: Int, total: Int): MusicUploadSource = withContext(Dispatchers.IO) {
        val name = queryDisplayName(request.uri, request.token)
        _ui.update { it.copy(uploadProgress = MusicUploadProgress(name, index, total, null)) }
        val file = File.createTempFile("tvtools-music-", ".cache", context.cacheDir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            runInterruptible {
                val input = context.contentResolver.openInputStream(request.uri)
                    ?: throw IOException("Audio source could not be opened")
                DigestInputStream(input, digest).use { stream -> file.outputStream().use { stream.copyTo(it) } }
            }
            if (file.length() == 0L) throw IOException("Audio source is empty")
            MusicUploadSource(name, file, request.token, digest.digest().joinToString("") { "%02x".format(it) })
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    private suspend fun sendMusic(source: MusicUploadSource, index: Int, total: Int) {
        val size = source.file.length()
        val progress = MusicUploadProgress(source.name, index, total, 0f)
        _ui.update { it.copy(uploadProgress = progress) }
        var percent = 0
        val path = adb.uploadMusic(source.file, source.name, source.token, source.sha256) { bytes ->
            val nextPercent = (bytes * 100 / size).toInt()
            if (nextPercent != percent) {
                percent = nextPercent
                _ui.update { it.copy(uploadProgress = progress.copy(fraction = percent / 100f)) }
            }
        }
        val item = MusicItem(path.substringAfterLast('/'), canonicalMusicPath(path), size)
        _ui.update { it.copy(items = (it.items + item).distinctBy { song -> song.path }) }
        try {
            adb.indexMusic(item.path)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TvToolsMusic", "Index request unavailable (${e.javaClass.simpleName})")
        }
    }

    private fun queryDisplayName(uri: Uri, token: String): String {
        val resolver = context.contentResolver
        val display = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
        val name = display.orEmpty().map { if (it.isISOControl() || it == '/' || it == '\\') '_' else it }
            .joinToString("").trim().trimStart('.')
        val typedExtension = android.webkit.MimeTypeMap.getSingleton()
            .getExtensionFromMimeType(runCatching { resolver.getType(uri) }.getOrNull())
        val extension = name.substringAfterLast('.', "").lowercase().takeIf { it in musicExtensions }
            ?: typedExtension?.takeIf { it in musicExtensions }
            ?: throw IOException("Audio file type is not recognized")
        val base = name.substringBeforeLast('.', name).take(54).trim().ifBlank { "music-${token.take(8)}" }
        return "$base.$extension"
    }

    private companion object {
        const val MUSIC_TV_KEY = "music_target_host"
    }
}
