package com.tvlink.ui.mirror

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvlink.TvLink
import com.tvlink.ui.components.TvButton
import com.tvlink.ui.components.TvIconButton
import kotlinx.coroutines.launch
import java.io.File

/**
 * 截图层：电视端 screencap → pull → 预览；可存相册 / 重截。
 * 与镜像独立：不依赖 scrcpy，单帧即可用。
 */
@Composable
fun ScreenshotOverlay(onClose: () -> Unit) {
    val context = LocalContext.current
    var busy by remember { mutableStateOf(true) }
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var shotFile by remember { mutableStateOf<File?>(null) }

    fun capture() {
        busy = true
        TvLink.scope.launch {
            val f = File(TvLink.app.cacheDir, "tvlink-shot.png")
            val ok = TvLink.adb.captureScreenshot(f)
            val decoded = if (ok) BitmapFactory.decodeFile(f.absolutePath) else null
            bmp = decoded
            shotFile = if (decoded != null) f else null
            msg = if (decoded != null) null else "截图失败：先连电视，或电视端 screencap 无输出"
            busy = false
        }
    }

    fun saveToGallery() {
        val f = shotFile ?: return
        runCatching {
            val resolver = context.contentResolver
            val values =
                ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "tvlink-${System.currentTimeMillis()}.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(
                            MediaStore.Images.Media.RELATIVE_PATH,
                            Environment.DIRECTORY_PICTURES + "/TVLink",
                        )
                    }
                }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore insert 返回 null")
            resolver.openOutputStream(uri)?.use { out ->
                f.inputStream().use { input -> input.copyTo(out) }
            } ?: error("打不开输出流")
            com.tvlink.ui.components.TvToasts.show("已保存到相册 Pictures/TVLink")
        }.onFailure { e ->
            com.tvlink.ui.components.TvToasts.show("保存失败：${e.message}")
        }
    }

    LaunchedEffect(Unit) { capture() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(
            modifier =
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("电视截图", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                TvIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "关闭截图",
                    onClick = onClose,
                    size = 36.dp,
                    radius = 14.dp,
                    tint = Color.White,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                val image = bmp
                if (image != null) {
                    androidx.compose.foundation.Image(
                        bitmap = image.asImageBitmap(),
                        contentDescription = "电视截图预览",
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Fit,
                    )
                } else if (busy) {
                    CircularProgressIndicator(color = Color.White.copy(alpha = 0.7f))
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Rounded.PhotoCamera,
                            null,
                            tint = Color.White.copy(alpha = 0.5f),
                            modifier = Modifier.width(44.dp).height(44.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            msg ?: "暂无截图",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.6f),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TvButton(
                    onClick = { capture() },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("重截", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Medium)
                }
                TvButton(
                    onClick = { saveToGallery() },
                    modifier = Modifier.weight(1f),
                    enabled = bmp != null,
                ) {
                    Text("保存到相册", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}