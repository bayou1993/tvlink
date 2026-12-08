package com.tvtools.app.ui.home

import android.net.Uri
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.tvtools.app.BuildConfig
import com.tvtools.app.R
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.adb.ConnectionStatus
import com.tvtools.app.data.DeviceProto
import com.tvtools.app.data.NowPlaying
import com.tvtools.app.data.TvDevice
import com.tvtools.app.data.LocalNetworkPermission
import com.tvtools.app.ui.common.BrandMark
import com.tvtools.app.ui.common.EmptyState
import com.tvtools.app.ui.common.rememberHaptics
import com.tvtools.app.ui.theme.LocalReducedMotion

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    onConnected: (TvDevice) -> Unit,
    onOpenTool: (String) -> Unit = {},
    onOpenSetup: () -> Unit = {},
    sharedScope: androidx.compose.animation.SharedTransitionScope? = null,
    animatedScope: androidx.compose.animation.AnimatedContentScope? = null,
    viewModel: HomeViewModel = viewModel(),
) {
    val ui by viewModel.ui.collectAsState()
    val connectionStatus by viewModel.connectionStatus.collectAsState()
    val liveDevice by viewModel.liveDevice.collectAsState()
    val resources by viewModel.resources.collectAsState()
    val settings by com.tvtools.app.AppServices.settings.state.collectAsState()
    val guestMode = settings.guestMode
    val reducedMotion = LocalReducedMotion.current
    val snackbar = remember { SnackbarHostState() }
    val haptics = rememberHaptics()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val openConnectedDevice by rememberUpdatedState(onConnected)

    var pairingTarget by remember { mutableStateOf<TvDevice?>(null) }
    val uriHandler = LocalUriHandler.current
    val announcementScope = rememberCoroutineScope()
    LaunchedEffect(liveDevice) {
        if (liveDevice != null) viewModel.startResourcesPolling() else viewModel.stopResourcesPolling()
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.stopResourcesPolling() }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is HomeEvent.Connected -> {
                    lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
                    openConnectedDevice(event.device)
                }
                is HomeEvent.Error -> snackbar.showSnackbar(event.message)
                is HomeEvent.Message -> snackbar.showSnackbar(event.text)
                is HomeEvent.PairingRequested -> pairingTarget = event.device
                else -> {}
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshMacros()
    }

    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.initialConnection.collect { device ->
                if (viewModel.acceptInitialConnection(device)) openConnectedDevice(device)
            }
        }
    }

    DisposableEffect(viewModel) {
        viewModel.startDiscovery()
        onDispose { viewModel.stopDiscovery() }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!guestMode) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            TextButton(
                                onClick = { haptics(); onOpenTool("connect") },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.add_ip))
                            }
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                            HomeActionsMenu(
                                groups = listOf(
                                    HomeMenuGroup(
                                        R.string.home_menu_app,
                                        listOf(
                                            HomeMenuAction(R.string.setup_guide_title, Icons.Default.HelpOutline, onOpenSetup),
                                            HomeMenuAction(R.string.announcements_title, Icons.Default.Campaign) { onOpenTool("announcements") },
                                            HomeMenuAction(R.string.tweaks_title, Icons.Default.Tune) { onOpenTool("tweaks") },
                                            HomeMenuAction(R.string.about_release_notes_title, Icons.Default.History) { onOpenTool("release-notes") },
                                        ),
                                    ),
                                    HomeMenuGroup(
                                        R.string.home_menu_tvs,
                                        listOf(
                                            HomeMenuAction(R.string.add_device_by_ip, Icons.Default.Add) { onOpenTool("connect") },
                                            HomeMenuAction(R.string.rooms_groups, Icons.Default.Home) { onOpenTool("rooms") },
                                            HomeMenuAction(R.string.wake_reconnect, Icons.Default.PowerSettingsNew) { viewModel.wakeAndReconnect() },
                                            HomeMenuAction(R.string.wake_last_tv_wol_only, Icons.Default.PowerSettingsNew) { viewModel.wakeLastTv() },
                                            HomeMenuAction(R.string.connect_all_saved_tvs, Icons.Default.Refresh) { viewModel.connectAllSaved() },
                                            HomeMenuAction(R.string.share_tv_via_qr, Icons.Default.Share) { onOpenTool("qr") },
                                        ),
                                    ),
                                    HomeMenuGroup(
                                        R.string.home_menu_network,
                                        listOf(
                                            HomeMenuAction(R.string.connection_doctor, Icons.Default.Info) { onOpenTool("doctor") },
                                            HomeMenuAction(R.string.network_map, Icons.Default.Hub) { onOpenTool("netmap") },
                                            HomeMenuAction(R.string.mdns_service_browser, Icons.Default.Dns) { onOpenTool("mdns") },
                                            HomeMenuAction(R.string.hotspot_mode_no_router, Icons.Default.WifiTethering) { onOpenTool("hotspot") },
                                        ),
                                    ),
                                ),
                                onPress = { haptics() },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            Spacer(Modifier.height(28.dp))

            // Logo (animated in)
            var logoVisible by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { logoVisible = true }
            val logoScale by animateFloatAsState(
                targetValue = if (logoVisible || reducedMotion) 1f else 0.75f,
                animationSpec = if (reducedMotion) snap() else tween(450),
                label = "logo-scale",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = logoScale
                        scaleY = logoScale
                        alpha = logoScale
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrandMark(size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    if (BuildConfig.IS_BETA) {
                        if (guestMode) {
                            Text(
                                stringResource(R.string.about_beta_badge),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        } else {
                            AssistChip(
                                onClick = { haptics(); onOpenTool("release-notes") },
                                label = { Text(stringResource(R.string.about_beta_badge)) },
                                leadingIcon = { Icon(Icons.Default.Science, null, Modifier.size(16.dp)) },
                                border = null,
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    labelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    leadingIconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                ),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            val connectionMessage = when (connectionStatus) {
                ConnectionStatus.NO_NETWORK -> R.string.network_no_lan
                ConnectionStatus.NETWORK_CHANGED -> R.string.network_changed
                ConnectionStatus.RECONNECTING -> R.string.network_reconnecting
                ConnectionStatus.UNAVAILABLE -> R.string.network_tv_unreachable
                ConnectionStatus.AUTHORIZATION_REQUIRED -> R.string.network_authorization_needed
                else -> null
            }
            if (connectionMessage != null) {
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(stringResource(connectionMessage), style = MaterialTheme.typography.bodySmall)
                        if (connectionStatus == ConnectionStatus.UNAVAILABLE && ui.lastConnected != null) {
                            TextButton(onClick = viewModel::reconnectLast) {
                                Text(stringResource(R.string.network_reconnect))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            ui.heroDevice?.let { hero ->
                val heroHealth = heroHealthOf(hero, ui, connectionStatus, liveDevice)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (ui.pinnedHost == hero.host) stringResource(R.string.pinned_tv) else stringResource(R.string.last_connected),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (heroHealth != null) HeroHealthChip(heroHealth)
                }
                Spacer(Modifier.height(8.dp))
                val titleModifier: Modifier = if (sharedScope != null && animatedScope != null) {
                    with(sharedScope) {
                        Modifier.sharedElement(
                            rememberSharedContentState("device-title-${hero.name}"),
                            animatedScope,
                        )
                    }
                } else Modifier
                HeroDeviceCard(
                    device = hero,
                    connecting = ui.connectingTo?.host == hero.host,
                    pinned = ui.pinnedHost == hero.host,
                    showPreview = settings.homePreview,
                    thumbPath = if (settings.homePreview) {
                        viewModel.thumbFile(hero.host)?.takeIf { it.exists() }?.absolutePath
                    } else null,
                    previewBusy = ui.previewBusy,
                    nowPlaying = ui.nowPlaying,
                    titleModifier = titleModifier,
                    onConnect = { haptics(); viewModel.connect(hero) },
                    onRefresh = { haptics(); viewModel.refreshOverview(hero) },
                    onTogglePin = {
                        haptics()
                        viewModel.pinDevice(if (ui.pinnedHost == hero.host) null else hero.host)
                    },
                )
                Spacer(Modifier.height(20.dp))
            }

            resources?.let { snapshot ->
                DeviceResourcesCard(snapshot)
                Spacer(Modifier.height(16.dp))
            }

            // Quick actions only make sense while a TV session is live.
            val connectedName = liveDevice?.let { live ->
                ui.heroDevice?.takeIf { it.host == live.preferencesHost }?.name ?: live.preferencesHost
            }
            if (connectedName != null) {
                QuickActionsRow(
                    onRemote = { haptics(); onOpenTool("device/${Uri.encode(connectedName)}?tab=remote") },
                    onFiles = { haptics(); onOpenTool("files") },
                    onMirror = { haptics(); onOpenTool("mirror/${Uri.encode(connectedName)}") },
                    onApps = { haptics(); onOpenTool("device/${Uri.encode(connectedName)}?tab=apps") },
                )
                Spacer(Modifier.height(16.dp))
            }

            if (ui.savedDevices.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.my_tvs),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { haptics(); viewModel.connectAllSaved() },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                    ) {
                        Text(stringResource(R.string.check_all), style = MaterialTheme.typography.labelMedium)
                    }
                    Text(
                        stringResource(R.string.hold_pin_reorder_remove),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(ui.savedDevices, key = { _, it -> it.host }) { index, saved ->
                        SavedDeviceChip(
                            device = saved,
                            connecting = ui.connectingTo?.host == saved.host,
                            status = ui.batchStatus[saved.host],
                            pinned = ui.pinnedHost == saved.host,
                            canMoveLeft = index > 0,
                            canMoveRight = index < ui.savedDevices.lastIndex,
                            onClick = { haptics(); viewModel.connect(saved) },
                            onPin = {
                                viewModel.pinDevice(if (ui.pinnedHost == saved.host) null else saved.host)
                            },
                            onMoveLeft = { viewModel.moveSavedDevice(saved.host, -1) },
                            onMoveRight = { viewModel.moveSavedDevice(saved.host, 1) },
                            onRemove = { viewModel.removeSavedDevice(saved.host) },
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            if (ui.macros.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.pinned_macros),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { viewModel.refreshMacros() }) {
                        Text(stringResource(R.string.refresh), style = MaterialTheme.typography.labelMedium)
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ui.macros.take(8), key = { it.name }) { macro ->
                        MacroTile(macro = macro) {
                            haptics()
                            viewModel.runMacro(macro)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            LocalNetworkAccessCard()
            Spacer(Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(R.string.select_device),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (ui.scanning) {
                    if (reducedMotion) {
                        Icon(
                            Icons.Default.WifiTethering,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    } else {
                        RadarScan(Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                }
                IconButton(onClick = { viewModel.startDiscovery() }) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !ui.showAll,
                    onClick = { haptics(); viewModel.setShowAll(false) },
                    label = { Text(stringResource(R.string.android_tv_fire_tv)) },
                    leadingIcon = if (!ui.showAll) {
                        { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
                FilterChip(
                    selected = ui.showAll,
                    onClick = { haptics(); viewModel.setShowAll(true) },
                    label = { Text(stringResource(R.string.all)) },
                )
            }

            Text(
                stringResource(R.string.only_android_tv_fire_tv_devices_with),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(8.dp))

            // Plain Column inside the page's verticalScroll: no nested LazyColumn.
            // The key keeps card identity stable when discovery updates the list.
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ui.visibleDevices.forEach { device ->
                    key("${device.host}:${device.port}:${device.proto}:${device.pairing}") {
                        DeviceCard(
                            device = device,
                            connecting = ui.connectingTo?.host == device.host,
                            onClick = { haptics(); viewModel.connect(device) },
                        )
                    }
                }
                if (ui.scanning && ui.visibleDevices.isEmpty()) {
                    ScanningState(reducedMotion = reducedMotion)
                }
                if (!ui.scanning && ui.visibleDevices.isEmpty()) {
                    val noSaved = ui.savedDevices.isEmpty()
                    val discoveryFailed = ui.networkUnavailable || ui.mdnsFailed
                    val title = when {
                        ui.networkUnavailable -> R.string.home_discovery_no_network_title
                        ui.mdnsFailed -> R.string.home_discovery_mdns_failed_title
                        noSaved -> R.string.home_empty_no_saved_title
                        else -> R.string.home_empty_no_devices_title
                    }
                    val body = when {
                        ui.networkUnavailable -> R.string.home_discovery_no_network_body
                        ui.mdnsFailed -> R.string.home_discovery_mdns_failed_body
                        noSaved -> R.string.home_empty_no_saved_body
                        else -> R.string.home_empty_no_devices_body
                    }
                    EmptyState(
                        icon = if (noSaved && !discoveryFailed) Icons.Default.Tv else Icons.Default.WifiTethering,
                        title = stringResource(title),
                        body = stringResource(body),
                        actionLabel = stringResource(R.string.home_empty_add_by_ip),
                        onAction = { haptics(); onOpenTool("connect") },
                        secondaryActionLabel = stringResource(
                            if (discoveryFailed) R.string.home_discovery_connection_help
                            else R.string.home_empty_scan_again
                        ),
                        onSecondaryAction = if (discoveryFailed) {
                            { haptics(); onOpenSetup() }
                        } else {
                            { haptics(); viewModel.startDiscovery() }
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

        }
    }

    pairingTarget?.let { target ->
        PairingDialog(
            target = target,
            onDismiss = { pairingTarget = null },
            onPair = { host, port, code ->
                pairingTarget = null
                viewModel.pairThenConnect(host, port, code)
            },
        )
    }

}

@Composable
private fun SavedDeviceChip(
    device: TvDevice,
    connecting: Boolean,
    status: BatchState?,
    pinned: Boolean,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onRemove: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
            ),
            modifier = Modifier
                .width(190.dp)
                .pointerInput(device.host) {
                    detectTapGestures(onTap = { onClick() }, onLongPress = { menuOpen = true })
                },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.Tv, null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        device.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Text(
                        formatEndpoint(device.host, device.port),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (pinned) {
                    Icon(
                        Icons.Default.PushPin,
                        stringResource(R.string.pinned),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                } else if (connecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        strokeCap = StrokeCap.Round,
                    )
                } else if (status != null) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                when (status) {
                                    BatchState.ONLINE -> MaterialTheme.colorScheme.primary
                                    BatchState.CHECKING -> MaterialTheme.colorScheme.tertiary
                                    BatchState.OFFLINE -> MaterialTheme.colorScheme.outline
                                }
                            )
                    )
                }
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(if (pinned) stringResource(R.string.unpin_from_dashboard) else stringResource(R.string.pin_to_dashboard)) },
                leadingIcon = { Icon(Icons.Default.PushPin, null) },
                onClick = { menuOpen = false; onPin() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.move_left)) },
                enabled = canMoveLeft,
                onClick = { menuOpen = false; onMoveLeft() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.move_right)) },
                enabled = canMoveRight,
                onClick = { menuOpen = false; onMoveRight() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.remove_from_saved_tvs)) },
                onClick = { menuOpen = false; onRemove() },
            )
        }
    }
}

@Composable
private fun HeroDeviceCard(
    device: TvDevice,
    connecting: Boolean,
    pinned: Boolean,
    showPreview: Boolean,
    thumbPath: String?,
    previewBusy: Boolean,
    nowPlaying: NowPlaying?,
    titleModifier: Modifier,
    onConnect: () -> Unit,
    onRefresh: () -> Unit,
    onTogglePin: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            if (showPreview) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 184.dp)
                ) {
                    val thumb = thumbPath?.let { path ->
                        remember(path, java.io.File(path).lastModified()) {
                            android.graphics.BitmapFactory.decodeFile(path)
                        }
                    }
                    if (thumb != null) {
                        androidx.compose.foundation.Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = stringResource(R.string.live_preview_of_device, device.name),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    androidx.compose.ui.graphics.Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                            MaterialTheme.colorScheme.secondaryContainer,
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Default.Tv,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(64.dp),
                            )
                        }
                    }
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    listOf(androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.68f))
                                )
                            )
                    )
                    HeroDeviceDetails(
                        device = device,
                        nowPlaying = nowPlaying,
                        titleModifier = titleModifier,
                        titleColor = Color.White,
                        detailColor = Color.White.copy(alpha = .82f),
                        modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
                    )
                    if (pinned) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Default.PushPin,
                                    contentDescription = null,
                                    tint = androidx.compose.ui.graphics.Color.White,
                                    modifier = Modifier.size(13.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    stringResource(R.string.pinned),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = androidx.compose.ui.graphics.Color.White,
                                )
                            }
                        }
                    }
                    if (previewBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(30.dp),
                            strokeWidth = 2.5.dp,
                            color = androidx.compose.ui.graphics.Color.White,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Icon(
                            Icons.Default.Tv,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(44.dp).padding(10.dp),
                        )
                    }
                    HeroDeviceDetails(
                        device = device,
                        nowPlaying = nowPlaying,
                        titleModifier = titleModifier,
                        titleColor = MaterialTheme.colorScheme.onSurface,
                        detailColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onConnect) {
                    if (connecting) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Tv, null, Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.connect))
                }
                Spacer(Modifier.weight(1f))
                if (showPreview) {
                    TextButton(onClick = onRefresh, enabled = !previewBusy) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (previewBusy) stringResource(R.string.refreshing) else stringResource(R.string.preview))
                    }
                }
                IconButton(onClick = onTogglePin) {
                    Icon(
                        Icons.Default.PushPin,
                        contentDescription = if (pinned) stringResource(R.string.unpin_this_tv) else stringResource(R.string.pin_this_tv_to_the_dashboard),
                        tint = if (pinned) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroDeviceDetails(
    device: TvDevice,
    nowPlaying: NowPlaying?,
    titleModifier: Modifier,
    titleColor: Color,
    detailColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            device.name,
            modifier = titleModifier,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = titleColor,
        )
        val endpoint = formatEndpoint(device.host, device.port)
        val address = if (device.pairing) {
            "$endpoint  •  ${stringResource(R.string.home_pairing_device)}"
        } else endpoint
        Text(address, style = MaterialTheme.typography.bodySmall, color = detailColor)
        if (nowPlaying != null && nowPlaying.title.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = detailColor,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    listOfNotNull(nowPlaying.title, nowPlaying.artist.takeIf { it.isNotBlank() })
                        .joinToString(" — "),
                    style = MaterialTheme.typography.labelSmall,
                    color = detailColor,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MacroTile(
    macro: com.tvtools.app.data.Macro,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .width(150.dp)
            .height(78.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(
                Icons.Default.Bolt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Text(
                macro.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DeviceCard(
    device: TvDevice,
    connecting: Boolean,
    thumbPath: String? = null,
    titleModifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val thumb = thumbPath?.let { path ->
                // Key on mtime so a fresh explicit screenshot replaces the old thumb.
                remember(path, java.io.File(path).lastModified()) {
                    android.graphics.BitmapFactory.decodeFile(path)
                }
            }
            if (thumb != null) {
                androidx.compose.foundation.Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier
                        .width(64.dp)
                        .height(38.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else {
                TvIcon()
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    device.name,
                    modifier = titleModifier,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                val endpoint = formatEndpoint(device.host, device.port)
                val connectionLabel = when {
                    device.pairing -> stringResource(R.string.home_pairing_device)
                    device.proto == DeviceProto.TLS -> stringResource(R.string.wireless_debugging)
                    else -> null
                }
                Text(
                    if (connectionLabel == null) endpoint else "$endpoint  •  $connectionLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (connecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    strokeCap = StrokeCap.Round,
                )
            } else {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RadarScan(modifier: Modifier = Modifier) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "radar")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(1500, easing = androidx.compose.animation.core.LinearEasing)
        ),
        label = "radar-progress",
    )
    val color = MaterialTheme.colorScheme.primary
    androidx.compose.foundation.Canvas(modifier) {
        repeat(3) { i ->
            val p = ((progress + i / 3f) % 1f)
            drawCircle(
                color = color.copy(alpha = (1f - p) * 0.55f),
                radius = size.minDimension / 2f * p,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
            )
        }
    }
}

@Composable
private fun TvIcon() {
    Icon(
        imageVector = Icons.Default.Tv,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(26.dp),
    )
}

/** Small pill describing whether the hero TV is reachable right now. */
private enum class HeroHealth { CONNECTED, RECONNECTING, OFFLINE }

/**
 * Maps existing state (connection recovery status, in-flight connect and the
 * live ADB selection) to a chip. No probing or network calls happen here.
 */
private fun heroHealthOf(
    device: TvDevice,
    ui: HomeUiState,
    status: ConnectionStatus,
    live: AdbClient.ConnectedDevice?,
): HeroHealth? {
    if (ui.connectingTo?.host == device.host) return HeroHealth.RECONNECTING
    if (status == ConnectionStatus.RECONNECTING) return HeroHealth.RECONNECTING
    // Phone offline: nothing is known about the TV yet, so show no chip.
    if (status == ConnectionStatus.NO_NETWORK) return null
    // A known problem wins over a selection that may not be refreshed yet.
    if (status == ConnectionStatus.UNAVAILABLE ||
        status == ConnectionStatus.AUTHORIZATION_REQUIRED ||
        status == ConnectionStatus.NETWORK_CHANGED
    ) {
        return HeroHealth.OFFLINE
    }
    if (live != null && (live.preferencesHost == device.host || live.host == device.host)) {
        return HeroHealth.CONNECTED
    }
    // A live session on another TV means this one is not the connected one.
    return HeroHealth.OFFLINE
}

@Composable
private fun HeroHealthChip(health: HeroHealth) {
    val label = stringResource(
        when (health) {
            HeroHealth.CONNECTED -> R.string.home_health_connected
            HeroHealth.RECONNECTING -> R.string.home_health_reconnecting
            HeroHealth.OFFLINE -> R.string.home_health_offline
        }
    )
    val dot = when (health) {
        HeroHealth.CONNECTED -> MaterialTheme.colorScheme.primary
        HeroHealth.RECONNECTING -> MaterialTheme.colorScheme.tertiary
        HeroHealth.OFFLINE -> MaterialTheme.colorScheme.outline
    }
    // The label carries the meaning, so the dot stays decorative (colour-blind safe).
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 24.dp)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dot)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Compact shortcut row shown only while a TV session is live. */
@Composable
private fun QuickActionsRow(
    onRemote: () -> Unit,
    onFiles: () -> Unit,
    onMirror: () -> Unit,
    onApps: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuickAction(
            icon = Icons.Default.SettingsRemote,
            label = stringResource(R.string.home_quick_remote),
            onClick = onRemote,
            modifier = Modifier.weight(1f),
        )
        QuickAction(
            icon = Icons.Default.Folder,
            label = stringResource(R.string.home_quick_files),
            onClick = onFiles,
            modifier = Modifier.weight(1f),
        )
        QuickAction(
            icon = Icons.Default.Cast,
            label = stringResource(R.string.home_quick_mirror),
            onClick = onMirror,
            modifier = Modifier.weight(1f),
        )
        QuickAction(
            icon = Icons.Default.Apps,
            label = stringResource(R.string.home_quick_apps),
            onClick = onApps,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** Loading state for discovery: animated radar unless reduced motion is on. */
@Composable
private fun ScanningState(reducedMotion: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (reducedMotion) {
            Icon(
                Icons.Default.WifiTethering,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
        } else {
            RadarScan(Modifier.size(34.dp))
        }
        Text(
            stringResource(R.string.home_scanning_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(R.string.home_scanning_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun PairingDialog(
    target: TvDevice,
    onDismiss: () -> Unit,
    onPair: (host: String, port: Int, code: String) -> Unit,
) {
    var host by remember { mutableStateOf(target.host) }
    var port by remember { mutableStateOf(target.port.takeIf { target.pairing }?.toString() ?: "") }
    var code by remember { mutableStateOf("") }
    var rememberedPort by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(target.host) {
        if (port.isBlank()) {
            val saved = com.tvtools.app.AppServices.prefs.loadPairingPort(target.host)
            rememberedPort = saved
            if (saved != null) port = saved.toString()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pair_with_tv)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.on_the_tv_open_developer_options_wireless),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it.trim() },
                    label = { Text(stringResource(R.string.ip_address)) },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.pairing_port)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                rememberedPort?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.remembered_pairing_port, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(R.string.six_digit_pairing_code)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val (parsedHost, parsedPort) = parseHostPort(host, port.toIntOrNull() ?: 0)
                    onPair(parsedHost, if (parsedPort > 0) parsedPort else port.toIntOrNull() ?: 0, code)
                },
                enabled = host.isNotBlank() && (port.toIntOrNull() ?: 0) > 0 && code.length == 6,
            ) { Text(stringResource(R.string.pair_connect)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Storage, CPU, memory and network for the connected TV, refreshed every few seconds. */
@Composable
private fun DeviceResourcesCard(resources: HomeResources) {
    val stats = resources.stats
    val used = stats.storageUsed.coerceAtLeast(0)
    val total = stats.storageTotal.coerceAtLeast(0)
    val fraction = if (total > 0) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
    val ramUsed = (stats.ramTotal - stats.ramAvailable).coerceAtLeast(0)
    val ramPercent = if (stats.ramTotal > 0) (ramUsed * 100 / stats.ramTotal).toInt() else 0
    val rate = if (resources.bytesPerSecond >= 1_000_000L) {
        String.format(java.util.Locale.getDefault(), "%.1f MB/s", resources.bytesPerSecond / 1_000_000.0)
    } else {
        String.format(java.util.Locale.getDefault(), "%.0f KB/s", resources.bytesPerSecond / 1000.0)
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.resources_storage),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(
                        R.string.resources_used,
                        formatBytes(used),
                        formatBytes(total),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                stringResource(R.string.resources_free, formatBytes((total - used).coerceAtLeast(0))),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(MaterialTheme.shapes.small),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ResourceMetric(stringResource(R.string.resources_cpu), "${stats.cpuUsagePercent}%")
                ResourceMetric(stringResource(R.string.resources_memory), "$ramPercent%")
                ResourceMetric(stringResource(R.string.resources_network), rate)
            }
        }
    }
}

@Composable
private fun ResourceMetric(label: String, value: String) {
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L ->
        String.format(java.util.Locale.getDefault(), "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L ->
        String.format(java.util.Locale.getDefault(), "%.0f MB", bytes / 1_000_000.0)
    else ->
        String.format(java.util.Locale.getDefault(), "%.0f KB", bytes / 1000.0)
}
