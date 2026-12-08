package com.tvtools.app.ui.theme

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tvtools.app.R
import com.tvtools.app.data.Accent
import com.tvtools.app.data.AppSettings
import com.tvtools.app.data.ThemeMode
import com.tvtools.app.ui.common.BrandMark

private enum class AppearanceDialog { Theme, Accent }

private data class AppearancePreset(
    @StringRes val title: Int,
    val mode: ThemeMode,
    val accent: Accent,
)

private val appearancePresets = listOf(
    AppearancePreset(R.string.appearance_forest_light, ThemeMode.LIGHT, Accent.GREEN),
    AppearancePreset(R.string.appearance_paper_white, ThemeMode.WHITE, Accent.GREEN),
    AppearancePreset(R.string.appearance_warm_sand, ThemeMode.LIGHT, Accent.ORANGE),
    AppearancePreset(R.string.appearance_rose, ThemeMode.LIGHT, Accent.VIOLET),
    AppearancePreset(R.string.appearance_cinema_blue, ThemeMode.DARK, Accent.BLUE),
    AppearancePreset(R.string.appearance_ocean, ThemeMode.DARK, Accent.GREEN),
    AppearancePreset(R.string.appearance_oled_violet, ThemeMode.AMOLED, Accent.VIOLET),
    AppearancePreset(R.string.appearance_midnight, ThemeMode.AMOLED, Accent.BLUE),
    AppearancePreset(R.string.appearance_sandstone, ThemeMode.SAND, Accent.ORANGE),
    AppearancePreset(R.string.appearance_blush, ThemeMode.ROSE, Accent.VIOLET),
    AppearancePreset(R.string.appearance_deep_ocean, ThemeMode.OCEAN, Accent.BLUE),
    AppearancePreset(R.string.appearance_graphite, ThemeMode.GRAPHITE, Accent.BLUE),
)

@Composable
fun AppearancePicker(
    settings: AppSettings,
    onTheme: (ThemeMode) -> Unit,
    onAccent: (Accent) -> Unit,
    onPreset: (ThemeMode, Accent) -> Unit,
    modifier: Modifier = Modifier,
    includeTvAccent: Boolean = true,
) {
    var dialog by rememberSaveable { mutableStateOf<AppearanceDialog?>(null) }
    val palette = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wide = maxWidth >= 500.dp && fontScale <= 1.2f
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppearancePreview(settings, palette)
            Text(
                stringResource(R.string.appearance_quick_looks),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            val columns = if (wide) 3 else 2
            Column(
                Modifier.fillMaxWidth().selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                appearancePresets.chunked(columns).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { preset ->
                            PresetTile(preset, settings, onPreset, Modifier.weight(1f))
                        }
                    }
                }
            }
            val themeRow: @Composable (Modifier) -> Unit = { rowModifier ->
                AppearanceSelector(
                    R.string.welcome_theme,
                    settings.themeMode.labelRes,
                    onClick = { dialog = AppearanceDialog.Theme },
                    modifier = rowModifier,
                    leading = { Icon(Icons.Filled.DarkMode, contentDescription = null) },
                )
            }
            val accentRow: @Composable (Modifier) -> Unit = { rowModifier ->
                AppearanceSelector(
                    R.string.accent_color,
                    settings.accent.labelRes,
                    onClick = { dialog = AppearanceDialog.Accent },
                    modifier = rowModifier,
                    leading = { AccentSwatch(palette.primary, palette.outline) },
                )
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    themeRow(Modifier.weight(1f))
                    accentRow(Modifier.weight(1f))
                }
            } else {
                themeRow(Modifier.fillMaxWidth())
                accentRow(Modifier.fillMaxWidth())
            }
        }
    }

    when (dialog) {
        AppearanceDialog.Theme -> AppearanceOptionsDialog(
            title = R.string.welcome_theme,
            options = ThemeMode.entries,
            selected = settings.themeMode,
            label = { it.labelRes },
            onDismiss = { dialog = null },
            onSelect = {
                dialog = null
                onTheme(it)
            },
        )
        AppearanceDialog.Accent -> AppearanceOptionsDialog(
            title = R.string.accent_color,
            options = Accent.entries.filter {
                when (it) {
                    Accent.DYNAMIC -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    Accent.TV -> includeTvAccent
                    else -> true
                }
            },
            selected = settings.accent,
            label = { it.labelRes },
            onDismiss = { dialog = null },
            onSelect = {
                dialog = null
                onAccent(it)
            },
            swatch = { accent -> appearanceColorScheme(settings.copy(accent = accent)).primary },
        )
        null -> Unit
    }
}

