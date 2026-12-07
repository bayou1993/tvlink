package com.tvlink.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvlink.TvLink
import com.tvlink.adb.DeviceState
import com.tvlink.adb.TvDevice
import com.tvlink.adb.TransportKind
import com.tvlink.core.Net
import com.tvlink.ui.components.AdaptiveCard
import com.tvlink.ui.components.TvBadge
import com.tvlink.ui.components.TvButton
import com.tvlink.ui.components.TvIconButton
import com.tvlink.ui.components.TvInsetTextField
import com.tvlink.ui.components.TvSegmentOption
import com.tvlink.ui.components.TvSegmented
import com.tvlink.ui.components.TvToasts
import com.tvlink.ui.components.adaptiveInset
import com.tvlink.ui.components.adaptiveSurface
import com.tvlink.ui.nav.TvTab
import com.tvlink.ui.theme.LocalTvTokens
import com.tvlink.ui.theme.tvAnimColor
import kotlinx.coroutines.launch

private enum class ConnMode { WIFI, USB }

/** Tab 1：设备连接（Wi-Fi ADB 扫描 / USB OTG）+ 品牌 ADB 知识库入口。 */
@Composable
fun ConnectScreen(onGoto: (TvTab) -> Unit = {}) {
    val t = LocalTvTokens.current
    val adb = TvLink.adb
    val devices by adb.devices.collectAsState()
    val usbDevices by adb.usbDevices.collectAsState()
    val connected by adb.connected.collectAsState()
    val scanning by adb.scanning.collectAsState()
    val netDevices = devices.filter { it.transport == TransportKind.NETWORK }

    var connMode by remember { mutableStateOf(ConnMode.WIFI) }
    var ip by remember {
        mutableStateOf(
            TvLink.prefs.lastNetworkTarget?.substringBefore(":")?.takeIf { it.isNotBlank() }
                ?: Net.localIp().substringBeforeLast(".").plus(".44")
        )
    }
    var port by remember { mutableStateOf("5555") }
    var showBrandSheet by remember { mutableStateOf(false) }
    var brandSheetInitial by remember { mutableStateOf<String?>(null) }
    val brands = remember { TvLink.brands.brands }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ─────────────── 设备连接 ───────────────
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Text("设备连接", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "cc-title"))
            Spacer(Modifier.height(10.dp))
            TvSegmented(
                options = listOf(TvSegmentOption(ConnMode.WIFI, "Wi-Fi ADB"), TvSegmentOption(ConnMode.USB, "USB OTG")),
                selected = connMode,
                onSelect = { connMode = it },
            )
            Spacer(Modifier.height(12.dp))
            when (connMode) {
                ConnMode.WIFI -> {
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
                            onClick = { TvLink.scope.launch { adb.scanNetwork() } },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Wifi, null, tint = tvAnimColor(t.accent, "cc-scan"), modifier = Modifier.size(14.dp))
                            Text(
                                if (scanning) "扫描中…" else "扫描局域网设备",
                                fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                color = tvAnimColor(t.accent, "cc-scan-t"),
                            )
                        }
                        TvButton(
                            onClick = {
                                TvLink.scope.launch {
                                    val p = port.toIntOrNull() ?: 5555
                                    android.util.Log.w("tvlink", "connect tap $ip:$p")
                                    TvLink.prefs.lastNetworkTarget = "$ip:$p"
                                    val dev = adb.connectNetwork(ip, p)
                                    TvToasts.show(
                                        when {
                                            dev?.state == DeviceState.CONNECTED -> "已连接：${dev.label}"
                                            dev?.state == DeviceState.UNAUTHORIZED -> "电视待授权：请在电视上确认 RSA 弹窗"
                                            else -> "连接失败：$ip:$p 不可达"
                                        }
                                    )
                                }
                            },
                        ) {
                            Text("连接", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "cc-conn"))
                        }
                    }
                }
                ConnMode.USB -> {
                    if (usbDevices.isEmpty()) {
                        InsetHint("等待 OTG 设备…\n用 OTG 线把手机/电脑接到电视，电视端允许 USB 调试后回到本页。")
                    }
                    usbDevices.forEach { usb ->
                        Spacer(Modifier.height(10.dp))
                        val id = "usb:${usb.serialNumber ?: usb.deviceName}"
                        val dev = TvDevice(id = id, transport = TransportKind.USB, label = usb.productName ?: "USB 设备")
                        DeviceRow(
                            dev = dev,
                            isCurrent = connected?.id == id,
                            onConnect = {
                                TvLink.scope.launch {
                                    if (adb.usbManager?.hasPermission(usb) != true) {
                                        adb.requestUsbPermission(usb)
                                        TvToasts.show("请在系统弹窗中允许 USB 访问")
                                    } else {
                                        val d = adb.connectUsb(usb)
                                        TvToasts.show(
                                            when {
                                                d?.state == DeviceState.CONNECTED -> "已连接：${d.label}"
                                                d?.state == DeviceState.UNAUTHORIZED -> "电视待授权：请在电视上确认 RSA 弹窗"
                                                else -> "USB 连接失败"
                                            }
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }

        // ─────────────── 更新通道 ───────────────
        val ctx = LocalContext.current
        val verName = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrDefault("")
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("更新通道", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "up-title"))
                Text("当前 v$verName", fontSize = 10.sp, color = tvAnimColor(t.textMuted, "up-ver"))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "新版发布在 GitHub Releases（只保留最近 3 版）；点击跳下载页取安装包。",
                fontSize = 10.sp, color = tvAnimColor(t.textMuted, "up-sub"),
            )
            Spacer(Modifier.height(10.dp))
            TvButton(
                onClick = {
                    runCatching {
                        ctx.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/bayou1993/tvlink/releases")),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Download, null, tint = tvAnimColor(t.accent, "up-ic"), modifier = Modifier.size(14.dp))
                Text("前往 GitHub 下载页", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "up-t"))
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
                TvBadge("${brands.size} 个品牌", tvAnimColor(t.accent, "bk-badge"))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                brands.joinToString(" / ") { it.name.substringBefore(" (").substringBefore(" /") },
                fontSize = 11.sp,
                color = tvAnimColor(t.textSecondary, "bk-list"),
            )
            Spacer(Modifier.height(10.dp))
            TvButton(onClick = { TvToasts.show("btn-tap"); showBrandSheet = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Description, null, tint = tvAnimColor(t.accent, "bk-btn"), modifier = Modifier.size(14.dp))
                Text("打开品牌调试指南", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "bk-btn-t"))
            }
            Spacer(Modifier.height(10.dp))
            listOf(listOf("小米", "海信", "TCL"), listOf("长虹", "创维", "索尼")).forEach { rowNames ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowNames.forEach { name ->
                        val capId = brands.firstOrNull { it.name.startsWith(name) }?.id
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(tvAnimColor(t.accentSoft, "brand-cap"))
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() },
                                ) {
                                    TvToasts.show("cap-tap:$name")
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
        val savedTarget = TvLink.prefs.lastNetworkTarget.orEmpty()
        val savedIp = savedTarget.substringBefore(":")
        val savedPort = savedTarget.substringAfter(":", "5555")
        val savedDev = if (savedIp.isNotBlank() && netDevices.none { it.id.startsWith("$savedIp:") }) {
            TvDevice(id = savedTarget, transport = TransportKind.NETWORK, label = "已保存 · $savedIp")
        } else null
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
                        scanning -> "扫描中…"
                        netDevices.isEmpty() -> "等待扫描"
                        else -> "${netDevices.size} 台在线"
                    },
                    tvAnimColor(if (netDevices.isEmpty()) t.textSecondary else t.accent, "dl-badge"),
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (savedDev == null && netDevices.isEmpty() && usbDevices.isEmpty()) {
                    if (scanning) {
                        InsetHint("正在并发扫描 ${ip.substringBeforeLast(".")}.1~254:5555 …")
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
                        savedDev?.let { saved ->
                            DeviceRow(
                                dev = saved,
                                isCurrent = connected?.id == saved.id,
                                onConnect = {
                                    TvLink.scope.launch {
                                        val d = adb.connectNetwork(savedIp, savedPort.toIntOrNull() ?: 5555)
                                        TvToasts.show(
                                            if (d?.state == DeviceState.CONNECTED) "已连接：$savedIp"
                                            else "连接失败：$savedTarget 不可达"
                                        )
                                    }
                                },
                            )
                            Spacer(Modifier.height(10.dp))
                        }
                        netDevices.forEach { dev ->
                            DeviceRow(
                                dev = dev,
                                isCurrent = connected?.id == dev.id,
                                onConnect = {
                                    TvLink.scope.launch {
                                        val d = adb.connectDevice(dev)
                                        TvToasts.show(
                                            when {
                                                d?.state == DeviceState.CONNECTED -> "已连接：${dev.label}"
                                                d?.state == DeviceState.UNAUTHORIZED -> "电视待授权：请在电视上确认 RSA 弹窗"
                                                else -> "连接失败：${dev.id}"
                                            }
                                        )
                                    }
                                },
                            )
                            Spacer(Modifier.height(10.dp))
                        }
                        usbDevices.forEach { usb ->
                            val id = "usb:${usb.serialNumber ?: usb.deviceName}"
                            val dev = TvDevice(id = id, transport = TransportKind.USB, label = usb.productName ?: "USB 设备")
                            DeviceRow(
                                dev = dev,
                                isCurrent = connected?.id == id,
                                onConnect = {
                                    TvLink.scope.launch {
                                        if (adb.usbManager?.hasPermission(usb) != true) {
                                            adb.requestUsbPermission(usb)
                                            TvToasts.show("请在系统弹窗中允许 USB 访问")
                                        } else {
                                            val d = adb.connectUsb(usb)
                                            TvToasts.show(
                                                when {
                                                    d?.state == DeviceState.CONNECTED -> "已连接：${dev.label}"
                                                    d?.state == DeviceState.UNAUTHORIZED -> "电视待授权：请在电视上确认 RSA 弹窗"
                                                    else -> "USB 连接失败"
                                                }
                                            )
                                        }
                                    }
                                },
                            )
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }
        }
    }

    if (showBrandSheet) {
        BrandKnowledgeSheet(onDismiss = { showBrandSheet = false }, initialExpandedId = brandSheetInitial)
    }
}

/** 扫描/连接结果行：字母磁贴 + 设备信息 + 状态/连接按钮。 */
@Composable
private fun DeviceRow(dev: TvDevice, isCurrent: Boolean, onConnect: () -> Unit) {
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
            val initial = dev.label.firstOrNull()?.uppercase() ?: "?"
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
                        dev.label,
                        fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = tvAnimColor(t.textPrimary, "dev-label"), maxLines = 1,
                    )
                    when (dev.state) {
                        DeviceState.CONNECTED -> TvBadge("已连接", tvAnimColor(t.success, "dev-b1"))
                        DeviceState.UNAUTHORIZED -> TvBadge("待授权", tvAnimColor(t.warning, "dev-b2"))
                        DeviceState.FAILED -> TvBadge("连接失败", tvAnimColor(t.danger, "dev-b3"))
                        else -> {}
                    }
                }
                val sub = buildString {
                    append(dev.id)
                    dev.model?.let { append(" · $it") }
                    dev.androidVersion?.let { append(" · Android $it") }
                    append(if (dev.transport == TransportKind.NETWORK) " · 网络 ADB" else " · USB OTG")
                }
                Text(sub, fontSize = 10.sp, color = tvAnimColor(t.textSecondary, "dev-sub"), maxLines = 1)
            }
        }
        if (!isCurrent && dev.state != DeviceState.CONNECTED) {
            TvButton(onClick = onConnect, radius = 12.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)) {
                Text("连接", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "dev-btn"))
            }
        }
    }
}

@Composable
private fun InsetHint(text: String) {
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
fun BrandKnowledgeSheet(onDismiss: () -> Unit, initialExpandedId: String? = null) {
    val t = LocalTvTokens.current
    val brands = remember { TvLink.brands.brands }
    var query by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf(initialExpandedId) }
    val filtered = remember(query, brands) { TvLink.brands.search(query) }

    androidx.compose.material3.ModalBottomSheet(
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