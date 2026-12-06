package com.tvlink.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SettingsInputHdmi
import androidx.compose.material.icons.rounded.VolumeOff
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvlink.TvLink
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
import com.tvlink.ui.theme.LocalTvTokens
import com.tvlink.ui.theme.tvAnimColor
import kotlinx.coroutines.launch
import kotlin.math.abs

private enum class PadMode { DIAL, TOUCHPAD }

/** 遥控器按键码（与 AdbRepository.sendKey 对接）。 */
private object Keys {
    const val POWER = 26
    const val MUTE = 164
    const val HOME = 3
    const val MENU = 82
    const val BACK = 4
    const val VOL_UP = 24
    const val VOL_DOWN = 25
    const val HDMI = 177 // KEYCODE_TV_INPUT
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val CENTER = 23
}

/** Tab 2：全能遥控 —— 文本输入（含中文）+ D-pad 方向盘/触控板 + 功能键。 */
@Composable
fun RemoteScreen() {
    val t = LocalTvTokens.current
    val adb = TvLink.adb
    val connected by adb.connected.collectAsState()

    var text by remember { mutableStateOf("") }
    var padMode by remember { mutableStateOf(PadMode.DIAL) }

    fun sendKey(code: Int) {
        TvLink.scope.launch {
            val ok = adb.sendKey(code)
            TvToasts.show(if (ok) "指令已发送" else "未连接电视：先去「设备连接」页")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ─────────────── 文本输入卡 ───────────────
        AdaptiveCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("发送文本到电视输入框", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "tx-title"))
                TvBadge(
                    if (connected != null) "ADBKeyboard 中文就绪" else "连接电视后可输中文",
                    tvAnimColor(if (connected != null) t.success else t.warning, "tx-badge"),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TvInsetTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = "输入搜索词或局域网 IP…",
                    modifier = Modifier.weight(1f),
                )
                TvButton(
                    onClick = {
                        val payload = text.trim()
                        if (payload.isEmpty()) {
                            TvToasts.show("先输入要发送的文本")
                            return@TvButton
                        }
                        TvLink.scope.launch {
                            val ok = adb.sendText(payload)
                            TvToasts.show(if (ok) "已发送「$payload」" else "未连接电视：先去「设备连接」页")
                            if (ok) text = ""
                        }
                    },
                    fill = tvAnimColor(t.accent, "tx-send"),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text("发送", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = androidx.compose.ui.graphics.Color.White)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("192.168.10.137", "当贝市场", "CCTV1").forEach { phrase ->
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(tvAnimColor(t.accentSoft, "tx-chip"))
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                            ) { text = phrase }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(phrase, fontSize = 10.sp, color = tvAnimColor(t.accent, "tx-chip-t"), maxLines = 1)
                    }
                }
            }
        }

        // ─────────────── 遥控卡（weight 撑满黄金区） ───────────────
        AdaptiveCard(modifier = Modifier.weight(1f), contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvIconButton(
                    icon = Icons.Rounded.PowerSettingsNew,
                    contentDescription = "电源",
                    onClick = { sendKey(Keys.POWER) },
                    tint = tvAnimColor(t.danger, "rc-power"),
                )
                TvSegmented(
                    options = listOf(TvSegmentOption(PadMode.DIAL, "方向盘"), TvSegmentOption(PadMode.TOUCHPAD, "触控板")),
                    selected = padMode,
                    onSelect = { padMode = it },
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                )
                TvIconButton(
                    icon = Icons.Rounded.VolumeOff,
                    contentDescription = "静音",
                    onClick = { sendKey(Keys.MUTE) },
                )
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                when (padMode) {
                    PadMode.DIAL -> DpadRing(onKey = ::sendKey)
                    PadMode.TOUCHPAD -> TouchpadBox(onKey = ::sendKey)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FnKey(Icons.Rounded.Home, "主页", Keys.HOME, Modifier.weight(1f), ::sendKey)
                FnKey(Icons.Rounded.Menu, "菜单", Keys.MENU, Modifier.weight(1f), ::sendKey)
                FnKey(Icons.Rounded.ArrowBackIosNew, "返回", Keys.BACK, Modifier.weight(1f), ::sendKey)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FnKey(Icons.Rounded.KeyboardArrowLeft, "音量 -", Keys.VOL_DOWN, Modifier.weight(1f), ::sendKey)
                FnKey(Icons.Rounded.KeyboardArrowRight, "音量 +", Keys.VOL_UP, Modifier.weight(1f), ::sendKey)
                FnKey(Icons.Rounded.SettingsInputHdmi, "信号源", Keys.HDMI, Modifier.weight(1f), ::sendKey)
            }
        }
    }

}

