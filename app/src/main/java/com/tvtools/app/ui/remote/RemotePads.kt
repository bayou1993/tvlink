package com.tvtools.app.ui.remote

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Indication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.ui.common.rememberHaptics
import com.tvtools.app.ui.theme.LocalExpressiveShapes
import com.tvtools.app.ui.theme.LocalReducedMotion
import com.tvtools.app.util.Wol
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------------- Pads and remote keys ----------------
// ---------------- D-Pad ----------------

@Composable
internal fun DPadPad(
    onSend: (Int) -> Unit,
    size: Dp = 260.dp,
    expressive: Boolean = true,
    style: PadStyle = PadStyle.SOLID,
) {
    // Always a true circle: a scalloped dial looks uneven next to the square key grid.
    val dialShape: Shape = CircleShape
    val keySize = (size.value * 0.235f).roundToInt().coerceAtLeast(48)
    val okSize = (size.value * 0.335f).roundToInt().coerceAtLeast(62)
    val iconSize = (size.value * 0.13f).dp
    val edge = (size.value * 0.025f).dp

    val dialColor = when (style) {
        PadStyle.GLASS -> Color.White.copy(alpha = 0.10f)
        PadStyle.NEON -> Color(0xFF150826)
        PadStyle.SOLID -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    }
    val border = when (style) {
        PadStyle.GLASS -> BorderStroke(1.dp, Color.White.copy(alpha = 0.45f))
        PadStyle.NEON -> BorderStroke(1.5.dp, Color(0xFF7AF8FF).copy(alpha = 0.8f))
        PadStyle.SOLID -> null
    }
    val keyColor = when (style) {
        PadStyle.GLASS -> Color.White.copy(alpha = 0.16f)
        PadStyle.NEON -> Color(0xFF2A1240)
        PadStyle.SOLID -> MaterialTheme.colorScheme.surface
    }
    val keyTint = when (style) {
        PadStyle.NEON -> Color(0xFF7AF8FF)
        else -> MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        if (style == PadStyle.NEON) NeonGlow(size)
        if (style == PadStyle.GLASS) {
            Box(
                Modifier
                    .size(size * 1.06f)
                    .background(
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                        ),
                        CircleShape,
                    )
            )
        }
        Surface(
            shape = dialShape,
            color = dialColor,
            border = border,
            modifier = Modifier.size(size),
        ) {}

        HoldKeyButton(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = edge),
            onClick = { onSend(KEY_DPAD_UP) },
            repeatable = true,
            container = keyColor,
            tint = keyTint,
            size = keySize,
        ) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.up), Modifier.size(iconSize)) }

        HoldKeyButton(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = edge),
            onClick = { onSend(KEY_DPAD_DOWN) },
            repeatable = true,
            container = keyColor,
            tint = keyTint,
            size = keySize,
        ) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.down), Modifier.size(iconSize)) }

        HoldKeyButton(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = edge),
            onClick = { onSend(KEY_DPAD_LEFT) },
            repeatable = true,
            container = keyColor,
            tint = keyTint,
            size = keySize,
        ) { Icon(Icons.Default.KeyboardArrowLeft, stringResource(R.string.left), Modifier.size(iconSize)) }

        HoldKeyButton(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = edge),
            onClick = { onSend(KEY_DPAD_RIGHT) },
            repeatable = true,
            container = keyColor,
            tint = keyTint,
            size = keySize,
        ) { Icon(Icons.Default.KeyboardArrowRight, stringResource(R.string.right), Modifier.size(iconSize)) }

        HoldKeyButton(
            modifier = Modifier.align(Alignment.Center),
            onClick = { onSend(KEY_DPAD_CENTER) },
            container = if (style == PadStyle.NEON) Color(0xFF55E7FF) else MaterialTheme.colorScheme.primary,
            tint = if (style == PadStyle.NEON) Color(0xFF06121A) else MaterialTheme.colorScheme.onPrimary,
            size = okSize,
        ) { Text("OK", fontWeight = FontWeight.Bold, fontSize = (okSize * 0.2f).sp) }
    }
}

