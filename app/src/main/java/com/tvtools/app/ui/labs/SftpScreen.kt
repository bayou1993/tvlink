package com.tvtools.app.ui.labs

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchChangedHostKeyException
import com.jcraft.jsch.Session
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.TvToolsApp
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.ui.common.formatBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Vector

data class SftpFile(val name: String, val path: String, val isDir: Boolean, val size: Long)

data class SftpUiState(
    val host: String = "",
    val port: String = "22",
    val user: String = "",
    val fingerprint: String = "",
    val replacementFingerprint: String? = null,
    val connected: Boolean = false,
    val path: String = "/",
    val files: List<SftpFile> = emptyList(),
    val busy: Boolean = false,
    val status: String? = null,
)

private const val SFTP_HOST_KEYS = "sftp_host_keys"
private val sftpHostKeysLock = Any()
private const val SSH_TIMEOUT_MS = 8_000

private class SftpConnectionFailure(val messageId: Int) : Exception()

class SftpViewModel : ViewModel() {
    private var session: Session? = null
    private var sftp: ChannelSftp? = null
    private var rotationApproval: CompletableDeferred<Boolean>? = null

    private val _ui = MutableStateFlow(SftpUiState())
    val ui = _ui.asStateFlow()

    fun update(block: (SftpUiState) -> SftpUiState) {
        if (!_ui.value.busy) _ui.value = block(_ui.value)
    }

    fun connect(password: String) {
        val s = _ui.value
        val host = s.host.trim().removeSurrounding("[", "]")
        if (s.busy || s.connected || host.isBlank() || s.user.isBlank()) return
        val app = TvToolsApp.instance
        val port = s.port.toIntOrNull()?.takeIf { it in 1..65535 }
        if (port == null) {
            _ui.value = s.copy(status = app.getString(R.string.sftp_invalid_port))
            return
        }
        val suppliedFingerprint = normalizeSftpFingerprint(s.fingerprint)
        if (s.fingerprint.isNotBlank() && suppliedFingerprint == null) {
            _ui.value = s.copy(status = app.getString(R.string.sftp_host_key_invalid))
            return
        }
        val endpoint = sftpHostKeyAlias(host, port)
        _ui.value = s.copy(busy = true, status = app.getString(R.string.connecting))
        viewModelScope.launch {
            val passwordBytes = password.encodeToByteArray()
            var openingSession: Session? = null
            var openingChannel: ChannelSftp? = null
            var status = app.getString(R.string.sftp_connection_failed)
            try {
                val (pins, savedFingerprint) = withContext(Dispatchers.IO) {
                    val preferences = app.getSharedPreferences(SFTP_HOST_KEYS, Context.MODE_PRIVATE)
                    preferences to preferences.getString(endpoint, null)
                }
                val expected = suppliedFingerprint ?: savedFingerprint
                    ?: throw SftpConnectionFailure(R.string.sftp_host_key_required)
                if (savedFingerprint != null && savedFingerprint != expected &&
                    !confirmFingerprintReplacement(expected)
                ) {
                    _ui.value = _ui.value.copy(busy = false, status = null)
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    synchronized(sftpHostKeysLock) {
                        ensureActive()
                        if (pins.getString(endpoint, null) != savedFingerprint) {
                            throw SftpConnectionFailure(R.string.sftp_host_key_retry)
                        }
                        val candidate = JSch().getSession(s.user, host, port)
                        openingSession = candidate
                        candidate.hostKeyAlias = endpoint
                        candidate.setHostKeyRepository(SftpHostKey(endpoint, expected))
                        candidate.setConfig("StrictHostKeyChecking", "yes")
                        candidate.timeout = SSH_TIMEOUT_MS
                        candidate.setPassword(passwordBytes)
                        candidate.connect(SSH_TIMEOUT_MS)
                        val channel = candidate.openChannel("sftp") as ChannelSftp
                        openingChannel = channel
                        channel.connect(5_000)
                        ensureActive()
                        if (savedFingerprint != expected &&
                            !pins.edit().putString(endpoint, expected).commit()
                        ) {
                            throw SftpConnectionFailure(R.string.sftp_host_key_save_failed)
                        }
                    }
                }
                session = openingSession
                sftp = openingChannel
                openingSession = null
                openingChannel = null
                _ui.value = _ui.value.copy(
                    connected = true,
                    busy = false,
                    fingerprint = "",
                    status = app.getString(R.string.connected),
                    path = "/",
                )
                list("/")
                return@launch
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: JSchChangedHostKeyException) {
                status = app.getString(R.string.sftp_host_key_mismatch)
            } catch (failure: SftpConnectionFailure) {
                status = app.getString(failure.messageId)
            } catch (_: Exception) {
                // Connection exceptions can include untrusted server text.
            } finally {
                passwordBytes.fill(0)
                if (openingChannel != null || openingSession != null) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        runCatching { openingChannel?.disconnect() }
                        runCatching { openingSession?.disconnect() }
                    }
                }
            }
            _ui.value = _ui.value.copy(busy = false, connected = false, status = status)
        }
    }

    private suspend fun confirmFingerprintReplacement(fingerprint: String): Boolean {
        val approval = CompletableDeferred<Boolean>()
        rotationApproval = approval
        _ui.value = _ui.value.copy(replacementFingerprint = fingerprint)
        return try {
            approval.await()
        } finally {
            rotationApproval = null
            _ui.value = _ui.value.copy(replacementFingerprint = null)
        }
    }

    fun decideFingerprintReplacement(approve: Boolean) {
        rotationApproval?.complete(approve)
    }

    fun list(path: String) {
        val channel = sftp ?: return
        if (_ui.value.busy) return
        _ui.value = _ui.value.copy(busy = true)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                @Suppress("UNCHECKED_CAST")
                val vector = channel.ls(literalSftpPath(path)) as Vector<ChannelSftp.LsEntry>
                val files = vector.filter { isSftpFileName(it.filename) }
                    .map {
                        val p = if (path.endsWith("/")) path + it.filename else "$path/${it.filename}"
                        SftpFile(it.filename, p, it.attrs.isDir, it.attrs.size)
                    }
                    .sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
                _ui.value = _ui.value.copy(path = path, files = files, busy = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(busy = false, status = TvToolsApp.instance.getString(R.string.sftp_list_error, e.message.orEmpty()))
            }
        }
    }

    fun up() {
        val current = _ui.value.path.trimEnd('/')
        if (current.isEmpty()) return
        val parent = current.substringBeforeLast('/', "")
        list(parent.ifEmpty { "/" })
    }

    /** Download from SFTP and push straight to the TV's Download folder. */
    fun sendToTv(file: SftpFile) {
        val channel = sftp ?: return
        if (_ui.value.busy || file.isDir || !isSftpFileName(file.name)) return
        val app = TvToolsApp.instance
        val adb = AppServices.adb
        val selectedTv = adb.deviceSelection
        if (selectedTv == null) {
            _ui.value = _ui.value.copy(status = app.getString(R.string.network_no_session))
            return
        }
        _ui.value = _ui.value.copy(busy = true, status = app.getString(R.string.sftp_downloading, file.name))
        viewModelScope.launch {
            try {
                adb.withDeviceSession(selectedTv) {
                    val staging = File(app.cacheDir, "sftp-transfers")
                    if (!staging.mkdirs() && !staging.isDirectory) {
                        throw IOException("SFTP staging directory is unavailable")
                    }
                    val local = File.createTempFile("sftp-", ".download", staging)
                    try {
                        local.outputStream().use { output -> channel.get(literalSftpPath(file.path), output) }
                        currentCoroutineContext().ensureActive()
                        adb.requireDeviceSession()
                        _ui.value = _ui.value.copy(status = app.getString(R.string.sending_to_tv))
                        adb.pushFile(local, "/sdcard/Download/${file.name}")
                    } finally {
                        local.delete()
                    }
                }
                _ui.value = _ui.value.copy(busy = false, status = app.getString(R.string.sftp_sent_to_tv, file.name))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: AdbClient.SelectedSessionLost) {
                _ui.value = _ui.value.copy(busy = false, status = app.getString(R.string.sftp_tv_connection_lost))
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(busy = false, status = app.getString(R.string.transfer_failed, e.message.orEmpty()))
            }
        }
    }

    override fun onCleared() {
        runCatching { sftp?.disconnect() }
        runCatching { session?.disconnect() }
    }
}

