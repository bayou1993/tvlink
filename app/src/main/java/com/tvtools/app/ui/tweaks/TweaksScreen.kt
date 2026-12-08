@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tvtools.app.ui.tweaks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.R
import java.util.Locale

/** Public entry point: the caller owns navigation. */
@Composable
fun TweaksScreen(
    onBack: () -> Unit,
    vm: TweaksViewModel = viewModel(),
) {
    val ui by vm.ui.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var confirmRestart by remember { mutableStateOf(false) }

    LaunchedEffect(ui.message) {
        ui.message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.tweaks_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            stringResource(R.string.back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.tweaks_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!ui.connected) {
                TweakCard {
                    SectionLabel(stringResource(R.string.tweaks_connect_first))
                    Text(
                        stringResource(R.string.tweaks_connect_first_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            ui.error?.let { error ->
                TweakCard {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            SectionLabel(stringResource(R.string.tweaks_section_network))
            val dnsStatus = stringResource(
                if (ui.privateDnsOn) R.string.tweaks_dns_on else R.string.tweaks_dns_off,
            )
            TweakCard {
                SwitchRow(
                    title = stringResource(R.string.tweaks_dns_title),
                    body = stringResource(R.string.tweaks_dns_body, dnsStatus),
                    note = if (ui.privateDnsOn) {
                        stringResource(R.string.tweaks_dns_host, ui.privateDnsHost)
                    } else null,
                    warning = if (!ui.dnsSupported) {
                        stringResource(R.string.tweaks_dns_unsupported)
                    } else null,
                    checked = ui.privateDnsOn,
                    enabled = ui.connected && ui.dnsSupported && ui.busyAction == null,
                    onCheckedChange = { vm.setPrivateDns(it) },
                )
            }

            SectionLabel(stringResource(R.string.tweaks_section_performance))
            val scale = String.format(Locale.US, "%.1f", ui.animationScale)
            TweakCard {
                SwitchRow(
                    title = stringResource(R.string.tweaks_animations_title),
                    body = stringResource(
                        if (ui.animationsFast) R.string.tweaks_animations_on
                        else R.string.tweaks_animations_off,
                        scale,
                    ),
                    checked = ui.animationsFast,
                    enabled = ui.connected && ui.busyAction == null,
                    onCheckedChange = { vm.setFastAnimations(it) },
                )
            }
            TweakCard {
                ActionRow(
                    title = stringResource(R.string.tweaks_caches_title),
                    body = stringResource(R.string.tweaks_caches_body),
                    buttonLabel = stringResource(R.string.tweaks_caches_button),
                    busy = ui.busyAction == TweaksViewModel.BUSY_CACHES,
                    enabled = ui.connected && ui.busyAction == null,
                    onClick = { vm.clearCaches() },
                )
            }

            SectionLabel(stringResource(R.string.tweaks_section_capture))
            TweakCard {
                ActionRow(
                    title = stringResource(R.string.tweaks_screenshot_title),
                    body = stringResource(R.string.tweaks_screenshot_body),
                    buttonLabel = stringResource(R.string.tweaks_screenshot_button),
                    busy = ui.busyAction == TweaksViewModel.BUSY_SCREENSHOT,
                    enabled = ui.connected && ui.busyAction == null,
                    onClick = { vm.takeScreenshot() },
                )
            }

            SectionLabel(stringResource(R.string.tweaks_section_power))
            TweakCard {
                val powerEnabled = ui.connected && ui.busyAction == null
                Column(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(
                        stringResource(R.string.tweaks_restart),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(R.string.tweaks_restart_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = { confirmRestart = true },
                    enabled = powerEnabled,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.tweaks_restart_button))
                }
                Column(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(
                        stringResource(R.string.tweaks_sleep_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = { vm.sleepTv() },
                    enabled = powerEnabled,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.tweaks_sleep_button))
                }
            }
        }
    }

    if (confirmRestart) {
        AlertDialog(
            onDismissRequest = { confirmRestart = false },
            title = { Text(stringResource(R.string.tweaks_restart_confirm_title)) },
            text = { Text(stringResource(R.string.tweaks_restart_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestart = false
                    vm.restartTv()
                }) {
                    Text(stringResource(R.string.tweaks_restart_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestart = false }) {
                    Text(stringResource(R.string.tweaks_cancel))
                }
            },
        )
    }
}

@Composable
private fun TweakCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun SwitchRow(
    title: String,
    body: String,
    note: String? = null,
    warning: String? = null,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (note != null) {
                Text(
                    note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (warning != null) {
                Text(
                    warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

@Composable
private fun ActionRow(
    title: String,
    body: String,
    buttonLabel: String,
    busy: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics { contentDescription = buttonLabel },
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            } else {
                Text(buttonLabel)
            }
        }
    }
}
