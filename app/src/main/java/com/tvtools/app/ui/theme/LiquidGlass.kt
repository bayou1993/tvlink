package com.tvtools.app.ui.theme

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 液态玻璃表面（--card-bg + --card-border）：半透明平涂 + 1px 描边。
 * 玻璃皮肤下卡片是「透的」——页面级光斑从卡片底下透上来，天然形成磨砂 backdrop 观感；
 * API 31+ 再给光斑层加 RenderEffect 模糊（见 [FlowingLightBackground]）。
 */
@Composable
fun Modifier.glassSurface(radius: Dp = 24.dp, borderWidth: Dp = 1.dp): Modifier {
    val t = LocalTvTokens.current
    val shape = RoundedCornerShape(radius)
    val fill = tvAnimColor(t.cardBg, "gl-fill")
    val border = tvAnimColor(t.cardBorder, "gl-border")
    return this
        .clip(shape)
        .background(fill)
        .border(borderWidth, border, shape)
}

/**
 * 页面级环境光斑（原型 .ambient-orb）：三枚大圆斑，blur(55px)、opacity .65、
 * 11s/14s/13s 慢速漂移（translate ±~20px + scale .95↔1.08，alternate）。
 * 只在液态玻璃皮肤显示；新拟态皮肤光斑隐藏（opacity 0），页面是纯色。
 *
 * API 31+：RenderEffect.createBlurEffect 真高斯模糊；
 * API ≤30：退化为径向渐变软边圆（无版本崩溃，观感略柔）。
 */
@Composable
fun FlowingLightBackground(modifier: Modifier = Modifier) {
    val t = LocalTvTokens.current
    val surface = tvAnimColor(t.surface, "bg-surface")
    val isGlass = t.skin == TvSkin.LIQUID_GLASS
    val orbA = tvAnimColor(t.orbA, "orb-a")
    val orbB = tvAnimColor(t.orbB, "orb-b")
    val orbC = tvAnimColor(t.orbC, "orb-c")
    val useBlur = Build.VERSION.SDK_INT >= 31

    Box(modifier.fillMaxSize().background(surface)) {
        if (isGlass) {
            val transition = rememberInfiniteTransition(label = "orbs")
            val d1 by transition.animateFloat(
                initialValue = 0f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(11_000, easing = LinearEasing), RepeatMode.Reverse),
                label = "orb-drift-1",
            )
            val d2 by transition.animateFloat(
                initialValue = 1f, targetValue = 0f,
                animationSpec = infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse),
                label = "orb-drift-2",
            )
            val d3 by transition.animateFloat(
                initialValue = 0f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(13_000, easing = LinearEasing), RepeatMode.Reverse),
                label = "orb-drift-3",
            )
            Orb(
                modifier = Modifier.align(Alignment.TopStart).offset((-36).dp, (-36).dp).size(200.dp),
                color = orbA, drift = d1, blur = useBlur,
            )
            Orb(
                modifier = Modifier.align(Alignment.TopEnd).offset(56.dp, 150.dp).size(230.dp),
                color = orbB, drift = d2, blur = useBlur,
            )
            Orb(
                modifier = Modifier.align(Alignment.BottomStart).offset(12.dp, (-40).dp).size(210.dp),
                color = orbC, drift = d3, blur = useBlur,
            )
        }
    }
}

/** 单枚光斑：漂移 = lerp(translate, scale) + 0.65 透明度；模糊或软边渐变二选一。 */
@Composable
private fun Orb(
    modifier: Modifier,
    color: Color,
    drift: Float,
    blur: Boolean,
) {
    val shape: Shape = RoundedCornerShape(percent = 50)
    Box(
        modifier.graphicsLayer {
            renderEffect = if (blur) {
                BlurEffect(55.dp.toPx(), 55.dp.toPx())
            } else {
                null
            }
            alpha = 0.65f
            translationX = (-14.dp.toPx()) + (32.dp.toPx()) * drift
            translationY = 16.dp.toPx() - 38.dp.toPx() * drift
            val s = 0.95f + 0.13f * drift
            scaleX = s
            scaleY = s
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = minOf(size.width, size.height) / 2f
            val c = Offset(r, r)
            if (blur) {
                drawCircle(color = color, radius = r, center = c)
            } else {
                drawCircle(
                    brush = Brush.radialGradient(listOf(color.copy(alpha = 0.9f), Color.Transparent), center = c, radius = r),
                    radius = r,
                    center = c,
                )
            }
        }
    }
}