package com.tvtools.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvtools.app.data.Accent
import com.tvtools.app.data.AppSettings
import com.tvtools.app.data.ColorBlindMode
import com.tvtools.app.data.ThemeMode

val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalExpressiveShapes = staticCompositionLocalOf { true }

// ---------------- shared neutrals ----------------
private val Ink = Color(0xFF171B16)
private val InkDark = Color(0xFFE2E4DE)
private val Red40 = Color(0xFFBA1A1A)
private val Red90 = Color(0xFFFFDAD6)
private val Red80Dark = Color(0xFFFFB4AB)
private val Red30Dark = Color(0xFF93000A)

private fun lightScheme(
    primary: Color,
    onPrimary: Color = Color.White,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    secondaryContainer: Color,
    background: Color,
): ColorScheme = lightColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = lerp(Color(0xFF49544B), primary, 0.24f),
    onSecondary = Color.White,
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = lerp(Ink, onPrimaryContainer, 0.4f),
    tertiary = Color(0xFF39656B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFBCEBF1),
    onTertiaryContainer = Color(0xFF001F23),
    error = Red40,
    errorContainer = Red90,
    background = background,
    onBackground = Ink,
    surface = background,
    onSurface = Ink,
    surfaceVariant = lerp(background, primary, 0.14f),
    onSurfaceVariant = Color(0xFF43483F),
    outline = lerp(Color(0xFF73796F), primary, 0.19f),
    outlineVariant = lerp(background, primary, 0.25f),
    surfaceTint = primary,
    surfaceBright = background,
    surfaceDim = lerp(background, primary, 0.19f),
    surfaceContainerLowest = lerp(background, Color.White, 0.78f),
    surfaceContainerLow = lerp(background, primary, 0.035f),
    surfaceContainer = lerp(background, primary, 0.065f),
    surfaceContainerHigh = lerp(background, primary, 0.105f),
    surfaceContainerHighest = lerp(background, primary, 0.145f),
    inverseSurface = Color(0xFF2D322C),
    inverseOnSurface = Color(0xFFEEF2EA),
    inversePrimary = primaryContainer,
)

private fun darkScheme(
    primary: Color,
    onPrimary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    secondaryContainer: Color,
    background: Color = Color(0xFF10140F),
): ColorScheme = darkColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = lerp(Color(0xFFC3CCC0), primary, 0.3f),
    onSecondary = Color(0xFF243424),
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = lerp(InkDark, onPrimaryContainer, 0.45f),
    tertiary = Color(0xFFA1CED4),
    onTertiary = Color(0xFF00363C),
    tertiaryContainer = Color(0xFF1F4D53),
    onTertiaryContainer = Color(0xFFBCEBF1),
    error = Red80Dark,
    errorContainer = Red30Dark,
    background = background,
    onBackground = InkDark,
    surface = background,
    onSurface = InkDark,
    surfaceVariant = lerp(background, primary, 0.21f),
    onSurfaceVariant = Color(0xFFC2C9BD),
    outline = lerp(Color(0xFF8C9389), primary, 0.12f),
    outlineVariant = lerp(background, primary, 0.31f),
    surfaceTint = primary,
    surfaceBright = lerp(background, primary, 0.18f),
    surfaceDim = background,
    surfaceContainerLowest = lerp(background, Color.Black, 0.32f),
    surfaceContainerLow = lerp(background, primary, 0.055f),
    surfaceContainer = lerp(background, primary, 0.085f),
    surfaceContainerHigh = lerp(background, primary, 0.12f),
    surfaceContainerHighest = lerp(background, primary, 0.165f),
    inverseSurface = InkDark,
    inverseOnSurface = Color(0xFF2D322C),
    inversePrimary = primary,
)

