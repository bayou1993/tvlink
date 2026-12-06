package com.tvlink.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.tvlink.TvLink
import com.tvlink.core.Net
import com.tvlink.ui.components.AdaptiveCard
import com.tvlink.ui.components.TvBadge
import com.tvlink.ui.components.TvInsetTextField
import com.tvlink.ui.components.TvSwitch
import com.tvlink.ui.components.TvToasts
import com.tvlink.ui.components.adaptiveInset
import com.tvlink.ui.theme.LocalTvTokens
import com.tvlink.ui.theme.tvAnimColor
import kotlinx.coroutines.launch

/** Tab 4：局域网共享 —— HTTP 8080 网页传包（免 Root）+ SMB 445（Root 转发）。 */
@Composable
fun ShareScreen() {
    val t = LocalTvTokens.current
    val share = TvLink.share
    val httpActive by share.httpActive.collectAsState()
    val smbActive by share.smbActive.collectAsState()
    val httpUrl by share.httpUrl.collectAsState()
    val fileCount by share.fileCount.collectAsState()
    val rooted = TvLink.root.isRooted
    val localIp = remember { Net.localIp() }

    var smbUser by remember { mutableStateOf(TvLink.prefs.smbUser.orEmpty()) }
    var smbPass by remember { mutableStateOf(TvLink.prefs.smbPass.orEmpty()) }

    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentHeight(Alignment.CenterVertically)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ─────────────── HTTP 卡片 ───────────────
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("HTTP 局域网网页传包", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "http-title"))
                        TvBadge("免 Root 默认", tvAnimColor(t.success, "http-badge"))
                    }
                    Text(
                        "电视浏览器访问下方地址直接下载 APK",
                        fontSize = 11.sp,
                        color = tvAnimColor(t.textSecondary, "http-sub"),
                    )
                }
                TvSwitch(
                    checked = httpActive,
                    onCheckedChange = { on ->
                        TvLink.scope.launch {
                            val ok = if (on) share.startHttp() else { share.stopHttp(); true }
                            TvToasts.show(if (ok) if (on) "HTTP 共享已开启 :8080" else "HTTP 共享已关闭" else "HTTP 启动失败")
                        }
                    },
                    trackOn = tvAnimColor(t.accent, "http-sw"),
                )
            }
            if (httpActive) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .adaptiveInset(16.dp)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("电视浏览器访问地址", fontSize = 9.sp, color = tvAnimColor(t.textMuted, "http-url-lbl"))
                        Text(
                            httpUrl.ifBlank { "http://$localIp:8080" },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = tvAnimColor(t.accent, "http-url"),
                        )
                        Text("$fileCount 个 APK 已共享 · 无需密码", fontSize = 10.sp, color = tvAnimColor(t.textSecondary, "http-count"))
                    }
                    QrImage(content = httpUrl.ifBlank { "http://$localIp:8080" }, size = 56.dp)
                }
            }
        }

        // ─────────────── SMB 卡片 ───────────────
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("SMB 445 局域网共享", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "smb-title"))
                        TvBadge(
                            if (rooted) "su 端口转发已解锁" else "需 Root 绑定 445",
                            tvAnimColor(if (rooted) t.success else t.warning, "smb-badge"),
                        )
                    }
                    Text(
                        "兼容长虹/海信老款电视「媒体中心-添加共享设备」",
                        fontSize = 11.sp,
                        color = tvAnimColor(t.textSecondary, "smb-sub"),
                    )
                }
                TvSwitch(
                    checked = smbActive,
                    enabled = rooted,
                    onCheckedChange = { on ->
                        TvLink.scope.launch {
                            val ok = if (on) share.startSmb() else { share.stopSmb(); true }
                            TvToasts.show(
                                when {
                                    ok && on -> "SMB 共享已开启：$localIp:445 → :4445"
                                    ok -> "SMB 共享已关闭"
                                    else -> "SMB 启动失败（需要 Root）"
                                }
                            )
                        }
                    },
                    trackOn = tvAnimColor(t.accent, "smb-sw"),
                )
            }
            Spacer(Modifier.height(10.dp))
            if (!rooted) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .adaptiveInset(16.dp)
                        .padding(12.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lock, null, tint = tvAnimColor(t.warning, "smb-lock"), modifier = Modifier.size(16.dp))
                        Column {
                            Text("Linux 内核限制：445 端口需 Root 绑定", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.warning, "smb-lock-t"))
                            Text(
                                "Root 后自动 iptables 445→4445 转发；无 Root 时请用上方 HTTP 共享",
                                fontSize = 10.sp,
                                lineHeight = 15.sp,
                                color = tvAnimColor(t.textMuted, "smb-lock-sub"),
                            )
                        }
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .adaptiveInset(16.dp)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvInsetTextField(
                            value = smbUser,
                            onValueChange = { smbUser = it },
                            placeholder = "匿名账号（可选）",
                            modifier = Modifier.weight(1f),
                        )
                        TvInsetTextField(
                            value = smbPass,
                            onValueChange = { smbPass = it },
                            placeholder = "密码（可选）",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        "NAT：iptables -t nat -A PREROUTING -p tcp --dport 445 -j REDIRECT --to-ports 4445",
                        fontSize = 9.sp,
                        color = tvAnimColor(t.textMuted, "smb-nat"),
                    )
                    if (smbActive) {
                        Text(
                            "运行中：smb://$localIp/share · 账号 ${smbUser.ifBlank { "匿名" }}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = tvAnimColor(t.success, "smb-run"),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvButton2("保存账号", enabled = true) {
                            TvLink.prefs.smbUser = smbUser
                            TvLink.prefs.smbPass = smbPass
                            TvToasts.show("SMB 账号已保存")
                        }
                    }
                }
            }
        }
    }
    }

}

/** 小按钮包装（ShareScreen 内部用，避免重复 TvButton 样板）。 */
@Composable
private fun TvButton2(label: String, enabled: Boolean, onClick: () -> Unit) {
    val t = LocalTvTokens.current
    com.tvlink.ui.components.TvButton(
        onClick = onClick,
        enabled = enabled,
        radius = 12.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "btn2"))
    }
}

// ═══════════════════════════ QR ═══════════════════════════

/** zxing 生成 QR 位图（白底圆角容器内），失败时退化为占位。 */
@Composable
fun QrImage(content: String, size: androidx.compose.ui.unit.Dp) {
    val bitmap = remember(content) {
        runCatching {
            val matrix = MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, 256, 256)
            val pixels = IntArray(matrix.width * matrix.height)
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) {
                    pixels[y * matrix.width + x] = if (matrix.get(x, y)) 0xFF0F172A.toInt() else 0xFFFFFFFF.toInt()
                }
            }
            android.graphics.Bitmap.createBitmap(matrix.width, matrix.height, android.graphics.Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, matrix.width, 0, 0, matrix.width, matrix.height)
            }
        }.getOrNull()
    }
    Box(
        Modifier
            .size(size + 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(bitmap = bitmap.asImageBitmap(), contentDescription = "二维码", modifier = Modifier.size(size))
        } else {
            Text("QR", fontSize = 10.sp, color = Color(0xFF0F172A))
        }
    }
}