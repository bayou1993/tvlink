package com.tvtools.app.ui.nav

import android.app.Activity
import android.net.Uri
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsInputHdmi
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavType
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.data.RemoteLayoutAttachment
import com.tvtools.app.data.SettingsRepository
import com.tvtools.app.ui.access.DeviceAccessScreen
import com.tvtools.app.ui.apps.BackupsScreen
import com.tvtools.app.ui.common.LocalHapticsEnabled
import com.tvtools.app.ui.components.TvIconButton
import com.tvtools.app.ui.components.TvToasts
import com.tvtools.app.ui.components.ToastHost
import com.tvtools.app.ui.debloat.DebloatScreen
import com.tvtools.app.ui.debloat.DebloatSourceScreen
import com.tvtools.app.ui.device.DeviceScreen
import com.tvtools.app.ui.diagnostics.DiagnosticReportScreen
import com.tvtools.app.ui.files.FileManagerScreen
import com.tvtools.app.ui.home.HomeScreen
import com.tvtools.app.ui.labs.AutomationsScreen
import com.tvtools.app.ui.labs.CastScreen
import com.tvtools.app.ui.labs.HealthScreen
import com.tvtools.app.ui.labs.IrScreen
import com.tvtools.app.ui.labs.KidsScreen
import com.tvtools.app.ui.labs.LaunchpadScreen
import com.tvtools.app.ui.labs.LiveTvScreen
import com.tvtools.app.ui.labs.MouseKeyboardScreen
import com.tvtools.app.ui.labs.SftpScreen
import com.tvtools.app.ui.labs.SpeedTestScreen
import com.tvtools.app.ui.labs.UsersScreen
import com.tvtools.app.ui.launchers.LaunchersScreen
import com.tvtools.app.ui.mirror.MirrorScreen
import com.tvtools.app.ui.music.MusicScreen
import com.tvtools.app.ui.onboarding.OnboardingScreen
import com.tvtools.app.ui.onboarding.WelcomeScreen
import com.tvtools.app.ui.screens.AppsScreen
import com.tvtools.app.ui.screens.ConnectScreen
import com.tvtools.app.ui.screens.ShareScreen
import com.tvtools.app.ui.settings.SettingsScreen
import com.tvtools.app.ui.share.ShareToTvDialog
import com.tvtools.app.ui.storage.StorageScreen
import com.tvtools.app.ui.theme.DarkMode
import com.tvtools.app.ui.theme.FlowingLightBackground
import com.tvtools.app.ui.theme.LocalReducedMotion
import com.tvtools.app.ui.theme.LocalTvTokens
import com.tvtools.app.ui.theme.ThemeStore
import com.tvtools.app.ui.theme.TvLinkTheme
import com.tvtools.app.ui.theme.TvToolsTheme
import com.tvtools.app.ui.theme.tvAnimColor
import com.tvtools.app.ui.tweaks.TweaksScreen
import kotlinx.coroutines.launch

/** 四个主 Tab（与 tvlink 原型 nav 一致）。 */
enum class TvTab(val label: String, val route: String, val icon: ImageVector) {
    CONNECT("设备连接", "connect", Icons.Rounded.SettingsInputHdmi),
    APPS("应用推送", "apps", Icons.Rounded.Apps),
    SHARE("传文件", "share", Icons.Rounded.FolderOpen),
}

private val TAB_ROUTES = TvTab.entries.map { it.route }.toSet()

