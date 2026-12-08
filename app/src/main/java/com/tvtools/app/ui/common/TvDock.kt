package com.tvtools.app.ui.common

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tvtools.app.R
import kotlin.math.atan2
import kotlin.math.sqrt

/** The Remote's round button, centred on the dock's top edge so half of it rises above. */
private val DockButtonSize = 60.dp
private val DockRise = DockButtonSize / 2

/** Gap between the button and the notch's wall. */
private val DockNotchGap = 6.dp

/** Radius of the rounded corners where the notch meets the dock's top edge. */
private val DockNotchFillet = 6.dp

/** Widest the sliding selection pill may grow; narrower slots clamp it further. */
private val DockPillMaxWidth = 64.dp
private val DockPillInset = 8.dp

/** Breathing room above and below the icon inside the selection pill. */
private val DockPillVerticalPad = 4.dp

/** Gap between a slot's icon and its label, so the pill never touches the text. */
private val DockSlotGap = 4.dp

/**
 * A five-destination dock with a sliding Material You selection pill. The Remote is a real
 * middle slot whose icon is replaced by a 60 dp button rising out of a round notch cut into
 * the dock's top edge; the label under it is the same action. Order is Overview, Apps, Remote,
 * Files, Tweaks, and since Remote and Files are actions they never carry a selection pill.
 * In landscape the bar drops to icons only. Guests only see Apps and Remote.
 */
@Composable
internal fun TvDock(
    selectedTab: Int,
    guest: Boolean,
    remoteEnabled: Boolean,
    compact: Boolean = false,
    onSelect: (Int) -> Unit,
    onRemote: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenTweaks: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val barHeight = if (compact) 52.dp else 64.dp
    val iconSize = if (compact) 25.dp else 28.dp
    val remoteDescription = stringResource(R.string.remote_control)
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The selection pill hugs the icon only, like the reference, so it must sit on the
    // icon's row rather than centre on the whole slot (icon + label).
    val labelStyle = MaterialTheme.typography.labelSmall
    val labelLine = with(LocalDensity.current) {
        when {
            compact -> 0.dp
            labelStyle.lineHeight.isSp -> labelStyle.lineHeight.toDp()
            else -> labelStyle.fontSize.toDp() * 1.4f
        }
    }
    val slotGap = if (compact) 0.dp else DockSlotGap
    val iconCenterY = (barHeight - (iconSize + slotGap + labelLine)) / 2 + iconSize / 2
    val pillHeight = iconSize + DockPillVerticalPad * 2
    val pillTop = (iconCenterY - pillHeight / 2).coerceAtLeast(0.dp)

    Column(Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                // The button's notch is cut out of this surface, so the page behind the
                // dock shows through the gap around it.
                .background(colors.surfaceContainerHigh, NotchedDockShape),
        ) {

            // Slots are equal fractions of the bar, so the pill position is plain
            // arithmetic on maxWidth: no onGloballyPositioned pass, no first-frame hop.
            // Guests get 3 units (Apps, Remote, balance); otherwise 5.
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val unit = maxWidth / (if (guest) 3f else 5f)
                val pillWidthTarget = (unit - DockPillInset)
                    .coerceAtMost(DockPillMaxWidth)
                    .coerceAtLeast(DockPillInset)
                // Only Overview, Apps and Tweaks are destinations that can stay selected.
                val activeSlot = if (guest) {
                    null
                } else {
                    when (selectedTab) {
                        0 -> 0
                        1 -> 1
                        5 -> 4
                        else -> null
                    }
                }
                // Remember the last real slot so the pill slides out of the slot it was
                // in when the timer lands on an action (Files/Remote) that has no pill.
                var anchorSlot by remember { mutableIntStateOf(activeSlot ?: 1) }
                LaunchedEffect(activeSlot) {
                    if (activeSlot != null) anchorSlot = activeSlot
                }
                // Slot centres in units: Overview 0.5, Apps 1.5, Remote 2.5,
                // Files 3.5, Tweaks 4.5.
                val slotCenter = when (anchorSlot) {
                    0 -> 0.5f
                    1 -> 1.5f
                    4 -> 4.5f
                    else -> 2.5f
                }
                val pillX by animateDpAsState(
                    targetValue = unit * slotCenter - pillWidthTarget / 2f,
                    animationSpec = spring<Dp>(dampingRatio = 0.85f, stiffness = 450f),
                    label = "dockPillX",
                )
                val pillWidth by animateDpAsState(
                    targetValue = pillWidthTarget,
                    animationSpec = spring<Dp>(dampingRatio = 0.85f, stiffness = 450f),
                    label = "dockPillWidth",
                )
                val pillAlpha by animateFloatAsState(
                    targetValue = if (activeSlot != null) 1f else 0f,
                    animationSpec = tween(durationMillis = 140),
                    label = "dockPillAlpha",
                )

                // Drawn before the Row so the icons and labels always sit on top of it.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = pillX, y = pillTop)
                        .size(width = pillWidth, height = pillHeight)
                        .alpha(pillAlpha)
                        .background(colors.primary.copy(alpha = 0.14f), CircleShape),
                ) {}

                Row(Modifier.fillMaxSize()) {
                    // Overview is the device tools surface; guests never see it.
                    if (!guest) {
                        DockSlot(
                            selected = selectedTab == 0,
                            icon = Icons.Default.Dashboard,
                            label = stringResource(R.string.dock_overview),
                            compact = compact,
                            iconSize = iconSize,
                        ) { onSelect(0) }
                    }

                    DockSlot(
                        selected = selectedTab == 1,
                        icon = Icons.Default.Apps,
                        label = stringResource(R.string.apps),
                        compact = compact,
                        iconSize = iconSize,
                    ) { onSelect(1) }

                    // The middle slot carries the label only; the button itself sits above it.
                    DockSlot(
                        selected = false,
                        icon = null,
                        label = stringResource(R.string.remote),
                        compact = compact,
                        iconSize = iconSize,
                        enabled = remoteEnabled,
                    ) { onRemote() }

                    if (guest) {
                        // Balances the Apps slot so the Remote stays dead-centre.
                        Spacer(Modifier.weight(1f).fillMaxHeight())
                    } else {
                        DockSlot(
                            selected = false,
                            icon = Icons.Default.Folder,
                            label = stringResource(R.string.dock_files),
                            compact = compact,
                            iconSize = iconSize,
                        ) { onOpenFiles() }

                        DockSlot(
                            selected = selectedTab == 5,
                            icon = Icons.Default.Tune,
                            label = stringResource(R.string.dock_tweaks),
                            compact = compact,
                            iconSize = iconSize,
                        ) { onOpenTweaks() }
                    }
                }
            }

            // Half the button sits above the bar, in the notch, so its centre is the bar's edge.
            Surface(
                onClick = onRemote,
                enabled = remoteEnabled,
                shape = CircleShape,
                color = if (selectedTab == 4) colors.primary else colors.primaryContainer,
                contentColor = if (selectedTab == 4) colors.onPrimary else colors.onPrimaryContainer,
                // Flat like the reference: an elevation shadow fills the 6 dp notch gap
                // and reads as a heavy grey ring on a light theme.
                shadowElevation = 0.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = -DockRise)
                    .size(DockButtonSize),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    TellyRemoteIcon(
                        modifier = Modifier
                            .size(iconSize)
                            .semantics { contentDescription = remoteDescription },
                    )
                }
            }
        }

        // The gesture-bar strip is part of the same surface, but flat: the notch is only
        // in the bar's top edge, never in the system inset.
        if (navBarInset > 0.dp) {
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .height(navBarInset)
                    .background(colors.surfaceContainerHigh),
            )
        }
    }
}

