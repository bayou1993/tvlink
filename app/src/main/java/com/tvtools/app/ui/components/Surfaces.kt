package com.tvtools.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import com.tvtools.app.TvToolsApp
import com.tvtools.app.ui.theme.LocalTvTokens
import com.tvtools.app.ui.theme.TvSkin
import com.tvtools.app.ui.theme.neumorphicInset
import com.tvtools.app.ui.theme.neumorphicSurface
import com.tvtools.app.ui.theme.tvAnimColor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// ═══════════════════════════ 自适应表面 ═══════════════════════════

/**
 * 双皮肤统一表面（原型 .surface-card / .neu-btn）：
 * 新拟态 → 双向模糊投影挤出；液态玻璃 → 半透明平涂 + 描边 + 落影。
 * pressed 只在新拟态下生效（阴影翻转成内凹），玻璃皮肤靠按钮缩放表达按压。
 */
@Composable
fun Modifier.adaptiveSurface(
    pressed: Boolean = false,
    radius: Dp = 24.dp,
    depth: Dp = 8.dp,
    fillOverride: Color? = null,
): Modifier {
    val t = LocalTvTokens.current
    if (t.skin == TvSkin.NEUMORPHIC) {
        return this.neumorphicSurface(
            pressed = pressed,
            radius = radius,
            depth = depth,
            fill = fillOverride ?: tvAnimColor(t.cardBg, "as-fill"),
        )
    }
    val shape = RoundedCornerShape(radius)
    val fill = tvAnimColor(fillOverride ?: t.cardBg, "gl-fill")
    val border = tvAnimColor(t.cardBorder, "gl-border")
    val shadowColor = tvAnimColor(t.cardShadowColor, "gl-shadow")
    return this
        .shadow(elevation = if (t.dark) 18.dp else 15.dp, shape = shape, ambientColor = shadowColor, spotColor = shadowColor)
        .clip(shape)
        .background(fill)
        .border(1.dp, border, shape)
}

/** 内凹容器（原型 .surface-inset）：输入框槽、信息条、分段控件底。 */
@Composable
fun Modifier.adaptiveInset(radius: Dp = 16.dp): Modifier {
    val t = LocalTvTokens.current
    return if (t.skin == TvSkin.NEUMORPHIC) {
        this.neumorphicInset(radius)
    } else {
        this.clip(RoundedCornerShape(radius)).background(tvAnimColor(t.cardInset, "ai-fill"))
    }
}

/** 卡片容器（原型 .surface-card.rounded-3xl）：内容自带 padding。 */
@Composable
fun AdaptiveCard(
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.adaptiveSurface(radius = radius).padding(contentPadding)) { content() }
}

// ═══════════════════════════ 按钮 ═══════════════════════════

/**
 * 自适应按钮（原型 .neu-btn）：按压缩放 0.96 + 触觉反馈；
 * [fill] 非空时用作实心强调按钮（如 accent 发送键 / emerald 导入指引）。
 */
@Composable
fun TvButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    radius: Dp = 16.dp,
    fill: Color? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = tween(120),
        label = "btn-scale",
    )
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .adaptiveSurface(pressed = pressed && enabled, radius = radius, fillOverride = fill)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 图标按钮（顶栏开关、D-Pad 方向键、功能键）。circular=true 用于遥控中心 OK。 */
@Composable
fun TvIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    radius: Dp? = null,
    tint: Color? = null,
    fill: Color? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val t = LocalTvTokens.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = tween(110),
        label = "btnib-scale",
    )
    val shapeR = radius ?: size / 2
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.45f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .adaptiveSurface(pressed = pressed && enabled, radius = shapeR, depth = 6.dp, fillOverride = fill)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint ?: (if (enabled) t.textPrimary else t.textSecondary),
            modifier = Modifier.size(size * 0.46f),
        )
    }
}

/** 小胶囊徽章（原型 .px-1.5.py-0.5.rounded 9px 徽章）：来源/状态标注。 */
@Composable
fun TvBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    val c = tvAnimColor(color, "badge")
    Box(
        modifier
            .background(c.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = c, maxLines = 1)
    }
}

