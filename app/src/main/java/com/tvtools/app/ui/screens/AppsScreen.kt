package com.tvtools.app.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.data.TvApp
import com.tvtools.app.ui.apps.AppsViewModel
import com.tvtools.app.ui.apps.DestructiveAppAction
import com.tvtools.app.ui.apps.DestructiveAppRequest
import com.tvtools.app.ui.common.formatBytes
import com.tvtools.app.ui.components.AdaptiveCard
import com.tvtools.app.ui.components.TvBadge
import com.tvtools.app.ui.components.TvButton
import com.tvtools.app.ui.components.TvIconButton
import com.tvtools.app.ui.components.TvInsetTextField
import com.tvtools.app.ui.components.TvSegmentOption
import com.tvtools.app.ui.components.TvSegmented
import com.tvtools.app.ui.components.TvToasts
import com.tvtools.app.ui.components.adaptiveInset
import com.tvtools.app.ui.debloat.DebloatViewModel
import com.tvtools.app.ui.theme.LocalTvTokens
import com.tvtools.app.ui.theme.tvAnimColor
import com.tvtools.app.ui.tools.ApkDocumentPicker
import com.tvtools.app.ui.tools.InstallProgress
import com.tvtools.app.ui.tools.InstallStage
import com.tvtools.app.ui.tools.PhoneAppItem
import com.tvtools.app.ui.tools.ToolsViewModel
import kotlinx.coroutines.launch

private enum class AppSubtab { LOCAL, TV, DEBLOAT }

/** 字母磁贴配色（APK 卡片首字母背景）。 */
internal val TILE_COLORS = listOf(
    Color(0xFF0EA5E9), Color(0xFF8B5CF6), Color(0xFFF59E0B),
    Color(0xFF10B981), Color(0xFF3B82F6), Color(0xFFF43F5E),
)

internal fun tileColor(seed: String): Color =
    TILE_COLORS[(seed.hashCode() and 0x7FFFFFFF) % TILE_COLORS.size]

/** Tab 3：应用推送 —— 手机 APK 安装 + 电视应用管理 + 预装精简。 */
@Composable
fun AppsScreen() {
    val t = LocalTvTokens.current
    var subtab by remember { mutableStateOf(AppSubtab.LOCAL) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TvSegmented(
            options = listOf(
                TvSegmentOption(AppSubtab.LOCAL, "手机应用"),
                TvSegmentOption(AppSubtab.TV, "电视应用"),
                TvSegmentOption(AppSubtab.DEBLOAT, "预装精简"),
            ),
            selected = subtab,
            onSelect = { subtab = it },
        )
        when (subtab) {
            AppSubtab.LOCAL -> LocalPushTab()
            AppSubtab.TV -> TvAppsTab()
            AppSubtab.DEBLOAT -> DebloatTab()
        }
    }
}

// ═══════════════════════════ 手机应用（本地 APK 安装） ═══════════════════════════

