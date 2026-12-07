package com.tvlink.ui.nav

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WbSunny
import com.tvlink.TvLink
import com.tvlink.core.Net
import com.tvlink.core.RootManager
import com.tvlink.ui.components.TvIconButton
import com.tvlink.ui.components.TvToasts
import com.tvlink.ui.components.ToastHost
import com.tvlink.ui.screens.AppsScreen
import com.tvlink.ui.screens.ConnectScreen
import com.tvlink.ui.screens.RemoteScreen
import com.tvlink.ui.screens.ShareScreen
import com.tvlink.ui.theme.DarkMode
import com.tvlink.ui.theme.LocalTvTokens
import com.tvlink.ui.theme.ThemeState
import com.tvlink.ui.theme.ThemeStore
import com.tvlink.ui.theme.TvLinkTheme
import com.tvlink.ui.theme.tvAnimColor
import kotlinx.coroutines.launch

/** 四个主 Tab（与原型 nav 一致）。 */
enum class TvTab(val label: String) {
    CONNECT("设备连接"),
    REMOTE("全能遥控"),
    APPS("应用推送"),
    SHARE("局域网共享"),
}

/** App 根：主题注入 + 头部 + 当前 Tab + 底部导航 + 全局 Toast。 */
@Composable
fun TvLinkRoot() {
    val themeState by ThemeStore.state.collectAsState()
    TvLinkTheme(skin = themeState.skin, darkMode = themeState.dark) {
        TvLinkScaffold(themeState)
    }
}

@Composable
private fun TvLinkScaffold(themeState: ThemeState) {
    var tab by rememberSaveable { mutableStateOf(TvTab.CONNECT) }
    var overlay by remember { mutableStateOf<String?>(null) }
    val rootState by TvLink.root.state.collectAsState()
    val localIp = remember { Net.localIp() }

    // Edge-to-edge：状态栏/导航栏图标深浅跟随明暗主题（深底→浅图标）；
    // 镜像/截图层恒为黑底 → 展开期间强制浅色图标，关闭后恢复主题跟随。
    val view = LocalView.current
    val isDark = LocalTvTokens.current.dark
    val activity = LocalContext.current as? android.app.Activity
    DisposableEffect(isDark, activity, overlay) {
        val w = activity?.window
        if (w != null) {
            val ctrl = WindowCompat.getInsetsController(w, w.decorView)
            val lightIcons = if (overlay != null) true else !isDark
            ctrl.isAppearanceLightStatusBars = lightIcons
            ctrl.isAppearanceLightNavigationBars = lightIcons
        }
        onDispose { }
    }

    // 启动即探测 root（进程内缓存，幂等）
    LaunchedEffect(Unit) { TvLink.root.probe() }

    Box(Modifier.fillMaxSize()) {
        FlowingLightBackgroundSlot()
        Column(Modifier.fillMaxSize()) {
            TvHeader(
                rootState = rootState,
                localIp = localIp,
                themeState = themeState,
                onCycleSkin = { TvLink.scope.launch { ThemeStore.toggleSkin() } },
                onCycleDark = { TvLink.scope.launch { ThemeStore.cycleDark() } },
                onOpenOverlay = { overlay = it },
                onRootTap = {
                    TvLink.scope.launch {
                        val s = TvLink.root.reprobe()
                        TvToasts.show(
                            if (s is RootManager.State.Granted) "检测到 Root：SMB 445 与微信深扫已解锁"
                            else "无 Root：已按免 Root 模式运行"
                        )
                    }
                },
            )
            Box(Modifier.weight(1f)) {
                when (tab) {
                    TvTab.CONNECT -> ConnectScreen(onGoto = { tab = it })
                    TvTab.REMOTE -> RemoteScreen()
                    TvTab.APPS -> AppsScreen()
                    TvTab.SHARE -> ShareScreen()
                }
            }
            TvBottomNav(selected = tab, onSelect = { tab = it })
        }
        ToastHost()
        when (overlay) {
            "mirror" -> com.tvlink.ui.mirror.MirrorOverlay(onClose = { overlay = null })
            "shot" -> com.tvlink.ui.mirror.ScreenshotOverlay(onClose = { overlay = null })
            else -> Unit
        }
    }
}