// ---------------- Touchpad ----------------

@Composable
internal fun TouchPad(onSend: (Int) -> Unit, size: Dp = 260.dp) {
    val accessibilityLabel = stringResource(R.string.touchpad_accessibility)
    val haptics = rememberHaptics()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(size)
            .background(
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                RoundedCornerShape(28.dp),
            )
            .semantics {
                contentDescription = accessibilityLabel
                role = Role.Button
                onClick {
                    onSend(KEY_DPAD_CENTER)
                    true
                }
            }
            .pointerInput(Unit) {
                val swipeThreshold = 60.dp.toPx()
                val scrollThreshold = 30.dp.toPx()
                val pinchThreshold = 36.dp.toPx()
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    val startedAt = android.os.SystemClock.uptimeMillis()
                    var lastCentroid = first.position
                    var maxPointers = 1
                    var travel = 0f
                    var dragAcc = Offset.Zero
                    var scrollAcc = 0f
                    var pinchBase = 0f
                    var pinchAcc = 0f
                    var didNavigate = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            event.changes.forEach { it.consume() }
                            break
                        }
                        maxPointers = maxOf(maxPointers, pressed.size)
                        val centroid = pressed.fold(Offset.Zero) { acc, change -> acc + change.position } /
                            pressed.size.toFloat()
                        val delta = centroid - lastCentroid
                        lastCentroid = centroid
                        travel += delta.getDistance()

                        if (pressed.size == 1) {
                            pinchBase = 0f
                            pinchAcc = 0f
                            dragAcc += delta
                            if (abs(dragAcc.x) > swipeThreshold || abs(dragAcc.y) > swipeThreshold) {
                                val key = if (abs(dragAcc.x) > abs(dragAcc.y)) {
                                    if (dragAcc.x > 0) KEY_DPAD_RIGHT else KEY_DPAD_LEFT
                                } else {
                                    if (dragAcc.y > 0) KEY_DPAD_DOWN else KEY_DPAD_UP
                                }
                                onSend(key)
                                haptics()
                                dragAcc = Offset.Zero
                                didNavigate = true
                            }
                        } else {
                            dragAcc = Offset.Zero
                            // Two fingers: vertical scroll
                            if (abs(delta.y) > 1.5f) {
                                scrollAcc += delta.y
                                if (abs(scrollAcc) > scrollThreshold) {
                                    onSend(if (scrollAcc > 0) KEY_DPAD_DOWN else KEY_DPAD_UP)
                                    haptics()
                                    scrollAcc = 0f
                                    didNavigate = true
                                }
                            }
                            // Pinch: volume
                            if (pressed.size == 2) {
                                val span = (pressed[0].position - pressed[1].position).getDistance()
                                if (pinchBase == 0f) {
                                    pinchBase = span
                                } else {
                                    pinchAcc += span - pinchBase
                                    pinchBase = span
                                    if (abs(pinchAcc) > pinchThreshold) {
                                        onSend(if (pinchAcc > 0) KEY_VOL_UP else KEY_VOL_DOWN)
                                        haptics()
                                        pinchAcc = 0f
                                        didNavigate = true
                                    }
                                }
                            } else {
                                pinchBase = 0f
                                pinchAcc = 0f
                            }
                        }
                        event.changes.forEach { it.consume() }
                    }

                    val duration = android.os.SystemClock.uptimeMillis() - startedAt
                    if (!didNavigate && duration < 320 && travel < swipeThreshold / 2) {
                        haptics()
                        when (maxPointers) {
                            2 -> onSend(KEY_BACK)
                            3 -> onSend(KEY_HOME)
                            else -> onSend(KEY_DPAD_CENTER)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Default.TouchApp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(30.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.drag_to_navigate_tap_to_select),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.text_2_fingers_scroll_pinch_volume),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.text_2_finger_tap_back_3_finger_tap),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ---------------- Gesture pad ----------------

