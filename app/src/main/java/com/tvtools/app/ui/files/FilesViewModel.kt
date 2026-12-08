package com.tvtools.app.ui.files

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.TvToolsApp
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.ui.common.isTransferFileName
import com.tvtools.app.ui.common.receiveFileAtomically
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Order applied inside the current folder. Folders always stay above files. */
enum class FileSort { NAME, SIZE, DATE }

data class FileItem(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val mtime: Long,
    val thumbPath: String? = null,
)

sealed interface FilePreview {
    data class Image(val file: File) : FilePreview
    data class Text(val content: String) : FilePreview
    data class Message(val text: String) : FilePreview
}

data class FilesUiState(
    val path: String = "/sdcard",
    val entries: List<FileItem> = emptyList(),
    val loading: Boolean = true,
    val busy: Boolean = false,
    val uploadProgress: Float = -1f,
    val selection: Set<String> = emptySet(),
    val downloadLabel: String? = null,
    val downloadProgress: Float = -1f,
    val queueRemaining: Int = 0,
    val grid: Boolean = false,
    /** Filters the folder that is already listed; it never changes the directory. */
    val search: String = "",
    val sort: FileSort = FileSort.NAME,
) {
    /** Rows to show: the current folder, narrowed by the search term and ordered by [sort]. */
    val visible: List<FileItem>
        get() {
            val matched = if (search.isBlank()) {
                entries
            } else {
                val q = search.trim().lowercase()
                entries.filter { it.name.lowercase().contains(q) }
            }
            return when (sort) {
                FileSort.NAME -> matched.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
                FileSort.SIZE -> matched.sortedWith(compareBy({ !it.isDir }, { -it.size }))
                FileSort.DATE -> matched.sortedWith(compareBy({ !it.isDir }, { -it.mtime }))
            }
        }
}

class FilesViewModel : ViewModel() {

    private val context: Context get() = TvToolsApp.instance
    private val adb = AppServices.adb

    private val _ui = MutableStateFlow(FilesUiState())
    val ui: StateFlow<FilesUiState> = _ui.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _preview = MutableStateFlow<FilePreview?>(null)
    val preview: StateFlow<FilePreview?> = _preview.asStateFlow()

    private val thumbDir = File(context.cacheDir, "thumbs").apply { mkdirs() }
    private data class QueuedDownload(val item: FileItem, val session: AdbClient.DeviceSelection)
    private val downloadQueue = ArrayDeque<QueuedDownload>()
    private var downloading = false
    private var listedOn: AdbClient.DeviceSelection? = null
    private var listRequest = 0

    init {
        viewModelScope.launch {
            AppServices.prefs.loadFileSort()?.let { saved ->
                runCatching { FileSort.valueOf(saved) }.getOrNull()?.let { sort ->
                    _ui.value = _ui.value.copy(sort = sort)
                }
            }
            AppServices.prefs.loadFileGrid()?.let { saved ->
                _ui.value = _ui.value.copy(grid = saved)
            }
            refresh()
        }
    }

    val isAtRoot: Boolean get() = _ui.value.path.trimEnd('/') == "/sdcard"

    fun refresh() = list(_ui.value.path)

    fun navigateTo(path: String) {
        if (_ui.value.search.isNotEmpty()) _ui.value = _ui.value.copy(search = "")
        list(path)
        clearSelection()
    }

    fun up() {
        val current = _ui.value.path.trimEnd('/')
        if (current == "/sdcard") return
        val parent = current.substringBeforeLast('/', "/sdcard").ifBlank { "/sdcard" }
        if (_ui.value.search.isNotEmpty()) _ui.value = _ui.value.copy(search = "")
        list(parent)
        clearSelection()
    }

    private fun list(path: String) {
        val request = ++listRequest
        val session = adb.deviceSelection
        viewModelScope.launch {
            if (_ui.value.path != path || listedOn !== session) {
                listedOn = null
                _ui.update { it.copy(entries = emptyList(), selection = emptySet()) }
            }
            _ui.value = _ui.value.copy(path = path, loading = true)
            try {
                if (session == null) throw IOException(context.getString(R.string.network_no_session))
                val entries = adb.withDeviceSession(session) { adb.listFiles(path) }.map { e ->
                    FileItem(
                        name = e.name,
                        path = path.trimEnd('/') + "/" + e.name,
                        isDir = e.isDirectory,
                        size = e.size,
                        mtime = e.mtime,
                    )
                }.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
                if (request != listRequest) return@launch
                if (adb.deviceSelection !== session) throw AdbClient.SelectedSessionLost()
                listedOn = session
                _ui.value = _ui.value.copy(entries = entries, loading = false)
                loadThumbnails(entries)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (request == listRequest) {
                    _ui.value = _ui.value.copy(loading = false)
                    _messages.emit(context.getString(R.string.open_path_failed, path, context.transferErrorDetail(e)))
                }
            }
        }
    }

