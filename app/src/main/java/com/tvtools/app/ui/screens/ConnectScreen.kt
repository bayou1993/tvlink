package com.tvtools.app.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.AppServices
import com.tvtools.app.TvToolsApp
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.data.BrandKnowledge
import com.tvtools.app.data.DeviceProto
import com.tvtools.app.data.TvDevice
import com.tvtools.app.ui.components.AdaptiveCard
import com.tvtools.app.ui.components.TvBadge
import com.tvtools.app.ui.components.TvButton
import com.tvtools.app.ui.components.TvIconButton
import com.tvtools.app.ui.components.TvInsetTextField
import com.tvtools.app.ui.components.TvToasts
import com.tvtools.app.ui.components.adaptiveInset
import com.tvtools.app.ui.home.HomeEvent
import com.tvtools.app.ui.home.HomeViewModel
import com.tvtools.app.ui.theme.LocalTvTokens
import com.tvtools.app.ui.theme.tvAnimColor
import com.tvtools.app.util.Net
import kotlinx.coroutines.launch

/** Tab 1：设备连接（Wi-Fi ADB 扫描 / 手动 IP）+ 品牌 ADB 知识库入口。 */
@Composable
fun ConnectScreen(
    onOpenHome: () -> Unit = {},
    onOpenDevice: (String) -> Unit = {},
) {
    val t = LocalTvTokens.current
    val home: HomeViewModel = viewModel()
    val ui by home.ui.collectAsState()
    val connectedDevice by home.liveDevice.collectAsState()
    val adb = AppServices.adb
    val context = LocalContext.current
    val brands = remember { BrandKnowledge(context) }
    val localIp = remember { Net.localIp() }
    val scope = rememberCoroutineScope()

    var ip by remember {
        mutableStateOf(
            ui.lastConnected?.host?.takeIf { it.isNotBlank() }
                ?: localIp.substringBeforeLast(".").plus(".44")
        )
    }
    var port by remember { mutableStateOf("5555") }
    var pairingTarget by remember { mutableStateOf<TvDevice?>(null) }
    var showBrandSheet by remember { mutableStateOf(false) }
    var brandSheetInitial by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { home.startDiscovery() }
    LaunchedEffect(Unit) {
        home.events.collect { event ->
            when (event) {
                is HomeEvent.Connected -> TvToasts.show("已连接：${event.device.name}")
                is HomeEvent.Error -> TvToasts.show(event.message)
                is HomeEvent.Message -> TvToasts.show(event.text)
                is HomeEvent.PairingRequested -> pairingTarget = event.device
            }
        }
    }
    LaunchedEffect(ui.lastConnected) {
        ui.lastConnected?.let { last ->
            if (ip.isBlank() || ip.endsWith(".44")) ip = last.host
            port = last.port.toString()
        }
    }

    val savedExtra = ui.savedDevices.filter { saved ->
        ui.devices.none { it.host == saved.host && it.port == saved.port }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ─────────────── 已连接横幅 ───────────────
        connectedDevice?.let { cd ->
            val name = (ui.devices + ui.savedDevices).firstOrNull { it.host == cd.host }?.name
                ?.takeIf { it.isNotBlank() } ?: cd.host
            AdaptiveCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(tvAnimColor(t.success, "cc-live")),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Tv, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "cc-live-n"), maxLines = 1)
                        Text("已连接 ${cd.host}:${cd.port} · ADB 在线", fontSize = 10.sp, color = tvAnimColor(t.textSecondary, "cc-live-s"), maxLines = 1)
                    }
                    TvButton(
                        onClick = { onOpenDevice(name) },
                        fill = tvAnimColor(t.accent, "cc-live-btn"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                        radius = 12.dp,
                    ) {
                        Text("设备工具", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = androidx.compose.ui.graphics.Color.White)
                    }
                    TvIconButton(
                        Icons.Rounded.LinkOff, "断开连接",
                        onClick = { scope.launch { adb.disconnect() } },
                        size = 32.dp, radius = 11.dp,
                    )
                }
            }
        }

        // ─────────────── 设备连接（手动 + 扫描） ───────────────
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Text("设备连接", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "cc-title"))
            Spacer(Modifier.height(4.dp))
            Text(
                if (ui.networkUnavailable) "当前没有局域网连接，先连上 Wi-Fi 再扫描。"
                else "电视和手机要在同一 Wi-Fi；Android 11+ 首次连接会弹配对码。",
                fontSize = 10.sp, color = tvAnimColor(t.textMuted, "cc-sub"),
            )
            Spacer(Modifier.height(10.dp))
            Text("电视 ADB 地址", fontSize = 10.sp, color = tvAnimColor(t.textMuted, "cc-lbl"))
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvInsetTextField(
                    value = ip, onValueChange = { ip = it },
                    placeholder = "192.168.x.x",
                    modifier = Modifier.weight(1f),
                )
                TvInsetTextField(
                    value = port, onValueChange = { port = it.filter { c -> c.isDigit() }.take(5) },
                    placeholder = "5555",
                    modifier = Modifier.width(76.dp),
                    keyboardType = KeyboardType.Number,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvButton(
                    onClick = { if (ui.scanning) home.stopDiscovery() else home.startDiscovery() },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        if (ui.scanning) Icons.Rounded.Close else Icons.Rounded.Wifi,
                        null, tint = tvAnimColor(t.accent, "cc-scan"), modifier = Modifier.size(14.dp),
                    )
                    Text(
                        if (ui.scanning) "停止扫描" else "扫描局域网设备",
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        color = tvAnimColor(t.accent, "cc-scan-t"),
                    )
                }
                TvButton(
                    onClick = {
                        val p = port.toIntOrNull() ?: 5555
                        if (ip.isBlank()) TvToasts.show("先输入电视的 IP")
                        else home.connectManual(ip.trim(), p)
                    },
                ) {
                    Text("连接", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "cc-conn"))
                }
            }
            if (ui.mdnsFailed) {
                Spacer(Modifier.height(8.dp))
                InsetHint("mDNS 发现失败（部分路由器会拦组播），上面的扫描会用子网探测兜底。")
            }
        }

        // ─────────────── 品牌 ADB 知识库 ───────────────
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("品牌 ADB 知识库", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "bk-title"))
                TvBadge("${brands.brands.size} 个品牌", tvAnimColor(t.accent, "bk-badge"))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                brands.brands.joinToString(" / ") { it.name.substringBefore(" (").substringBefore(" /") },
                fontSize = 11.sp,
                color = tvAnimColor(t.textSecondary, "bk-list"),
            )
            Spacer(Modifier.height(10.dp))
            TvButton(onClick = { showBrandSheet = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Description, null, tint = tvAnimColor(t.accent, "bk-btn"), modifier = Modifier.size(14.dp))
                Text("打开品牌调试指南", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "bk-btn-t"))
            }
            Spacer(Modifier.height(10.dp))
            listOf(listOf("小米", "海信", "TCL"), listOf("长虹", "创维", "索尼")).forEach { rowNames ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowNames.forEach { name ->
                        val capId = brands.brands.firstOrNull { it.name.startsWith(name) }?.id
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(tvAnimColor(t.accentSoft, "brand-cap"))
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() },
                                ) {
                                    brandSheetInitial = capId
                                    showBrandSheet = true
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(name, fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = tvAnimColor(t.accent, "brand-cap-t"))
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }

        // ─────────────── 发现的设备（weight 撑满剩余高度，卡内滚动） ───────────────
        AdaptiveCard(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("发现的设备", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "dl-title"))
                TvBadge(
                    when {
                        ui.scanning -> "扫描中…"
                        ui.devices.isEmpty() && savedExtra.isEmpty() -> "等待扫描"
                        else -> "${ui.devices.size + savedExtra.size} 台在线"
                    },
                    tvAnimColor(if (ui.devices.isEmpty() && savedExtra.isEmpty()) t.textSecondary else t.accent, "dl-badge"),
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (ui.devices.isEmpty() && savedExtra.isEmpty()) {
                    if (ui.scanning) {
                        InsetHint("正在并发扫描局域网 5555 端口…")
                    } else {
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Rounded.Tv, null, tint = tvAnimColor(t.textMuted, "dl-empty-i"), modifier = Modifier.size(40.dp))
                            Spacer(Modifier.height(10.dp))
                            Text("点击上方扫描或输入 IP 连接电视", fontSize = 11.sp, color = tvAnimColor(t.textSecondary, "dl-empty-t"))
                            Spacer(Modifier.height(4.dp))
                            Text("扫描到的电视会列在这里，点「连接」即可配对", fontSize = 10.sp, color = tvAnimColor(t.textMuted, "dl-empty-s"))
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        savedExtra.forEach { dev ->
                            TvDeviceRow(dev, connectedDevice?.host, ui.connectingTo == dev) { home.connect(dev) }
                            Spacer(Modifier.height(10.dp))
                        }
                        ui.devices.forEach { dev ->
                            TvDeviceRow(dev, connectedDevice?.host, ui.connectingTo == dev) { home.connect(dev) }
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }
        }

        // ─────────────── 家庭控制台入口 ───────────────
        AdaptiveCard(contentPadding = PaddingValues(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tvAnimColor(t.accentSoft, "cc-home")),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Dashboard, null, tint = tvAnimColor(t.accent, "cc-home-i"), modifier = Modifier.size(16.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("家庭控制台", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.textPrimary, "cc-home-t"))
                    Text("房间分组 / 置顶电视 / 现在播放 / 快捷宏", fontSize = 9.5.sp, color = tvAnimColor(t.textMuted, "cc-home-s"), maxLines = 1)
                }
                TvButton(
                    onClick = onOpenHome,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    radius = 12.dp,
                ) {
                    Text("打开", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "cc-home-b"))
                }
            }
        }
    }

    // ─────────────── 配对弹窗 ───────────────
    pairingTarget?.let { target ->
        PairingDialog(
            target = target,
            onDismiss = { pairingTarget = null },
            onPair = { host, pairingPort, code ->
                home.pairThenConnect(host, pairingPort, code)
                pairingTarget = null
            },
        )
    }

    if (showBrandSheet) {
        BrandKnowledgeSheet(
            brands = brands,
            onDismiss = { showBrandSheet = false },
            initialExpandedId = brandSheetInitial,
        )
    }
}

