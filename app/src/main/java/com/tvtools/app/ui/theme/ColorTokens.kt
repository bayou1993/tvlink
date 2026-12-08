package com.tvtools.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * TVLink 双皮肤 × 明暗 = 4 套设计令牌（与 UI 原型 tvlink_ui.html 的 CSS 变量一一对应）：
 *
 * - 液态玻璃（Liquid Glass）：半透明卡片 + 白描边 + 页面级三枚流动光斑（orb）+ blur；
 * - 新拟态（Neumorphic）：卡片与页面同色，7px 双向投影挤出 / 内凹按压，光斑隐藏。
 *
 * 所有组件只消费 [TvTokens]，换肤时经 [tvAnimColor] 做色彩插值平滑过渡。
 */
enum class TvSkin { NEUMORPHIC, LIQUID_GLASS }

enum class DarkMode { LIGHT, DARK, SYSTEM }

data class ThemeState(val skin: TvSkin, val dark: DarkMode)

@Immutable
data class TvTokens(
    val skin: TvSkin,
    val dark: Boolean,
    /** 页面底色（--app-bg）。 */
    val surface: Color,
    /** 卡片底色（--card-bg）：玻璃=半透明，新拟态=与页面同色。 */
    val cardBg: Color,
    /** 加强卡片底色（--card-bg-strong）：分段选中态、BottomSheet。 */
    val cardBgStrong: Color,
    /** 内凹容器底色（--card-inset）：输入框、信息条。 */
    val cardInset: Color,
    /** 卡片描边（--card-border）。 */
    val cardBorder: Color,
    /** 新拟态投影暗色（--card-shadow 7px 7px / inset 5px 5px）。 */
    val neuAmbient: Color,
    /** 新拟态投影亮色（--card-shadow -7px -7px / inset -5px -5px）。 */
    val neuHighlight: Color,
    /** 玻璃卡片落影色（--card-shadow 的 drop shadow 分量）。 */
    val cardShadowColor: Color,
    /** 底部导航底色（--nav-bg）。 */
    val navBg: Color,
    /** 页面流动光斑（--orb-1/2/3）：玻璃皮肤可见并漂移，新拟态隐藏。 */
    val orbA: Color,
    val orbB: Color,
    val orbC: Color,
    /** 强调色（--accent / --accent-soft / --accent-glow）。 */
    val accent: Color,
    val accentSoft: Color,
    val accentGlow: Color,
    /** 状态色。 */
    val success: Color,
    val warning: Color,
    val danger: Color,
    /** 文本三级（--text-primary/secondary/muted）。 */
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    /** Material3 基础色板：Switch/TextField 等原生组件对齐主题。 */
    val m3: ColorScheme,
) {
    companion object {
        fun forSkin(skin: TvSkin, dark: Boolean): TvTokens = when (skin) {
            TvSkin.NEUMORPHIC -> if (dark) NeuDark else NeuLight
            TvSkin.LIQUID_GLASS -> if (dark) GlassDark else GlassLight
        }

        // ─────────────── 液态玻璃 · 浅色（--theme-glass.mode-light） ───────────────
        private val GlassLight = TvTokens(
            skin = TvSkin.LIQUID_GLASS,
            dark = false,
            surface = Color(0xFFEEF2FF),
            cardBg = Color(0x94FFFFFF),
            cardBgStrong = Color(0xC7FFFFFF),
            cardInset = Color(0xA6F1F5F9),
            cardBorder = Color(0xD9FFFFFF),
            neuAmbient = Color(0x1F1E293B),
            neuHighlight = Color(0xE6FFFFFF),
            cardShadowColor = Color(0x1F1E293B),
            navBg = Color(0xB8FFFFFF),
            orbA = Color(0xFF93C5FD),
            orbB = Color(0xFFC4B5FD),
            orbC = Color(0xFF6EE7B7),
            accent = Color(0xFF3B82F6),
            accentSoft = Color(0x243B82F6),
            accentGlow = Color(0x593B82F6),
            success = Color(0xFF10B981),
            warning = Color(0xFFF59E0B),
            danger = Color(0xFFEF4444),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF475569),
            textMuted = Color(0xFF64748B),
            m3 = lightScheme(
                primary = Color(0xFF3B82F6),
                surface = Color(0xFFEEF2FF),
                onSurface = Color(0xFF0F172A),
                surfaceVariant = Color(0xFFE2E8F5),
                onSurfaceVariant = Color(0xFF475569),
                outline = Color(0xFF64748B),
                outlineVariant = Color(0xFFCBD5E1),
            ),
        )

        // ─────────────── 液态玻璃 · 深色（--theme-glass.mode-dark） ───────────────
        private val GlassDark = TvTokens(
            skin = TvSkin.LIQUID_GLASS,
            dark = true,
            surface = Color(0xFF090D16),
            cardBg = Color(0x8C172033),
            cardBgStrong = Color(0xC71E2942),
            cardInset = Color(0x8C0B111E),
            cardBorder = Color(0x24FFFFFF),
            neuAmbient = Color(0x8C000000),
            neuHighlight = Color(0x29FFFFFF),
            cardShadowColor = Color(0x8C000000),
            navBg = Color(0xC20F172A),
            orbA = Color(0xFF1D4ED8),
            orbB = Color(0xFF6D28D9),
            orbC = Color(0xFF0F766E),
            accent = Color(0xFF38BDF8),
            accentSoft = Color(0x2938BDF8),
            accentGlow = Color(0x6138BDF8),
            success = Color(0xFF34D399),
            warning = Color(0xFFFBBF24),
            danger = Color(0xFFF87171),
            textPrimary = Color(0xFFF1F5F9),
            textSecondary = Color(0xFF94A3B8),
            textMuted = Color(0xFF64748B),
            m3 = darkScheme(
                primary = Color(0xFF38BDF8),
                surface = Color(0xFF090D16),
                onSurface = Color(0xFFF1F5F9),
                surfaceVariant = Color(0xFF1E2942),
                onSurfaceVariant = Color(0xFF94A3B8),
                outline = Color(0xFF64748B),
                outlineVariant = Color(0xFF24304A),
            ),
        )

        // ─────────────── 新拟态 · 浅色（--theme-neu.mode-light） ───────────────
        private val NeuLight = TvTokens(
            skin = TvSkin.NEUMORPHIC,
            dark = false,
            surface = Color(0xFFE6E9EF),
            cardBg = Color(0xFFE6E9EF),
            cardBgStrong = Color(0xFFEBEDF2),
            cardInset = Color(0xFFE1E5EC),
            cardBorder = Color(0x80FFFFFF),
            neuAmbient = Color(0xFFC5C9D2),
            neuHighlight = Color(0xFFFFFFFF),
            cardShadowColor = Color(0x1FC5C9D2),
            navBg = Color(0xFFE6E9EF),
            orbA = Color(0xFFBFDBFE),
            orbB = Color(0xFFDDD6FE),
            orbC = Color(0xFFA7F3D0),
            accent = Color(0xFF2563EB),
            accentSoft = Color(0x1F2563EB),
            accentGlow = Color(0x402563EB),
            success = Color(0xFF059669),
            warning = Color(0xFFD97706),
            danger = Color(0xFFDC2626),
            textPrimary = Color(0xFF1E293B),
            textSecondary = Color(0xFF475569),
            textMuted = Color(0xFF64748B),
            m3 = lightScheme(
                primary = Color(0xFF2563EB),
                surface = Color(0xFFE6E9EF),
                onSurface = Color(0xFF1E293B),
                surfaceVariant = Color(0xFFDDE1E9),
                onSurfaceVariant = Color(0xFF475569),
                outline = Color(0xFF64748B),
                outlineVariant = Color(0xFFC5C9D2),
            ),
        )

        // ─────────────── 新拟态 · 深色（--theme-neu.mode-dark） ───────────────
        private val NeuDark = TvTokens(
            skin = TvSkin.NEUMORPHIC,
            dark = true,
            surface = Color(0xFF1F232B),
            cardBg = Color(0xFF1F232B),
            cardBgStrong = Color(0xFF242933),
            cardInset = Color(0xFF1B1E26),
            cardBorder = Color(0x0AFFFFFF),
            neuAmbient = Color(0xFF14171D),
            neuHighlight = Color(0xFF2A2F39),
            cardShadowColor = Color(0x8C14171D),
            navBg = Color(0xFF1F232B),
            orbA = Color(0xFF1E3A8A),
            orbB = Color(0xFF4C1D95),
            orbC = Color(0xFF134E4A),
            accent = Color(0xFF38BDF8),
            accentSoft = Color(0x2438BDF8),
            accentGlow = Color(0x4738BDF8),
            success = Color(0xFF34D399),
            warning = Color(0xFFFBBF24),
            danger = Color(0xFFF87171),
            textPrimary = Color(0xFFE2E8F0),
            textSecondary = Color(0xFF94A3B8),
            textMuted = Color(0xFF64748B),
            m3 = darkScheme(
                primary = Color(0xFF38BDF8),
                surface = Color(0xFF1F232B),
                onSurface = Color(0xFFE2E8F0),
                surfaceVariant = Color(0xFF2A2F39),
                onSurfaceVariant = Color(0xFF94A3B8),
                outline = Color(0xFF64748B),
                outlineVariant = Color(0xFF323844),
            ),
        )
    }
}