/** Pure-white surfaces with light gray containers; the accent colours stay untouched. */
private fun whiteScheme(base: ColorScheme): ColorScheme = base.copy(
    background = Color.White,
    onBackground = Color(0xFF111311),
    surface = Color.White,
    onSurface = Color(0xFF111311),
    surfaceVariant = Color(0xFFF0F0F0),
    onSurfaceVariant = Color(0xFF454745),
    outline = Color(0xFF8B8F8B),
    outlineVariant = Color(0xFFE0E0E0),
    surfaceTint = base.primary,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE8E8E8),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFF2F2F2),
    surfaceContainerHigh = Color(0xFFEDEDED),
    surfaceContainerHighest = Color(0xFFE8E8E8),
    inverseSurface = Color(0xFF2D322C),
    inverseOnSurface = Color(0xFFF7F7F7),
)

/** Four distinct named palettes. They keep the accessibility overrides applied later. */
private fun themedScheme(base: ColorScheme, mode: ThemeMode): ColorScheme = when (mode) {
    ThemeMode.SAND -> base.copy(
        background = Color(0xFFFFF8ED),
        onBackground = Color(0xFF2C2318),
        surface = Color(0xFFFFF8ED),
        onSurface = Color(0xFF2C2318),
        primary = Color(0xFF8A4B1F),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFF3D7B6),
        onPrimaryContainer = Color(0xFF3A1B05),
        secondary = Color(0xFF705C3E),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFF0E2CC),
        onSecondaryContainer = Color(0xFF3F321F),
        tertiary = Color(0xFF6B5B3A),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFE9DFC4),
        onTertiaryContainer = Color(0xFF2C2413),
        surfaceVariant = Color(0xFFEFE3D0),
        onSurfaceVariant = Color(0xFF5A4D3B),
        outline = Color(0xFF8D7C63),
        outlineVariant = Color(0xFFDFCFB6),
        surfaceTint = Color(0xFF8A4B1F),
        surfaceBright = Color(0xFFFFFCF6),
        surfaceDim = Color(0xFFF0E4D2),
        surfaceContainerLowest = Color(0xFFFFFCF7),
        surfaceContainerLow = Color(0xFFFDF5E8),
        surfaceContainer = Color(0xFFF9EEDB),
        surfaceContainerHigh = Color(0xFFF5E6CE),
        surfaceContainerHighest = Color(0xFFF0DCC0),
        inverseSurface = Color(0xFF3E3427),
        inverseOnSurface = Color(0xFFFFF8ED),
        inversePrimary = Color(0xFFF3D7B6),
    )
    ThemeMode.ROSE -> base.copy(
        background = Color(0xFFFFF6F8),
        onBackground = Color(0xFF3A1D29),
        surface = Color(0xFFFFF6F8),
        onSurface = Color(0xFF3A1D29),
        primary = Color(0xFF9C3C6C),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFF8D6E6),
        onPrimaryContainer = Color(0xFF3F0D28),
        secondary = Color(0xFF8A5A73),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFF5E0EA),
        onSecondaryContainer = Color(0xFF402331),
        tertiary = Color(0xFF8B5A5A),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFF5DFDF),
        onTertiaryContainer = Color(0xFF402323),
        surfaceVariant = Color(0xFFF3E4EA),
        onSurfaceVariant = Color(0xFF664F5A),
        outline = Color(0xFF9A7A88),
        outlineVariant = Color(0xFFE8D3DC),
        surfaceTint = Color(0xFF9C3C6C),
        surfaceBright = Color(0xFFFFFCFD),
        surfaceDim = Color(0xFFEFDFE5),
        surfaceContainerLowest = Color(0xFFFFFCFD),
        surfaceContainerLow = Color(0xFFFEF1F5),
        surfaceContainer = Color(0xFFFBE7EE),
        surfaceContainerHigh = Color(0xFFF7DAE5),
        surfaceContainerHighest = Color(0xFFF2CBDA),
        inverseSurface = Color(0xFF4A2B38),
        inverseOnSurface = Color(0xFFFFF6F8),
        inversePrimary = Color(0xFFF8D6E6),
    )
    ThemeMode.OCEAN -> base.copy(
        background = Color(0xFF07171F),
        onBackground = Color(0xFFD6F0F2),
        surface = Color(0xFF07171F),
        onSurface = Color(0xFFD6F0F2),
        primary = Color(0xFF5ED4C7),
        onPrimary = Color(0xFF00332E),
        primaryContainer = Color(0xFF124B49),
        onPrimaryContainer = Color(0xFFB9F2EA),
        secondary = Color(0xFF8AB6BC),
        onSecondary = Color(0xFF0B2A31),
        secondaryContainer = Color(0xFF1C3B42),
        onSecondaryContainer = Color(0xFFD6F0F2),
        tertiary = Color(0xFF8FB8D8),
        onTertiary = Color(0xFF0B2638),
        tertiaryContainer = Color(0xFF1E3E57),
        onTertiaryContainer = Color(0xFFD6E9FA),
        error = Red80Dark,
        errorContainer = Red30Dark,
        surfaceVariant = Color(0xFF123039),
        onSurfaceVariant = Color(0xFFA9C6CB),
        outline = Color(0xFF6C9299),
        outlineVariant = Color(0xFF1C3A43),
        surfaceTint = Color(0xFF5ED4C7),
        surfaceBright = Color(0xFF12313C),
        surfaceDim = Color(0xFF07171F),
        surfaceContainerLowest = Color(0xFF041015),
        surfaceContainerLow = Color(0xFF0C2230),
        surfaceContainer = Color(0xFF0F2B37),
        surfaceContainerHigh = Color(0xFF133641),
        surfaceContainerHighest = Color(0xFF17414E),
        inverseSurface = Color(0xFFD6F0F2),
        inverseOnSurface = Color(0xFF0A222B),
        inversePrimary = Color(0xFF5ED4C7),
    )
    ThemeMode.GRAPHITE -> base.copy(
        background = Color(0xFF17191C),
        onBackground = Color(0xFFECEEF1),
        surface = Color(0xFF17191C),
        onSurface = Color(0xFFECEEF1),
        primary = Color(0xFFD6DCE6),
        onPrimary = Color(0xFF22262C),
        primaryContainer = Color(0xFF3F454E),
        onPrimaryContainer = Color(0xFFECEEF1),
        secondary = Color(0xFFAEB5BE),
        onSecondary = Color(0xFF22262C),
        secondaryContainer = Color(0xFF2E333A),
        onSecondaryContainer = Color(0xFFECEEF1),
        tertiary = Color(0xFFA9BEC9),
        onTertiary = Color(0xFF22262C),
        tertiaryContainer = Color(0xFF2B3B44),
        onTertiaryContainer = Color(0xFFE2EEF3),
        error = Red80Dark,
        errorContainer = Red30Dark,
        surfaceVariant = Color(0xFF2A2E34),
        onSurfaceVariant = Color(0xFFBFC5CD),
        outline = Color(0xFF8E959E),
        outlineVariant = Color(0xFF3A3F47),
        surfaceTint = Color(0xFFD6DCE6),
        surfaceBright = Color(0xFF32363D),
        surfaceDim = Color(0xFF101215),
        surfaceContainerLowest = Color(0xFF101215),
        surfaceContainerLow = Color(0xFF1D2024),
        surfaceContainer = Color(0xFF23262B),
        surfaceContainerHigh = Color(0xFF2A2E34),
        surfaceContainerHighest = Color(0xFF32363D),
        inverseSurface = Color(0xFFECEEF1),
        inverseOnSurface = Color(0xFF22262C),
        inversePrimary = Color(0xFF3F454E),
    )
    else -> base
}