    private fun loadThumbnails(entries: List<FileItem>) {
        viewModelScope.launch {
            entries.filter { !it.isDir && isImage(it.name) && it.size in 1..10_000_000 }
                .forEach { item ->
                    if (item.thumbPath != null) return@forEach
                    val key = item.path.hashCode().toString(16)
                    val out = File(thumbDir, "$key.img")
                    if (out.exists()) {
                        updateThumb(item.path, out.absolutePath)
                        return@forEach
                    }
                    try {
                        withContext(Dispatchers.IO) { adb.pullFile(item.path, out) }
                        updateThumb(item.path, out.absolutePath)
                    } catch (_: Exception) {
                    }
                }
        }
    }

    private fun updateThumb(path: String, thumb: String) {
        _ui.value = _ui.value.copy(
            entries = _ui.value.entries.map { if (it.path == path) it.copy(thumbPath = thumb) else it }
        )
    }

    private fun isImage(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
    }

    // ---------------- selection ----------------

    fun toggleSelection(path: String) {
        val sel = _ui.value.selection
        _ui.value = _ui.value.copy(selection = if (path in sel) sel - path else sel + path)
    }

    fun clearSelection() {
        _ui.value = _ui.value.copy(selection = emptySet())
    }

    fun toggleGrid() {
        val next = !_ui.value.grid
        _ui.value = _ui.value.copy(grid = next)
        viewModelScope.launch { AppServices.prefs.saveFileGrid(next) }
    }

    fun setSearch(q: String) {
        _ui.value = _ui.value.copy(search = q)
    }

    fun clearSearch() {
        if (_ui.value.search.isNotEmpty()) _ui.value = _ui.value.copy(search = "")
    }

    fun setSort(sort: FileSort) {
        _ui.value = _ui.value.copy(sort = sort)
        viewModelScope.launch { AppServices.prefs.saveFileSort(sort.name) }
    }

    fun selectAll() {
        _ui.value = _ui.value.copy(selection = _ui.value.visible.map { it.path }.toSet())
    }

    private fun selectedItems(): List<FileItem> =
        _ui.value.entries.filter { it.path in _ui.value.selection }

    // ---------------- clipboard: copy / move ----------------

    fun copySelected(destination: String) = transfer(destination, move = false)
    fun moveSelected(destination: String) = transfer(destination, move = true)