@Composable
internal fun GesturePad(onSend: (Int) -> Unit, size: Dp = 260.dp) {
    val accessibilityLabel = stringResource(R.string.gesture_pad_accessibility)
    val haptics = rememberHaptics()
    var dragTotal by remember { mutableStateOf(Offset.Zero) }
    var lastAction by remember { mutableIntStateOf(R.string.swipe_in_a_direction) }

    Box(
        modifier = Modifier
            .size(size)
            .background(
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                CircleShape,
            )
            .semantics {
                contentDescription = accessibilityLabel
                role = Role.Button
                onClick {
                    onSend(KEY_DPAD_CENTER)
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    haptics()
                    lastAction = R.string.ok
                    onSend(KEY_DPAD_CENTER)
                })
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragTotal = Offset.Zero },
                    onDrag = { change, drag ->
                        change.consume()
                        dragTotal += drag
                    },
                    onDragEnd = {
                        val threshold = 60.dp.toPx()
                        val dx = dragTotal.x
                        val dy = dragTotal.y
                        if (abs(dx) < threshold && abs(dy) < threshold) {
                            lastAction = R.string.swipe_further
                            return@detectDragGestures
                        }
                        haptics()
                        if (abs(dx) > abs(dy)) {
                            if (dx > 0) {
                                lastAction = R.string.menu
                                onSend(KEY_MENU)
                            } else {
                                lastAction = R.string.back
                                onSend(KEY_BACK)
                            }
                        } else {
                            if (dy < 0) {
                                lastAction = R.string.volume
                                onSend(KEY_VOL_UP)
                            } else {
                                lastAction = R.string.home
                                onSend(KEY_HOME)
                            }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(R.string.volume),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 22.dp),
        )
        Text(
            stringResource(R.string.home),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp),
        )
        Text(
            stringResource(R.string.back),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 22.dp),
        )
        Text(
            stringResource(R.string.menu),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 22.dp),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Default.TouchApp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.tap_ok),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(lastAction),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------- Air mouse (gesture mode) ----------------

