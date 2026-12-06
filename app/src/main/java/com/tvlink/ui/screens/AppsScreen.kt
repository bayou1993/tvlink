package com.tvlink.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvlink.TvLink
import com.tvlink.data.ScannedApk
import com.tvlink.ui.components.AdaptiveCard
import com.tvlink.ui.components.TvBadge
import com.tvlink.ui.components.TvButton
import com.tvlink.ui.components.TvIconButton
import com.tvlink.ui.components.TvSegmentOption
import com.tvlink.ui.components.TvSegmented
import com.tvlink.ui.components.TvSwitch
import com.tvlink.ui.components.TvToasts
import com.tvlink.ui.components.TvInsetTextField
import com.tvlink.ui.components.adaptiveInset
import com.tvlink.ui.theme.LocalTvTokens
import com.tvlink.ui.theme.tvAnimColor
import kotlinx.coroutines.launch

private enum class AppSubtab { LOCAL, TV }

/** 字母磁贴配色（APK 卡片首字母背景）。 */
private val TILE_COLORS = listOf(
    Color(0xFF0EA5E9), Color(0xFF8B5CF6), Color(0xFFF59E0B),
    Color(0xFF10B981), Color(0xFF3B82F6), Color(0xFFF43F5E),
)

private fun tileColor(seed: String): Color = TILE_COLORS[(seed.hashCode() and 0x7FFFFFFF) % TILE_COLORS.size]