    private fun transfer(destination: String, move: Boolean) {
        val items = selectedItems()
        if (items.isEmpty()) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            try {
                var ok = 0
                items.forEach { item ->
                    val dest = destination.trimEnd('/') + "/" + item.name
                    val cmd = if (move) "mv" else "cp -r"
                    adb.exec("$cmd '${item.path.replace("'", "'\\''")}' '${dest.replace("'", "'\\''")}'", timeoutMs = 120_000)
                    ok++
                }
                _messages.emit(context.getString(if (move) R.string.items_moved else R.string.items_copied, ok))
                clearSelection()
                refresh()
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.transfer_failed, e.message.orEmpty()))
            } finally {
                _ui.value = _ui.value.copy(busy = false)
            }
        }
    }

    // ---------------- download queue ----------------

    fun downloadSelected() {
        val items = selectedItems().filter { !it.isDir }
        if (items.isEmpty()) return
        val session = transferSession() ?: return
        items.forEach { enqueueDownload(it, session) }
        clearSelection()
    }

    fun enqueueDownload(item: FileItem) {
        if (item.isDir) {
            _messages.tryEmit(context.getString(R.string.folders_cant_be_downloaded_directly_copy_them))
            return
        }
        val session = transferSession() ?: return
        enqueueDownload(item, session)
    }

    private fun enqueueDownload(item: FileItem, session: AdbClient.DeviceSelection) {
        downloadQueue.addLast(QueuedDownload(item, session))
        _ui.value = _ui.value.copy(queueRemaining = downloadQueue.size)
        if (!downloading) processQueue()
    }

    private fun processQueue() {
        if (downloading) return
        downloading = true
        viewModelScope.launch {
            try {
                val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "Downloads").apply { mkdirs() }
                while (downloadQueue.isNotEmpty()) {
                    val (item, session) = downloadQueue.removeFirst()
                    _ui.value = _ui.value.copy(
                        queueRemaining = downloadQueue.size,
                        downloadLabel = item.name,
                        downloadProgress = 0f,
                    )
                    try {
                        if (!isTransferFileName(item.name)) throw IOException(context.getString(R.string.couldnt_read_the_selected_file))
                        val total = item.size.coerceAtLeast(1)
                        receiveFileAtomically(File(dir, item.name)) { temporary ->
                            adb.withDeviceSession(session) {
                                adb.pullFile(item.path, temporary, item.size) { done ->
                                    _ui.update { it.copy(downloadProgress = (done.toFloat() / total).coerceIn(0f, 1f)) }
                                }
                            }
                        }
                        _messages.emit(context.getString(R.string.saved_in_downloads, item.name))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _messages.emit(context.getString(R.string.download_failed, context.transferErrorDetail(e)))
                    }
                }
            } finally {
                _ui.value = _ui.value.copy(downloadLabel = null, downloadProgress = -1f, queueRemaining = 0)
                downloading = false
            }
        }
    }

    private fun transferSession(): AdbClient.DeviceSelection? {
        val session = adb.deviceSelection
        if (session != null && session === listedOn) return session
        _messages.tryEmit(context.getString(if (session == null) R.string.network_no_session else R.string.network_changed))
        if (session != null) refresh()
        return null
    }

    // ---------------- single-item actions ----------------

    fun delete(item: FileItem) {
        viewModelScope.launch {
            try {
                adb.deleteFile(item.path)
                _messages.emit(context.getString(R.string.deleted_named_item, item.name))
                refresh()
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.delete_failed, e.message.orEmpty()))
            }
        }
    }

    fun deleteSelected() {
        val items = selectedItems()
        if (items.isEmpty()) return
        viewModelScope.launch {
            try {
                items.forEach { adb.deleteFile(it.path) }
                _messages.emit(context.getString(R.string.items_deleted, items.size))
                clearSelection()
                refresh()
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.delete_failed, e.message.orEmpty()))
            }
        }
    }

    fun rename(item: FileItem, newName: String) {
        if (newName.isBlank() || newName.contains('/')) return
        viewModelScope.launch {
            try {
                val newPath = _ui.value.path.trimEnd('/') + "/" + newName
                adb.rename(item.path, newPath)
                refresh()
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.rename_failed, e.message.orEmpty()))
            }
        }
    }

    fun mkdir(name: String) {
        if (name.isBlank() || name.contains('/')) return
        viewModelScope.launch {
            try {
                adb.mkdir(_ui.value.path.trimEnd('/') + "/" + name)
                refresh()
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.mkdir_failed, e.message.orEmpty()))
            }
        }
    }

    // ---------------- upload ----------------

    fun upload(uri: Uri) {
        if (_ui.value.busy) return
        val session = transferSession() ?: return
        val directory = _ui.value.path
        _ui.value = _ui.value.copy(busy = true, uploadProgress = 0f)
        viewModelScope.launch {
            try {
                val name = queryDisplayName(uri) ?: "upload_${System.currentTimeMillis()}"
                if (!isTransferFileName(name)) throw IOException(context.getString(R.string.couldnt_read_the_selected_file))
                val remote = directory.trimEnd('/') + "/" + name
                withStagedUpload(context, uri) { file ->
                    val total = file.length().coerceAtLeast(1)
                    adb.withDeviceSession(session) {
                        adb.pushFile(file, remote) { done ->
                            _ui.update { it.copy(uploadProgress = (done.toFloat() / total).coerceIn(0f, 1f)) }
                        }
                    }
                }
                _messages.emit(context.getString(R.string.uploaded_named_item, name))
                if (adb.deviceSelection === session && _ui.value.path == directory) refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.upload_failed_detail, context.transferErrorDetail(e)))
            } finally {
                _ui.value = _ui.value.copy(busy = false, uploadProgress = -1f)
            }
        }
    }

    // ---------------- preview ----------------

    fun preview(item: FileItem) {
        if (item.isDir) return
        viewModelScope.launch {
            val ext = item.name.substringAfterLast('.', "").lowercase()
            when {
                isImage(item.name) && item.size <= 25_000_000 -> {
                    try {
                        val out = File(context.cacheDir, "preview_${item.name.hashCode()}.img")
                        adb.pullFile(item.path, out, item.size)
                        _preview.value = FilePreview.Image(out)
                    } catch (e: Exception) {
                        _preview.value = FilePreview.Message(context.getString(R.string.preview_image_failed, e.message.orEmpty()))
                    }
                }
                ext in setOf("txt", "log", "json", "xml", "md", "ini", "conf", "sh", "properties") -> {
                    try {
                        val text = adb.exec("head -c 24000 '${item.path.replace("'", "'\\''")}'", timeoutMs = 30_000)
                        _preview.value = FilePreview.Text(text)
                    } catch (e: Exception) {
                        _preview.value = FilePreview.Message(context.getString(R.string.preview_file_failed, e.message.orEmpty()))
                    }
                }
                else -> {
                    _preview.value = FilePreview.Message(
                        "${item.name}\n${formatBytesLocal(item.size)}\n\nNo inline preview for this type — use Download."
                    )
                }
            }
        }
    }

    fun dismissPreview() {
        _preview.value = null
    }

    private fun formatBytesLocal(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = bytes.toDouble()
        var i = -1
        do { v /= 1024.0; i++ } while (v >= 1024 && i < units.size - 1)
        return String.format(java.util.Locale.US, "%.1f %s", v, units[i])
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }.getOrNull()
}
