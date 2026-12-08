package com.tvtools.app.ui.tools

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.TvToolsApp
import com.tvtools.app.ui.common.InfoCard
import com.tvtools.app.ui.common.rememberHaptics
import kotlinx.coroutines.launch
import java.io.IOException

@Composable
fun ToolsTab(
    deviceName: String,
    onOpenFiles: () -> Unit,
    onOpenMirror: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenMusic: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenLab: (String) -> Unit,
    onOpenApps: () -> Unit,
    onOpenShell: () -> Unit,
    onOpenTweaksTab: () -> Unit = {},
    viewModel: ToolsViewModel = viewModel(),
) {
    val ui by viewModel.ui.collectAsState()
    val uploadPath by viewModel.uploadPath.collectAsState()
    val folderBrowser by viewModel.folderBrowser.collectAsState()
    // Keep the phone awake through copy/push/pm install so the session cannot idle out.
    val hostView = LocalView.current
    val installing = ui.install?.stage in setOf(
        InstallStage.PREPARING,
        InstallStage.SENDING,
        InstallStage.VERIFYING,
        InstallStage.INSTALLING,
    )
    DisposableEffect(installing) {
        hostView.keepScreenOn = installing
        onDispose { hostView.keepScreenOn = false }
    }
    val phoneApps by viewModel.phoneApps.collectAsState()
    val phoneAppsLoading by viewModel.phoneAppsLoading.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val installHistory by viewModel.installHistory.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val reportLabel = stringResource(R.string.diagnostics_225_report_action)
    val context = TvToolsApp.instance
    val haptics = rememberHaptics()
    val pickerScope = rememberCoroutineScope()

    var showPhoneApps by remember { mutableStateOf(false) }
    var showUploadOptions by remember { mutableStateOf(false) }
    var showRecordDialog by remember { mutableStateOf(false) }
    var showAllFeatures by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            val result = snackbar.showSnackbar(
                message = message,
                actionLabel = reportLabel,
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) AppServices.requestReport()
        }
    }
    LaunchedEffect(deviceName) { viewModel.setDevice(deviceName) }

    val apkPicker = rememberLauncherForActivityResult(ApkDocumentPicker()) { uri ->
        uri?.let(viewModel::onApkDocumentSelected)
    }
    val legacyApkPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(viewModel::installApk)
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { viewModel.uploadFiles(listOf(it)) }
    }
    val multiPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris -> if (uris.isNotEmpty()) viewModel.uploadFiles(uris) }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> uri?.let(viewModel::uploadFolder) }

    fun openTool(tool: ToolDef) {
        when (tool.id) {
            "install" -> pickerScope.launch {
                val initialUri = try {
                    AppServices.prefs.loadLastApkDocument()
                } catch (_: IOException) {
                    null
                }
                try {
                    apkPicker.launch(initialUri)
                } catch (_: ActivityNotFoundException) {
                    legacyApkPicker.launch("*/*")
                }
            }
            "upload" -> filePicker.launch("*/*")
            "files" -> onOpenFiles()
            "apps" -> onOpenApps()
            "shell" -> onOpenShell()
            "cache" -> viewModel.clearCache()
            "mirror" -> onOpenMirror()
            "storage" -> onOpenStorage()
            "music" -> onOpenMusic()
            "record" -> showRecordDialog = true
            "gallery" -> onOpenGallery()
            "status" -> onOpenTweaksTab()
            else -> tool.labRoute?.let(onOpenLab)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.quick_tools),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(R.string.pick_the_tools_you_use_most),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { showAllFeatures = true }) { Text(stringResource(R.string.all_features)) }
            }

            val quickTools = favorites.mapNotNull(ToolCatalog::byId)
            if (quickTools.isEmpty()) {
                InfoCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.your_quick_grid_is_empty), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.open_all_features_and_tap_the_star),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { showAllFeatures = true }) { Text(stringResource(R.string.choose_tools)) }
                }
            } else {
                // Grid is the pinned tools plus a trailing "Add more" tile; null marks it.
                val gridItems: List<ToolDef?> = quickTools + listOf(null)
                gridItems.chunked(2).forEach { pair ->
                    // Intrinsic height keeps "Add more" and every pinned tile in a row equal.
                    Row(
                        modifier = Modifier.height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { tool ->
                            if (tool == null) {
                                AddMoreTile(
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    onClick = { haptics(); showAllFeatures = true },
                                )
                            } else {
                                ToolAction(
                                    title = stringResource(tool.title),
                                    icon = { Icon(tool.icon, null) },
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    onClick = { openTool(tool) },
                                    onLongClick = when (tool.id) {
                                        "install" -> ({
                                            viewModel.loadPhoneApps()
                                            showPhoneApps = true
                                        })
                                        "upload" -> ({ showUploadOptions = true })
                                        else -> null
                                    },
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            ui.install?.let { progress ->
                InstallProgressCard(
                    progress = progress,
                    canRetry = ui.canRetryInstall,
                    onRetry = viewModel::retryInstall,
                    onDismiss = viewModel::dismissInstallStatus,
                    onCancel = viewModel::cancelInstall,
                )
            }

            InstallHistoryCard(records = installHistory)

            ui.busyLabel?.let { label ->
                InfoCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            strokeCap = StrokeCap.Round,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (ui.progress >= 0f) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { ui.progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            InfoCard(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.screenshot),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
                val shot = ui.screenshot
                when {
                    ui.screenshotLoading -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeCap = StrokeCap.Round)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.capturing))
                    }
                    shot != null -> {
                        Image(
                            bitmap = shot,
                            contentDescription = stringResource(R.string.tv_screenshot),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                        Spacer(Modifier.height(12.dp))
                        ActionButton(stringResource(R.string.refresh), { Icon(Icons.Default.Refresh, null, Modifier.size(18.dp)) }) {
                            viewModel.takeScreenshot()
                        }
                        Spacer(Modifier.height(8.dp))
                        ActionButton(stringResource(R.string.share), { Icon(Icons.Default.Share, null, Modifier.size(18.dp)) }) {
                            shareScreenshot(context, viewModel)
                        }
                        Spacer(Modifier.height(8.dp))
                        ActionButton(stringResource(R.string.download), { Icon(Icons.Default.Download, null, Modifier.size(18.dp)) }) {
                            viewModel.saveScreenshotToDownloads()
                        }
                    }
                    else -> Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(52.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.PhotoLibrary, null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(stringResource(R.string.no_screenshot_yet), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.nothing_is_captured_in_the_background_the),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                        ActionButton(stringResource(R.string.take_screenshot), { Icon(Icons.Default.Refresh, null, Modifier.size(18.dp)) }) {
                            viewModel.takeScreenshot()
                        }
                    }
                }
            }

            Text(
                stringResource(R.string.screenshots_are_saved_on_this_phone_only),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            Spacer(Modifier.height(96.dp))
        }

        SnackbarHost(hostState = snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }

    if (showAllFeatures) {
        AllFeaturesSheet(
            selected = favorites,
            onToggle = viewModel::toggleFavorite,
            onOpen = { tool ->
                showAllFeatures = false
                openTool(tool)
            },
            onSelectAll = viewModel::selectAllFavorites,
            onReset = viewModel::resetFavorites,
            onDismiss = { showAllFeatures = false },
        )
    }

    if (showPhoneApps) {
        PhoneAppsDialog(
            apps = phoneApps,
            loading = phoneAppsLoading,
            onDismiss = { showPhoneApps = false },
            onPick = { item ->
                showPhoneApps = false
                viewModel.installPhoneApp(item)
            },
        )
    }

    if (showUploadOptions) {
        AlertDialog(
            onDismissRequest = { showUploadOptions = false },
            title = { Text(stringResource(R.string.upload_to_tv)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.upload_destination_label, uploadPath),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = {
                            showUploadOptions = false
                            viewModel.openUploadDestination()
                        },
                    ) { Text(stringResource(R.string.upload_destination_change)) }
                    Button(
                        onClick = { showUploadOptions = false; multiPicker.launch("*/*") },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.pick_multiple_files)) }
                    Button(
                        onClick = { showUploadOptions = false; folderPicker.launch(null) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.pick_a_folder)) }
                }
            },
            confirmButton = { TextButton(onClick = { showUploadOptions = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    folderBrowser?.let { state ->
        UploadDestinationDialog(
            state = state,
            onBrowse = viewModel::browseUploadFolder,
            onUse = viewModel::useUploadFolder,
            onCreate = viewModel::createUploadFolder,
            onDismiss = viewModel::closeUploadDestination,
        )
    }

    if (showRecordDialog) {
        ScreenRecordDialog(
            onDismiss = { showRecordDialog = false },
            onStart = { seconds ->
                showRecordDialog = false
                viewModel.screenRecord(seconds)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllFeaturesSheet(
    selected: List<String>,
    onToggle: (String) -> Unit,
    onOpen: (ToolDef) -> Unit,
    onSelectAll: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberHaptics()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val resources = LocalContext.current.resources
    val filtered = remember(query, LocalConfiguration.current) {
        ToolCatalog.all.filter { tool ->
            query.isBlank() ||
                resources.getString(tool.title).contains(query, ignoreCase = true) ||
                resources.getString(tool.subtitle).contains(query, ignoreCase = true) ||
                resources.getString(tool.category.label).contains(query, ignoreCase = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .heightIn(max = 640.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.all_features),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(R.string.tap_to_open_star_to_pin_on),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { haptics(); onReset() }) { Text(stringResource(R.string.reset)) }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.search_tools_and_labs)) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = false,
                    onClick = { haptics(); onSelectAll() },
                    label = { Text(stringResource(R.string.select_all)) },
                )
                Text(
                    stringResource(R.string.tools_pinned, selected.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f))

            if (filtered.isEmpty()) {
                Text(
                    stringResource(R.string.no_tool_matches, query),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                    ToolCategory.entries.forEach { category ->
                        val tools = filtered.filter { it.category == category }
                        if (tools.isEmpty()) return@forEach
                        item(key = "header-${category.name}") {
                            Text(
                                stringResource(category.label).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                            )
                        }
                        items(tools, key = { it.id }) { tool ->
                            ToolRow(
                                tool = tool,
                                pinned = tool.id in selected,
                                onOpen = { haptics(); onOpen(tool) },
                                onToggle = { haptics(); onToggle(tool.id) },
                            )
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun ToolRow(
    tool: ToolDef,
    pinned: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(tool.id) { detectTapGestures(onTap = { onOpen() }) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            modifier = Modifier.size(42.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    tool.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(tool.title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(tool.subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onToggle) {
            Icon(
                if (pinned) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = stringResource(if (pinned) R.string.unpin_quick_tool else R.string.pin_quick_tool),
                tint = if (pinned) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ToolAction(
    title: String,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    Card(
        modifier = modifier.pointerInput(onLongClick) {
            detectTapGestures(
                onTap = { haptics(); onClick() },
                onLongPress = { onLongClick?.let { haptics(); it() } },
            )
        },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        ),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            icon()
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            if (onLongClick != null) {
                Text(
                    stringResource(R.string.hold_for_more),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AddMoreTile(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    Card(
        onClick = { haptics(); onClick() },
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Icon(
                Icons.Default.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.tools_225_add_more),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.tools_225_add_more_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PhoneAppsDialog(
    apps: List<PhoneAppItem>,
    loading: Boolean,
    onDismiss: () -> Unit,
    onPick: (PhoneAppItem) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.install_a_phone_app_on_the_tv)) },
        text = {
            if (loading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.loading_phone_apps))
                }
            } else {
                LazyColumn(modifier = Modifier.height(380.dp)) {
                    items(apps, key = { it.packageName }) { item ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PhoneAppIcon(item)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                Text(
                                    item.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            TextButton(onClick = { onPick(item) }) { Text(stringResource(R.string.install)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun PhoneAppIcon(item: PhoneAppItem) {
    val bmp = remember(item.packageName) {
        item.icon?.let { runCatching { it.toBitmap(44, 44).asImageBitmap() }.getOrNull() }
    }
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)),
        )
    } else {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(36.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(item.label.take(1), color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

@Composable
private fun UploadDestinationDialog(
    state: FolderBrowserState,
    onBrowse: (String) -> Unit,
    onUse: () -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newFolder by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.upload_destination_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    state.path,
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(
                        onClick = {
                            onBrowse(state.path.substringBeforeLast('/', "/sdcard"))
                        },
                    ) { Text(stringResource(R.string.upload_destination_up)) }
                    listOf("/sdcard/Download", "/sdcard/Movies", "/sdcard/Pictures").forEach { path ->
                        TextButton(onClick = { onBrowse(path) }) {
                            Text(path.substringAfterLast('/'))
                        }
                    }
                }
                if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.error?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
                    items(state.folders, key = { it }) { folder ->
                        TextButton(
                            onClick = { onBrowse(state.path.trimEnd('/') + "/" + folder) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                folder,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newFolder,
                        onValueChange = { newFolder = it },
                        label = { Text(stringResource(R.string.upload_destination_new)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { onCreate(newFolder); newFolder = "" },
                        enabled = newFolder.isNotBlank(),
                    ) { Text(stringResource(R.string.upload_destination_create)) }
                }
            }
        },
        confirmButton = {
            Button(onClick = onUse) { Text(stringResource(R.string.upload_destination_use)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun ScreenRecordDialog(onDismiss: () -> Unit, onStart: (Int) -> Unit) {
    var seconds by remember { mutableStateOf(30) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.screen_record_tv)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.records_the_tv_screen_with_screenrecord_and),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60).forEach { s ->
                        FilterChip(
                            selected = seconds == s,
                            onClick = { seconds = s },
                            label = { Text(stringResource(R.string.duration_seconds, s)) },
                        )
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onStart(seconds) }) { Text(stringResource(R.string.start_recording)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ActionButton(text: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(50)) {
        icon()
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

private fun shareScreenshot(context: android.content.Context, viewModel: ToolsViewModel) {
    try {
        val file = viewModel.screenshotFile
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_screenshot)))
    } catch (_: Exception) {
    }
}
