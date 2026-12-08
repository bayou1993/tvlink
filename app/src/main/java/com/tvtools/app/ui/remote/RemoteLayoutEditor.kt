package com.tvtools.app.ui.remote

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tvtools.app.R
import com.tvtools.app.data.QuickKeys
import com.tvtools.app.data.RemoteLayout
import com.tvtools.app.data.RemoteLayoutAttachment
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Per-TV remote customiser: column count, D-pad size, hidden sections,
 * one-handed dock and the order of the quick-key strip.
 *
 * Every change is pushed through [onPreview] so the sheet behind the dialog
 * updates live; [onSave] persists it for the current TV.
 */
@Composable
internal fun RemoteLayoutEditorDialog(
    layout: RemoteLayout,
    onPreview: (RemoteLayout) -> Unit,
    onDismiss: () -> Unit,
    onSave: (RemoteLayout) -> Unit,
    onAttachToDiagnostics: ((RemoteLayout) -> Unit)? = null,
    allowAttachmentActions: Boolean = true,
) {
    var draft by remember { mutableStateOf(layout) }
    var addMenuOpen by remember { mutableStateOf(false) }

    fun update(next: RemoteLayout) {
        draft = next
        onPreview(next)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(stringResource(R.string.remote_layout), fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.saved_for_this_tv),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 470.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(stringResource(R.string.remote_nav_preview), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                RemoteNavigationRow(draft, onSend = {})
                Spacer(Modifier.height(8.dp))
                LayoutSlider(
                    title = stringResource(R.string.remote_nav_key_height),
                    value = draft.navigationKeyHeight,
                    range = 48..72,
                    steps = 5,
                    onChange = { update(draft.copy(navigationKeyHeight = it)) },
                )
                LayoutSlider(
                    title = stringResource(R.string.remote_nav_key_spacing),
                    value = draft.navigationKeySpacing,
                    range = 4..16,
                    steps = 5,
                    onChange = { update(draft.copy(navigationKeySpacing = it)) },
                )

                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.remote_other_key_columns), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(1, 2, 3).forEachIndexed { index, columns ->
                        SegmentedButton(
                            selected = draft.columns == columns,
                            onClick = { update(draft.copy(columns = columns)) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = 3),
                        ) { Text("$columns") }
                    }
                }

                Spacer(Modifier.height(16.dp))
                LayoutSlider(
                    title = stringResource(R.string.d_pad_size),
                    value = draft.dpadSize,
                    range = 200..340,
                    steps = 6,
                    onChange = { update(draft.copy(dpadSize = it)) },
                )

                SettingSwitch(
                    title = stringResource(R.string.one_handed_mode),
                    subtitle = stringResource(R.string.dock_the_d_pad_at_the_bottom),
                    checked = draft.oneHanded,
                    onChange = { update(draft.copy(oneHanded = it)) },
                )
                SettingSwitch(
                    title = stringResource(R.string.expressive_shapes),
                    subtitle = stringResource(R.string.scalloped_dial_and_springy_press_feedback),
                    checked = draft.expressive,
                    onChange = { update(draft.copy(expressive = it)) },
                )

                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.show_on_the_remote), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                RemoteLayout.sections.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (id, label) ->
                            FilterChip(
                                selected = id !in draft.hidden,
                                onClick = {
                                    val hidden = if (id in draft.hidden) draft.hidden - id else draft.hidden + id
                                    update(draft.copy(hidden = hidden))
                                },
                                label = { Text(stringResource(label)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.quick_keys),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Box {
                        TextButton(onClick = { addMenuOpen = true }) {
                            Icon(Icons.Default.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(stringResource(R.string.add))
                        }
                        DropdownMenu(expanded = addMenuOpen, onDismissRequest = { addMenuOpen = false }) {
                            QuickKeys.catalog
                                .filterNot { it.id in draft.quickOrder }
                                .forEach { key ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(key.label)) },
                                        onClick = {
                                            addMenuOpen = false
                                            update(draft.copy(quickOrder = draft.quickOrder + key.id))
                                        },
                                    )
                                }
                        }
                    }
                }
                if (draft.quickOrder.isEmpty()) {
                    Text(
                        stringResource(R.string.no_quick_keys_add_a_few_for),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                draft.quickOrder.forEachIndexed { index, id ->
                    val key = QuickKeys.byId(id) ?: return@forEachIndexed
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(key.label), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = {
                                    if (index > 0) {
                                        val list = draft.quickOrder.toMutableList()
                                        val item = list.removeAt(index)
                                        list.add(index - 1, item)
                                        update(draft.copy(quickOrder = list))
                                    }
                                },
                                enabled = index > 0,
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.move_key_up, stringResource(key.label)), Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = {
                                    if (index < draft.quickOrder.lastIndex) {
                                        val list = draft.quickOrder.toMutableList()
                                        val item = list.removeAt(index)
                                        list.add(index + 1, item)
                                        update(draft.copy(quickOrder = list))
                                    }
                                },
                                enabled = index < draft.quickOrder.lastIndex,
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.move_key_down, stringResource(key.label)), Modifier.size(18.dp))
                            }
                            IconButton(onClick = {
                                update(draft.copy(quickOrder = draft.quickOrder - id))
                            }) {
                                Icon(Icons.Default.Close, stringResource(R.string.remove_quick_key, stringResource(key.label)), Modifier.size(16.dp))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { update(RemoteLayout()) },
                ) {
                    Icon(Icons.Default.RestartAlt, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.reset_to_default))
                }

                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                if (allowAttachmentActions) LayoutAttachmentActions(draft, onAttachToDiagnostics)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun LayoutAttachmentActions(
    draft: RemoteLayout,
    onAttachToDiagnostics: ((RemoteLayout) -> Unit)?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingExport by rememberSaveable { mutableStateOf<String?>(null) }
    var writing by remember { mutableStateOf(false) }
    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val snapshot = pendingExport
        pendingExport = null
        if (uri != null && snapshot != null) {
            writing = true
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    if (uri.scheme != ContentResolver.SCHEME_CONTENT) return@withContext false
                    try {
                        val authority = uri.authority?.substringAfterLast('@') ?: return@withContext false
                        if (authority.equals("${context.packageName}.fileprovider", ignoreCase = true) ||
                            authority.equals("${context.packageName}.update-files", ignoreCase = true) ||
                            context.checkUriPermission(
                                uri,
                                Process.myPid(),
                                Process.myUid(),
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            return@withContext false
                        }
                        context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                            output.write(snapshot.toByteArray(Charsets.UTF_8))
                        } != null
                    } catch (_: IOException) {
                        false
                    } catch (_: SecurityException) {
                        false
                    } catch (_: IllegalArgumentException) {
                        false
                    }
                }
                writing = false
                val message = if (saved) R.string.remote_attachment_saved else R.string.remote_attachment_save_failed
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val available = pendingExport == null && !writing

    Text(
        stringResource(R.string.remote_attachment_contents),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(
        enabled = available,
        onClick = {
            pendingExport = RemoteLayoutAttachment.encode(draft)
            try {
                createDocument.launch(RemoteLayoutAttachment.FILE_NAME)
            } catch (_: ActivityNotFoundException) {
                pendingExport = null
                Toast.makeText(context, R.string.remote_attachment_save_failed, Toast.LENGTH_SHORT).show()
            }
        },
    ) {
        Icon(Icons.Default.Save, null, Modifier.size(18.dp))
        Spacer(Modifier.size(6.dp))
        Text(stringResource(R.string.remote_attachment_save_file))
    }
    if (onAttachToDiagnostics != null) {
        Text(
            stringResource(R.string.remote_attachment_draft_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
            enabled = available,
            onClick = { onAttachToDiagnostics(draft) },
        ) {
            Icon(Icons.Default.AttachFile, null, Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text(stringResource(R.string.remote_attachment_add_to_report))
        }
    }
}

@Composable
private fun LayoutSlider(title: String, value: Int, range: IntRange, steps: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Spacer(Modifier.size(8.dp))
        Text(stringResource(R.string.number_dp, value), style = MaterialTheme.typography.labelMedium)
    }
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.roundToInt()) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        steps = steps,
        modifier = Modifier.semantics { contentDescription = title },
    )
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}