// ═══════════════════════════ 分段控件 / 开关 / 输入 ═══════════════════════════

data class TvSegmentOption<T>(val value: T, val label: String)

/** 分段选择器（原型 .surface-inset + 选中块）：Wi-Fi/USB、本地/电视、方向盘/触控板。 */
@Composable
fun <T> TvSegmented(
    options: List<TvSegmentOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().adaptiveInset(radius = 14.dp).padding(3.dp)) {
        options.forEach { opt ->
            val isSel = opt.value == selected
            TvSegmentCell(opt.label, isSel, Modifier.weight(1f)) { onSelect(opt.value) }
        }
    }
}

@Composable
private fun TvSegmentCell(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalTvTokens.current
    val bg by animateColorAsState(
        targetValue = if (selected) tvAnimColor(t.cardBgStrong, "seg-bg") else Color.Transparent,
        animationSpec = tween(180),
        label = "seg-cell-bg",
    )
    val fg = if (selected) tvAnimColor(t.accent, "seg-fg") else tvAnimColor(t.textSecondary, "seg-fg2")
    Box(
        modifier
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }, onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
        )
    }
}

/** 自适应开关（原型 w-11 h-6 圆轨 + 白点）：HTTP/SMB/深扫都用它。 */
@Composable
fun TvSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trackOn: Color? = null,
) {
    val t = LocalTvTokens.current
    val track by animateColorAsState(
        targetValue = if (checked) tvAnimColor(trackOn ?: t.success, "sw-track") else Color(0x6694A3B8),
        animationSpec = tween(200),
        label = "sw-track",
    )
    val frac by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(200),
        label = "sw-frac",
    )
    Box(
        modifier
            .size(width = 44.dp, height = 24.dp)
            .clip(CircleShape)
            .background(track)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, indication = null, interactionSource = remember { MutableInteractionSource() }) {
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .graphicsLayer { translationX = 2.dp.toPx() + frac * 20.dp.toPx() }
                .padding(2.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/** 内凹文本框（原型 .surface-inset 里的 input）：电视 IP / 文本输入 / 搜索。 */
@Composable
fun TvInsetTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    radius: Dp = 14.dp,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    fontSize: androidx.compose.ui.unit.TextUnit = 12.sp,
) {
    val t = LocalTvTokens.current
    val fg = tvAnimColor(t.textPrimary, "tf-fg")
    val ph = tvAnimColor(t.textMuted, "tf-ph")
    Box(modifier.adaptiveInset(radius).padding(horizontal = 12.dp, vertical = 9.dp)) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            textStyle = androidx.compose.ui.text.TextStyle(color = fg, fontSize = fontSize),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(fg),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Box {
                        Text(placeholder, fontSize = fontSize, color = ph)
                        inner()
                    }
                } else {
                    inner()
                }
            },
        )
    }
}

// ═══════════════════════════ 全局 Toast ═══════════════════════════

/** 全局操作反馈（原型 #app-toast）：深色胶囊 + emerald 圆点，2.2s 自动消失。 */
object TvToasts {
    private val _msg = MutableStateFlow<String?>(null)
    val msg: StateFlow<String?> = _msg.asStateFlow()
    private var dismissJob: Job? = null

    fun show(message: String) {
        _msg.value = message
        dismissJob?.cancel()
        dismissJob = TvToolsApp.instance.appScope.launch {
            delay(2200)
            _msg.value = null
        }
    }
}

@Composable
fun ToastHost(modifier: Modifier = Modifier) {
    val msg by TvToasts.msg.collectAsState()
    Box(
        modifier
            .fillMaxSize()
            .padding(top = 84.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (msg != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .background(Color(0xE60F172A), RoundedCornerShape(999.dp))
                    .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(999.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF34D399)))
                Text(msg!!, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 2)
            }
        }
    }
}

// ═══════════════════════════ 内部小工具 ═══════════════════════════