/** Tab 3：应用推送 —— 微信导入 + 手机 APK 扫描 + 电视应用管理。 */
@Composable
fun AppsScreen() {
    val t = LocalTvTokens.current
    val scanner = TvLink.scanner
    val adb = TvLink.adb
    val apks by scanner.apks.collectAsState()
    val scanning by scanner.scanning.collectAsState()
    val tvApps by adb.tvApps.collectAsState()
    val connected by adb.connected.collectAsState()
    val installing by adb.installing.collectAsState()
    val pendingUri by TvLink.pendingApkUri.collectAsState()

    var subtab by remember { mutableStateOf(AppSubtab.LOCAL) }
    var showWechat by remember { mutableStateOf(false) }

    // 回到页面时静默重扫：微信「保存到手机」的 5 分钟内新包自动置顶高亮
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        TvLink.scope.launch { scanner.rescan() }
    }

    // SEND / VIEW intent 送来的 APK（微信「用其他应用打开」/ 文件管理器点开）
    LaunchedEffect(pendingUri) {
        val uri = pendingUri ?: return@LaunchedEffect
        TvLink.pendingApkUri.value = null
        val apk = scanner.importFromUri(uri)
        TvToasts.show(
            if (apk != null) "已识别：${apk.displayName}，点卡片「推送安装」"
            else "识别失败：不是有效的 APK 文件"
        )
        if (apk != null) subtab = AppSubtab.LOCAL
    }

    fun install(apk: ScannedApk) {
        TvLink.scope.launch {
            TvToasts.show("推送中：${apk.displayName} …")
            val readable = scanner.readableCopy(apk)
            val outcome = adb.installApk(readable)
            TvToasts.show(if (outcome.success) "安装成功：${apk.displayName}" else "安装失败：${outcome.message}")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ─────────────── 手动推送：本地文件 & 公网链接 ───────────────
        val fetchProgress by scanner.fetchProgress.collectAsState()
        var apkUrl by remember { mutableStateOf("") }
        var manualBusy by remember { mutableStateOf(false) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            TvLink.scope.launch {
                TvToasts.show("导入本地安装包 …")
                val apk = scanner.importFromUri(uri)
                if (apk != null) {
                    TvToasts.show("已识别：${apk.displayName}，推送电视")
                    subtab = AppSubtab.LOCAL
                    install(apk)
                } else {
                    TvToasts.show("导入失败：不是有效的 APK 文件")
                }
            }
        }
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        Icon(Icons.Rounded.FolderOpen, null, tint = tvAnimColor(t.accent, "man-icon"), modifier = Modifier.size(24.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("手动推送", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "man-title"))
                        Text(
                            "微信 / 本地文件 / 公网链接，三源直推电视",
                            fontSize = 11.sp,
                            color = tvAnimColor(t.textSecondary, "man-sub"),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvButton(
                        onClick = { showWechat = true },
                        fill = tvAnimColor(t.success, "wx-btn"),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Chat, null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Text("微信导入", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                    TvButton(
                        onClick = {
                            picker.launch(
                                arrayOf(
                                    "application/vnd.android.package-archive",
                                    "application/octet-stream",
                                    "*/*",
                                )
                            )
                        },
                        enabled = !manualBusy,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.FolderOpen, null, tint = tvAnimColor(t.accent, "man-btn"), modifier = Modifier.size(14.dp))
                            Text("选择本地 APK", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "man-btnt"))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvInsetTextField(
                        value = apkUrl,
                        onValueChange = { apkUrl = it },
                        placeholder = "粘公网链接（http/https .apk）",
                        modifier = Modifier.weight(1f),
                    )
                    TvButton(
                        onClick = {
                            val url = apkUrl.trim()
                            if (url.isEmpty()) return@TvButton
                            manualBusy = true
                            TvLink.scope.launch {
                                val apk = scanner.fetchUrl(url)
                                manualBusy = false
                                if (apk != null) install(apk)
                                else TvToasts.show("拉取失败：链接不可达或非 APK")
                            }
                        },
                        enabled = apkUrl.isNotBlank() && !manualBusy,
                    ) {
                        Text(
                            if (fetchProgress in 0..100) "$fetchProgress%" else "拉取并推送",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = tvAnimColor(t.accent, "man-fetch"),
                        )
                    }
                }
            }
        }

        TvSegmented(
            options = listOf(
                TvSegmentOption(AppSubtab.LOCAL, "手机自动扫描 (${apks.size})"),
                TvSegmentOption(AppSubtab.TV, "电视已装应用 (${tvApps.size})"),
            ),
            selected = subtab,
            onSelect = { subtab = it },
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
        when (subtab) {
            AppSubtab.LOCAL -> {
                // 5 分钟内新保存的包 → 高亮置顶
                val recent = apks.filter { it.recent }
                recent.firstOrNull()?.let { apk ->
                    RecentApkCard(apk = apk, installing = installing == apk.path, onInstall = ::install)
                }
                if (scanning && apks.isEmpty()) {
                    Box(Modifier.fillMaxWidth().adaptiveInset(16.dp).padding(12.dp)) {
                        Text("正在扫描手机里的安装包…", fontSize = 11.sp, color = tvAnimColor(t.textSecondary, "apk-scan"))
                    }
                }
                if (apks.isEmpty() && !scanning) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        EmptyHint("还没扫描到 APK\n在微信里保存一个安装包再回到本页，或点上方「导入指引」。")
                    }
                }
                apks.filterNot { it.recent }.forEach { apk ->
                    ApkCard(apk = apk, installing = installing == apk.path, onInstall = ::install)
                }
            }
            AppSubtab.TV -> {
                if (connected == null) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        EmptyHint("尚未连接电视\n去「设备连接」页扫描并连接电视后，这里会列出电视上已装的应用。")
                    }
                } else {
                    if (tvApps.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            EmptyHint("正在读取电视应用列表…")
                        }
                    }
                    tvApps.forEach { app ->
                        TvAppCard(
                            app = app,
                            onForceStop = {
                                TvLink.scope.launch {
                                    adb.forceStop(app.packageName)
                                    TvToasts.show("已强停：${app.label ?: app.packageName}")
                                }
                            },
                            onUninstall = {
                                TvLink.scope.launch {
                                    val ok = adb.uninstall(app.packageName)
                                    TvToasts.show(if (ok) "已卸载：${app.label ?: app.packageName}" else "卸载失败")
                                    if (ok) adb.loadApps(force = true)
                                }
                            },
                        )
                    }
                }
            }
        }
            }
        }
    }

    if (showWechat) {
        WeChatSheet(onDismiss = { showWechat = false })
    }
}

// ═══════════════════════════ APK 卡片 ═══════════════════════════

