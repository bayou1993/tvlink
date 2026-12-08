package com.tvtools.app.ui.diagnostics

import android.app.Application
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tvtools.app.R
import com.tvtools.app.data.Diagnostics
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

internal data class DiagnosticAttachment(val uri: Uri, val name: String)

internal enum class DiagnosticExportPhase { Idle, ReadingAttachments, Preparing, Ready, Choosing, Saving }

internal data class DiagnosticReportState(
    val report: String? = null,
    val reportReadFailed: Boolean = false,
    val attachments: List<DiagnosticAttachment> = emptyList(),
    /** Off by default: system logs are the user's explicit choice. */
    val includeSystemLog: Boolean = false,
    val phase: DiagnosticExportPhase = DiagnosticExportPhase.Idle,
    @StringRes val message: Int? = null,
)

internal class DiagnosticReportModel(private val app: Application) : AndroidViewModel(app) {
    private val stateFlow = MutableStateFlow(DiagnosticReportState())
    val state = stateFlow.asStateFlow()
    private var pendingArchive: File? = null
    private val archiveDirectory: File get() = File(app.noBackupFilesDir, "diagnostic-exports")

    init {
        loadReport()
    }

    fun setIncludeSystemLog(value: Boolean) {
        if (stateFlow.value.phase != DiagnosticExportPhase.Idle) return
        if (stateFlow.value.includeSystemLog == value) return
        stateFlow.update { it.copy(includeSystemLog = value) }
        loadReport()
    }

    fun loadReport() {
        stateFlow.update { it.copy(reportReadFailed = false, message = null) }
        val includeLog = stateFlow.value.includeSystemLog
        viewModelScope.launch {
            val report = localOperation {
                withContext(Dispatchers.IO) {
                    discardOldTemporaryArchives()
                    Diagnostics.publicReport(app, includeLog)
                }
            }.getOrNull()
            stateFlow.update { it.copy(report = report, reportReadFailed = report == null) }
        }
    }

    fun addAttachments(uris: List<Uri>) {
        val state = stateFlow.value
        if (state.phase != DiagnosticExportPhase.Idle || uris.isEmpty()) return
        val existing = state.attachments.mapTo(hashSetOf()) { it.uri }
        val uniqueUris = uris.distinct()
        val usable = uniqueUris.filter(::isExternalContentUri)
        val newUris = usable.filterNot { it in existing }
        val remaining = MAX_DIAGNOSTIC_ATTACHMENTS - state.attachments.size
        val pending = newUris.take(remaining)
        val notice = when {
            newUris.size > remaining -> R.string.diagnostic_attachment_limit_reached
            usable.size != uniqueUris.size -> R.string.diagnostic_attachment_unavailable
            else -> null
        }
        if (pending.isEmpty()) {
            stateFlow.update { it.copy(message = notice) }
            return
        }
        stateFlow.update { it.copy(phase = DiagnosticExportPhase.ReadingAttachments, message = null) }
        viewModelScope.launch {
            val selected = withContext(Dispatchers.IO) {
                pending.mapNotNull { uri ->
                    if (hasUriGrant(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)) {
                        DiagnosticAttachment(uri, documentName(uri))
                    } else {
                        null
                    }
                }
            }
            stateFlow.update {
                it.copy(
                    attachments = it.attachments + selected,
                    phase = DiagnosticExportPhase.Idle,
                    message = notice ?: R.string.diagnostic_attachment_unavailable.takeIf { selected.size < pending.size },
                )
            }
        }
    }

    fun remove(attachment: DiagnosticAttachment) {
        stateFlow.update {
            if (it.phase == DiagnosticExportPhase.Idle) {
                it.copy(attachments = it.attachments - attachment)
            } else {
                it
            }
        }
    }

