package com.tvtools.app.ui.share

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.tvtools.app.R
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tvtools.app.AppServices
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.adb.LanNetwork
import com.tvtools.app.adb.adbShellQuote
import com.tvtools.app.ui.common.formatBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private sealed interface ShareState {
    data object Loading : ShareState
    data class Ready(
        val filename: String,
        val size: Long,
        val target: ShareTarget,
    ) : ShareState
    data class Working(val label: String, val progress: Float = -1f) : ShareState
    data class Done(val remotePath: String, val device: AdbClient.ConnectedDevice) : ShareState
    data class Failed(@StringRes val message: Int) : ShareState
}

private data class ShareTarget(
    val name: String,
    val preferencesHost: String,
    val network: LanNetwork?,
    val connected: AdbClient.ConnectedDevice?,
)

/** Receives an Android share and sends it to the TV only after confirmation. */
@Composable
fun ShareToTvDialog(
    uri: Uri,
    mime: String?,
    onDismiss: () -> Unit,
    onOpenDevices: () -> Unit,
) {
    key(uri, mime) {
        ShareDialog(uri, safeSharedMime(mime), onDismiss, onOpenDevices)
    }
}

@Composable
private fun ShareDialog(uri: Uri, mime: String?, onDismiss: () -> Unit, onOpenDevices: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val adb = AppServices.adb
    var state by remember { mutableStateOf<ShareState>(ShareState.Loading) }

    LaunchedEffect(uri) {
        val authority = uri.authority?.substringAfterLast('@')
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || authority.isNullOrBlank() ||
            authority == context.packageName || authority.startsWith("${context.packageName}.")
        ) {
            state = ShareState.Failed(R.string.couldnt_read_the_selected_file)
            return@LaunchedEffect
        }
        try {
            val network = AppServices.networks.current.value
            val connected = adb.connectedDevice
            val last = AppServices.prefs.loadLastDevice()
            val host = connected?.preferencesHost ?: last?.host
            if (host == null) {
                state = ShareState.Failed(R.string.no_tv_saved_yet_open_tv_tools)
                return@LaunchedEffect
            }
            val targetName = last?.takeIf { it.host == host }?.name
                ?: AppServices.prefs.loadDevices().firstOrNull { it.host == host }?.name
                ?: host
            val (filename, size) = withContext(Dispatchers.IO) { queryMeta(context, uri) }
            state = ShareState.Ready(filename, size, ShareTarget(targetName, host, network, connected))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            state = ShareState.Failed(R.string.share_failed)
        }
    }

    fun send(ready: ShareState.Ready) {
        if (state != ready) return
        val fileName = ready.filename
        state = ShareState.Working(context.getString(R.string.preparing_app, fileName))
        scope.launch {
            try {
                val completed = withContext(Dispatchers.IO) {
                    val local = File.createTempFile("tvtools-share-", ".tmp", context.cacheDir)
                    try {
                        try {
                            val input = context.contentResolver.openInputStream(uri) ?: throw UnreadableShare()
                            input.use { source -> local.outputStream().use { output -> source.copyTo(output) } }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            throw UnreadableShare()
                        }
                        val device = resolveShareTarget(adb, ready.target)
                        val path = adb.withDeviceSession(device.preferencesHost) {
                            if (adb.connectedDevice !== device) throw AdbClient.SelectedSessionLost()
                            val progressLabel = context.getString(R.string.sending_to_tv)
                            val total = local.length().coerceAtLeast(1L)
                            uploadSharedFile(adb, local, fileName) { sent ->
                                state = ShareState.Working(progressLabel, (sent.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                        ShareState.Done(path, device)
                    } finally {
                        local.delete()
                    }
                }
                state = completed
            } catch (e: CancellationException) {
                throw e
            } catch (_: UnreadableShare) {
                state = ShareState.Failed(R.string.couldnt_read_the_selected_file)
            } catch (_: AdbClient.SelectedSessionLost) {
                state = ShareState.Failed(R.string.share_destination_changed)
            } catch (_: Exception) {
                state = ShareState.Failed(R.string.share_failed)
            }
        }
    }

    fun open(done: ShareState.Done, install: Boolean) {
        if (state != done) return
        state = ShareState.Working(context.getString(R.string.preparing_app, done.remotePath.substringAfterLast('/')))
        scope.launch {
            try {
                adb.withDeviceSession(done.device.preferencesHost) {
                    if (adb.connectedDevice !== done.device) throw AdbClient.SelectedSessionLost()
                    if (install) {
                        val result = adb.exec("pm install -r ${adbShellQuote(done.remotePath)}", timeoutMs = 180_000)
                        check(result.lineSequence().any { it.trim() == "Success" })
                    } else {
                        adb.openFileOnTv(done.remotePath, mime)
                    }
                }
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (_: AdbClient.SelectedSessionLost) {
                state = ShareState.Failed(R.string.share_destination_changed)
            } catch (_: Exception) {
                state = ShareState.Failed(R.string.share_failed)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.send_to_tv)) },
        text = {
            Column {
                when (val s = state) {
                    ShareState.Loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    is ShareState.Ready -> {
                        Text(s.filename, style = MaterialTheme.typography.titleSmall)
                        if (s.size > 0) {
                            Text(
                                formatBytes(s.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(R.string.share_confirm_destination, s.target.name))
                    }
                    is ShareState.Working -> {
                        Text(s.label, style = MaterialTheme.typography.bodyMedium)
                        if (s.progress >= 0f) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { s.progress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    is ShareState.Done -> {
                        Text(stringResource(R.string.sent_to_the_tv), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            s.remotePath,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is ShareState.Failed -> {
                        Text(stringResource(s.message), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            when (val s = state) {
                is ShareState.Ready -> {
                    Button(onClick = { send(s) }) { Text(stringResource(R.string.send_to_tv)) }
                }
                is ShareState.Done -> {
                    val install = mime == "application/vnd.android.package-archive" ||
                        s.remotePath.endsWith(".apk", ignoreCase = true)
                    Button(onClick = { open(s, install) }) {
                        Text(stringResource(if (install) R.string.install_on_tv else R.string.open_on_tv))
                    }
                }
                is ShareState.Failed -> {
                    Button(onClick = { onDismiss(); onOpenDevices() }) { Text(stringResource(R.string.open_devices)) }
                }
                else -> Unit
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

private class UnreadableShare : Exception()

private suspend fun resolveShareTarget(adb: AdbClient, target: ShareTarget): AdbClient.ConnectedDevice {
    if (target.network == null || AppServices.networks.current.value != target.network) {
        throw AdbClient.SelectedSessionLost()
    }
    val current = adb.connectedDevice
    if (target.connected != null) {
        if (current !== target.connected) throw AdbClient.SelectedSessionLost()
        return target.connected
    }
    if (current == null) AppServices.recovery.reconnectManually(target.preferencesHost)
    return adb.connectedDevice?.takeIf {
        it.preferencesHost == target.preferencesHost && AppServices.networks.current.value == target.network
    } ?: throw AdbClient.SelectedSessionLost()
}

private suspend fun uploadSharedFile(
    adb: AdbClient,
    local: File,
    filename: String,
    onProgress: (Long) -> Unit,
): String {
    val id = UUID.randomUUID().toString()
    val directory = "/sdcard/Download"
    return adb.pushSharedFile(local, "$directory/$filename", "$directory/$id-$filename", onProgress)
}

private fun queryMeta(context: Context, uri: Uri): Pair<String, Long> {
    var name: String? = null
    var size = 0L
    runCatching {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        context.contentResolver.query(uri, columns, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0) c.getString(ni)?.let { name = it }
                if (si >= 0) size = c.getLong(si)
            }
        }
    }
    return safeSharedName(name) to size
}