/** 扫描/已保存设备行：字母磁贴 + 设备信息 + 状态/连接按钮。 */
@Composable
private fun TvDeviceRow(dev: TvDevice, connectedHost: String?, connecting: Boolean, onConnect: () -> Unit) {
    val t = LocalTvTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .adaptiveInset(16.dp)
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val initial = dev.name.firstOrNull()?.uppercase() ?: dev.host.firstOrNull()?.uppercase() ?: "?"
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tvAnimColor(t.accentSoft, "dev-tile")),
                contentAlignment = Alignment.Center,
            ) {
                Text(initial, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.accent, "dev-tile-t"))
            }
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        dev.name.ifBlank { dev.host },
                        fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = tvAnimColor(t.textPrimary, "dev-label"), maxLines = 1,
                    )
                    if (dev.host == connectedHost) TvBadge("已连接", tvAnimColor(t.success, "dev-b1"))
                    if (dev.pairing) TvBadge("待配对", tvAnimColor(t.warning, "dev-b2"))
                }
                val sub = buildString {
                    append("${dev.host}:${dev.port}")
                    append(if (dev.proto == DeviceProto.TLS) " · TLS 无线调试" else " · 网络 ADB")
                }
                Text(sub, fontSize = 10.sp, color = tvAnimColor(t.textSecondary, "dev-sub"), maxLines = 1)
            }
        }
        if (dev.host != connectedHost && !connecting) {
            TvButton(onClick = onConnect, radius = 12.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)) {
                Text("连接", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "dev-btn"))
            }
        } else if (connecting) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = tvAnimColor(t.accent, "dev-spin"),
            )
        }
    }
}

