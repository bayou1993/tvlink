package com.tvtools.app.ui.device

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.R
import com.tvtools.app.TvToolsApp
import com.tvtools.app.adb.ConnectionStatus
import com.tvtools.app.ui.apps.AppsTab
import com.tvtools.app.ui.common.BrandMark
import com.tvtools.app.ui.common.PlaybackBar
import com.tvtools.app.ui.common.TellyRemoteIcon
import com.tvtools.app.ui.common.TvDock
import com.tvtools.app.ui.common.rememberHaptics
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import com.tvtools.app.ui.info.InfoTab
import com.tvtools.app.ui.remote.RemoteControlSheet
import com.tvtools.app.data.RemoteLayout
import com.tvtools.app.ui.shell.ShellTab
import com.tvtools.app.ui.tools.ToolsTab
import kotlinx.coroutines.Job

@OptIn(
    ExperimentalMaterial3Api::class,
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
)
@Composable
fun DeviceScreen(
    deviceName: String,
    openRemoteOnStart: Boolean = false,
    initialTab: String = "tools",
    sharedScope: androidx.compose.animation.SharedTransitionScope? = null,
    animatedScope: androidx.compose.animation.AnimatedContentScope? = null,
    onBack: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenTweaks: () -> Unit,
    onOpenMirror: () -> Unit,
    onOpenBackups: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenMusic: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenLab: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onAttachToDiagnostics: (RemoteLayout) -> Unit,
    viewModel: DeviceViewModel = viewModel(),
) {
    val requestedTab = when (initialTab) {
        "apps" -> 1
        "shell" -> 2
        "info" -> 3
        "remote" -> 4
        "tweaks" -> 5
        else -> 0
    }
    var selectedTab by remember {
        mutableIntStateOf(
            if (com.tvtools.app.AppServices.settings.state.value.guestMode) 1 else requestedTab,
        )
    }
    var showRemote by rememberSaveable {
        mutableStateOf(openRemoteOnStart && requestedTab != 4)
    }
    var showExitGuest by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    val snackbar = remember { SnackbarHostState() }
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    val ctx = com.tvtools.app.TvToolsApp.instance
    val settings by com.tvtools.app.AppServices.settings.state.collectAsState()
    val connectionStatus by viewModel.connectionStatus.collectAsState()
    val connectedDevice by viewModel.connectedDevice.collectAsState()
    val reconnectedText = stringResource(R.string.network_reconnected)
    val remoteLabel = stringResource(R.string.remote_control)
    val guest = settings.guestMode
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val compactHeader = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE

    // Pull the page down at the top and the TV identity grows into a half-screen hero;
    // scroll back up and it folds into the normal 56 dp bar. The hero eats the gesture
    // before the tab's own list, so it works for every tab that scrolls.
    val density = LocalDensity.current
    val collapsedHeroHeight = if (compactHeader) 48.dp else 56.dp
    // No expander in landscape: the available height would leave no room for the tab.
    val expandedHeroHeight = if (compactHeader) {
        collapsedHeroHeight
    } else {
        (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.42f)
            .coerceIn(240.dp, 320.dp)
    }
    val heroRangePx = with(density) { (expandedHeroHeight - collapsedHeroHeight).toPx() }
    // Plain state, written synchronously: an Animatable snap is posted to the UI
    // dispatcher, so reading it inside the next scroll callback sees a stale value
    // and both the bar and the list consume the same delta.
    var heroFraction by remember { mutableFloatStateOf(0f) }
    val heroScope = androidx.compose.runtime.rememberCoroutineScope()
    var heroSettle by remember { mutableStateOf<Job?>(null) }
    val heroHeight = collapsedHeroHeight +
        (expandedHeroHeight - collapsedHeroHeight) * heroFraction
    val heroNestedScroll = remember(heroRangePx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f && heroFraction > 0f && heroRangePx > 0f) {
                    heroSettle?.cancel()
                    val next = (heroFraction + available.y / heroRangePx).coerceIn(0f, 1f)
                    val consumed = (heroFraction - next) * heroRangePx
                    heroFraction = next
                    return Offset(0f, -consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y > 0f && heroFraction < 1f && heroRangePx > 0f) {
                    heroSettle?.cancel()
                    val next = (heroFraction + available.y / heroRangePx).coerceIn(0f, 1f)
                    val consumed = (next - heroFraction) * heroRangePx
                    heroFraction = next
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (heroFraction > 0f) {
                    val target = if (heroFraction > 0.35f || available.y > 900f) 1f else 0f
                    heroSettle?.cancel()
                    heroSettle = heroScope.launch {
                        animate(
                            initialValue = heroFraction,
                            targetValue = target,
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 400f),
                        ) { value, _ -> heroFraction = value }
                    }
                }
                return Velocity.Zero
            }
        }
    }
    LaunchedEffect(selectedTab) {
        heroSettle?.cancel()
        heroSettle = heroScope.launch {
            animate(
                initialValue = heroFraction,
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 400f),
            ) { value, _ -> heroFraction = value }
        }
    }

    LaunchedEffect(wide, selectedTab) {
        // The Remote tab is its own surface; never stack the split pane on top of it.
        if (wide && selectedTab != 4) showRemote = true
    }

    LaunchedEffect(Unit) {
        viewModel.disconnected.collect { onBack() }
    }

    LaunchedEffect(viewModel, reconnectedText) {
        var wasConnected = viewModel.connectedDevice.value != null
        viewModel.connectedDevice.collectLatest { device ->
            val reconnected = device != null && !wasConnected
            wasConnected = device != null
            if (reconnected) snackbar.showSnackbar(reconnectedText)
        }
    }

    LaunchedEffect(guest) {
        if (guest) {
            if (selectedTab != 1 && selectedTab != 3) selectedTab = 1
            showRemote = true
        } else if (selectedTab == 1 || selectedTab == 2) {
            // Apps/Shell are feature-grid destinations outside guest mode.
            selectedTab = 0
        }
    }

    // The Info tab polls the TV every few seconds. Pause that while the remote is
    // open so status reads never compete with key presses on the single ADB link.
    LaunchedEffect(showRemote, selectedTab) {
        if (selectedTab == 4) showRemote = false
        // Info and Tweaks both read live device stats.
        if ((selectedTab == 3 || selectedTab == 5) && !showRemote) viewModel.startStatsPolling()
        else viewModel.stopStatsPolling()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .clipToBounds()
                        .height(heroHeight),
                ) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .alpha(heroFraction)
                            .then(
                                if (heroFraction < 0.05f) Modifier.clearAndSetSemantics {}
                                else Modifier,
                            )
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BrandMark(size = 104.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            deviceName,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        if (!compactHeader) {
                            Text(
                                stringResource(R.string.device_heading),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                letterSpacing = androidx.compose.ui.unit.TextUnit(
                                    1.5f,
                                    androidx.compose.ui.unit.TextUnitType.Sp,
                                ),
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        val online = connectedDevice != null
                        Surface(
                            shape = CircleShape,
                            color = if (online) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (online) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outline,
                                        ),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(
                                        if (online) R.string.conn_status_connected
                                        else R.string.settings_225_offline,
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(collapsedHeroHeight)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                    IconButton(onClick = { viewModel.disconnect() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.disconnect))
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(28.dp).alpha(1f - heroFraction),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Tv,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(start = 8.dp)
                            .alpha(1f - heroFraction)
                            .then(
                                if (heroFraction > 0.95f) Modifier.clearAndSetSemantics {}
                                else Modifier,
                            ),
                    ) {
                        Text(
                            deviceName,
                            modifier = if (sharedScope != null && animatedScope != null) {
                                with(sharedScope) {
                                    Modifier.sharedElement(
                                        rememberSharedContentState("device-title-$deviceName"),
                                        animatedScope,
                                    )
                                }
                            } else Modifier,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        if (!compactHeader) {
                            Text(
                                stringResource(R.string.device_heading),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                letterSpacing = androidx.compose.ui.unit.TextUnit(1.5f, androidx.compose.ui.unit.TextUnitType.Sp),
                            )
                        }
                    }
                    IconButton(onClick = { haptics(); showRemote = !showRemote }) {
                        TellyRemoteIcon(
                            modifier = Modifier
                                .size(24.dp)
                                .semantics { contentDescription = remoteLabel },
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.remote_control)) },
                                leadingIcon = { Icon(Icons.Default.SettingsRemote, null) },
                                onClick = { menuOpen = false; showRemote = true },
                            )
                            // Info is no longer a dock destination; it lives here.
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.info)) },
                                leadingIcon = { Icon(Icons.Default.Info, null) },
                                onClick = {
                                    menuOpen = false
                                    haptics()
                                    selectedTab = 3
                                    showRemote = false
                                },
                            )
                            if (!guest) {
                                // Less-used TV actions live behind one entry instead of
                                // stretching the menu to eight rows.
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.settings_225_advanced)) },
                                    leadingIcon = { Icon(Icons.Default.Tune, null) },
                                    onClick = { menuOpen = false; showAdvanced = true },
                                )
                            }
                            if (guest) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.exit_guest_mode)) },
                                    onClick = { menuOpen = false; showExitGuest = true },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.disconnect)) },
                                onClick = { menuOpen = false; viewModel.disconnect() },
                            )
                        }
                    }
                }
                }
            }
        },
        bottomBar = {
            Column {
                val playback by com.tvtools.app.AppServices.playback.state.collectAsState()
                if (playback.active && playback.title.isNotBlank()) {
                    PlaybackBar(
                        state = playback,
                        onPlayPause = com.tvtools.app.AppServices.playback::toggle,
                        onPrevious = com.tvtools.app.AppServices.playback::previous,
                        onNext = com.tvtools.app.AppServices.playback::next,
                        onOpen = onOpenMusic,
                        onClose = com.tvtools.app.AppServices.playback::stop,
                    )
                }
                TvDock(
                    selectedTab = selectedTab,
                    guest = guest,
                    remoteEnabled = connectedDevice != null,
                    compact = compactHeader,
                    onSelect = { tab -> haptics(); selectedTab = tab; showRemote = false },
                    onRemote = { haptics(); selectedTab = 4; showRemote = false },
                    onOpenFiles = onOpenFiles,
                    // Tweaks is a dock destination now: show the TV's resources,
                    // not the old standalone tweaks route.
                    onOpenTweaks = {
                        haptics()
                        selectedTab = 5
                        showRemote = false
                    },
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (connectedDevice == null) {
                DisconnectedBanner(status = connectionStatus, onReconnect = viewModel::reconnect)
            }
            if (guest) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.guest_mode_remote_apps_only),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { showExitGuest = true }) { Text(stringResource(R.string.exit)) }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .nestedScroll(heroNestedScroll),
            ) {
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            val dir = if (targetState > initialState) 1 else -1
                            (fadeIn(tween(180)) + slideInHorizontally(tween(220)) { dir * it / 12 }) togetherWith
                                (fadeOut(tween(120)) + slideOutHorizontally(tween(180)) { -dir * it / 12 })
                        },
                        label = "tabs",
                    ) { tab ->
                        when (tab) {
                            0 -> ToolsTab(
                                deviceName = deviceName,
                                onOpenFiles = onOpenFiles,
                                onOpenMirror = onOpenMirror,
                                onOpenStorage = onOpenStorage,
                                onOpenMusic = onOpenMusic,
                                onOpenGallery = onOpenGallery,
                                onOpenLab = onOpenLab,
                                onOpenApps = { selectedTab = 1 },
                                onOpenShell = { selectedTab = 2 },
                                onOpenTweaksTab = {
                                    haptics()
                                    selectedTab = 5
                                    showRemote = false
                                },
                            )
                            1 -> AppsTab(deviceName = deviceName, onOpenBackups = onOpenBackups, guest = guest)
                            2 -> ShellTab()
                            3 -> InfoTab(viewModel = viewModel)
                            4 -> RemoteControlSheet(
                                deviceName = deviceName,
                                onDismiss = { selectedTab = if (guest) 1 else 0 },
                                onOpenMirror = onOpenMirror,
                                onAttachToDiagnostics = onAttachToDiagnostics,
                                inline = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                            5 -> TweaksTab(
                                deviceName = deviceName,
                                viewModel = viewModel,
                                onOpenTvTweaks = onOpenTweaks,
                                onOpenDebloat = { onOpenLab("debloat") },
                                onOpenStorage = onOpenStorage,
                                onOpenLaunchers = { onOpenLab("launchers") },
                            )
                        }
                    }
                }
                if (wide && showRemote) {
                    androidx.compose.material3.VerticalDivider(modifier = Modifier.fillMaxHeight())
                    RemoteControlSheet(
                        deviceName = deviceName,
                        onDismiss = { showRemote = false },
                        onOpenMirror = onOpenMirror,
                        onAttachToDiagnostics = onAttachToDiagnostics,
                        inline = true,
                        modifier = Modifier
                            .weight(0.9f)
                            .fillMaxHeight()
                            .padding(start = 4.dp),
                    )
                }
            }
        }
    }

    if (showAdvanced) {
        AlertDialog(
            onDismissRequest = { showAdvanced = false },
            title = { Text(stringResource(R.string.settings_225_advanced)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AdvancedAction(Icons.Default.Cast, stringResource(R.string.screen_mirroring)) {
                        showAdvanced = false
                        onOpenMirror()
                    }
                    AdvancedAction(Icons.Default.Save, stringResource(R.string.save_look_for_this_tv)) {
                        showAdvanced = false
                        val host = connectedDevice?.preferencesHost
                        if (host != null) {
                            coroutineScope.launch {
                                val existing = com.tvtools.app.AppServices.prefs.loadDeviceProfile(host)
                                com.tvtools.app.AppServices.prefs.saveDeviceProfile(
                                    host,
                                    com.tvtools.app.AppServices.settings.currentProfile().copy(
                                        layout = existing?.layout ?: com.tvtools.app.data.RemoteLayout(),
                                    ),
                                )
                                android.widget.Toast.makeText(
                                    TvToolsApp.instance,
                                    R.string.device_look_saved,
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                    AdvancedAction(Icons.Default.Palette, stringResource(R.string.refresh_tv_palette)) {
                        showAdvanced = false
                        coroutineScope.launch {
                            val color = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                com.tvtools.app.ui.common.TvPalette.capture(ctx)
                            }
                            if (color != null) {
                                com.tvtools.app.AppServices.settings.setTvColor(color)
                                val host = com.tvtools.app.AppServices.adb.connectedDevice?.preferencesHost
                                if (host != null) {
                                    val existing = com.tvtools.app.AppServices.prefs.loadDeviceProfile(host)
                                    com.tvtools.app.AppServices.prefs.saveDeviceProfile(
                                        host,
                                        com.tvtools.app.AppServices.settings.currentProfile().copy(
                                            layout = existing?.layout ?: com.tvtools.app.data.RemoteLayout(),
                                        ),
                                    )
                                }
                                android.widget.Toast.makeText(
                                    TvToolsApp.instance,
                                    R.string.device_palette_refreshed,
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                android.widget.Toast.makeText(
                                    TvToolsApp.instance,
                                    R.string.device_connect_first,
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                    AdvancedAction(Icons.Default.Delete, stringResource(R.string.forget_this_tvs_look)) {
                        showAdvanced = false
                        connectedDevice?.preferencesHost?.let { host ->
                            coroutineScope.launch {
                                com.tvtools.app.AppServices.prefs.forgetDeviceProfile(host)
                                android.widget.Toast.makeText(
                                    TvToolsApp.instance,
                                    R.string.device_saved_look_removed,
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAdvanced = false }) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }

    if (showExitGuest) {
        AlertDialog(
            onDismissRequest = { showExitGuest = false },
            title = { Text(stringResource(R.string.exit_guest_mode_2)) },
            text = { Text(stringResource(R.string.this_brings_back_tools_shell_files_and)) },
            confirmButton = {
                TextButton(onClick = {
                    com.tvtools.app.AppServices.settings.setGuestMode(false)
                    showExitGuest = false
                }) { Text(stringResource(R.string.exit_guest_mode)) }
            },
            dismissButton = {
                TextButton(onClick = { showExitGuest = false }) { Text(stringResource(R.string.stay)) }
            },
        )
    }

    if (showRemote && !wide && selectedTab != 4) {
        RemoteControlSheet(
            deviceName = deviceName,
            onDismiss = { showRemote = false },
            onAttachToDiagnostics = onAttachToDiagnostics,
            onOpenMirror = {
                showRemote = false
                onOpenMirror()
            },
        )
    }
}

/** One 48 dp row inside the Advanced dialog. */
@Composable
private fun AdvancedAction(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/**
 * Reason-first banner shown above the tabs when the TV is not connected.
 * Keeps the status → message mapping and offers one primary recovery action.
 */
@Composable
private fun DisconnectedBanner(status: ConnectionStatus, onReconnect: () -> Unit) {
    val reason = when (status) {
        ConnectionStatus.NO_NETWORK -> R.string.network_no_lan
        ConnectionStatus.NETWORK_CHANGED -> R.string.network_changed
        ConnectionStatus.RECONNECTING -> R.string.network_reconnecting
        ConnectionStatus.UNAVAILABLE -> R.string.network_tv_unreachable
        ConnectionStatus.AUTHORIZATION_REQUIRED -> R.string.network_authorization_needed
        else -> R.string.network_tv_disconnected
    }
    val title = when (status) {
        ConnectionStatus.NO_NETWORK -> R.string.conn_banner_title_no_lan
        ConnectionStatus.NETWORK_CHANGED -> R.string.conn_banner_title_changed
        ConnectionStatus.RECONNECTING -> R.string.conn_banner_title_interrupted
        ConnectionStatus.UNAVAILABLE -> R.string.conn_banner_title_unreachable
        ConnectionStatus.AUTHORIZATION_REQUIRED -> R.string.conn_banner_title_authorize
        else -> R.string.conn_banner_title_lost
    }
    val action = when (status) {
        ConnectionStatus.RECONNECTING -> R.string.conn_banner_action_retry_now
        ConnectionStatus.NO_NETWORK, ConnectionStatus.AUTHORIZATION_REQUIRED ->
            R.string.conn_banner_action_retry
        else -> R.string.network_reconnect
    }
    val tone: Color = when (status) {
        ConnectionStatus.NO_NETWORK, ConnectionStatus.UNAVAILABLE -> MaterialTheme.colorScheme.error
        ConnectionStatus.NETWORK_CHANGED, ConnectionStatus.AUTHORIZATION_REQUIRED ->
            MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.secondary
    }
    val busy = status == ConnectionStatus.RECONNECTING

    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(tone)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (busy) {
                    Spacer(Modifier.width(8.dp))
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(reason),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onReconnect, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(action))
            }
        }
    }
}