/** Build a palette from an arbitrary seed color (used by "Match TV colors"). */
private fun seedScheme(seedArgb: Int, dark: Boolean): ColorScheme {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seedArgb, hsv)
    fun hsvColor(h: Float, s: Float, v: Float) =
        Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))))

    return if (dark) darkScheme(
        primary = hsvColor(hsv[0], 0.45f, 0.95f),
        onPrimary = hsvColor(hsv[0], 0.8f, 0.15f),
        primaryContainer = hsvColor(hsv[0], 0.65f, 0.30f),
        onPrimaryContainer = hsvColor(hsv[0], 0.25f, 0.97f),
        secondaryContainer = hsvColor(hsv[0], 0.22f, 0.24f),
        background = Color(0xFF101410),
    ) else lightScheme(
        primary = hsvColor(hsv[0], 0.78f, 0.42f),
        primaryContainer = hsvColor(hsv[0], 0.42f, 0.92f),
        onPrimaryContainer = hsvColor(hsv[0], 0.85f, 0.18f),
        secondaryContainer = hsvColor(hsv[0], 0.22f, 0.91f),
        background = Color(0xFFF8FAF7),
    )
}

private fun accentScheme(
    accent: Accent,
    dark: Boolean,
    tvColor: Int,
): ColorScheme = when (accent) {
    Accent.TV -> seedScheme(tvColor, dark)

    Accent.DYNAMIC, Accent.GREEN -> if (dark) darkScheme(
        primary = Color(0xFF86DA96),
        onPrimary = Color(0xFF002106),
        primaryContainer = Color(0xFF0D5320),
        onPrimaryContainer = Color(0xFFA2F6B0),
        secondaryContainer = Color(0xFF3A4B39),
    ) else lightScheme(
        primary = Color(0xFF166D32),
        primaryContainer = Color(0xFFA2F6B0),
        onPrimaryContainer = Color(0xFF063911),
        secondaryContainer = Color(0xFFD4E8D0),
        background = Color(0xFFF6FBF1),
    )

    Accent.BLUE -> if (dark) darkScheme(
        primary = Color(0xFF9CCAFF),
        onPrimary = Color(0xFF003257),
        primaryContainer = Color(0xFF0E4C7E),
        onPrimaryContainer = Color(0xFFD1E4FF),
        secondaryContainer = Color(0xFF34465B),
        background = Color(0xFF101418),
    ) else lightScheme(
        primary = Color(0xFF1565C0),
        primaryContainer = Color(0xFFD1E4FF),
        onPrimaryContainer = Color(0xFF001D36),
        secondaryContainer = Color(0xFFDCE7F5),
        background = Color(0xFFF8FAFD),
    )

    Accent.VIOLET -> if (dark) darkScheme(
        primary = Color(0xFFCFBDFF),
        onPrimary = Color(0xFF36256E),
        primaryContainer = Color(0xFF4D3D86),
        onPrimaryContainer = Color(0xFFE9DDFF),
        secondaryContainer = Color(0xFF4A4458),
        background = Color(0xFF141218),
    ) else lightScheme(
        primary = Color(0xFF6A4CBF),
        primaryContainer = Color(0xFFE9DDFF),
        onPrimaryContainer = Color(0xFF22005D),
        secondaryContainer = Color(0xFFE8DEF8),
        background = Color(0xFFFBF8FF),
    )

    Accent.ORANGE -> if (dark) darkScheme(
        primary = Color(0xFFFFB77C),
        onPrimary = Color(0xFF552100),
        primaryContainer = Color(0xFF7C3E00),
        onPrimaryContainer = Color(0xFFFFDCC2),
        secondaryContainer = Color(0xFF564334),
        background = Color(0xFF17120E),
    ) else lightScheme(
        primary = Color(0xFFB45309),
        primaryContainer = Color(0xFFFFDCC2),
        onPrimaryContainer = Color(0xFF2D1600),
        secondaryContainer = Color(0xFFF5E0D0),
        background = Color(0xFFFFFBF8),
    )
}