/**
 * The dock's background with a round notch cut into the middle of its top edge for the
 * Remote's button: [DockNotchGap] wider than the button all round, and the corners where
 * the notch meets the edge rounded at [DockNotchFillet].
 */
private val NotchedDockShape = object : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val notch = with(density) { (DockRise + DockNotchGap).toPx() }
        val fillet = with(density) { DockNotchFillet.toPx() }
        val cx = size.width / 2f
        // Each fillet is a circle tangent to the top edge and to the notch circle.
        val dx = sqrt((notch + fillet) * (notch + fillet) - fillet * fillet)
        val meet = Math.toDegrees(atan2(fillet, dx).toDouble()).toFloat()
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(cx - dx, 0f)
            arcTo(Rect(Offset(cx - dx, fillet), fillet), -90f, 90f - meet, false)
            arcTo(Rect(Offset(cx, 0f), notch), 180f - meet, -(180f - 2 * meet), false)
            arcTo(Rect(Offset(cx + dx, fillet), fillet), -180f + meet, 90f - meet, false)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        return Outline.Generic(path)
    }
}

@Composable
private fun RowScope.DockSlot(
    selected: Boolean,
    icon: ImageVector?,
    label: String,
    compact: Boolean,
    iconSize: Dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    // Local copy so the semantics block below cannot shadow the parameter.
    val isSelected = selected
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            // No indication: the shared pill is the only selection feedback, and a
            // rectangular ripple under an animated capsule reads as a scrim.
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            // Merges icon + label into one target so TalkBack reads a single name.
            .semantics(mergeDescendants = true) {
                this.selected = isSelected
                // The Remote's slot has no icon of its own, so in landscape it would
                // otherwise have no accessible name.
                if (icon == null) contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    // Landscape hides the label, so the icon carries the name there.
                    contentDescription = if (compact) label else null,
                    modifier = Modifier.size(iconSize),
                    tint = when {
                        !enabled -> colors.onSurface.copy(alpha = 0.38f)
                        isSelected -> colors.primary
                        else -> colors.onSurfaceVariant
                    },
                )
            } else {
                // Keeps the label on the same baseline as the other four slots.
                Spacer(Modifier.size(iconSize))
            }
            if (!compact) {
                Spacer(Modifier.height(DockSlotGap))
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    color = when {
                        !enabled -> colors.onSurface.copy(alpha = 0.38f)
                        isSelected -> colors.primary
                        else -> colors.onSurfaceVariant
                    },
                )
            }
        }
    }
}
