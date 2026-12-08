package com.tvtools.app.ui.info

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.adb.ConnectionStatus
import com.tvtools.app.ui.common.ArcGauge
import com.tvtools.app.ui.common.CardTitle
import com.tvtools.app.ui.common.InfoCard
import com.tvtools.app.ui.common.LoadingRow
import com.tvtools.app.ui.common.formatBytes
import com.tvtools.app.ui.common.formatUptime
import com.tvtools.app.ui.device.DeviceViewModel
import com.tvtools.app.ui.theme.StatNumber
import com.tvtools.app.ui.theme.StatUnit
import com.tvtools.app.ui.theme.StatValue

@Composable
fun InfoTab(viewModel: DeviceViewModel) {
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
        ConnectionQualityCard()
        ConnectionHealthCard(viewModel = viewModel)

        if (loading && s == null) {
            LoadingRow(stringResource(R.string.reading_device_info))
        } else if (s != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InfoCard(Modifier.weight(1f)) {
                    CardTitle(stringResource(R.string.device))
                    Spacer(Modifier.height(6.dp))
                    Text(s.model, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    if (s.brand.isNotBlank()) {
                        Text(s.brand, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                InfoCard(Modifier.weight(1f)) {
                    CardTitle("Android")
                    Spacer(Modifier.height(6.dp))
                    Text(s.androidVersion, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    if (s.abi.isNotBlank()) {
                        Text(s.abi, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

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
                    CardTitle("RAM")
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
                    CardTitle("CPU")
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
                    Text(stringResource(R.string.download_heading), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatBytes(s.netRxBytes), style = StatValue)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.upload_heading), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatBytes(s.netTxBytes), style = StatValue)
                }
            }

            InfoCard(Modifier.fillMaxWidth()) {
                CardTitle(stringResource(R.string.uptime))
                Spacer(Modifier.height(6.dp))
                Text(formatUptime(s.uptimeSeconds), style = StatValue)
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

/** Arc gauge whose live centre value and sub-label use tabular figures. */
@Composable
private fun TabularArcGauge(
    fraction: Float,
    centerText: String,
    subText: String? = null,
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

/**
 * Compact connection-health card built only from state the screen already has:
 * the watchdog status, the connected endpoint and the last ADB handshake.
 * No extra ADB calls and no polling — values follow the existing flows.
 */
@Composable
private fun ConnectionHealthCard(viewModel: DeviceViewModel) {
    val status by viewModel.connectionStatus.collectAsState()
    val device by viewModel.connectedDevice.collectAsState()
    val handshake = AppServices.adb.lastConnectMs

    InfoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            CardTitle(stringResource(R.string.conn_health_title))
            Spacer(Modifier.weight(1f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(connectionTone(status))
                )
                Text(
                    stringResource(connectionLabel(status)),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        HealthMetric(
            label = stringResource(R.string.conn_health_endpoint),
            value = device?.let { "${it.host}:${it.port}" } ?: stringResource(R.string.conn_health_unknown),
        )
        if (handshake > 0) {
            Spacer(Modifier.height(6.dp))
            HealthMetric(
                label = stringResource(R.string.conn_health_handshake),
                value = stringResource(R.string.milliseconds, handshake),
                valueStyle = StatUnit,
            )
        }
        if (status != ConnectionStatus.CONNECTED) {
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(connectionReason(status)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = { viewModel.refreshStatsOnce() },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.refresh))
        }
    }
}

@Composable
private fun HealthMetric(
    label: String,
    value: String,
    valueStyle: TextStyle? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = valueStyle ?: MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun connectionTone(status: ConnectionStatus): Color = when (status) {
    ConnectionStatus.CONNECTED -> MaterialTheme.colorScheme.primary
    ConnectionStatus.NO_NETWORK, ConnectionStatus.UNAVAILABLE -> MaterialTheme.colorScheme.error
    ConnectionStatus.RECONNECTING, ConnectionStatus.AUTHORIZATION_REQUIRED ->
        MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.secondary
}

private fun connectionLabel(status: ConnectionStatus): Int = when (status) {
    ConnectionStatus.CONNECTED -> R.string.conn_status_connected
    ConnectionStatus.NO_NETWORK -> R.string.conn_status_no_network
    ConnectionStatus.NETWORK_CHANGED -> R.string.conn_status_network_changed
    ConnectionStatus.RECONNECTING -> R.string.conn_status_reconnecting
    ConnectionStatus.UNAVAILABLE -> R.string.conn_status_unreachable
    ConnectionStatus.AUTHORIZATION_REQUIRED -> R.string.conn_status_authorization
    else -> R.string.conn_status_not_connected
}

private fun connectionReason(status: ConnectionStatus): Int = when (status) {
    ConnectionStatus.NO_NETWORK -> R.string.network_no_lan
    ConnectionStatus.NETWORK_CHANGED -> R.string.network_changed
    ConnectionStatus.RECONNECTING -> R.string.network_reconnecting
    ConnectionStatus.UNAVAILABLE -> R.string.network_tv_unreachable
    ConnectionStatus.AUTHORIZATION_REQUIRED -> R.string.network_authorization_needed
    ConnectionStatus.CONNECTED -> R.string.network_reconnected
    else -> R.string.network_tv_disconnected
}