@Composable
fun SftpScreen(onBack: () -> Unit, vm: SftpViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val ui by vm.ui.collectAsState()
    var password by remember { mutableStateOf("") }
    ui.replacementFingerprint?.let { fingerprint ->
        AlertDialog(
            onDismissRequest = { vm.decideFingerprintReplacement(false) },
            title = { Text(stringResource(R.string.sftp_host_key_replace_title)) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.sftp_host_key_replace_help))
                    Text(fingerprint, fontWeight = FontWeight.SemiBold)
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.decideFingerprintReplacement(true) }) {
                    Text(stringResource(R.string.sftp_host_key_replace_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.decideFingerprintReplacement(false) }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
    LabScaffold(stringResource(R.string.sftp_browser), onBack) {
        val formScroll = if (ui.connected) Modifier else Modifier.verticalScroll(rememberScrollState())
        Column(Modifier.fillMaxSize().then(formScroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!ui.connected) {
                Text(
                    stringResource(R.string.browse_an_sftp_server_and_send_files),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ui.host,
                        onValueChange = { v ->
                            password = ""
                            vm.update { it.copy(host = v.trim(), fingerprint = "", status = null) }
                        },
                        enabled = !ui.busy,
                        label = { Text(stringResource(R.string.host)) },
                        modifier = Modifier.weight(2f),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = ui.port,
                        onValueChange = { v ->
                            password = ""
                            vm.update { it.copy(port = v.filter(Char::isDigit), fingerprint = "", status = null) }
                        },
                        enabled = !ui.busy,
                        label = { Text(stringResource(R.string.port)) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                }
                OutlinedTextField(
                    value = ui.fingerprint,
                    onValueChange = { v -> vm.update { it.copy(fingerprint = v, status = null) } },
                    enabled = !ui.busy,
                    label = { Text(stringResource(R.string.sftp_host_key_label)) },
                    supportingText = { Text(stringResource(R.string.sftp_host_key_help)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = ui.user,
                    onValueChange = { v -> vm.update { it.copy(user = v) } },
                    enabled = !ui.busy,
                    label = { Text(stringResource(R.string.username)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { v -> password = v },
                    enabled = !ui.busy,
                    label = { Text(stringResource(R.string.password)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                )
                Button(
                    onClick = {
                        vm.connect(password)
                        password = ""
                    },
                    enabled = !ui.busy && ui.host.isNotBlank() && ui.user.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(if (ui.busy) R.string.connecting else R.string.connect)) }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = vm::up, enabled = !ui.busy) { Text("..") }
                    Text(ui.path, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(ui.files, key = { it.path }) { f ->
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !ui.busy) {
                                if (f.isDir) vm.list(f.path) else vm.sendToTv(f)
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (f.isDir) Icons.Default.Folder else Icons.Default.Download,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(f.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                if (!f.isDir) Text(formatBytes(f.size), style = MaterialTheme.typography.labelSmall)
                            }
                            if (!f.isDir) Text(stringResource(R.string.send), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            ui.status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
