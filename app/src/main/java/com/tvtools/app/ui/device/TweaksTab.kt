package com.tvtools.app.ui.device

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tvtools.app.R
import com.tvtools.app.ui.common.ArcGauge
import com.tvtools.app.ui.common.CardTitle
import com.tvtools.app.ui.common.InfoCard
import com.tvtools.app.ui.common.LoadingRow
import com.tvtools.app.ui.common.formatBytes
import com.tvtools.app.ui.common.formatUptime
import com.tvtools.app.ui.theme.StatUnit
import com.tvtools.app.ui.theme.StatValue

/** Calm device-status screen that replaces TV tweaks as the dock destination. */
@Composable
fun TweaksTab(
    deviceName: String,
    viewModel: com.tvtools.app.ui.device.DeviceViewModel,
    onOpenTvTweaks: () -> Unit,
    onOpenDebloat: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenLaunchers: () -> Unit,
) {
    val stats by viewModel.stats.collectAsState()
    val loading by viewModel.statsLoading.collectAsState()

    DisposableEffect(Unit) {
        viewModel.startStatsPolling()
        onDispose { viewModel.stopStatsPolling() }
    }

    val s = stats
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.tweaks_225_device_status),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (deviceName.isNotBlank()) {
                    Text(
                        deviceName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(
                onClick = { viewModel.refreshStatsOnce() },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.refresh),
                )
            }
        }

        if (loading && s == null) {
            LoadingRow(stringResource(R.string.reading_device_info))
        } else if (s != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InfoCard(Modifier.weight(1f)) {
                    CardTitle(stringResource(R.string.storage))
                    Spacer(Modifier.height(10.dp))
                    TabularArcGauge(
                        fraction = if (s.storageTotal > 0) s.storageUsed.toFloat() / s.storageTotal else 0f,
                        centerText = formatBytes(s.storageUsed),
                        subText = stringResource(R.string.usage_total, formatBytes(s.storageTotal)),
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                InfoCard(Modifier.weight(1f)) {
                    CardTitle(stringResource(R.string.tweaks_225_ram))
                    Spacer(Modifier.height(10.dp))
                    val used = (s.ramTotal - s.ramAvailable).coerceAtLeast(0)
                    TabularArcGauge(
                        fraction = if (s.ramTotal > 0) used.toFloat() / s.ramTotal else 0f,
                        centerText = formatBytes(used),
                        subText = stringResource(R.string.usage_total, formatBytes(s.ramTotal)),
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InfoCard(Modifier.weight(1f)) {
                    CardTitle(stringResource(R.string.resources_cpu))
                    Spacer(Modifier.height(10.dp))
                    TabularArcGauge(
                        fraction = s.cpuUsagePercent / 100f,
                        centerText = "${s.cpuUsagePercent}%",
                        subText = stringResource(R.string.usage),
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                InfoCard(Modifier.weight(1f)) {
                    CardTitle(stringResource(R.string.network))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.download_heading),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(formatBytes(s.netRxBytes), style = StatValue)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.upload_heading),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(formatBytes(s.netTxBytes), style = StatValue)
                }
            }

            InfoCard(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.uptime),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(formatUptime(s.uptimeSeconds), style = StatValue)
                }
            }
        }

        Text(
            stringResource(R.string.tweaks_225_section),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        InfoCard(Modifier.fillMaxWidth()) {
            TweakRow(Icons.Default.Tune, stringResource(R.string.tweaks_title), onOpenTvTweaks)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TweakRow(Icons.Default.CleaningServices, stringResource(R.string.debloat_title), onOpenDebloat)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TweakRow(Icons.Default.Home, stringResource(R.string.launchers_225_title), onOpenLaunchers)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TweakRow(Icons.Default.Storage, stringResource(R.string.storage_analyzer), onOpenStorage)
        }

        Spacer(Modifier.height(96.dp))
    }
}

/** Live gauge values keep tabular figures, matching the Info tab. */
@Composable
private fun TabularArcGauge(
    fraction: Float,
    centerText: String,
    subText: String,
    modifier: Modifier = Modifier,
) {
    MaterialTheme(
        typography = MaterialTheme.typography.copy(
            titleMedium = StatValue,
            bodySmall = StatUnit,
        ),
    ) {
        ArcGauge(
            fraction = fraction,
            centerText = centerText,
            subText = subText,
            modifier = modifier,
        )
    }
}

@Composable
private fun TweakRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.size(14.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