/** 功能键：图标 + 文案的小按钮。 */
@Composable
private fun FnKey(
    icon: ImageVector,
    label: String,
    keyCode: Int,
    modifier: Modifier,
    onKey: (Int) -> Unit,
) {
    val t = LocalTvTokens.current
    TvButton(
        onClick = { onKey(keyCode) },
        modifier = modifier,
        radius = 14.dp,
        contentPadding = PaddingValues(vertical = 9.dp),
    ) {
        Icon(icon, null, tint = tvAnimColor(t.textSecondary, "fnk-icon"), modifier = Modifier.size(15.dp))
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = tvAnimColor(t.textSecondary, "fnk-label"), maxLines = 1)
    }
}

// ═══════════════════════════ 方向盘 D-Pad ═══════════════════════════

/** 214dp 圆盘：四向箭头 + 中心 78dp OK（原型 dial 布局）。 */
@Composable
private fun DpadRing(onKey: (Int) -> Unit) {
    val t = LocalTvTokens.current
    Box(Modifier.size(214.dp)) {
        // 外圈底盘
        Box(
            Modifier
                .size(214.dp)
                .adaptiveSurface(radius = 107.dp, depth = 10.dp, fillOverride = tvAnimColor(t.cardBgStrong, "dial-base")),
        )
        // 上/下/左/右
        DpadKey(Modifier.align(Alignment.TopCenter).padding(top = 10.dp), Icons.Rounded.KeyboardArrowUp, "上", Keys.DPAD_UP, onKey)
        DpadKey(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), Icons.Rounded.KeyboardArrowDown, "下", Keys.DPAD_DOWN, onKey)
        DpadKey(Modifier.align(Alignment.CenterStart).padding(start = 10.dp), Icons.Rounded.KeyboardArrowLeft, "左", Keys.DPAD_LEFT, onKey)
        DpadKey(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp), Icons.Rounded.KeyboardArrowRight, "右", Keys.DPAD_RIGHT, onKey)
        // 中心 OK
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (pressed) 0.94f else 1f,
            animationSpec = androidx.compose.animation.core.tween(110),
            label = "ok-scale",
        )
        Box(
            Modifier
                .align(Alignment.Center)
                .size(78.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .adaptiveSurface(pressed = pressed, radius = 39.dp, depth = 8.dp, fillOverride = tvAnimColor(t.cardBgStrong, "dial-ok"))
                .clip(CircleShape)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                ) { onKey(Keys.CENTER) },
            contentAlignment = Alignment.Center,
        ) {
            Text("OK", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = tvAnimColor(t.textPrimary, "dial-ok-t"))
        }
    }
}

@Composable
private fun DpadKey(modifier: Modifier, icon: ImageVector, desc: String, keyCode: Int, onKey: (Int) -> Unit) {
    val t = LocalTvTokens.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = androidx.compose.animation.core.tween(100),
        label = "dpad-scale",
    )
    Box(
        modifier
            .size(width = 52.dp, height = 44.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .adaptiveSurface(pressed = pressed, radius = 14.dp, depth = 6.dp, fillOverride = tvAnimColor(t.cardBgStrong, "dial-key"))
            .clickable(interactionSource = interaction, indication = null) { onKey(keyCode) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = tvAnimColor(t.textPrimary, "dial-icon"), modifier = Modifier.size(20.dp))
    }
}

// ═══════════════════════════ 触控板 ═══════════════════════════

/** 触控板模式：滑动超 40dp 阈值 → 连发方向键；轻点 → OK。 */
@Composable
private fun TouchpadBox(onKey: (Int) -> Unit) {
    val t = LocalTvTokens.current
    Box(
        Modifier
            .size(214.dp)
            .adaptiveInset(radius = 107.dp)
            .pointerInput(onKey) {
                val threshold = 40.dp.toPx()
                var accX = 0f
                var accY = 0f
                var totalMove = 0f
                detectDragGestures(
                    onDrag = { _, drag ->
                        accX += drag.x
                        accY += drag.y
                        totalMove += abs(drag.x) + abs(drag.y)
                        if (abs(accX) > threshold || abs(accY) > threshold) {
                            onKey(
                                if (abs(accX) > abs(accY)) {
                                    if (accX > 0) Keys.DPAD_RIGHT else Keys.DPAD_LEFT
                                } else {
                                    if (accY > 0) Keys.DPAD_DOWN else Keys.DPAD_UP
                                }
                            )
                            accX = 0f
                            accY = 0f
                            totalMove = 0f
                        }
                    },
                    onDragEnd = {
                        if (totalMove in 0f..14.dp.toPx()) onKey(Keys.CENTER)
                        accX = 0f
                        accY = 0f
                        totalMove = 0f
                    },
                    onDragCancel = { accX = 0f; accY = 0f; totalMove = 0f },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Rounded.KeyboardArrowUp, "滑动方向",
                tint = tvAnimColor(t.textMuted, "tp-hint"),
                modifier = Modifier.size(18.dp),
            )
            Text("滑动 = 方向 · 轻点 = OK", fontSize = 10.sp, color = tvAnimColor(t.textMuted, "tp-hint-t"), modifier = Modifier.padding(top = 6.dp))
        }
    }
}