@Composable
private fun AppearancePreview(settings: AppSettings, palette: ColorScheme) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = MaterialTheme.shapes.medium, color = palette.surfaceContainerHighest) {
                BrandMark(
                    modifier = Modifier.padding(8.dp),
                    size = 26.dp,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.preview), style = MaterialTheme.typography.titleMedium)
                Text(
                    "${stringResource(settings.themeMode.labelRes)} · ${stringResource(settings.accent.labelRes)}",
                    color = palette.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(20.dp).clip(MaterialTheme.shapes.small),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box(Modifier.weight(2f).height(20.dp).background(palette.primary))
            Box(Modifier.weight(1f).height(20.dp).background(palette.primaryContainer))
            Box(Modifier.weight(1f).height(20.dp).background(palette.secondaryContainer))
            Box(Modifier.weight(1f).height(20.dp).background(palette.surfaceContainerHighest))
        }
    }
}

@Composable
private fun PresetTile(
    preset: AppearancePreset,
    settings: AppSettings,
    onPreset: (ThemeMode, Accent) -> Unit,
    modifier: Modifier,
) {
    val palette = MaterialTheme.colorScheme
    val sample = appearanceColorScheme(settings.copy(themeMode = preset.mode, accent = preset.accent))
    val selected = preset.mode == settings.themeMode && preset.accent == settings.accent
    Surface(
        modifier = modifier.clip(MaterialTheme.shapes.medium).selectable(
            selected = selected,
            role = Role.RadioButton,
            onClick = { onPreset(preset.mode, preset.accent) },
        ),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) palette.secondaryContainer else palette.surfaceContainerLow,
        contentColor = if (selected) palette.onSecondaryContainer else palette.onSurface,
        border = BorderStroke(1.dp, if (selected) palette.primary else palette.outlineVariant),
    ) {
        Row(
            modifier = Modifier.heightIn(min = 52.dp).padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(24.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(sample.surfaceContainerHigh)
                    .border(1.dp, palette.outlineVariant, MaterialTheme.shapes.extraSmall),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(sample.primary))
            }
            Text(stringResource(preset.title), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            if (selected) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun AppearanceSelector(
    @StringRes title: Int,
    @StringRes selection: Int,
    onClick: () -> Unit,
    modifier: Modifier,
    leading: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        ListItem(
            headlineContent = { Text(stringResource(title)) },
            supportingContent = { Text(stringResource(selection)) },
            leadingContent = leading,
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

@Composable
private fun <T> AppearanceOptionsDialog(
    @StringRes title: Int,
    options: List<T>,
    selected: T,
    label: (T) -> Int,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
    swatch: @Composable (T) -> Color? = { null },
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp)
                    .verticalScroll(rememberScrollState()).selectableGroup(),
            ) {
                options.forEach { option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                            .selectable(option == selected, role = Role.RadioButton, onClick = { onSelect(option) })
                            .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(stringResource(label(option)), modifier = Modifier.weight(1f))
                        swatch(option)?.let { AccentSwatch(it, MaterialTheme.colorScheme.outline) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

@Composable
private fun AccentSwatch(color: Color, outline: Color) {
    Box(Modifier.size(22.dp).background(color, CircleShape).border(1.dp, outline, CircleShape))
}
