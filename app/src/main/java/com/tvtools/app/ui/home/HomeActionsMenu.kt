package com.tvtools.app.ui.home

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.tvtools.app.R
import com.tvtools.app.ui.theme.LocalReducedMotion

internal data class HomeMenuAction(
    @StringRes val label: Int,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

internal data class HomeMenuGroup(
    @StringRes val title: Int,
    val actions: List<HomeMenuAction>,
)

@Composable
internal fun HomeActionsMenu(groups: List<HomeMenuGroup>, onPress: () -> Unit) {
    val visible = remember { MutableTransitionState(false) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val reducedMotion = LocalReducedMotion.current
    val direction = LocalLayoutDirection.current
    val configuration = LocalConfiguration.current
    val position = with(LocalDensity.current) {
        val margin = 8.dp.roundToPx()
        remember(margin) { HomeMenuPosition(margin) }
    }
    val expanded = visible.targetState
    val description = stringResource(if (expanded) R.string.home_menu_expanded else R.string.home_menu_collapsed)

    LaunchedEffect(visible.isIdle, expanded, pendingAction) {
        if (visible.isIdle && !expanded) {
            val action = pendingAction
            pendingAction = null
            action?.invoke()
        }
    }

    FilledTonalButton(
        onClick = {
            onPress()
            visible.targetState = !expanded
        },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics { stateDescription = description },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(stringResource(R.string.more))
        Spacer(Modifier.width(8.dp))
        if (reducedMotion) {
            HomeMenuIcon(expanded)
        } else {
            Crossfade(expanded, animationSpec = tween(140), label = "Home menu icon") {
                HomeMenuIcon(it)
            }
        }
    }

    if (visible.currentState || expanded || !visible.isIdle) {
        Popup(
            popupPositionProvider = position,
            onDismissRequest = { visible.targetState = false },
            properties = PopupProperties(focusable = true),
        ) {
            val pivot = TransformOrigin(if (direction == LayoutDirection.Ltr) 1f else 0f, 1f)
            AnimatedVisibility(
                visibleState = visible,
                enter = if (reducedMotion) EnterTransition.None else {
                    fadeIn(tween(160)) + scaleIn(tween(180), initialScale = .94f, transformOrigin = pivot)
                },
                exit = if (reducedMotion) ExitTransition.None else {
                    fadeOut(tween(115)) + scaleOut(tween(115), targetScale = .96f, transformOrigin = pivot)
                },
            ) {
                Surface(
                    modifier = Modifier
                        .widthIn(max = (configuration.screenWidthDp - 24).coerceAtLeast(1).dp)
                        .width(312.dp)
                        .heightIn(max = (configuration.screenHeightDp * .68f).dp),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 8.dp,
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                        groups.forEachIndexed { index, group ->
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                            Text(
                                text = stringResource(group.title),
                                modifier = Modifier
                                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 3.dp)
                                    .semantics { heading() },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            group.actions.forEach { action ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(action.label)) },
                                    leadingIcon = { Icon(action.icon, contentDescription = null) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    onClick = {
                                        if (visible.targetState) {
                                            onPress()
                                            pendingAction = action.onClick
                                            visible.targetState = false
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeMenuIcon(expanded: Boolean) {
    Icon(
        imageVector = if (expanded) Icons.Default.Close else Icons.Default.MoreHoriz,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
    )
}

private class HomeMenuPosition(private val margin: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val preferredX = if (layoutDirection == LayoutDirection.Ltr) {
            anchorBounds.right - popupContentSize.width
        } else anchorBounds.left
        val maxX = (windowSize.width - margin - popupContentSize.width).coerceAtLeast(margin)
        val above = anchorBounds.top - margin - popupContentSize.height
        val below = anchorBounds.bottom + margin
        val maxY = (windowSize.height - margin - popupContentSize.height).coerceAtLeast(margin)
        val preferredY = when {
            above >= margin -> above
            below <= maxY -> below
            else -> maxY
        }
        return IntOffset(preferredX.coerceIn(margin, maxX), preferredY)
    }
}
