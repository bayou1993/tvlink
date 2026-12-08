package com.tvtools.app.ui.launchers

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.R
import com.tvtools.app.data.LauncherCatalog
import com.tvtools.app.data.LauncherKind
import com.tvtools.app.data.RecommendedLauncher
import com.tvtools.app.ui.common.InfoCard
import com.tvtools.app.ui.common.LoadingRow
import com.tvtools.app.ui.labs.LabScaffold

/**
 * Launchers: what the TV boots into, which recommendations are installed, and a
 * guide to switching the home app. Nothing here installs or switches by itself.
 */
@Composable
fun LaunchersScreen(onBack: () -> Unit, vm: LaunchersViewModel = viewModel()) {
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    // Coming back from the TV's Home settings should update the Current badge.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) vm.refresh()
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(ui.message) {
        val message = ui.message ?: return@LaunchedEffect
        val text = when {
            message == "opened" -> context.getString(R.string.launchers_225_home_settings_opened)
            message.startsWith("failed") -> context.getString(R.string.launchers_225_home_settings_failed)
            else -> message
        }
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        vm.clearMessage()
    }

    LabScaffold(stringResource(R.string.launchers_225_title), onBack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.launchers_225_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            CurrentHomeCard(
                ui = ui,
                onChangeHome = vm::openHomeSettings,
                onRefresh = vm::refresh,
            )

            LauncherCatalog.recommended.forEach { launcher ->
                LauncherCard(
                    launcher = launcher,
                    installed = launcher.packageName in ui.installed,
                    current = launcher.packageName == ui.currentHomePackage,
                    onChangeHome = vm::openHomeSettings,
                    onOpenPage = { uri.openUri(launcher.homepage) },
                )
            }

            InfoCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(R.string.launchers_225_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CurrentHomeCard(
    ui: LaunchersUiState,
    onChangeHome: () -> Unit,
    onRefresh: () -> Unit,
) {
    val known = LauncherCatalog.byPackage(ui.currentHomePackage)
    InfoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.launchers_225_current_home),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRefresh, enabled = !ui.busy) {
                Text(stringResource(R.string.refresh))
            }
        }
        Spacer(Modifier.height(4.dp))
        when {
            ui.loading -> LoadingRow(stringResource(R.string.launchers_225_checking))
            !ui.loading && ui.currentHome == null -> Text(
                stringResource(R.string.launchers_225_current_unknown),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                Text(
                    known?.name ?: ui.currentHomePackage.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    ui.currentHome.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        ui.error?.let {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.launchers_225_read_failed, it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = onChangeHome,
            enabled = !ui.busy && ui.currentHome != null,
            modifier = Modifier.height(48.dp),
        ) {
            Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.launchers_225_change_home))
        }
    }
}

@Composable
private fun LauncherCard(
    launcher: RecommendedLauncher,
    installed: Boolean,
    current: Boolean,
    onChangeHome: () -> Unit,
    onOpenPage: () -> Unit,
) {
    val companion = launcher.kind == LauncherKind.COMPANION
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (companion) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                ) {
                    Icon(
                        if (companion) Icons.Default.PhoneAndroid else Icons.Default.Home,
                        contentDescription = null,
                        modifier = Modifier.padding(8.dp).size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        launcher.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val kindLabel = stringResource(
                        if (companion) R.string.launchers_225_kind_companion
                        else R.string.launchers_225_kind_launcher,
                    )
                    val currentLabel = if (current) {
                        " · " + stringResource(R.string.launchers_225_current)
                    } else {
                        ""
                    }
                    Text(
                        kindLabel + currentLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (current) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                if (installed) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = stringResource(R.string.launchers_225_installed),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(launcher.description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            val source = stringResource(launcher.source)
            Text(
                buildString {
                    append(source)
                    append(" · ")
                    append(launcher.license)
                    launcher.latestVersion?.let { append(" · v$it") }
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (installed) {
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(
                        if (companion) R.string.launchers_225_installed_phone
                        else R.string.launchers_225_installed_tv,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onOpenPage, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.launchers_225_open_page))
                }
                if (!companion) {
                    TextButton(onClick = onChangeHome, modifier = Modifier.height(48.dp)) {
                        Text(stringResource(R.string.launchers_225_change_home))
                    }
                }
            }
            Text(
                stringResource(
                    if (companion) R.string.launchers_225_install_phone_hint
                    else R.string.launchers_225_install_tv_hint,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