/** 高亮置顶卡：发现刚保存的安装包（accent 描边）。 */
@Composable
private fun RecentApkCard(apk: ScannedApk, installing: Boolean, onInstall: (ScannedApk) -> Unit) {
    val t = LocalTvTokens.current
    val accent = tvAnimColor(t.accent, "recent-border")
    AdaptiveCard(
        modifier = Modifier.border(1.5.dp, accent, RoundedCornerShape(24.dp)),
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LetterTile(apk)
            Column(Modifier.weight(1f)) {
                Text(
                    "发现刚保存的安装包，点击立即安装到电视",
                    fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                    color = accent,
                )
                Spacer(Modifier.height(2.dp))
                Text(apk.displayName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "recent-name"), maxLines = 1)
                Text(apk.sizeLabel, fontSize = 10.sp, color = tvAnimColor(t.textSecondary, "recent-size"))
            }
            TvButton(
                onClick = { onInstall(apk) },
                enabled = !installing,
                fill = tvAnimColor(t.accent, "recent-btn"),
                radius = 12.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(if (installing) "安装中…" else "立即安装", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
        }
    }
}

/** 普通 APK 卡：字母磁贴 + 来源徽章 + 包名/版本 + 大小/目录 + 推送安装。 */
@Composable
private fun ApkCard(apk: ScannedApk, installing: Boolean, onInstall: (ScannedApk) -> Unit) {
    val t = LocalTvTokens.current
    AdaptiveCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LetterTile(apk)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(apk.displayName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "apk-name"), maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    val (badge, color) = when (apk.source) {
                        ScannedApk.Source.IMPORTED -> "微信保存" to t.success
                        ScannedApk.Source.ROOT_DEEP -> "深扫" to t.warning
                        ScannedApk.Source.MEDIASTORE -> "手机扫描" to t.accent
                    }
                    TvBadge(badge, tvAnimColor(color, "apk-badge"))
                }
                val meta = buildString {
                    apk.packageName?.let { append(it) }
                    apk.versionName?.let { append(" · v$it") }
                    if (isEmpty()) append("未解析包名")
                }
                Text(meta, fontSize = 10.sp, color = tvAnimColor(t.textSecondary, "apk-meta"), maxLines = 1)
                Text("${apk.sizeLabel} · ${apk.dirLabel}", fontSize = 10.sp, color = tvAnimColor(t.textMuted, "apk-dir"), maxLines = 1)
            }
            TvButton(
                onClick = { onInstall(apk) },
                enabled = !installing,
                radius = 12.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(if (installing) "安装中…" else "推送安装", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "apk-btn"))
            }
        }
    }
}

/** 首字母磁贴（44dp，配色按包名/路径散列）。 */
@Composable
private fun LetterTile(apk: ScannedApk) {
    val c = tileColor(apk.packageName ?: apk.path)
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(c.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            apk.displayName.firstOrNull()?.uppercase() ?: "?",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = c,
        )
    }
}

/** 电视已装应用卡：图标/字母 + 包名版本 + 强停/卸载。 */
@Composable
private fun TvAppCard(app: com.tvlink.adb.TvApp, onForceStop: () -> Unit, onUninstall: () -> Unit) {
    val t = LocalTvTokens.current
    val adb = TvLink.adb
    var icon by remember(app.packageName) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(app.packageName) { icon = adb.iconFor(app) }

    AdaptiveCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ic = icon
            if (ic != null) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(tvAnimColor(t.cardInset, "tvapp-icon")),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.foundation.Image(
                        bitmap = ic.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                    )
                }
            } else {
                LetterTileFor(app.packageName)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.label ?: app.packageName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "tvapp-name"), maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    if (app.isSystem) TvBadge("系统", tvAnimColor(t.warning, "tvapp-sys"))
                }
                Text("${app.packageName} · v${app.versionName ?: "?"}", fontSize = 10.sp, color = tvAnimColor(t.textSecondary, "tvapp-meta"), maxLines = 1)
            }
            TvButton(onClick = onForceStop, radius = 12.dp, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)) {
                Text("强停", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.textSecondary, "tvapp-fs"))
            }
            TvButton(onClick = onUninstall, radius = 12.dp, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)) {
                Text("卸载", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.danger, "tvapp-un"))
            }
        }
    }
}

@Composable
private fun LetterTileFor(seed: String) {
    val c = tileColor(seed)
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(c.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(seed.firstOrNull()?.uppercase() ?: "?", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c)
    }
}

@Composable
private fun EmptyHint(text: String) {
    val t = LocalTvTokens.current
    Box(Modifier.fillMaxWidth().adaptiveInset(16.dp).padding(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.FolderOpen, null, tint = tvAnimColor(t.textMuted, "empty-icon"), modifier = Modifier.size(18.dp))
            Text(text, fontSize = 11.sp, lineHeight = 17.sp, color = tvAnimColor(t.textSecondary, "empty-text"))
        }
    }
}