@Composable
private fun LocalPushTab() {
    val t = LocalTvTokens.current
    val tools: ToolsViewModel = viewModel()
    val ui by tools.ui.collectAsState()
    val phoneApps by tools.phoneApps.collectAsState()
    val pendingShare by AppServices.pendingShare.collectAsState()

    val picker = rememberLauncherForActivityResult(ApkDocumentPicker()) { uri ->
        uri?.let { tools.onApkDocumentSelected(it) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // ─────────────── 手动安装 ───────────────
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tvAnimColor(t.accent.copy(alpha = 0.15f), "man-tile")),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Upload, null, tint = tvAnimColor(t.accent, "man-icon"), modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("手动安装 APK", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "man-title"))
                    Text(
                        "选择手机里的 APK / APKS / XAPK，推送到电视安装",
                        fontSize = 10.sp,
                        color = tvAnimColor(t.textSecondary, "man-sub"),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            TvButton(
                onClick = { picker.launch(null) },
                modifier = Modifier.fillMaxWidth(),
                fill = tvAnimColor(t.accent, "man-btn"),
            ) {
                Icon(Icons.Rounded.FolderOpen, null, tint = Color.White, modifier = Modifier.size(15.dp))
                Text("选择 APK 文件", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
        }

        // ─────────────── 收到的分享 ───────────────
        pendingShare?.let { (uri, mime) ->
            AdaptiveCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("收到的分享", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.textPrimary, "shr-title"))
                        Text(
                            if (mime == "application/vnd.android.package-archive") "APK 安装包，可直接装到电视" else (mime ?: "文件"),
                            fontSize = 10.sp, color = tvAnimColor(t.textMuted, "shr-sub"), maxLines = 1,
                        )
                    }
                    if (mime == "application/vnd.android.package-archive") {
                        TvButton(
                            onClick = {
                                tools.installApk(uri)
                                AppServices.pendingShare.value = null
                            },
                            fill = tvAnimColor(t.accent, "shr-btn"),
                            radius = 12.dp,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text("安装到电视", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
            }
        }

        // ─────────────── 安装进度 ───────────────
        ui.install?.let { ip ->
            AdaptiveCard(contentPadding = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(ip.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "ins-title"), maxLines = 1)
                        TvBadge(stageLabel(ip.stage), stageColor(ip.stage))
                    }
                    if (ip.totalBytes > 0) {
                        LinearProgressIndicator(
                            progress = { (ip.doneBytes.toFloat() / ip.totalBytes.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = tvAnimColor(t.accent, "ins-bar"),
                            trackColor = tvAnimColor(t.cardInset, "ins-track"),
                        )
                        Text(
                            "${formatBytes(ip.doneBytes)} / ${formatBytes(ip.totalBytes)} · ${ip.percent}%",
                            fontSize = 10.sp, color = tvAnimColor(t.textSecondary, "ins-bytes"),
                        )
                    }
                    ip.error?.let {
                        Text(it, fontSize = 10.sp, color = tvAnimColor(t.danger, "ins-err"))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (ip.stage == InstallStage.FAILED && ui.canRetryInstall) {
                            TvButton(
                                onClick = { tools.retryInstall() },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                radius = 12.dp,
                            ) {
                                Text("重试", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "ins-retry"))
                            }
                        }
                        TvButton(
                            onClick = {
                                if (ip.stage == InstallStage.SENDING || ip.stage == InstallStage.PREPARING) tools.cancelInstall()
                                else tools.dismissInstallStatus()
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                            radius = 12.dp,
                        ) {
                            Text(if (ip.stage == InstallStage.SENDING) "取消" else "关闭", fontSize = 10.sp, color = tvAnimColor(t.textSecondary, "ins-dismiss"))
                        }
                    }
                }
            }
        }

        // ─────────────── 手机应用列表 ───────────────
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("手机应用安装", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "pha-title"))
                TvButton(
                    onClick = { tools.loadPhoneApps() },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    radius = 11.dp,
                ) {
                    Text("加载列表", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "pha-btn"))
                }
            }
            Spacer(Modifier.height(10.dp))
            if (phoneApps.isEmpty()) {
                InsetHint("点「加载列表」读取手机上的应用，选中后一键装到电视。")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    phoneApps.forEach { item ->
                        PhoneAppRow(item = item) { tools.installPhoneApp(item) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneAppRow(item: PhoneAppItem, onInstall: () -> Unit) {
    val t = LocalTvTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .adaptiveInset(16.dp)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = remember(item.packageName) {
            runCatching {
                val d = item.icon ?: return@runCatching null
                val w = d.intrinsicWidth.coerceAtLeast(1)
                val h = d.intrinsicHeight.coerceAtLeast(1)
                val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                d.setBounds(0, 0, w, h)
                d.draw(android.graphics.Canvas(bmp))
                bmp.asImageBitmap()
            }.getOrNull()
        }
        if (icon != null) {
            Image(icon, null, Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)))
        } else {
            val c = tileColor(item.packageName)
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(item.label.firstOrNull()?.toString() ?: "?", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(item.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "pha-name"), maxLines = 1)
            Text(item.packageName, fontSize = 10.sp, color = tvAnimColor(t.textMuted, "pha-pkg"), maxLines = 1)
        }
        TvButton(
            onClick = onInstall,
            fill = tvAnimColor(t.accent, "pha-inst"),
            radius = 12.dp,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Text("安装", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
    }
}

// ═══════════════════════════ 电视应用 ═══════════════════════════

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun TvAppsTab() {
    val t = LocalTvTokens.current
    val vm: AppsViewModel = viewModel()
    val ui by vm.ui.collectAsState()
    val undo by vm.undo.collectAsState()
    var menuApp by remember { mutableStateOf<TvApp?>(null) }
    var pendingAction by remember { mutableStateOf<DestructiveAppRequest?>(null) }

    LaunchedEffect(Unit) { vm.messages.collect { TvToasts.show(it) } }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("电视上的应用", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "tva-title"))
                TvBadge("${ui.apps.size} 个", tvAnimColor(t.accent, "tva-badge"))
            }
            Spacer(Modifier.height(10.dp))
            TvInsetTextField(
                value = ui.search,
                onValueChange = vm::setSearch,
                placeholder = "搜索应用…",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            if (ui.loading) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = tvAnimColor(t.accent, "tva-load"))
                    Text("正在读取电视应用列表…", fontSize = 11.sp, color = tvAnimColor(t.textSecondary, "tva-load-t"))
                }
            } else if (ui.apps.isEmpty()) {
                InsetHint("未连接电视或列表为空 —— 去「设备连接」页连上电视后，这里会列出全部应用。")
            } else if (ui.visible.isEmpty()) {
                InsetHint("没有匹配「${ui.search}」的应用。")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ui.visible.forEach { app ->
                        TvAppCard(
                            app = app,
                            running = ui.runningPkgs.contains(app.packageName),
                            busy = ui.busyPkg == app.packageName,
                            onVisible = { vm.requestIcons(listOf(app)) },
                            onClick = { vm.launch(app) },
                            onForceStop = { vm.forceStop(app) },
                            onUninstall = { pendingAction = vm.prepareDestructiveAction(DestructiveAppAction.Uninstall, app) },
                            onMenu = { menuApp = app },
                        )
                    }
                }
            }
        }

        // ─────────────── 撤销条 ───────────────
        undo?.let { u ->
            AdaptiveCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Warning, null, tint = tvAnimColor(t.warning, "undo-ic"), modifier = Modifier.size(16.dp))
                    Text(u.label, fontSize = 11.sp, color = tvAnimColor(t.textPrimary, "undo-t"), modifier = Modifier.weight(1f), maxLines = 1)
                    TvButton(
                        onClick = { vm.undoLast() },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        radius = 11.dp,
                    ) {
                        Text("撤销", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "undo-btn"))
                    }
                    TvIconButton(Icons.Rounded.Close, "关闭", { vm.dismissUndo() }, size = 28.dp, radius = 14.dp)
                }
            }
        }
    }

    // ─────────────── 应用操作菜单 ───────────────
    menuApp?.let { app ->
        ModalBottomSheet(onDismissRequest = { menuApp = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Text(
                    app.label ?: app.packageName,
                    fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    color = tvAnimColor(LocalTvTokens.current.textPrimary, "menu-title"),
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                SheetAction("启动", { menuApp = null; vm.launch(app) })
                SheetAction("强制停止", { menuApp = null; vm.forceStop(app) })
                SheetAction(if (app.enabled) "停用" else "启用", { menuApp = null; vm.enable(app) })
                SheetAction("卸载", { menuApp = null; pendingAction = vm.prepareDestructiveAction(DestructiveAppAction.Uninstall, app) })
                SheetAction("清除数据", { menuApp = null; pendingAction = vm.prepareDestructiveAction(DestructiveAppAction.ClearData, app) })
                SheetAction("下载 APK", { menuApp = null; vm.downloadApk(app) })
                SheetAction("电视中打开", { menuApp = null; vm.openOnTv(app) })
                if (app.iconPath == null) {
                    SheetAction("加载图标", { menuApp = null; vm.loadIconNow(app) })
                }
            }
        }
    }

    // ─────────────── 破坏性操作确认 ───────────────
    pendingAction?.let { request ->
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(androidx.compose.ui.res.stringResource(request.action.label)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(request.apps.joinToString("、") { it.label ?: it.packageName })
                    if (request.action == DestructiveAppAction.ClearData) {
                        Text("清除数据会抹掉应用内的登录与缓存，图标保留。", fontSize = 11.sp, color = tvAnimColor(LocalTvTokens.current.textMuted, "conf-sub"))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingAction = null
                    vm.confirmDestructiveAction(request)
                }) { Text(androidx.compose.ui.res.stringResource(request.action.label)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun TvAppCard(
    app: TvApp,
    running: Boolean,
    busy: Boolean,
    onVisible: () -> Unit,
    onClick: () -> Unit,
    onForceStop: () -> Unit,
    onUninstall: () -> Unit,
    onMenu: () -> Unit,
) {
    val t = LocalTvTokens.current
    LaunchedEffect(app.packageName) { onVisible() }
    val icon = remember(app.packageName, app.iconPath) {
        app.iconPath?.let { runCatching { BitmapFactory.decodeFile(it)?.asImageBitmap() }.getOrNull() }
    }
    AdaptiveCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onClick,
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(tvAnimColor(t.cardInset, "tvapp-icon")),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(icon, null, Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)))
                }
            } else {
                val c = tileColor(app.packageName)
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        (app.label ?: app.packageName).firstOrNull()?.uppercase() ?: "?",
                        fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c,
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        app.label ?: app.packageName,
                        fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = tvAnimColor(t.textPrimary, "tvapp-name"), maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (app.isSystemApp) TvBadge("系统", tvAnimColor(t.warning, "tvapp-sys"))
                    if (!app.enabled) TvBadge("已停用", tvAnimColor(t.danger, "tvapp-off"))
                    if (running) TvBadge("运行中", tvAnimColor(t.success, "tvapp-run"))
                }
                val meta = buildString {
                    app.versionName?.let { append("v$it") }
                    append(" · ${formatBytes(app.sizeBytes)}")
                    if (isEmpty()) append(app.packageName)
                }
                Text(meta, fontSize = 10.sp, color = tvAnimColor(t.textMuted, "tvapp-meta"), maxLines = 1)
            }
            if (busy) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = tvAnimColor(t.accent, "tvapp-busy"))
            } else {
                TvIconButton(Icons.Rounded.Close, "停止", onForceStop, size = 32.dp, radius = 11.dp)
                TvIconButton(Icons.Rounded.Delete, "卸载", onUninstall, size = 32.dp, radius = 11.dp)
                TvIconButton(Icons.Rounded.MoreVert, "更多", onMenu, size = 32.dp, radius = 11.dp)
            }
        }
    }
}