@Composable
internal fun GestureMode(onSend: (Int) -> Unit, size: Dp = 260.dp) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val adb = AppServices.adb
    var airMouse by remember { mutableStateOf(false) }
    var sensorReady by remember { mutableStateOf(true) }
    val screen = remember { intArrayOf(1920, 1080) }
    val pointer = remember { intArrayOf(960, 540) }

    LaunchedEffect(Unit) {
        runCatching { adb.getScreenSize() }.onSuccess { (w, h) ->
            screen[0] = w
            screen[1] = h
            pointer[0] = w / 2
            pointer[1] = h / 2
        }
    }

    DisposableEffect(airMouse) {
        if (!airMouse) return@DisposableEffect onDispose {}
        val manager = context.getSystemService(android.content.Context.SENSOR_SERVICE)
            as? android.hardware.SensorManager
        val sensor = manager?.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE)
            ?: manager?.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)
        if (manager == null || sensor == null) {
            sensorReady = false
            airMouse = false
            return@DisposableEffect onDispose {}
        }
        val gyro = sensor.type == android.hardware.Sensor.TYPE_GYROSCOPE
        var accX = 0f
        var accY = 0f
        var lastSent = 0L
        val listener = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(event: android.hardware.SensorEvent) {
                // Gyro reports rad/s; accelerometer reports gravity on each axis.
                val rawX = if (gyro) -event.values[1] else event.values[0] / 9.81f
                val rawY = if (gyro) event.values[0] else event.values[1] / 9.81f
                accX += rawX
                accY += rawY
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastSent < 120L) return
                lastSent = now
                val gain = if (gyro) 260f else 26f
                val stepX = (accX * gain).coerceIn(-60f, 60f)
                val stepY = (accY * gain).coerceIn(-60f, 60f)
                accX = 0f
                accY = 0f
                pointer[0] = (pointer[0] + stepX.toInt()).coerceIn(0, screen[0])
                pointer[1] = (pointer[1] + stepY.toInt()).coerceIn(0, screen[1])
                val x = pointer[0]
                val y = pointer[1]
                scope.launch { runCatching { adb.mouseMove(x, y) } }
            }

            override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) {}
        }
        manager.registerListener(
            listener,
            sensor,
            android.hardware.SensorManager.SENSOR_DELAY_GAME,
        )
        // Show the cursor straight away.
        scope.launch { runCatching { adb.mouseMove(pointer[0], pointer[1]) } }
        onDispose {
            manager.unregisterListener(listener)
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        GesturePad(onSend = onSend, size = size)
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = airMouse,
                onClick = { airMouse = !airMouse },
                label = { Text(stringResource(R.string.air_mouse)) },
            )
            if (airMouse) {
                OutlinedButton(onClick = {
                    val x = pointer[0]
                    val y = pointer[1]
                    scope.launch {
                        runCatching {
                            adb.mouseDown(x, y)
                            delay(60)
                            adb.mouseUp(x, y)
                        }
                    }
                }) { Text(stringResource(R.string.click)) }
                Text(
                    stringResource(R.string.tilt_the_phone),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!sensorReady) {
            Text(
                stringResource(R.string.this_phone_has_no_motion_sensor_for),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

// ---------------- Classic (square) skin ----------------

@Composable
internal fun ClassicPad(onSend: (Int) -> Unit) {
    val square = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        HoldKeyButton(onClick = { onSend(KEY_DPAD_UP) }, repeatable = true, container = square) {
            Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.up), Modifier.size(30.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            HoldKeyButton(onClick = { onSend(KEY_DPAD_LEFT) }, repeatable = true, container = square) {
                Icon(Icons.Default.KeyboardArrowLeft, stringResource(R.string.left), Modifier.size(30.dp))
            }
            HoldKeyButton(
                onClick = { onSend(KEY_DPAD_CENTER) },
                container = MaterialTheme.colorScheme.primary,
                tint = MaterialTheme.colorScheme.onPrimary,
                size = 76,
            ) { Text("OK", fontWeight = FontWeight.Bold) }
            HoldKeyButton(onClick = { onSend(KEY_DPAD_RIGHT) }, repeatable = true, container = square) {
                Icon(Icons.Default.KeyboardArrowRight, stringResource(R.string.right), Modifier.size(30.dp))
            }
        }
        HoldKeyButton(onClick = { onSend(KEY_DPAD_DOWN) }, repeatable = true, container = square) {
            Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.down), Modifier.size(30.dp))
        }
    }
}

// ---------------- Minimal skin ----------------

@Composable
internal fun MinimalPad(onSend: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NavPill(Icons.Default.KeyboardArrowLeft, stringResource(R.string.left)) { onSend(KEY_DPAD_LEFT) }
            NavPill(Icons.Default.KeyboardArrowUp, stringResource(R.string.up)) { onSend(KEY_DPAD_UP) }
            NavPill(Icons.Default.KeyboardArrowDown, stringResource(R.string.down)) { onSend(KEY_DPAD_DOWN) }
            NavPill(Icons.Default.KeyboardArrowRight, stringResource(R.string.right)) { onSend(KEY_DPAD_RIGHT) }
        }
        Spacer(Modifier.height(10.dp))
        Button(onClick = { onSend(KEY_DPAD_CENTER) }, shape = CircleShape, modifier = Modifier.size(84.dp)) {
            Text("OK", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
    }
}

// ---------------- Gamepad ----------------

