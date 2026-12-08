package com.tvtools.app.ui.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.data.AppSettings
import com.tvtools.app.ui.common.BrandMark
import com.tvtools.app.ui.common.rememberHaptics
import com.tvtools.app.ui.theme.AppearancePicker

@Composable
fun WelcomeScreen(onContinue: () -> Unit) {
    val repo = AppServices.settings
    val settings by repo.state.collectAsState()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val defaults = remember { AppSettings() }
    val haptics = rememberHaptics()

    Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().fillMaxHeight()) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                WelcomeHero()
                AppearancePicker(
                    settings = settings,
                    onTheme = { haptics(); repo.setThemeMode(it) },
                    onAccent = { haptics(); repo.setAccent(it) },
                    onPreset = { mode, accent -> haptics(); repo.setAppearance(mode, accent) },
                    includeTvAccent = false,
                )
                if (settings.themeMode != defaults.themeMode || settings.accent != defaults.accent) {
                    TextButton(onClick = {
                        haptics()
                        repo.setAppearance(defaults.themeMode, defaults.accent)
                    }) {
                        Text(stringResource(R.string.welcome_reset_appearance))
                    }
                }
                ReducedMotionRow(settings.reducedMotion) { enabled ->
                    haptics()
                    repo.setReducedMotion(enabled)
                }
            }
            Surface(shadowElevation = 2.dp, color = colors.surfaceContainerLow) {
                Button(
                    onClick = { haptics(); onContinue() },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                        .heightIn(min = 52.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.welcome_set_up_tv), Modifier.weight(1f, fill = false))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeHero() {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Box(
            Modifier.fillMaxWidth().background(
                Brush.linearGradient(listOf(colors.primaryContainer, colors.secondaryContainer)),
            ),
        ) {
            Canvas(Modifier.matchParentSize()) {
                val center = Offset(size.width, 0f)
                val radius = size.minDimension * 0.55f
                repeat(3) { index ->
                    drawCircle(
                        color = colors.primary.copy(alpha = 0.15f),
                        radius = radius + (index * 18).dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
            Column(
                Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Neutral tile: the artwork carries its own colour, so a tinted
                // primary surface would swallow it in light and dark themes alike.
                Surface(shape = MaterialTheme.shapes.large, color = colors.surface) {
                    BrandMark(
                        modifier = Modifier.padding(10.dp),
                        size = 38.dp,
                    )
                }
                Text(
                    stringResource(R.string.welcome_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(stringResource(R.string.welcome_description), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.home_welcome_steps),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onPrimaryContainer.copy(alpha = 0.8f),
                )
            }
        }
    }
}

@Composable
private fun ReducedMotionRow(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    val shape = MaterialTheme.shapes.large
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            modifier = Modifier.fillMaxWidth().clip(shape)
                .toggleable(enabled, role = Role.Switch, onValueChange = onToggle)
                .heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.reduced_motion), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.no_press_scaling_or_springy_movement),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(checked = enabled, onCheckedChange = null)
        }
    }
}
