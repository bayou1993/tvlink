package com.tvtools.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.GetMultipleContents
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.AppServices
import com.tvtools.app.ui.components.AdaptiveCard
import com.tvtools.app.ui.components.TvBadge
import com.tvtools.app.ui.components.TvButton
import com.tvtools.app.ui.components.TvToasts
import com.tvtools.app.ui.components.adaptiveInset
import com.tvtools.app.ui.share.LanShareSection
import com.tvtools.app.ui.theme.LocalTvTokens
import com.tvtools.app.ui.theme.tvAnimColor
import com.tvtools.app.ui.tools.ToolsViewModel

/** Tab 4：传文件 —— 手机→电视上传 + 电视文件浏览 + 分享出去。 */
@Composable
fun ShareScreen(
    onOpenFiles: () -> Unit = {},
    onOpenQr: () -> Unit = {},
    onOpenBackups: () -> Unit = {},
) {
    val t = LocalTvTokens.current
    val context = LocalContext.current
    val tools: ToolsViewModel = viewModel()
    val ui by tools.ui.collectAsState()
    val pendingShare by AppServices.pendingShare.collectAsState()

    val multiPicker = rememberLauncherForActivityResult(GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) tools.uploadFiles(uris)
    }
    val folderPicker = rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
        uri?.let { tools.uploadFolder(it) }
    }

    var shareArmed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { tools.messages.collect { TvToasts.show(it) } }
    LaunchedEffect(shareArmed, ui.screenshot) {
        if (shareArmed && ui.screenshot != null) {
            shareArmed = false
            runCatching {
                val file = tools.screenshotFile
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND)
                    .setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, "分享截屏"))
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ─────────────── 传到电视 ───────────────
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TileIcon(Icons.Rounded.CloudUpload, "shp-tile", t)
                Column(Modifier.weight(1f)) {
                    Text("传到电视", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "shp-title"))
                    Text(
                        "手机文件经 ADB 推送到电视 /sdcard/Download",
                        fontSize = 10.sp,
                        color = tvAnimColor(t.textSecondary, "shp-sub"),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvButton(
                    onClick = { multiPicker.launch("*/*") },
                    modifier = Modifier.weight(1f),
                    fill = tvAnimColor(t.accent, "shp-files"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                ) {
                    Text("多选文件", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                TvButton(
                    onClick = { folderPicker.launch(null) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                ) {
                    Icon(Icons.Rounded.FolderOpen, null, tint = tvAnimColor(t.accent, "shp-folder"), modifier = Modifier.size(14.dp))
                    Text("传文件夹", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "shp-folder-t"))
                }
            }
            ui.busyLabel?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, fontSize = 10.sp, color = tvAnimColor(t.textSecondary, "shp-busy"))
            }
            if (ui.progress >= 0f) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { ui.progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = tvAnimColor(t.accent, "shp-bar"),
                    trackColor = tvAnimColor(t.cardInset, "shp-track"),
                )
            }
        }

        // ─────────────── 从电视取文件 ───────────────
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TileIcon(Icons.Rounded.FolderOpen, "shf-tile", t)
                Column(Modifier.weight(1f)) {
                    Text("从电视取文件", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "shf-title"))
                    Text(
                        "浏览电视 /sdcard：复制、移动、预览、下载",
                        fontSize = 10.sp,
                        color = tvAnimColor(t.textSecondary, "shf-sub"),
                    )
                }
                TvButton(
                    onClick = onOpenFiles,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    radius = 12.dp,
                ) {
                    Text("打开", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.accent, "shf-open"))
                }
            }
        }

        // ─────────────── 分享出去 ───────────────
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("分享出去", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "sho-title"))
                TvBadge("电视画面与备份", tvAnimColor(t.accent, "sho-badge"))
            }
            Spacer(Modifier.height(10.dp))
            ShareActionRow(
                icon = Icons.Rounded.CameraAlt,
                title = "截屏分享",
                sub = "抓取电视画面，经系统分享面板发给微信/文件管理器",
                busy = ui.screenshotLoading,
                onClick = {
                    if (ui.screenshotLoading) TvToasts.show("正在截屏…")
                    else {
                        shareArmed = true
                        tools.takeScreenshot()
                    }
                },
            )
            Spacer(Modifier.height(8.dp))
            ShareActionRow(
                icon = Icons.Rounded.QrCode2,
                title = "二维码递送",
                sub = "电视端扫码接收手机文件 / 配对信息",
                onClick = onOpenQr,
            )
            Spacer(Modifier.height(8.dp))
            ShareActionRow(
                icon = Icons.Rounded.Save,
                title = "备份导出",
                sub = "应用 APK + 数据打包导出，换机一键恢复",
                onClick = onOpenBackups,
            )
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
                            if (mime == "application/vnd.android.package-archive") "APK 安装包，可装到电视" else (mime ?: "文件"),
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

        // ─────────────── 局域网共享（HTTP / SMB）───────────────
        LanShareSection()
    }
}

/** 34dp 图标磁贴（accentSoft 底）。 */
@Composable
private fun TileIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, tag: String, t: com.tvtools.app.ui.theme.TvTokens) {
    androidx.compose.foundation.layout.Box(
        Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(tvAnimColor(t.accentSoft, tag)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tvAnimColor(t.accent, "$tag-i"), modifier = Modifier.size(17.dp))
    }
}

/** 分享面板行：磁贴 + 标题/说明 + 箭头。 */
@Composable
private fun ShareActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    sub: String,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    val t = LocalTvTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .adaptiveInset(16.dp)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tvAnimColor(t.accentSoft, "sarr-tile")),
            contentAlignment = Alignment.Center,
        ) {
            if (busy) {
                androidx.compose.material3.CircularProgressIndicator(
                    Modifier.size(15.dp), strokeWidth = 2.dp,
                    color = tvAnimColor(t.accent, "sarr-busy"),
                )
            } else {
                Icon(icon, null, tint = tvAnimColor(t.accent, "sarr-ic"), modifier = Modifier.size(16.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tvAnimColor(t.textPrimary, "sarr-title"))
            Text(sub, fontSize = 9.5.sp, lineHeight = 14.sp, color = tvAnimColor(t.textMuted, "sarr-sub"), maxLines = 2)
        }
    }
}