    fun prepareArchive(layoutSnapshot: String?) {
        val state = stateFlow.value
        val report = state.report ?: return
        if (state.phase != DiagnosticExportPhase.Idle) return
        stateFlow.update { it.copy(phase = DiagnosticExportPhase.Preparing, message = null) }
        viewModelScope.launch {
            var temporaryArchive: File? = null
            try {
                withContext(Dispatchers.IO) {
                    val directory = archiveDirectory
                    if (!directory.mkdirs() && !directory.isDirectory) {
                        throw IOException("Private diagnostics directory is unavailable")
                    }
                    val export = File.createTempFile(TEMP_ARCHIVE_PREFIX, ".zip", directory)
                    temporaryArchive = export
                    val exportContext = coroutineContext
                    val documents = state.attachments.map { attachment ->
                        DiagnosticArchiveDocument(attachment.name) {
                            if (!hasUriGrant(attachment.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)) {
                                throw IOException("Attachment permission expired")
                            }
                            app.contentResolver.openInputStream(attachment.uri)
                                ?: throw IOException("Attachment could not be opened")
                        }
                    }
                    export.outputStream().buffered().use { output ->
                        writeDiagnosticArchive(output, report, layoutSnapshot, documents) {
                            exportContext.ensureActive()
                        }
                    }
                }
                pendingArchive = temporaryArchive
                temporaryArchive = null
                stateFlow.update { it.copy(phase = DiagnosticExportPhase.Ready) }
            } catch (error: DiagnosticAttachmentLimitException) {
                finish(R.string.diagnostic_attachment_too_large)
            } catch (error: IOException) {
                finish(R.string.diagnostic_attachment_prepare_failed)
            } catch (error: RuntimeException) {
                if (error is CancellationException) throw error
                finish(R.string.diagnostic_attachment_prepare_failed)
            } finally {
                temporaryArchive?.let { deleteTemporaryArchive(it) }
            }
        }
    }

    fun beginChoosing(): Boolean {
        if (stateFlow.value.phase != DiagnosticExportPhase.Ready || pendingArchive == null) return false
        stateFlow.update { it.copy(phase = DiagnosticExportPhase.Choosing) }
        return true
    }

    fun saveArchive(destination: Uri?) {
        if (stateFlow.value.phase != DiagnosticExportPhase.Choosing) return
        val export = pendingArchive ?: return
        pendingArchive = null
        stateFlow.update { it.copy(phase = DiagnosticExportPhase.Saving) }
        viewModelScope.launch {
            try {
                if (destination == null) {
                    finish()
                } else {
                    val result = localOperation {
                        withContext(Dispatchers.IO) {
                            if (!isExternalContentUri(destination) ||
                                !hasUriGrant(destination, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                            ) {
                                throw IOException("Unexpected report destination")
                            }
                            val output = app.contentResolver.openOutputStream(destination)
                                ?: throw IOException("Report destination could not be opened")
                            output.use { target -> export.inputStream().use { it.copyTo(target) } }
                        }
                    }
                    finish(
                        if (result.isSuccess) R.string.diagnostic_attachment_saved
                        else R.string.diagnostic_attachment_save_failed,
                    )
                }
            } finally {
                deleteTemporaryArchive(export)
            }
        }
    }

    fun chooserUnavailable() {
        saveArchive(null)
        stateFlow.update { it.copy(message = R.string.diagnostic_attachment_picker_failed) }
    }

    fun messageShown(@StringRes message: Int) {
        stateFlow.update { if (it.message == message) it.copy(message = null) else it }
    }

    override fun onCleared() {
        pendingArchive?.delete()
        super.onCleared()
    }

    private fun finish(@StringRes message: Int? = null) {
        stateFlow.update { it.copy(phase = DiagnosticExportPhase.Idle, message = message) }
    }

    private fun documentName(uri: Uri): String {
        val displayName = localOperation {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
        return diagnosticAttachmentName(displayName ?: app.getString(R.string.diagnostic_attachment_unnamed))
    }

    private fun isExternalContentUri(uri: Uri): Boolean {
        val authority = uri.authority?.substringAfterLast('@') ?: return false
        return uri.scheme == ContentResolver.SCHEME_CONTENT && authority.isNotBlank() &&
            authority != app.packageName && !authority.startsWith("${app.packageName}.")
    }

    private fun hasUriGrant(uri: Uri, flags: Int): Boolean =
        app.checkUriPermission(uri, Process.myPid(), Process.myUid(), flags) == PackageManager.PERMISSION_GRANTED

    private fun discardOldTemporaryArchives() {
        val now = System.currentTimeMillis()
        archiveDirectory.listFiles()?.forEach { file ->
            if (file.name.startsWith(TEMP_ARCHIVE_PREFIX) && file.extension == "zip" &&
                now - file.lastModified() > TEMP_ARCHIVE_TTL_MILLIS
            ) {
                file.delete()
            }
        }
    }

    private suspend fun deleteTemporaryArchive(file: File) {
        withContext(NonCancellable + Dispatchers.IO) { file.delete() }
    }

    private inline fun <T> localOperation(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: IOException) {
        Result.failure(error)
    } catch (error: RuntimeException) {
        if (error is CancellationException) throw error
        Result.failure(error)
    }

    private companion object {
        const val TEMP_ARCHIVE_PREFIX = "tv-tools-diagnostics-"
        const val TEMP_ARCHIVE_TTL_MILLIS = 24L * 60L * 60L * 1_000L
    }
}