/** 页面级流动光斑（玻璃皮肤三枚 orb / 新拟态纯色）。 */
@Composable
private fun FlowingLightBackgroundSlot() {
    com.tvlink.ui.theme.FlowingLightBackground(Modifier.fillMaxSize())
}

// ═══════════════════════════ 头部 ═══════════════════════════

@Composable
private fun TvHeader(
    rootState: RootManager.State,
    localIp: String,
    themeState: ThemeState,
    onCycleSkin: () -> Unit,
    onCycleDark: () -> Unit,
    onOpenOverlay: (String) -> Unit,
    onRootTap: () -> Unit,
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
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "TVLink",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = tvAnimColor(t.textPrimary, "hdr-title"),
                )
                RootPill(rootState, onRootTap)
            }
            Text(
                if (localIp.isBlank()) "本机 IP：未接入局域网" else "本机 IP: $localIp",
                fontSize = 11.sp,
                color = tvAnimColor(t.textSecondary, "hdr-ip"),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvIconButton(
                icon = Icons.Rounded.Cast,
                contentDescription = "屏幕镜像（scrcpy 触摸遥控）",
                onClick = { onOpenOverlay("mirror") },
                size = 36.dp,
                radius = 14.dp,
            )
            TvIconButton(
                icon = Icons.Rounded.PhotoCamera,
                contentDescription = "电视截图",
                onClick = { onOpenOverlay("shot") },
                size = 36.dp,
                radius = 14.dp,
            )
            TvIconButton(
                icon = Icons.Rounded.Palette,
                contentDescription = "切换皮肤（毛玻璃 / 新拟态）",
                onClick = onCycleSkin,
                size = 36.dp,
                radius = 14.dp,
            )
            TvIconButton(
                icon = when (themeState.dark) {
                    DarkMode.LIGHT -> Icons.Rounded.WbSunny
                    DarkMode.DARK -> Icons.Rounded.NightsStay
                    DarkMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                },
                contentDescription = "切换明暗模式",
                onClick = onCycleDark,
                size = 36.dp,
                radius = 14.dp,
            )
        }
    }
}

/** Root / 免 Root 状态胶囊：探测中 → accent；已 Root → amber；无 Root → accent。点击重探。 */
@Composable
private fun RootPill(state: RootManager.State, onTap: () -> Unit) {
    val t = LocalTvTokens.current
    val bg: androidx.compose.ui.graphics.Color
    val fg: androidx.compose.ui.graphics.Color
    val text: String
    when (state) {
        RootManager.State.Unknown -> { bg = t.accentSoft; fg = t.accent; text = "探测中…" }
        is RootManager.State.Granted -> { bg = t.warning.copy(alpha = 0.18f); fg = t.warning; text = "Root 增强已激活" }
        RootManager.State.Denied -> { bg = t.accentSoft; fg = t.accent; text = "免 Root 模式" }
    }
    val bgA = tvAnimColor(bg, "pill-bg")
    val fgA = tvAnimColor(fg, "pill-fg")
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgA)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onTap,
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(fgA))
        Text(text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = fgA, maxLines = 1)
    }
}

// ═══════════════════════════ 底部导航 ═══════════════════════════

@Composable
private fun TvBottomNav(selected: TvTab, onSelect: (TvTab) -> Unit) {
    val t = LocalTvTokens.current
    val items = listOf(
        TvTab.CONNECT to Icons.Rounded.Link,
        TvTab.REMOTE to Icons.Rounded.SettingsRemote,
        TvTab.APPS to Icons.Rounded.FileUpload,
        TvTab.SHARE to Icons.Rounded.Share,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(tvAnimColor(t.navBg, "nav-bg"))
            .border(1.dp, tvAnimColor(t.cardBorder, "nav-border"))
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEach { (tab, icon) ->
            val isSel = tab == selected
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
                Icon(icon, tab.label, tint = fg, modifier = Modifier.size(20.dp))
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