/** Android 11+ 无线配对：填配对端口 + 6 位配对码。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PairingDialog(target: TvDevice, onDismiss: () -> Unit, onPair: (String, Int, String) -> Unit) {
    val t = LocalTvTokens.current
    var port by remember(target) { mutableStateOf(target.port.toString()) }
    var code by remember(target) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tvAnimColor(t.cardBgStrong, "pair-bg"),
        title = {
            Text(
                "配对 ${target.name.ifBlank { target.host }}",
                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = tvAnimColor(t.textPrimary, "pair-title"),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "电视上会显示 6 位配对码（设置 → 遥控器与配件 → 无线调试）。",
                    fontSize = 11.sp, lineHeight = 16.sp,
                    color = tvAnimColor(t.textSecondary, "pair-sub"),
                )
                TvInsetTextField(
                    value = port, onValueChange = { port = it.filter { c -> c.isDigit() }.take(5) },
                    placeholder = "配对端口",
                    modifier = Modifier.fillMaxWidth(),
                    keyboardType = KeyboardType.Number,
                )
                TvInsetTextField(
                    value = code, onValueChange = { code = it },
                    placeholder = "6 位配对码",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TvButton(
                onClick = {
                    val p = port.toIntOrNull()
                    val c = code.trim()
                    if (p == null || c.length < 4) TvToasts.show("填好配对端口和配对码")
                    else onPair(target.host, p, c)
                },
                fill = tvAnimColor(t.accent, "pair-btn"),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                radius = 12.dp,
            ) {
                Text("配对并连接", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = androidx.compose.ui.graphics.Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", fontSize = 11.sp, color = tvAnimColor(t.textSecondary, "pair-cancel"))
            }
        },
    )
}

/** 卡片内嵌提示条（同包共享）。 */
@Composable
internal fun InsetHint(text: String) {
    val t = LocalTvTokens.current
    Box(
        Modifier
            .fillMaxWidth()
            .adaptiveInset(16.dp)
            .padding(12.dp),
    ) {
        Text(text, fontSize = 11.sp, color = tvAnimColor(t.textSecondary, "hint"), lineHeight = 17.sp)
    }
}