/** Material3 浅色基础色板（只覆写 TVLink 关心的角色，其余走默认值）。 */
private fun lightScheme(
    primary: Color,
    surface: Color,
    onSurface: Color,
    surfaceVariant: Color,
    onSurfaceVariant: Color,
    outline: Color,
    outlineVariant: Color,
): ColorScheme = ColorScheme(
    primary = primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE7FB),
    onPrimaryContainer = Color(0xFF0E2A5E),
    secondary = Color(0xFF55627A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE3F0),
    onSecondaryContainer = Color(0xFF16223A),
    tertiary = Color(0xFF7A5CC8),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE9DFFA),
    onTertiaryContainer = Color(0xFF241547),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = surface,
    onBackground = onSurface,
    surface = surface,
    onSurface = onSurface,
    surfaceVariant = surfaceVariant,
    onSurfaceVariant = onSurfaceVariant,
    surfaceTint = primary,
    surfaceDim = Color(0xFFD3D7DF),
    surfaceBright = Color(0xFFF8FAFD),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F4F9),
    surfaceContainer = Color(0xFFEBEEF4),
    surfaceContainerHigh = Color(0xFFE5E9F0),
    surfaceContainerHighest = Color(0xFFDFE3EB),
    inverseSurface = Color(0xFF2F333B),
    inverseOnSurface = Color(0xFFF1F1F4),
    inversePrimary = Color(0xFFB6C8F5),
    outline = outline,
    outlineVariant = outlineVariant,
    scrim = Color.Black,
)

