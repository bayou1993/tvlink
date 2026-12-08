package com.tvtools.app.ui.diagnostics

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.R
import kotlinx.coroutines.launch

private const val BUG_REPORT_PAGE =
    "https://github.com/Avithegod2010/TV-Tools/issues/new?template=bug_report.yml"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticReportScreen(onBack: () -> Unit, layoutSnapshot: String? = null) {
    val model: DiagnosticReportModel = viewModel()
    val state by model.state.collectAsState()
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var includeLayout by rememberSaveable(layoutSnapshot) { mutableStateOf(false) }
    val idle = state.phase == DiagnosticExportPhase.Idle
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        model.addAttachments(it)
    }
    val archivePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
        model.saveArchive(it)
    }

    LaunchedEffect(state.phase) {
        if (state.phase == DiagnosticExportPhase.Ready && model.beginChoosing()) {
            try {
                archivePicker.launch("TV-Tools-diagnostics.zip")
            } catch (_: RuntimeException) {
                model.chooserUnavailable()
            }
        }
    }
    LaunchedEffect(state.message) {
        state.message?.let { id ->
            snackbar.showSnackbar(context.getString(id))
            model.messageShown(id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.diagnostic_attachment_report_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxWidth().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.diagnostic_attachment_local_help))

                Text(
                    stringResource(R.string.diagnostic_attachment_preview),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                val report = state.report
                when {
                    report != null -> Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(
                            text = report,
                            modifier = Modifier.heightIn(max = 240.dp)
                                .verticalScroll(rememberScrollState()).padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    state.reportReadFailed -> {
                        Text(stringResource(R.string.diagnostic_attachment_report_unavailable))
                        TextButton(onClick = model::loadReport) { Text(stringResource(R.string.retry)) }
                    }
                    else -> LinearProgressIndicator(Modifier.fillMaxWidth())
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = state.includeSystemLog,
                            enabled = idle,
                            role = Role.Checkbox,
                            onValueChange = model::setIncludeSystemLog,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = state.includeSystemLog, onCheckedChange = null, enabled = idle)
                    Column(Modifier.padding(start = 4.dp)) {
                        Text(stringResource(R.string.diagnostics_225_include_log))
                        Text(
                            stringResource(R.string.diagnostics_225_include_log_detail),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Text(
                    stringResource(R.string.diagnostics_225_private_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Button(
                    onClick = {
                        val text = state.report ?: return@Button
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(
                                android.content.Intent.EXTRA_SUBJECT,
                                context.getString(R.string.diagnostics_225_subject),
                            )
                            putExtra(android.content.Intent.EXTRA_TEXT, text)
                        }
                        try {
                            context.startActivity(
                                android.content.Intent.createChooser(
                                    send,
                                    context.getString(R.string.diagnostics_225_share_chooser),
                                ),
                            )
                        } catch (_: android.content.ActivityNotFoundException) {
                            scope.launch {
                                snackbar.showSnackbar(
                                    context.getString(R.string.diagnostics_225_share_failed),
                                )
                            }
                        }
                    },
                    enabled = state.report != null && idle,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Text(
                        stringResource(R.string.diagnostics_225_share),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }

                if (layoutSnapshot != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(
                                value = includeLayout,
                                enabled = idle,
                                role = Role.Checkbox,
                                onValueChange = { includeLayout = it },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = includeLayout, onCheckedChange = null, enabled = idle)
                        Text(stringResource(R.string.diagnostic_attachment_include_layout))
                    }
                }

                Text(
                    stringResource(R.string.diagnostic_attachment_files),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.diagnostic_attachment_limits),
                    style = MaterialTheme.typography.bodySmall,
                )
                state.attachments.forEach { attachment ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(attachment.name, modifier = Modifier.weight(1f))
                        IconButton(onClick = { model.remove(attachment) }, enabled = idle) {
                            Icon(
                                Icons.Filled.Close,
                                stringResource(R.string.diagnostic_attachment_remove, attachment.name),
                            )
                        }
                    }
                }
                OutlinedButton(
                    enabled = idle && state.attachments.size < MAX_DIAGNOSTIC_ATTACHMENTS,
                    onClick = {
                        try {
                            documentPicker.launch(arrayOf("*/*"))
                        } catch (_: RuntimeException) {
                            scope.launch {
                                snackbar.showSnackbar(context.getString(R.string.diagnostic_attachment_picker_failed))
                            }
                        }
                    },
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.AttachFile, contentDescription = null)
                        Text(stringResource(R.string.diagnostic_attachment_add))
                    }
                }

                if (!idle) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.diagnostic_attachment_working))
                }

                RedactionSummaryCard(includeLayoutOption = layoutSnapshot != null)

                Button(
                    onClick = { model.prepareArchive(layoutSnapshot.takeIf { includeLayout }) },
                    enabled = idle && report != null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.diagnostic_attachment_save))
                }
                TextButton(
                    enabled = idle,
                    onClick = {
                        try {
                            links.openUri(BUG_REPORT_PAGE)
                        } catch (_: RuntimeException) {
                            scope.launch {
                                snackbar.showSnackbar(context.getString(R.string.diagnostic_attachment_browser_failed))
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.diagnostic_attachment_open_issue))
                }
            }
        }
    }
}

/**
 * Export-time privacy summary: states what the ZIP contains, what the report
 * never includes, and the one thing the user must check themselves (attachments).
 * It only describes the existing redaction — it changes nothing about it.
 */
@Composable
private fun RedactionSummaryCard(includeLayoutOption: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                stringResource(R.string.conn_diag_review_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.conn_diag_included_title),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                stringResource(R.string.conn_diag_included_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                stringResource(R.string.conn_diag_stripped_title),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                stringResource(R.string.conn_diag_stripped_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            if (includeLayoutOption) {
                Text(
                    stringResource(R.string.conn_diag_layout_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            Text(
                stringResource(R.string.conn_diag_attachments_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                stringResource(R.string.conn_diag_share_note),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}
