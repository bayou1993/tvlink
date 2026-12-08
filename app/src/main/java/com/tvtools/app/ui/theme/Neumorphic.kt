package com.tvtools.app.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 新拟态表面：与页面同色的本体 + 左上高光/右下环境阴影双向模糊投影。
 *
 * pressed=true 时两枚阴影互换 → 视觉上的「按下去/内凹」，
 * 配合 [NeumorphicButton] 的缩放与阴影深度动画形成完整按压反馈。
 * 阴影用 android.graphics.BlurMaskFilter 做真高斯模糊（API 23 可用，无版本分支）。
 */
@Composable
fun Modifier.neumorphicSurface(
    pressed: Boolean = false,
    radius: Dp = 24.dp,
    depth: Dp = 8.dp,
    fill: Color? = null,
): Modifier {
    val tokens = LocalTvTokens.current
    // 颜色动画在 composable 作用域里取值，drawWithCache 只消费快照
    val hl = tvAnimColor(if (pressed) tokens.neuAmbient else tokens.neuHighlight, "np-hl")
    val am = tvAnimColor(if (pressed) tokens.neuHighlight else tokens.neuAmbient, "np-am")
    val base = tvAnimColor(fill ?: tokens.cardBg, "np-base")
    return this.drawWithCache {
        val r = radius.toPx()
        val d = depth.toPx()
        val blurPx = (d * 0.85f).coerceAtLeast(1f)
        val shadowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            maskFilter = android.graphics.BlurMaskFilter(blurPx, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        val bodyPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        onDrawBehind {
            val cnv = drawContext.canvas.nativeCanvas
            val w = size.width
            val h = size.height
            val rp = r
            // 右下：环境阴影
            shadowPaint.color = am.toArgb()
            cnv.drawRoundRect(d, d, w + d, h + d, rp, rp, shadowPaint)
            // 左上：高光
            shadowPaint.color = hl.toArgb()
            cnv.drawRoundRect(-d, -d, w - d, h - d, rp, rp, shadowPaint)
            // 卡片本体（不透明，遮住投影重叠区）
            bodyPaint.color = base.toArgb()
            cnv.drawRoundRect(0f, 0f, w, h, rp, rp, bodyPaint)
        }
    }
}

/** 新拟态卡片：静态展示容器。 */
@Composable
fun NeumorphicCard(
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
    depth: Dp = 8.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalTvTokens.current
    Column(
        modifier
            .neumorphicSurface(radius = radius, depth = depth, fill = tvAnimColor(t.cardBg, "np-card"))
            .padding(contentPadding),
    ) {
        content()
    }
}

/**
 * 新拟态内凹表面（--card-inset + inset 5px 5px 双向投影）：输入框槽、信息条。
 * 实现：先铺 cardInset 底色，clip 到圆角后在内部画两枚错位模糊矩形——
 * 偏移 (+d,+d) 的暗色矩形露出左上内缘，偏移 (-d,-d) 的亮色矩形露出右下内缘。
 * 玻璃皮肤下退化为纯底色（无内阴影），由 [adaptiveInset] 统一分发。
 */
@Composable
fun Modifier.neumorphicInset(radius: Dp = 16.dp, depth: Dp = 5.dp): Modifier {
    val tokens = LocalTvTokens.current
    val dark = tvAnimColor(tokens.neuAmbient, "ni-dark")
    val light = tvAnimColor(tokens.neuHighlight, "ni-light")
    val base = tvAnimColor(tokens.cardInset, "ni-base")
    val isNeu = tokens.skin == TvSkin.NEUMORPHIC
    return this.drawWithCache {
        val r = radius.toPx()
        val d = depth.toPx()
        val blurPx = (d * 1.7f).coerceAtLeast(1f)
        val shadowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            maskFilter = android.graphics.BlurMaskFilter(blurPx, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        val bodyPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        onDrawBehind {
            val cnv = drawContext.canvas.nativeCanvas
            val w = size.width
            val h = size.height
            val rp = r
            bodyPaint.color = base.toArgb()
            cnv.drawRoundRect(0f, 0f, w, h, rp, rp, bodyPaint)
            if (isNeu) {
                cnv.save()
                val clipPath = android.graphics.Path().apply {
                    addRoundRect(0f, 0f, w, h, rp, rp, android.graphics.Path.Direction.CW)
                }
                cnv.clipPath(clipPath)
                shadowPaint.color = dark.toArgb()
                cnv.drawRoundRect(d, d, w + d, h + d, rp, rp, shadowPaint)
                shadowPaint.color = light.toArgb()
                cnv.drawRoundRect(-d, -d, w - d, h - d, rp, rp, shadowPaint)
                cnv.restore()
            }
        }
    }
}

/**
 * 新拟态按钮：按下时阴影变浅 + 本体缩放 + 内容下沉，松手弹性回位；带触摸反馈。
 * disabled 时半透明且无动画。
 */
@Composable
fun NeumorphicButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    radius: Dp = 18.dp,
    depth: Dp = 7.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.965f else 1f,
        label = "np-scale",
    )
    val depthNow by animateFloatAsState(
        targetValue = if (pressed && enabled) depth.value * 0.45f else depth.value,
        label = "np-depth",
    )
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .neumorphicSurface(pressed = pressed && enabled, radius = radius, depth = depthNow.dp)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        content = content,
    )
}

/** 新拟态圆形图标按钮（遥控方向键、顶栏开关等）。 */
@Composable
fun NeumorphicIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    depth: Dp = 6.dp,
    tint: Color? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        label = "npib-scale",
    )
    val depthNow by animateFloatAsState(
        targetValue = if (pressed && enabled) depth.value * 0.4f else depth.value,
        label = "npib-depth",
    )
    val t = LocalTvTokens.current
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .alpha(if (enabled) 1f else 0.45f)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .neumorphicSurface(pressed = pressed && enabled, radius = size / 2, depth = depthNow.dp)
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
                modifier = Modifier.size(size * 0.44f),
            )
        }
    }
}