@Composable
private fun SheetAction(label: String, onClick: () -> Unit) {
    val t = LocalTvTokens.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick,
            )
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 12.sp, color = tvAnimColor(t.textPrimary, "sheet-act"), modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.PlayArrow, null, tint = tvAnimColor(t.textMuted, "sheet-arrow"), modifier = Modifier.size(14.dp))
    }
}

// ═══════════════════════════ 预装精简 ═══════════════════════════

@Composable
private fun DebloatTab() {
    val t = LocalTvTokens.current
    val vm: DebloatViewModel = viewModel()
    val ui by vm.ui.collectAsState()

    LaunchedEffect(Unit) { vm.load() }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("预装精简", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "dbl-title"))
                TvBadge(ui.sourceLabel, tvAnimColor(t.accent, "dbl-src"))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (ui.connected) "已连接 ${ui.identity?.model ?: "电视"} · 勾选后批量停用，可撤销"
                else "连接电视后加载预装列表，按机型推荐停用",
                fontSize = 10.sp, color = tvAnimColor(t.textMuted, "dbl-sub"),
            )
            Spacer(Modifier.height(10.dp))
            TvInsetTextField(
                value = ui.query,
                onValueChange = vm::setQuery,
                placeholder = "搜索包名…",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvButton(
                    onClick = { vm.openProfilePicker() },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    radius = 13.dp,
                ) {
                    Text("机型方案", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "dbl-prof"))
                }
                TvButton(
                    onClick = { vm.selectAll() },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    radius = 13.dp,
                ) {
                    Text("全选", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "dbl-all"))
                }
                TvButton(
                    onClick = { vm.disableSelected() },
                    modifier = Modifier.weight(1f),
                    fill = tvAnimColor(t.accent, "dbl-dis"),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    radius = 13.dp,
                ) {
                    Text("停用所选", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvButton(
                    onClick = { vm.restoreAll() },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    radius = 13.dp,
                ) {
                    Text("全部恢复", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "dbl-rest"))
                }
                TvButton(
                    onClick = { vm.refreshPackages() },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    radius = 13.dp,
                ) {
                    Text("刷新包列表", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "dbl-ref"))
                }
            }
            if (ui.busy) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { if (ui.progressTotal > 0) ui.progressDone.toFloat() / ui.progressTotal else 0f },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = tvAnimColor(t.accent, "dbl-bar"),
                    trackColor = tvAnimColor(t.cardInset, "dbl-track"),
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("处理中 ${ui.progressDone}/${ui.progressTotal}", fontSize = 10.sp, color = tvAnimColor(t.textSecondary, "dbl-prog"))
                    TvButton(
                        onClick = { vm.cancel() },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        radius = 10.dp,
                    ) {
                        Text("取消", fontSize = 10.sp, color = tvAnimColor(t.textSecondary, "dbl-cancel"))
                    }
                }
            }
            ui.error?.let {
                Spacer(Modifier.height(8.dp))
                InsetHint(it)
            }
            if (ui.history.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("已记录 ${ui.history.size} 步，可撤销", fontSize = 10.sp, color = tvAnimColor(t.textMuted, "dbl-hist"))
                    TvButton(
                        onClick = { vm.undoLast() },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        radius = 10.dp,
                    ) {
                        Text("撤销上一步", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "dbl-undo"))
                    }
                }
            }
        }

        // ─────────────── 精简列表 ───────────────
        if (!ui.connected) {
            AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
                InsetHint("未连接电视 —— 预装列表需要读取电视上的包。去「设备连接」页连上电视。")
            }
        } else if (ui.loading && ui.rows.isEmpty()) {
            AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = tvAnimColor(t.accent, "dbl-load"))
                    Text("正在读取预装列表…", fontSize = 11.sp, color = tvAnimColor(t.textSecondary, "dbl-load-t"))
                }
            }
        } else {
            AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (ui.rows.isEmpty()) {
                        InsetHint("没有匹配的预装项。")
                    } else {
                        ui.rows.groupBy { it.group }.forEach { (group, rows) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    group ?: "未分组",
                                    fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                                    color = tvAnimColor(t.textMuted, "dbl-group"),
                                )
                                TvButton(
                                    onClick = { vm.selectGroup(group ?: "") },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    radius = 9.dp,
                                ) {
                                    Text("选组", fontSize = 9.sp, color = tvAnimColor(t.accent, "dbl-selgrp"))
                                }
                            }
                            rows.forEach { row ->
                                DebloatRowCard(
                                    row = row,
                                    onToggle = { vm.toggle(row.packageName) },
                                    onEnable = { vm.enable(row.packageName) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ─────────────── 机型方案选择 ───────────────
    if (ui.showProfilePicker) {
        AlertDialog(
            onDismissRequest = { vm.dismissProfilePicker() },
            title = { Text("机型方案") },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ui.profiles.forEach { profile ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() },
                                ) {
                                    vm.chooseProfile(profile.id)
                                    vm.dismissProfilePicker()
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Smartphone, null, tint = tvAnimColor(t.accent, "prof-ic"), modifier = Modifier.size(16.dp))
                            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                Text(profile.tv.ifBlank { profile.brand }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.textPrimary, "prof-tv"))
                                Text("${profile.brand} · ${profile.os}", fontSize = 10.sp, color = tvAnimColor(t.textMuted, "prof-sub"))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.dismissProfilePicker() }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun DebloatRowCard(row: com.tvtools.app.ui.debloat.DebloatRow, onToggle: () -> Unit, onEnable: () -> Unit) {
    val t = LocalTvTokens.current
    val riskColor = when (row.risk) {
        com.tvtools.app.data.DebloatRisk.SAFE -> t.success
        com.tvtools.app.data.DebloatRisk.CAUTION -> t.warning
        com.tvtools.app.data.DebloatRisk.CORE -> t.danger
        com.tvtools.app.data.DebloatRisk.HOME -> t.accent
    }
    val riskLabel = when (row.risk) {
        com.tvtools.app.data.DebloatRisk.SAFE -> "安全"
        com.tvtools.app.data.DebloatRisk.CAUTION -> "谨慎"
        com.tvtools.app.data.DebloatRisk.CORE -> "核心"
        com.tvtools.app.data.DebloatRisk.HOME -> "桌面"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .adaptiveInset(16.dp)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = row.selected,
            onCheckedChange = { if (row.canDisable) onToggle() },
            enabled = row.canDisable,
            colors = androidx.compose.material3.CheckboxDefaults.colors(
                checkedColor = tvAnimColor(t.accent, "dbl-cb"),
            ),
            modifier = Modifier.size(30.dp),
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    row.packageName.substringAfterLast('.'),
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = tvAnimColor(t.textPrimary, "dbl-pkg"), maxLines = 1,
                )
                TvBadge(riskLabel, tvAnimColor(riskColor, "dbl-risk"))
                if (row.alreadyDisabled) TvBadge("已停用", tvAnimColor(t.textMuted, "dbl-off"))
                if (row.protectedByHome) TvBadge("桌面保护", tvAnimColor(t.warning, "dbl-home"))
            }
            Text(row.packageName, fontSize = 9.sp, color = tvAnimColor(t.textMuted, "dbl-full"), maxLines = 1)
            row.note?.let {
                Text(it, fontSize = 9.5.sp, lineHeight = 14.sp, color = tvAnimColor(t.textSecondary, "dbl-note"), maxLines = 2)
            }
        }
        if (row.canEnable) {
            TvButton(
                onClick = onEnable,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                radius = 10.dp,
            ) {
                Text("启用", fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "dbl-en"))
            }
        }
    }
}

// ═══════════════════════════ 小工具 ═══════════════════════════

private fun stageLabel(stage: InstallStage): String = when (stage) {
    InstallStage.PREPARING -> "准备中"
    InstallStage.SENDING -> "传输中"
    InstallStage.VERIFYING -> "校验中"
    InstallStage.INSTALLING -> "安装中"
    InstallStage.DONE -> "完成"
    InstallStage.FAILED -> "失败"
}

@Composable
private fun stageColor(stage: InstallStage): androidx.compose.ui.graphics.Color {
    val t = LocalTvTokens.current
    return when (stage) {
        InstallStage.DONE -> tvAnimColor(t.success, "stg-ok")
        InstallStage.FAILED -> tvAnimColor(t.danger, "stg-bad")
        else -> tvAnimColor(t.accent, "stg-run")
    }
}