private val AppTypography = androidx.compose.material3.Typography(
    headlineMedium = androidx.compose.ui.text.TextStyle(
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 37.sp,
        letterSpacing = (-0.45).sp,
    ),
    headlineSmall = androidx.compose.ui.text.TextStyle(
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 33.sp,
        letterSpacing = androidx.compose.ui.unit.TextUnit((-0.3f), androidx.compose.ui.unit.TextUnitType.Sp),
    ),
    titleLarge = androidx.compose.ui.text.TextStyle(
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 21.sp,
    ),
    titleMedium = androidx.compose.ui.text.TextStyle(
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 16.sp,
    ),
    labelSmall = androidx.compose.ui.text.TextStyle(
        fontSize = 11.sp,
        letterSpacing = androidx.compose.ui.unit.TextUnit((0.4f), androidx.compose.ui.unit.TextUnitType.Sp),
    ),
)

// Tabular figures for values that update in place: digits keep a fixed width
// so live stats do not jitter horizontally as their numbers change.
internal val StatNumber = androidx.compose.ui.text.TextStyle(
    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
    fontSize = 28.sp,
    lineHeight = 34.sp,
    fontFeatureSettings = "tnum",
)

/** Inline live values that sit in a card row and must not outgrow their column. */
internal val StatValue = androidx.compose.ui.text.TextStyle(
    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
    fontSize = 18.sp,
    lineHeight = 24.sp,
    fontFeatureSettings = "tnum",
)