/** App 根：双主题注入 + 头部 + NavHost + 底部导航 + 全局 Toast。 */
@Composable
fun TvToolsRoot() {
    val settings by AppServices.settings.state.collectAsState()
    val settingsLoaded by AppServices.settings.loaded.collectAsState()
    val themeState by ThemeStore.state.collectAsState()
    val context = LocalContext.current

    TvToolsTheme(settings = settings) {
        TvLinkTheme(skin = themeState.skin, darkMode = themeState.dark) {
            CompositionLocalProvider(LocalHapticsEnabled provides settings.haptics) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (settingsLoaded) {
                        TvToolsScaffold(
                            settings = AppServices.settings,
                            setupCompleted = settings.onboardingDone,
                            lastSeenPublicNotesVersion = settings.lastSeenPublicNotesVersion,
                            guestMode = settings.guestMode,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
private fun TvToolsScaffold(
    settings: SettingsRepository,
    setupCompleted: Boolean,
    lastSeenPublicNotesVersion: String?,
    guestMode: Boolean,
) {
    val nav = rememberNavController()
    val t = LocalTvTokens.current
    val themeState by ThemeStore.state.collectAsState()
    val localIp = remember { com.tvtools.app.util.Net.localIp() }
    val connected by AppServices.adb.connections.collectAsState()

    LaunchedEffect(Unit) {
        AppServices.reportRequests.collect {
            nav.navigate("diagnostics") { launchSingleTop = true }
        }
    }
    val hostLifecycle = LocalLifecycleOwner.current.lifecycle
    val navigationScope = rememberCoroutineScope()
    val didCompleteSetup by rememberUpdatedState(setupCompleted)
    val pendingShare by AppServices.pendingShare.collectAsState()
    val reducedMotion = LocalReducedMotion.current
    val destination by nav.currentBackStackEntryAsState()
    val route = destination?.destination?.route
    val isTabRoute = route in TAB_ROUTES
    val isTopLevel = isTabRoute || route == "home"
    val canPopBack = !isTopLevel && nav.previousBackStackEntry != null
    val title = remember(route, connected) {
        when {
            isTabRoute -> "TV Tools"
            else -> routeTitle(route)
        }
    }
    val subtitle = remember(localIp, connected, isTabRoute) {
        if (!isTabRoute) "" else {
            val ipPart = if (localIp.isBlank()) "本机 IP：未接入局域网" else "本机 IP：$localIp"
            val conn = connected?.let { "已连接 ${it.host}:${it.port}" } ?: "未连接"
            "$ipPart · $conn"
        }
    }

    // Edge-to-edge：状态栏/导航栏图标深浅跟随明暗主题（深底 → 浅图标）。
    val isDark = t.dark
    val activity = LocalContext.current as? Activity
    DisposableEffect(isDark, activity) {
        val w = activity?.window
        if (w != null) {
            val ctrl = WindowCompat.getInsetsController(w, w.decorView)
            ctrl.isAppearanceLightStatusBars = !isDark
            ctrl.isAppearanceLightNavigationBars = !isDark
        }
        onDispose { }
    }

    Box(Modifier.fillMaxSize()) {
        FlowingLightBackground(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize()) {
            TvToolsHeader(
                title = title,
                subtitle = subtitle,
                themeState = themeState,
                showBack = canPopBack,
                onBack = { nav.popBackStack() },
                onOpenSettings = { nav.navigate("settings") { launchSingleTop = true } },
                onCycleSkin = { navigationScope.launch { ThemeStore.toggleSkin() } },
                onCycleDark = { navigationScope.launch { ThemeStore.cycleDark() } },
            )
            Box(Modifier.weight(1f)) {
                SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                    NavHost(
                        navController = nav,
                        startDestination = if (didCompleteSetup) "connect" else "home",
                        modifier = Modifier.fillMaxSize(),
                        enterTransition = {
                            if (reducedMotion) EnterTransition.None
                            else fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 10 }
                        },
                        exitTransition = {
                            if (reducedMotion) ExitTransition.None else fadeOut(tween(160))
                        },
                        popEnterTransition = {
                            if (reducedMotion) EnterTransition.None else fadeIn(tween(160))
                        },
                        popExitTransition = {
                            if (reducedMotion) ExitTransition.None
                            else fadeOut(tween(200)) + slideOutHorizontally(tween(200)) { it / 10 }
                        },
                    ) {
                        composable("home") { homeEntry ->
                            if (didCompleteSetup) {
                                HomeScreen(
                                    sharedScope = this@SharedTransitionLayout,
                                    animatedScope = this,
                                    onOpenTool = { r -> nav.navigate(r) },
                                    onOpenSetup = { nav.navigate("setup") },
                                    onConnected = { device ->
                                        navigationScope.launch {
                                            // 缓冲的连接可能在 Navigation 派发 ON_RESUME 时到达。
                                            androidx.compose.runtime.withFrameNanos { }
                                            if (hostLifecycle.currentState == Lifecycle.State.RESUMED &&
                                                nav.currentBackStackEntry === homeEntry
                                            ) {
                                                nav.navigate("device/${Uri.encode(device.name)}")
                                            }
                                        }
                                    },
                                )
                            } else {
                                WelcomeScreen(
                                    onContinue = { nav.navigate("initial-setup") { launchSingleTop = true } },
                                    )
                            }
                        }
                        composable("connect") {
                            ConnectScreen(
                                onOpenHome = { nav.navigate("home") { launchSingleTop = true } },
                                onOpenDevice = { name -> nav.navigate("device/${Uri.encode(name)}") { launchSingleTop = true } },
                            )
                        }
                        composable("apps") { AppsScreen() }
                        composable("share") {
                            ShareScreen(
                                onOpenFiles = { nav.navigate("files") { launchSingleTop = true } },
                                onOpenQr = { nav.navigate("qr") { launchSingleTop = true } },
                                onOpenBackups = { nav.navigate("backups") { launchSingleTop = true } },
                            )
                        }
                        composable("initial-setup") {
                            OnboardingScreen(
                                onSkip = {
                                    settings.setOnboardingDone()
                                    nav.navigate("connect") {
                                        launchSingleTop = true
                                        popUpTo("home") { inclusive = true }
                                    }
                                },
                                onOpenRemote = { name ->
                                    settings.setOnboardingDone()
                                    nav.navigate("device/${Uri.encode(name)}?remote=true")
                                },
                                onBackToWelcome = { nav.popBackStack() },
                                onOpenDebloat = { nav.navigate("debloat") },
                            )
                        }
                        composable("setup") {
                            OnboardingScreen(
                                onSkip = { nav.popBackStack() },
                                onOpenRemote = { name ->
                                    nav.navigate("device/${Uri.encode(name)}?remote=true")
                                },
                                onOpenDebloat = { nav.navigate("debloat") },
                            )
                        }
                        composable(
                            route = "device/{name}?remote={remote}&tab={tab}",
                            arguments = listOf(
                                navArgument("name") { type = NavType.StringType },
                                navArgument("remote") {
                                    type = NavType.BoolType
                                    defaultValue = false
                                },
                                navArgument("tab") {
                                    type = NavType.StringType
                                    defaultValue = "tools"
                                },
                            ),
                        ) { backStackEntry ->
                            val name = backStackEntry.arguments?.getString("name") ?: "Device"
                            DeviceScreen(
                                deviceName = name,
                                openRemoteOnStart = backStackEntry.arguments?.getBoolean("remote") == true,
                                initialTab = backStackEntry.arguments?.getString("tab") ?: "tools",
                                sharedScope = this@SharedTransitionLayout,
                                animatedScope = this,
                                onBack = { nav.popBackStack() },
                                onOpenFiles = { nav.navigate("share") },
                                onOpenTweaks = { nav.navigate("tweaks") },
                                onOpenMirror = { nav.navigate("mirror/${Uri.encode(name)}") },
                                onOpenBackups = { nav.navigate("backups") },
                                onOpenStorage = { nav.navigate("storage") },
                                onOpenMusic = { nav.navigate("music") },
                                onOpenGallery = { nav.navigate("gallery") },
                                onOpenLab = { r -> nav.navigate(r) },
                                onOpenSettings = { nav.navigate("settings") },
                                onAttachToDiagnostics = { layout ->
                                    val snapshot = Uri.encode(RemoteLayoutAttachment.encode(layout))
                                    nav.navigate("diagnostics?layout=$snapshot") { launchSingleTop = true }
                                },
                            )
                        }
                        composable("settings") {
                            SettingsScreen(
                                onBack = { nav.popBackStack() },
                                onOpenSetup = { nav.navigate("setup") },
                                onOpenDiagnostics = { nav.navigate("diagnostics") },
                                onOpenAccess = { nav.navigate("access") },
                                onOpenDebloatSource = { nav.navigate("debloat-source") },
                            )
                        }
                        composable(
                            route = "diagnostics?layout={layout}",
                            arguments = listOf(navArgument("layout") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }),
                        ) { entry ->
                            DiagnosticReportScreen(
                                onBack = { nav.popBackStack() },
                                layoutSnapshot = entry.arguments?.getString("layout"),
                            )
                        }
                        composable("debloat") { DebloatScreen(onBack = { nav.popBackStack() }, onOpenSource = { nav.navigate("debloat-source") }) }
                        composable("debloat-source") { DebloatSourceScreen(onBack = { nav.popBackStack() }) }
                        composable("tweaks") { TweaksScreen(onBack = { nav.popBackStack() }) }
                        composable("launchers") { LaunchersScreen(onBack = { nav.popBackStack() }) }
                        composable("access") { DeviceAccessScreen(onBack = { nav.popBackStack() }) }
                        composable("files") { FileManagerScreen(onBack = { nav.popBackStack() }) }
                        composable("backups") { BackupsScreen(onBack = { nav.popBackStack() }) }
                        composable("storage") { StorageScreen(onBack = { nav.popBackStack() }) }
                        composable("music") { MusicScreen(onBack = { nav.popBackStack() }) }
                        composable("gallery") { com.tvtools.app.ui.gallery.GalleryScreen(onBack = { nav.popBackStack() }) }
                        composable("qr") {
                            com.tvtools.app.ui.connect.QrHandoffScreen(
                                onBack = { nav.popBackStack() },
                                onConnected = { name ->
                                    nav.navigate("device/${Uri.encode(name)}") { launchSingleTop = true }
                                },
                            )
                        }
                        composable("netmap") {
                            com.tvtools.app.ui.connect.NetworkMapScreen(
                                onBack = { nav.popBackStack() },
                                onConnected = { name ->
                                    nav.navigate("device/${Uri.encode(name)}") { launchSingleTop = true }
                                },
                            )
                        }
                        composable("hotspot") { com.tvtools.app.ui.connect.HotspotGuideScreen(onBack = { nav.popBackStack() }) }
                        composable("rooms") { com.tvtools.app.ui.connect.RoomsScreen(onBack = { nav.popBackStack() }) }
                        composable("doctor") {
                            com.tvtools.app.ui.connect.ConnectionDoctorScreen(
                                onBack = { nav.popBackStack() },
                                onConnected = { name ->
                                    nav.navigate("device/${Uri.encode(name)}") { launchSingleTop = true }
                                },
                            )
                        }
                        composable("mdns") { com.tvtools.app.ui.connect.MdnsBrowserScreen(onBack = { nav.popBackStack() }) }
                        composable("cast") { CastScreen(onBack = { nav.popBackStack() }) }
                        composable("speed") { SpeedTestScreen(onBack = { nav.popBackStack() }) }
                        composable("livetv") { LiveTvScreen(onBack = { nav.popBackStack() }) }
                        composable("mouse") { MouseKeyboardScreen(onBack = { nav.popBackStack() }) }
                        composable("health") { HealthScreen(onBack = { nav.popBackStack() }) }
                        composable("users") { UsersScreen(onBack = { nav.popBackStack() }) }
                        composable("sftp") { SftpScreen(onBack = { nav.popBackStack() }) }
                        composable("ir") { IrScreen(onBack = { nav.popBackStack() }) }
                        composable("kids") { KidsScreen(onBack = { nav.popBackStack() }) }
                        composable("launchpad") { LaunchpadScreen(onBack = { nav.popBackStack() }) }
                        composable("automations") { AutomationsScreen(onBack = { nav.popBackStack() }) }
                        composable(
                            route = "mirror/{name}",
                            arguments = listOf(navArgument("name") { type = NavType.StringType }),
                        ) { entry ->
                            MirrorScreen(
                                deviceName = entry.arguments?.getString("name") ?: "TV",
                                onBack = { nav.popBackStack() },
                            )
                        }
                    }
                }
            }
            if (isTabRoute) {
                TvBottomNav(
                    selectedRoute = route,
                    onSelect = { tab ->
                        nav.navigate(tab.route) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        }
        ToastHost()
    }

    pendingShare?.takeIf { setupCompleted }?.let { (uri, mime) ->
        ShareToTvDialog(
            uri = uri,
            mime = mime,
            onDismiss = { AppServices.pendingShare.value = null },
            onOpenDevices = {
                AppServices.pendingShare.value = null
                nav.navigate("connect") {
                    launchSingleTop = true
                    popUpTo("home") { inclusive = true }
                }
            },
        )
    }
}

// ═══════════════════════════ 头部 ═══════════════════════════

@Composable
private fun TvToolsHeader(
    title: String,
    subtitle: String,
    themeState: com.tvtools.app.ui.theme.ThemeState,
    showBack: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onCycleSkin: () -> Unit,
    onCycleDark: () -> Unit,
) {
    val t = LocalTvTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f, fill = false),
        ) {
            if (showBack) {
                TvIconButton(
                    icon = Icons.Rounded.ArrowBackIosNew,
                    contentDescription = "返回",
                    onClick = onBack,
                    size = 32.dp,
                    radius = 12.dp,
                )
            }
            Column {
                Text(
                    title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = tvAnimColor(t.textPrimary, "hdr-title"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        fontSize = 10.sp,
                        color = tvAnimColor(t.textSecondary, "hdr-sub"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TvIconButton(
                icon = Icons.Rounded.Palette,
                contentDescription = "切换皮肤（毛玻璃 / 新拟态）",
                onClick = onCycleSkin,
                size = 34.dp,
                radius = 13.dp,
            )
            TvIconButton(
                icon = when (themeState.dark) {
                    DarkMode.LIGHT -> Icons.Rounded.WbSunny
                    DarkMode.DARK -> Icons.Rounded.NightsStay
                    DarkMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                },
                contentDescription = "切换明暗模式",
                onClick = onCycleDark,
                size = 34.dp,
                radius = 13.dp,
            )
            TvIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "设置",
                onClick = onOpenSettings,
                size = 34.dp,
                radius = 13.dp,
            )
        }
    }
}

/** 子路由中文标题。 */
private fun routeTitle(route: String?): String {
    val base = route?.substringBefore('?')?.substringBefore('/')
    return when (base) {
        "home" -> "家庭控制台"
        "device" -> "电视设备"
        "settings" -> "设置"
        "support" -> "帮助与支持"
        "diagnostics" -> "诊断报告"
        "updates" -> "更新"
        "announcements" -> "公告"
        "release-notes" -> "版本说明"
        "debloat" -> "预装精简"
        "debloat-source" -> "精简数据来源"
        "tweaks" -> "微调"
        "launchers" -> "启动器"
        "access" -> "访问控制"
        "files" -> "文件管理"
        "backups" -> "备份恢复"
        "storage" -> "存储分析"
        "music" -> "音乐"
        "gallery" -> "相册"
        "qr" -> "二维码递送"
        "netmap" -> "网络地图"
        "hotspot" -> "热点指南"
        "rooms" -> "房间"
        "doctor" -> "连接医生"
        "mdns" -> "mDNS 浏览"
        "cast" -> "投屏"
        "speed" -> "测速"
        "livetv" -> "电视直播"
        "mouse" -> "鼠标键盘"
        "health" -> "健康"
        "users" -> "用户"
        "sftp" -> "SFTP"
        "ir" -> "红外"
        "kids" -> "儿童模式"
        "launchpad" -> "启动台"
        "automations" -> "自动化"
        "mirror" -> "屏幕镜像"
        "initial-setup", "setup" -> "初始设置"
        else -> "TV Tools"
    }
}

// ═══════════════════════════ 底部导航 ═══════════════════════════

@Composable
private fun TvBottomNav(selectedRoute: String?, onSelect: (TvTab) -> Unit) {
    val t = LocalTvTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(tvAnimColor(t.navBg, "nav-bg"))
            .border(1.dp, tvAnimColor(t.cardBorder, "nav-border"))
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TvTab.entries.forEach { tab ->
            val isSel = tab.route == selectedRoute
            val fg = if (isSel) tvAnimColor(t.accent, "nav-fg") else tvAnimColor(t.textSecondary, "nav-fg2")
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = { onSelect(tab) },
                    )
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(tab.icon, tab.label, tint = fg, modifier = Modifier.size(20.dp))
                Text(
                    tab.label,
                    fontSize = 10.sp,
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                    color = fg,
                    maxLines = 1,
                )
            }
        }
    }
}