@Composable
internal fun GamepadPad(onSend: (Int) -> Unit, size: Dp = 260.dp) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(size),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.size(size),
            ) {}

            HoldKeyButton(
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
                onClick = { onSend(KEY_GAMEPAD_Y) },
                container = androidx.compose.ui.graphics.Color(0xFFB58B00),
            ) { Text("Y", fontWeight = FontWeight.Bold, fontSize = 18.sp) }

            HoldKeyButton(
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 10.dp),
                onClick = { onSend(KEY_GAMEPAD_X) },
                container = androidx.compose.ui.graphics.Color(0xFF1565C0),
            ) { Text("X", fontWeight = FontWeight.Bold, fontSize = 18.sp) }

            HoldKeyButton(
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp),
                onClick = { onSend(KEY_GAMEPAD_B) },
                container = androidx.compose.ui.graphics.Color(0xFFB3261E),
            ) { Text("B", fontWeight = FontWeight.Bold, fontSize = 18.sp) }

            HoldKeyButton(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                onClick = { onSend(KEY_GAMEPAD_A) },
                container = androidx.compose.ui.graphics.Color(0xFF2E7D32),
            ) { Text("A", fontWeight = FontWeight.Bold, fontSize = 18.sp) }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            NavPill(Icons.Default.KeyboardArrowLeft, stringResource(R.string.remote_select)) { onSend(KEY_GAMEPAD_SELECT) }
            NavPill(Icons.Default.KeyboardArrowRight, stringResource(R.string.start)) { onSend(KEY_GAMEPAD_START) }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.physical_controller_a_ok_b_back_x),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
// ---------------- building blocks ----------------

@Composable
internal fun HoldKeyButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    repeatable: Boolean = false,
    container: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surface,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    size: Int = 64,
    content: @Composable () -> Unit,
) {
    val haptics by rememberUpdatedState(rememberHaptics())
    val action by rememberUpdatedState(onClick)
    var held by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val clicked by interaction.collectIsPressedAsState()
    val pressed = held || clicked
    val reduced = LocalReducedMotion.current
    val expressive = LocalExpressiveShapes.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) 0.86f else 1f,
        animationSpec = when {
            reduced -> snap()
            expressive -> spring(dampingRatio = 0.55f, stiffness = 900f)
            else -> tween(90)
        },
        label = "remote-key-press",
    )
    // Subtle ripple, never a glow. Skipped entirely when motion is reduced.
    val rippleColor = tint.copy(alpha = 0.20f)
    val indication: Indication? = remember(rippleColor, reduced) {
        if (reduced) null else ripple(color = rippleColor)
    }

    val performClick = { haptics(); action() }
    LaunchedEffect(held) {
        if (!held) return@LaunchedEffect
        delay(240)
        while (held) {
            action()
            delay(150)
        }
    }
    val input = if (repeatable) {
        Modifier
            .then(if (indication == null) Modifier else Modifier.indication(interaction, indication))
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { performClick(); true }
            }
            .onKeyEvent { event ->
                if (event.key != Key.Enter && event.key != Key.Spacebar) false
                else {
                    if (event.type == KeyEventType.KeyUp) performClick()
                    true
                }
            }
            .focusable()
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    held = true
                    val press = PressInteraction.Press(it)
                    interaction.emit(press)
                    try {
                        performClick()
                        tryAwaitRelease()
                    } finally {
                        held = false
                        interaction.emit(PressInteraction.Release(press))
                    }
                })
            }
    } else {
        Modifier.clickable(
            interactionSource = interaction,
            indication = indication,
            role = Role.Button,
            onClick = performClick,
        )
    }
    val background = if (pressed) lerp(container, tint, 0.24f) else container
    Box(
        modifier = modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(background, CircleShape)
            .then(input),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides tint,
        ) {
            Box(Modifier.scale(scale), contentAlignment = Alignment.Center) { content() }
        }
    }
}

@Composable
internal fun NavPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    TextButton(onClick = { haptics(); onClick() }) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label)
    }
}

@Composable
internal fun MediaButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    IconButton(onClick = { haptics(); onClick() }) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(26.dp))
    }
}

@Composable
internal fun CircleKey(
    icon: ImageVector,
    label: String,
    repeatable: Boolean = false,
    container: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.secondaryContainer,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSecondaryContainer,
    onClick: () -> Unit,
) {
    HoldKeyButton(
        onClick = onClick,
        repeatable = repeatable,
        container = container,
        tint = tint,
        size = 52,
    ) {
        Icon(icon, contentDescription = label)
    }
}