internal val StatUnit = androidx.compose.ui.text.TextStyle(
    fontSize = 13.sp,
    lineHeight = 18.sp,
    fontFeatureSettings = "tnum",
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(15.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
internal fun appearanceColorScheme(settings: AppSettings): ColorScheme {
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT, ThemeMode.WHITE, ThemeMode.SAND, ThemeMode.ROSE -> false
        ThemeMode.DARK, ThemeMode.AMOLED, ThemeMode.OCEAN, ThemeMode.GRAPHITE -> true
        ThemeMode.AUTO -> {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            hour < 7 || hour >= 19
        }
    }
    val context = LocalContext.current
    val selectedScheme = if (settings.accent == Accent.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        remember(settings.accent, settings.tvColor, dark) { accentScheme(settings.accent, dark, settings.tvColor) }
    }
    val baseScheme = when (settings.themeMode) {
        ThemeMode.WHITE -> whiteScheme(selectedScheme)
        ThemeMode.SAND, ThemeMode.ROSE, ThemeMode.OCEAN, ThemeMode.GRAPHITE ->
            themedScheme(selectedScheme, settings.themeMode)
        ThemeMode.AMOLED -> selectedScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceDim = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceBright = lerp(Color.Black, selectedScheme.primary, 0.18f),
            surfaceContainerLow = lerp(Color.Black, selectedScheme.primary, 0.06f),
            surfaceContainer = lerp(Color.Black, selectedScheme.primary, 0.09f),
            surfaceContainerHigh = lerp(Color.Black, selectedScheme.primary, 0.13f),
            surfaceContainerHighest = lerp(Color.Black, selectedScheme.primary, 0.17f),
        )
        else -> selectedScheme
    }
    val colorfulScheme = if (settings.colorBlind == ColorBlindMode.OFF) {
        baseScheme
    } else {
        // Blue/orange status colours remain distinguishable for the common
        // red-green colour-vision deficiencies.
        baseScheme.copy(
            error = if (dark) Color(0xFFFFB77C) else Color(0xFFB45309),
            errorContainer = if (dark) Color(0xFF7C3E00) else Color(0xFFFFDCC2),
            onErrorContainer = if (dark) Color(0xFFFFDCC2) else Color(0xFF2D1600),
        )
    }
    return if (settings.highContrast) {
        colorfulScheme.copy(
            outline = colorfulScheme.onSurface.copy(alpha = 0.9f),
            outlineVariant = colorfulScheme.onSurface.copy(alpha = 0.65f),
            onSurfaceVariant = colorfulScheme.onSurface,
        )
    } else colorfulScheme
}

@Composable
fun TvToolsTheme(
    settings: AppSettings = AppSettings(),
    content: @Composable () -> Unit,
) {
    val scheme = appearanceColorScheme(settings)
    val baseDensity = LocalDensity.current
    val scaledDensity = Density(
        density = baseDensity.density * settings.uiDensity.scale,
        fontScale = baseDensity.fontScale * settings.fontScale,
    )

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalReducedMotion provides settings.reducedMotion,
        LocalExpressiveShapes provides settings.expressiveShapes,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            shapes = if (settings.expressiveShapes) AppShapes else Shapes(),
            content = content,
        )
    }
}