// ═══════════════════════════ 微信导入 BottomSheet ═══════════════════════════

/** 从微信导入安装包（3 步极速）：步骤说明 + 打开微信 + SAF 选包 + 深扫开关。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun WeChatSheet(onDismiss: () -> Unit) {
    val t = LocalTvTokens.current
    val scanner = TvLink.scanner
    val rooted = TvLink.root.isRooted
    var deepScan by remember { mutableStateOf(TvLink.prefs.deepScanWechat) }

    val pickApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            TvLink.scope.launch {
                val apk = scanner.importFromUri(it)
                TvToasts.show(
                    if (apk != null) "已识别：${apk.displayName}，回应用推送页点「推送安装」"
                    else "识别失败：不是有效的 APK 文件"
                )
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = tvAnimColor(t.cardBgStrong, "wx-sheet"),
        contentColor = tvAnimColor(t.textPrimary, "wx-sheet-fg"),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(tvAnimColor(t.success, "wx-dot")))
                    Text("从微信导入安装包 (3 步极速)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "wx-title"))
                }
                TvIconButton(Icons.Rounded.Close, "关闭", onDismiss, size = 28.dp, radius = 14.dp)
            }
            Spacer(Modifier.height(14.dp))
            WeChatStep(
                1,
                "在微信聊天里点开 APK 文件",
                "微信默认把它存成 xxx.apk.1，点开文件预览页即可。",
            )
            Spacer(Modifier.height(8.dp))
            WeChatStep(
                2,
                "右上角「···」→「保存到手机」",
                "或选「用其他应用打开」→ TVLink，免保存直传。",
            )
            Spacer(Modifier.height(8.dp))
            WeChatStep(
                3,
                "切回本应用自动置顶识别",
                "后台监听 Download/WeiXin/，并自动去掉 .1 后缀。",
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    onClick = {
                        val intent = TvLink.app.packageManager.getLaunchIntentForPackage("com.tencent.mm")
                        if (intent != null) {
                            TvLink.app.startActivity(intent)
                            onDismiss()
                        } else {
                            TvToasts.show("这台手机没装微信")
                        }
                    },
                    modifier = Modifier.weight(1f),
                    fill = tvAnimColor(t.success, "wx-open"),
                ) {
                    Text("打开微信", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                TvButton(
                    onClick = { pickApk.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("选择 APK 文件", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "wx-pick"))
                }
            }
            Spacer(Modifier.height(14.dp))
            if (rooted) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .adaptiveInset(16.dp)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("深度扫描微信私有目录", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.textPrimary, "wx-deep"))
                        Text(
                            "Android/data/com.tencent.mm/MicroMsg/ 最近 3 天",
                            fontSize = 10.sp,
                            color = tvAnimColor(t.textMuted, "wx-deep-sub"),
                        )
                    }
                    TvSwitch(
                        checked = deepScan,
                        onCheckedChange = {
                            deepScan = it
                            TvLink.prefs.deepScanWechat = it
                            TvLink.scope.launch { scanner.rescan(force = true) }
                        },
                        trackOn = tvAnimColor(t.accent, "wx-deep-sw"),
                    )
                }
            } else {
                Box(Modifier.fillMaxWidth().adaptiveInset(16.dp).padding(12.dp)) {
                    Text(
                        "需 Root 才能深扫微信私有目录（当前为免 Root 模式，仅扫公共目录）",
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                        color = tvAnimColor(t.textMuted, "wx-noroot"),
                    )
                }
            }
        }
    }
}

/** 步骤行：编号圆点 + 标题 + 说明。 */
@Composable
private fun WeChatStep(index: Int, title: String, desc: String) {
    val t = LocalTvTokens.current
    Row(
        Modifier
            .fillMaxWidth()
            .adaptiveInset(16.dp)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(tvAnimColor(t.success, "step-num")),
            contentAlignment = Alignment.Center,
        ) {
            Text("$index", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Column {
            Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.textPrimary, "step-title"))
            Text(desc, fontSize = 10.sp, lineHeight = 15.sp, color = tvAnimColor(t.textSecondary, "step-desc"))
        }
    }
}