/** Material3 深色基础色板。 */
private fun darkScheme(
    primary: Color,
    surface: Color,
    onSurface: Color,
    surfaceVariant: Color,
    onSurfaceVariant: Color,
    outline: Color,
    outlineVariant: Color,
): ColorScheme = ColorScheme(
    primary = primary,
    onPrimary = Color(0xFF08213A),
    primaryContainer = Color(0xFF14405C),
    onPrimaryContainer = Color(0xFFD2ECFB),
    secondary = Color(0xFFB4C2D8),
    onSecondary = Color(0xFF1E2A3E),
    secondaryContainer = Color(0xFF3B485E),
    onSecondaryContainer = Color(0xFFDCE3F0),
    tertiary = Color(0xFFD3BCF5),
    onTertiary = Color(0xFF381E5B),
    tertiaryContainer = Color(0xFF513D78),
    onTertiaryContainer = Color(0xFFE9DFFA),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = surface,
    onBackground = onSurface,
    surface = surface,
    onSurface = onSurface,
    surfaceVariant = surfaceVariant,
    onSurfaceVariant = onSurfaceVariant,
    surfaceTint = primary,
    surfaceDim = Color(0xFF0D1015),
    surfaceBright = Color(0xFF32373F),
    surfaceContainerLowest = Color(0xFF0B0E13),
    surfaceContainerLow = Color(0xFF171A20),
    surfaceContainer = Color(0xFF1B1E25),
    surfaceContainerHigh = Color(0xFF252930),
    surfaceContainerHighest = Color(0xFF30343C),
    inverseSurface = Color(0xFFE2E2E6),
    inverseOnSurface = Color(0xFF2F3035),
    inversePrimary = Color(0xFF3B82F6),
    outline = outline,
    outlineVariant = outlineVariant,
    scrim = Color.Black,
)

/** 全局 token 注入点。默认值保证 Preview 不崩。 */
val LocalTvTokens = staticCompositionLocalOf {
    TvTokens.forSkin(TvSkin.LIQUID_GLASS, false)
}