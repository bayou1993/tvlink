package com.tvtools.app.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvtools.app.R
import com.tvtools.app.ui.common.InfoCard
import com.tvtools.app.ui.common.formatBytes

/** Detailed install card: app identity, stage, percentage, speed and the failure point. */
@Composable
internal fun InstallProgressCard(
    progress: InstallProgress,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onCancel: () -> Unit,
) {
    InfoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Android,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    progress.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(
                    progress.packageName,
                    progress.versionName?.let { "v$it" },
                    progress.totalBytes.takeIf { it > 0 }?.let(::formatBytes),
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (progress.packageName != null) {
                    installKindLabel(progress)?.let { label ->
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (progress.isFinished) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close))
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stageLabel(progress.stage),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${progress.percent}%",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { progress.percent / 100f },
            modifier = Modifier.fillMaxWidth(),
        )

        if (progress.totalBytes > 0) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        R.string.install_progress_detail,
                        formatBytes(progress.doneBytes),
                        formatBytes(progress.totalBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (progress.stage == InstallStage.SENDING && progress.bytesPerSecond > 0) {
                    Text(
                        transferRate(progress),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (!progress.isFinished) {
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.install_keep_open),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Never offer to cancel `pm install`: the package manager owns that phase.
        if (progress.stage == InstallStage.PREPARING || progress.stage == InstallStage.SENDING) {
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.cancel))
            }
        }

        if (progress.stage == InstallStage.FAILED) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.install_failed_at, progress.percent),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            progress.error?.takeIf { it.isNotBlank() }?.let { reason ->
                Text(
                    reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row {
                if (canRetry) {
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
            }
        }
    }
}

@Composable
private fun installKindLabel(progress: InstallProgress): String? = when (progress.kind) {
    null -> null
    InstallKind.NEW -> stringResource(R.string.install_kind_new)
    InstallKind.REINSTALL -> stringResource(R.string.install_kind_reinstall)
    InstallKind.DOWNGRADE -> stringResource(R.string.install_kind_downgrade)
    InstallKind.UPDATE -> {
        val installed = progress.installedVersionName ?: progress.installedVersionCode?.toString()
        val incoming = progress.versionName
        if (installed != null && incoming != null) {
            stringResource(R.string.install_kind_update, installed, incoming)
        } else {
            stringResource(R.string.install_kind_update_unknown)
        }
    }
}

@Composable
private fun stageLabel(stage: InstallStage): String = when (stage) {
    InstallStage.PREPARING -> stringResource(R.string.install_stage_preparing)
    InstallStage.SENDING -> stringResource(R.string.install_stage_sending)
    InstallStage.VERIFYING -> stringResource(R.string.install_stage_verifying)
    InstallStage.INSTALLING -> stringResource(R.string.install_stage_installing)
    InstallStage.DONE -> stringResource(R.string.install_stage_done)
    InstallStage.FAILED -> stringResource(R.string.install_stage_failed)
}

@Composable
private fun transferRate(progress: InstallProgress): String {
    val speed = stringResource(R.string.install_speed, formatBytes(progress.bytesPerSecond))
    val eta = progress.etaSeconds ?: return speed
    val left = if (eta < 60) {
        stringResource(R.string.install_eta_seconds, eta)
    } else {
        stringResource(R.string.install_eta_minutes, (eta + 59) / 60)
    }
    return "$speed · $left"
}

/**
 * Compact list of finished installs, newest first. Read-only and static: no
 * animation, so it is safe with reduced motion, and each row is one TalkBack stop.
 */
@Composable
internal fun InstallHistoryCard(
    records: List<InstallRecord>,
    modifier: Modifier = Modifier,
) {
    if (records.isEmpty()) return
    // Snapshot the clock once per list change instead of on every row.
    val nowMs = remember(records) { System.currentTimeMillis() }
    InfoCard(modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.transfer_recent_installs),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        records.forEach { record ->
            InstallHistoryRow(record = record, nowMs = nowMs)
        }
    }
}

@Composable
private fun InstallHistoryRow(record: InstallRecord, nowMs: Long) {
    val succeeded = record.succeeded
    val tint = if (succeeded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    val result = stringResource(
        if (succeeded) R.string.transfer_recent_installed else R.string.transfer_recent_failed
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {}
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (succeeded) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                record.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(R.string.transfer_recent_row, result, relativeInstallTime(record.finishedAtMs, nowMs)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun relativeInstallTime(finishedAtMs: Long, nowMs: Long): String {
    val age = installAge(nowMs, finishedAtMs)
    return when (age.unit) {
        InstallAgeUnit.JUST_NOW -> stringResource(R.string.transfer_recent_just_now)
        InstallAgeUnit.MINUTES -> stringResource(R.string.transfer_recent_minutes_ago, age.count)
        InstallAgeUnit.HOURS -> stringResource(R.string.transfer_recent_hours_ago, age.count)
        InstallAgeUnit.DAYS -> stringResource(R.string.transfer_recent_days_ago, age.count)
    }
}
