package com.tvtools.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * TVLink 主题入口：皮肤 × 明暗 → [TvTokens] 注入 + Material3 色板对齐。
 *
 * 平滑过渡：颜色不直接换——消费端统一走 [tvAnimColor]（animateColorAsState），
 * 换肤时整树色彩做插值动画而不是硬切。
 */
@Composable
fun TvLinkTheme(
    skin: TvSkin,
    darkMode: DarkMode,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (darkMode) {
        DarkMode.LIGHT -> false
        DarkMode.DARK -> true
        DarkMode.SYSTEM -> systemDark
    }
    val tokens = remember(skin, dark) { TvTokens.forSkin(skin, dark) }
    CompositionLocalProvider(LocalTvTokens provides tokens) {
        MaterialTheme(
            colorScheme = tokens.m3,
            typography = TvTypography,
            shapes = TvShapes,
        ) {
            content()
        }
    }
}

/** 换肤平滑过渡：所有 token 颜色消费点都经过这里做色彩插值。 */
@Composable
fun tvAnimColor(target: Color, label: String = "tv-color"): Color =
    animateColorAsState(target, label = label).value

val TvTypography = Typography()

val TvShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)