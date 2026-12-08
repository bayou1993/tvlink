package com.tvtools.app.ui.apps

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.R
import com.tvtools.app.data.TvApp
import com.tvtools.app.ui.common.formatBytes
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun AppsTab(
    deviceName: String,
    onOpenBackups: () -> Unit,
    guest: Boolean = false,
    viewModel: AppsViewModel = viewModel(),
) {
    val ui by viewModel.ui.collectAsState()
    val undo by viewModel.undo.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val reportLabel = stringResource(R.string.diagnostics_225_report_action)
    var pendingAction by remember(deviceName, guest) { mutableStateOf<DestructiveAppRequest?>(null) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            val result = snackbar.showSnackbar(
                message = message,
                actionLabel = reportLabel,
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                com.tvtools.app.AppServices.requestReport()
            }
        }
    }

    // One undo at a time: a new action replaces the pending snackbar instead of stacking.
    val undoLabel = stringResource(R.string.undo)
    val undoMessage = undo?.let {
        stringResource(
            if (it.reEnable) R.string.app_disabled_undo else R.string.app_enabled_undo,
            it.label,
        )
    }
    LaunchedEffect(undo) {
        val action = undo ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = undoMessage ?: action.label,
            actionLabel = undoLabel,
            withDismissAction = true,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoLast() else viewModel.dismissUndo()
    }

    // Sizes, running state and icons all arrive behind the listing. Only the rows that are
    // really on screen ask for icon work, so a 150-app TV never starts 150 APK pulls.
    val visibleApps = ui.visible
    val listState = rememberLazyListState()
    LaunchedEffect(listState, visibleApps) {
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo
                .mapNotNull { item -> visibleApps.getOrNull(item.index) }
        }
            .distinctUntilChanged()
            .collect { onScreen -> viewModel.requestIcons(onScreen) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (ui.selection.isNotEmpty()) {
                    Text(
                        stringResource(R.string.items_selected, ui.selection.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::selectAll) { Text(stringResource(R.string.select_all)) }
                    TextButton(onClick = viewModel::clearSelection) {
                        Text(stringResource(R.string.clear_selection))
                    }
                } else {
                    Text(
                        stringResource(R.string.installed_apps),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (ui.iconsTotal > 0 && ui.iconsLoaded < ui.iconsTotal) {
                        Text(
                            stringResource(R.string.app_icons_loaded, ui.iconsLoaded, ui.iconsTotal),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    IconButton(onClick = onOpenBackups, enabled = !guest) {
                        Icon(
                            Icons.Default.Folder,
                            contentDescription = stringResource(if (guest) R.string.guest_backups_hidden else R.string.app_backups),
                            tint = if (guest) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (ui.selection.isNotEmpty() && !guest) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = viewModel::backupSelected) { Text(stringResource(R.string.backup)) }
                    TextButton(onClick = viewModel::downloadSelectedApks) { Text(stringResource(R.string.download_apks)) }
                    TextButton(onClick = viewModel::backupDataSelected) { Text(stringResource(R.string.data)) }
                    TextButton(onClick = viewModel::forceStopSelected) { Text(stringResource(R.string.stop)) }
                    DestructiveAppAction.entries.forEach { action ->
                        TextButton(onClick = { pendingAction = viewModel.prepareDestructiveAction(action) }) {
                            Text(stringResource(action.label))
                        }
                    }
                }
            }

            ui.busyLabel?.let { label ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(label, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }

            OutlinedTextField(
                value = ui.search,
                onValueChange = viewModel::setSearch,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp),
                placeholder = { Text(stringResource(R.string.manager_search_apps)) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (ui.search.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearch("") }) {
                            Icon(Icons.Default.Clear, stringResource(R.string.clear_search))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(50),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                var sortMenu by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { sortMenu = true }) {
                        Text(
                            stringResource(R.string.manager_sort_title, stringResource(ui.sort.labelRes())),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        AppSort.entries.forEach { option ->
                            DropdownMenuItem(
                                modifier = Modifier.semantics { selected = option == ui.sort },
                                text = { Text(stringResource(option.labelRes())) },
                                trailingIcon = {
                                    if (option == ui.sort) Icon(Icons.Default.Check, contentDescription = null)
                                },
                                onClick = {
                                    sortMenu = false
                                    viewModel.setSort(option)
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.width(4.dp))
                FilterChip(
                    selected = ui.onlyRunning,
                    onClick = viewModel::toggleRunning,
                    label = { Text(stringResource(R.string.running_apps)) },
                )
                Spacer(Modifier.weight(1f))
                if (!ui.loading) {
                    val shown = visibleApps
                    Text(
                        pluralStringResource(
                            R.plurals.manager_apps_summary,
                            shown.size,
                            shown.size,
                            formatBytes(shown.sumOf { it.sizeBytes }),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            when {
                ui.loading -> com.tvtools.app.ui.common.LoadingRow(stringResource(R.string.loading_apps))
                visibleApps.isEmpty() && ui.filtering -> {
                    val searching = ui.search.isNotBlank()
                    CompactEmptyState(
                        message = stringResource(
                            if (searching) R.string.manager_no_matching_apps else R.string.manager_no_running_apps
                        ),
                        actionLabel = stringResource(
                            if (searching) R.string.clear_search else R.string.manager_show_all_apps
                        ),
                        onAction = {
                            if (searching) viewModel.setSearch("") else viewModel.toggleRunning()
                        },
                    )
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                ) {
                    items(visibleApps, key = { it.packageName }) { app ->
                        AppRow(
                            app = app,
                            busy = ui.busyPkg == app.packageName,
                            selected = app.packageName in ui.selection,
                            selecting = ui.selection.isNotEmpty(),
                            onClick = {
                                if (ui.selection.isNotEmpty()) viewModel.toggleSelection(app.packageName)
                                else viewModel.launch(app)
                            },
                            onLongClick = { if (!guest) viewModel.toggleSelection(app.packageName) },
                            onAction = { action ->
                                val destructive = when (action) {
                                    AppAction.UNINSTALL -> DestructiveAppAction.Uninstall
                                    AppAction.CLEAR_DATA -> DestructiveAppAction.ClearData
                                    AppAction.TOGGLE -> DestructiveAppAction.Disable.takeIf { app.enabled }
                                    else -> null
                                }
                                if (destructive != null) {
                                    if (!guest) pendingAction = viewModel.prepareDestructiveAction(destructive, app)
                                } else {
                                    handleAction(action, app, viewModel)
                                }
                            },
                            onVisible = { viewModel.ensureDetails(app) },
                            guest = guest,
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }

        SnackbarHost(hostState = snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }

    pendingAction?.let { request ->
        val target = request.selection.device
        val address = if (':' in target.host) "[${target.host}]:${target.port}" else "${target.host}:${target.port}"
        val app = request.apps.singleOrNull()
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(stringResource(request.action.label)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.app_action_tv_target, deviceName.ifBlank { target.host }))
                    Text(address)
                    Text(app?.let { it.label ?: it.packageName } ?: stringResource(R.string.items_selected, request.apps.size))
                    if (request.action == DestructiveAppAction.ClearData) {
                        Text(stringResource(R.string.app_action_clear_data_effect))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingAction = null
                    viewModel.confirmDestructiveAction(request)
                }) { Text(stringResource(request.action.label)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

private enum class AppAction { LAUNCH, UNINSTALL, DOWNLOAD, FORCE_STOP, CLEAR_DATA, PERMISSIONS, TOGGLE, LOAD_ICON }

/** Label for the sort menu entries. */
private fun AppSort.labelRes(): Int = when (this) {
    AppSort.NAME -> R.string.manager_sort_by_name
    AppSort.SIZE -> R.string.manager_sort_by_size
    AppSort.UPDATED -> R.string.manager_sort_by_updated
}

/** Compact "nothing to show" block with an optional one-tap escape (e.g. clear the search). */
@Composable
private fun CompactEmptyState(message: String, actionLabel: String?, onAction: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 28.dp),
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null) {
            TextButton(onClick = onAction, modifier = Modifier.padding(top = 4.dp)) {
                Text(actionLabel)
            }
        }
    }
}

private fun handleAction(action: AppAction, app: TvApp, vm: AppsViewModel) {
    when (action) {
        AppAction.LAUNCH -> vm.launch(app)
        AppAction.DOWNLOAD -> vm.downloadApk(app)
        AppAction.FORCE_STOP -> vm.forceStop(app)
        AppAction.PERMISSIONS -> vm.openOnTv(app)
        AppAction.TOGGLE -> vm.enable(app)
        AppAction.LOAD_ICON -> vm.loadIconNow(app)
        AppAction.UNINSTALL, AppAction.CLEAR_DATA -> Unit
    }
}

@Composable
private fun AppRow(
    app: TvApp,
    busy: Boolean,
    selected: Boolean,
    selecting: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onAction: (AppAction) -> Unit,
    onVisible: () -> Unit,
    guest: Boolean,
) {
    LaunchedEffect(app.packageName) { onVisible() }
    // Sizes stream in after the listing, so an unknown one says so instead of showing "0 B".
    val sizeText = if (app.sizeBytes > 0L) {
        formatBytes(app.sizeBytes)
    } else {
        stringResource(R.string.apps_225_size_pending)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.surface
            )
            .pointerInput(app.packageName, selecting) {
                detectTapGestures(onTap = { onClick() }, onLongPress = { onLongClick() })
            }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Checkbox(checked = selected, onCheckedChange = { onClick() })
            Spacer(Modifier.width(2.dp))
        }
        AppIcon(app)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                app.label ?: app.packageName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    if (!app.versionName.isNullOrBlank()) {
                        append(app.versionName)
                        append("  •  ")
                    }
                    append(sizeText)
                    if (app.isSystemApp) append("  •  system")
                    if (!app.enabled) append("  •  disabled")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                strokeCap = StrokeCap.Round,
            )
        } else {
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.actions))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.launch)) }, onClick = { menuOpen = false; onAction(AppAction.LAUNCH) })
                    if (guest) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.permissions_on_tv)) }, onClick = { menuOpen = false; onAction(AppAction.PERMISSIONS) })
                    } else {
                    if (!app.isSystemApp) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.uninstall)) }, onClick = { menuOpen = false; onAction(AppAction.UNINSTALL) })
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.download_apk)) }, onClick = { menuOpen = false; onAction(AppAction.DOWNLOAD) })
                    if (app.iconPath == null) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.load_icon)) }, onClick = { menuOpen = false; onAction(AppAction.LOAD_ICON) })
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.force_stop)) }, onClick = { menuOpen = false; onAction(AppAction.FORCE_STOP) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.clear_data)) }, onClick = { menuOpen = false; onAction(AppAction.CLEAR_DATA) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.permissions_on_tv)) }, onClick = { menuOpen = false; onAction(AppAction.PERMISSIONS) })
                    DropdownMenuItem(
                        text = { Text(if (app.enabled) stringResource(R.string.disable) else stringResource(R.string.enable)) },
                        onClick = { menuOpen = false; onAction(AppAction.TOGGLE) },
                    )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppIcon(app: TvApp) {
    val iconPath = app.iconPath
    val bitmap = remember(iconPath) {
        iconPath?.let { BitmapFactory.decodeFile(it)?.asImageBitmap() }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp)),
        )
    } else {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    (app.label ?: app.packageName).take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
