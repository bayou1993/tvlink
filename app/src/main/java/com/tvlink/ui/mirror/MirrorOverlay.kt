package com.tvlink.ui.mirror

import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tvlink.TvLink
import com.tvlink.mirror.MirrorController
import com.tvlink.mirror.MirrorTouchEvent
import com.tvlink.ui.components.TvIconButton

/**
 * 全屏镜像层：TV 屏幕出现在手机上，触摸即遥控（scrcpy H.264 → TextureView）。
 * 顶栏 = 状态 + 关闭；底栏 = 常用按键（走 scrcpy 控制通道，比 input keyevent 快）。
 */
@Composable
fun MirrorOverlay(onClose: () -> Unit) {
    val context = LocalContext.current
    val controller = remember { MirrorController(context.applicationContext, TvLink.adb) }
    val ui by controller.ui.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { onDispose { controller.stop() } }

    // TextureView 就绪后把 SurfaceTexture 交给解码器（免 SurfaceTextureListener 匿名类）。
    val textureView = remember { TextureView(context).apply { isOpaque = true } }
    LaunchedEffect(textureView) {
        while (!textureView.isAvailable) kotlinx.coroutines.delay(80)
        textureView.surfaceTexture?.let { controller.start(Surface(it)) }
    }

    // 会话恢复后自动重试：fail 态（如未连接/推送失败）一旦电视连上就重开镜像。
    var tvConnected by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            tvConnected = TvLink.adb.sessionOrNull() != null
            kotlinx.coroutines.delay(1000)
        }
    }
    LaunchedEffect(textureView, tvConnected, ui.detail) {
        if (tvConnected && ui.detail != null && textureView.isAvailable) {
            textureView.surfaceTexture?.let { controller.start(Surface(it)) }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier =
                Modifier.fillMaxSize().pointerInput(Unit) {
                    fun ev(
                        action: Int,
                        x: Float,
                        y: Float,
                    ) = MirrorTouchEvent(
                        actionMasked = action,
                        x = x,
                        y = y,
                        pressure = if (action == 0) 1f else 0.5f,
                        pointerId = 1,
                        actionButton = 0,
                        buttons = 1,
                        surfaceWidth = size.width,
                        surfaceHeight = size.height,
                    )
                    var lastPos = Offset.Zero
                    detectTapGestures(
                        onTap = { offset ->
                            controller.sendTouch(ev(MotionEvent.ACTION_DOWN, offset.x, offset.y))
                            controller.sendTouch(ev(MotionEvent.ACTION_UP, offset.x, offset.y))
                        },
                    )
                    detectDragGestures(
                        onDragStart = { offset ->
                            controller.sendTouch(ev(MotionEvent.ACTION_DOWN, offset.x, offset.y))
                        },
                        onDrag = { change, _ ->
                            lastPos = change.position
                            controller.sendTouch(
                                ev(MotionEvent.ACTION_MOVE, change.position.x, change.position.y)
                            )
                        },
                        onDragEnd = {
                            controller.sendTouch(ev(MotionEvent.ACTION_UP, lastPos.x, lastPos.y))
                        },
                    )
                },
            factory = { textureView },
        )

        // 顶栏：状态胶囊 + 关闭（让开状态栏）
        Row(
            modifier =
                Modifier.fillMaxWidth().align(Alignment.TopCenter).statusBarsPadding().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                val sizeTag =
                    if (ui.videoWidth > 0) " ${ui.videoWidth}×${ui.videoHeight}" else ""
                androidx.compose.material3.Text(
                    ui.phase + sizeTag,
                    fontSize = 12.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (ui.detail != null) {
                Spacer(Modifier.weight(1f))
            }
            TvIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭镜像",
                onClick = onClose,
                size = 36.dp,
                radius = 14.dp,
                tint = Color.White,
            )
        }
        ui.detail?.let { detail ->
            androidx.compose.material3.Text(
                detail,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.6f),
                modifier =
                    Modifier.align(Alignment.TopCenter).statusBarsPadding()
                        .padding(top = 56.dp, start = 16.dp, end = 16.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 底栏：常用按键（让开导航栏/手势条）
        Row(
            modifier =
                Modifier.fillMaxWidth().align(Alignment.BottomCenter).navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MirrorKey(Icons.Rounded.ArrowBack, "返回", Modifier.weight(1f)) { controller.sendKey(4) }
            MirrorKey(Icons.Rounded.Home, "主页", Modifier.weight(1f)) { controller.sendKey(3) }
            MirrorKey(Icons.Rounded.PowerSettingsNew, "电源", Modifier.weight(1f)) { controller.sendKey(26) }
            MirrorKey(Icons.Rounded.Menu, "菜单", Modifier.weight(1f)) { controller.sendKey(82) }
            MirrorKey(Icons.Rounded.VolumeDown, "音量−", Modifier.weight(1f)) { controller.sendKey(25) }
            MirrorKey(Icons.Rounded.VolumeUp, "音量＋", Modifier.weight(1f)) { controller.sendKey(24) }
        }
    }
}

@Composable
private fun MirrorKey(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier =
            modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.1f))
            .clickable(interactionSource = interaction, indication = null) { onTap() }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            androidx.compose.material3.Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
            androidx.compose.material3.Text(label, fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Medium)
        }
    }
}