// ═══════════════════════════ 品牌知识库 BottomSheet ═══════════════════════════

/** 品牌调试指南：搜索 + 手风琴展开步骤/技巧（数据来自 assets/brand_knowledge.json）。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BrandKnowledgeSheet(brands: BrandKnowledge, onDismiss: () -> Unit, initialExpandedId: String? = null) {
    val t = LocalTvTokens.current
    var query by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf(initialExpandedId) }
    val filtered = remember(query) { brands.search(query) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = tvAnimColor(t.cardBgStrong, "sheet-bg"),
        contentColor = tvAnimColor(t.textPrimary, "sheet-fg"),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("品牌调试指南 (${filtered.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "bs-title"))
                TvIconButton(Icons.Rounded.Close, "关闭", onDismiss, size = 28.dp, radius = 14.dp)
            }
            Spacer(Modifier.height(10.dp))
            TvInsetTextField(
                value = query, onValueChange = { query = it },
                placeholder = "搜索品牌：长虹 / 海信 / 小米 / TCL / 索尼…",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            filtered.forEach { guide ->
                val expanded = expandedId == guide.id
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .adaptiveInset(16.dp)
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                        ) { expandedId = if (expanded) null else guide.id }
                        .padding(12.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(guide.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "bs-brand"))
                        Icon(
                            if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            null,
                            tint = tvAnimColor(t.textSecondary, "bs-arrow"),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (expanded) {
                        Spacer(Modifier.height(8.dp))
                        Text(guide.steps, fontSize = 11.sp, lineHeight = 17.sp, color = tvAnimColor(t.textSecondary, "bs-steps"))
                        guide.tips.forEach { tip ->
                            Spacer(Modifier.height(4.dp))
                            Text("· $tip", fontSize = 10.sp, lineHeight = 15.sp, color = tvAnimColor(t.textMuted, "bs-tip"))
                        }
                    }
                }
            }
            if (filtered.isEmpty()) {
                InsetHint("没有匹配的品牌，换个关键词试试（如「开发者」「工厂模式」）。")
            }
        }
    }
}