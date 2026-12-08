package com.tvtools.app.ui.access

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.adb.AdbKeyStore
import com.tvtools.app.ui.home.formatEndpoint
import com.tvtools.app.ui.labs.LabScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DeviceAccessScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val connected by AppServices.adb.connections.collectAsState()
    var fingerprint by remember { mutableStateOf<String?>(null) }
    var loadFailed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            runCatching { AdbKeyStore(context.applicationContext).fingerprint() }
        }
        fingerprint = result.getOrNull()
        loadFailed = result.isFailure
    }

    LabScaffold(stringResource(R.string.access_title), onBack) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IdentityCard(fingerprint, loadFailed)
            ConnectionCard(connected?.let { formatEndpoint(it.host, it.port) })
            RevokeCard()
        }
    }
}

@Composable
private fun IdentityCard(fingerprint: String?, loadFailed: Boolean) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.access_fingerprint_label)
    val copied = stringResource(R.string.access_copied)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                stringResource(R.string.access_identity_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.access_identity_body), style = MaterialTheme.typography.bodyMedium)
            Text(label, style = MaterialTheme.typography.labelLarge)
            Surface(shape = RoundedCornerShape(8.dp), color = colors.surface, contentColor = colors.onSurface) {
                SelectionContainer {
                    Text(
                        when {
                            fingerprint != null -> fingerprint
                            loadFailed -> stringResource(R.string.adb_identity_unavailable)
                            else -> stringResource(R.string.access_fingerprint_loading)
                        },
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
            Button(
                onClick = {
                    context.getSystemService(ClipboardManager::class.java)?.let { clipboard ->
                        clipboard.setPrimaryClip(ClipData.newPlainText(label, fingerprint.orEmpty()))
                    }
                    Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                },
                enabled = fingerprint != null,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.copy)) }
        }
    }
}

@Composable
private fun ConnectionCard(endpoint: String?) {
    val colors = MaterialTheme.colorScheme
    val status = if (endpoint != null) {
        stringResource(R.string.access_status_connected)
    } else {
        stringResource(R.string.access_status_not_connected)
    }
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceVariant) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                stringResource(R.string.access_connection_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.access_endpoint_label),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    endpoint ?: stringResource(R.string.access_endpoint_none),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.access_status_label),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(status, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun RevokeCard() {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.access_revoke_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.access_revoke_body), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.access_one_client), style = MaterialTheme.typography.bodySmall)
        }
    }
}
