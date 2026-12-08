package com.tvtools.app.ui.remote

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvtools.app.R
import com.tvtools.app.data.RemoteLayout
import com.tvtools.app.ui.common.rememberHaptics

@Composable
internal fun RemoteNavigationRow(layout: RemoteLayout, onSend: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val spacing = minOf(layout.navigationKeySpacing.dp, ((maxWidth - 144.dp) / 2).coerceAtLeast(0.dp))
        val showLabels = (maxWidth - spacing * 2).value / LocalDensity.current.fontScale >= 188f
        val keyModifier = Modifier.heightIn(min = layout.navigationKeyHeight.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
            NavigationKey(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), showLabels, keyModifier.weight(1f)) {
                onSend(KEY_BACK)
            }
            NavigationKey(Icons.Default.Home, stringResource(R.string.home), showLabels, keyModifier.weight(1f)) {
                onSend(KEY_HOME)
            }
            NavigationKey(Icons.Default.Menu, stringResource(R.string.menu), showLabels, keyModifier.weight(1f)) {
                onSend(KEY_MENU)
            }
        }
    }
}

@Composable
private fun NavigationKey(
    icon: ImageVector,
    label: String,
    showLabel: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val feedback = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val colors = MaterialTheme.colorScheme
    FilledTonalButton(
        onClick = { feedback(); onClick() },
        modifier = modifier.semantics { if (!showLabel) contentDescription = label },
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 5.dp),
        interactionSource = interaction,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (pressed) lerp(colors.secondaryContainer, colors.onSecondaryContainer, 0.18f)
            else colors.secondaryContainer,
        ),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            if (showLabel) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
