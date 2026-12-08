package com.tvtools.app.ui.remote

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.data.RemoteApp
import com.tvtools.app.data.RemoteLayout
import com.tvtools.app.data.parseUserAppListing
import com.tvtools.app.data.prettifyPackageLabel
import com.tvtools.app.ui.common.rememberHaptics
import com.tvtools.app.ui.theme.LocalReducedMotion
import com.tvtools.app.util.Wol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs


@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RemoteControlSheet(
    deviceName: String,
    onDismiss: () -> Unit,
    onOpenMirror: () -> Unit,
    inline: Boolean = false,
    modifier: Modifier = Modifier,
    onAttachToDiagnostics: ((RemoteLayout) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val adb = AppServices.adb
    val settings by AppServices.settings.state.collectAsState()
    val skin = settings.remoteSkin
    val compactRemote = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE

    // Open the shared input shell now, not on the first key press.
    LaunchedEffect(Unit) { runCatching { adb.warmUpInput() } }

    var mode by remember(skin) {
        mutableStateOf(if (skin == com.tvtools.app.data.RemoteSkin.GAMEPAD) RemoteMode.GAMEPAD else RemoteMode.DPAD)
    }
    var showTextDialog by remember { mutableStateOf(false) }
    var showPowerMenu by remember { mutableStateOf(false) }
    var showNumberPad by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var powerMessage by remember { mutableStateOf<String?>(null) }
    val sleepState by com.tvtools.app.data.SleepTimer.state.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    var ringing by remember { mutableStateOf(false) }

    // Macro recorder
    var macros by remember { mutableStateOf<List<com.tvtools.app.data.Macro>>(emptyList()) }
    var showMacros by remember { mutableStateOf(false) }
    var showSaveMacro by remember { mutableStateOf(false) }
    var macroRecording by remember { mutableStateOf(false) }
    var recordedSteps by remember { mutableStateOf<List<com.tvtools.app.data.MacroStep>>(emptyList()) }
    var lastStepAt by remember { mutableStateOf(0L) }
    var replaying by remember { mutableStateOf<String?>(null) }

    // Quick-key strip
    var showQuickKeyEditor by remember { mutableStateOf(false) }

    // Tips sheet and the live session state (drives the inline empty state).
    var showTips by remember { mutableStateOf(false) }
    val session by adb.connections.collectAsState()

    // Per-TV remote layout (columns, D-pad size, hidden sections, quick order)
    var layout by remember { mutableStateOf(com.tvtools.app.data.RemoteLayout()) }
    var layoutHost by remember { mutableStateOf<String?>(null) }
    val initialLayoutHost = remember { (adb.connectedDevice ?: adb.previousDevice)?.preferencesHost }
    var layoutBackup by remember { mutableStateOf(layout) }
    var showLayoutEditor by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val appHost = layoutHost ?: deviceName
    val reducedMotion = LocalReducedMotion.current

    // Multi-TV broadcast
    var savedDevices by remember { mutableStateOf<List<com.tvtools.app.data.TvDevice>>(emptyList()) }
    var deviceRooms by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var broadcastSelection by remember { mutableStateOf<String?>(null) }
    var showBroadcastDialog by remember { mutableStateOf(false) }
    var broadcastBusy by remember { mutableStateOf(false) }
    val broadcastQueue = remember { kotlinx.coroutines.channels.Channel<Int>(64) }

    // Recent presses (session only) for the history / undo dialog.
    var keyHistory by remember { mutableStateOf<List<KeyPress>>(emptyList()) }
    var showHistory by remember { mutableStateOf(false) }

    // Which app is on the TV right now (drives the contextual shortcut row).
    var foregroundApp by remember { mutableStateOf<String?>(null) }
    var nowPlaying by remember { mutableStateOf<com.tvtools.app.data.NowPlaying?>(null) }

    // Compact remote: the secondary sheet and the custom app shortcut strip.
    var showMore by remember { mutableStateOf(false) }
    val moreSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var remoteApps by remember { mutableStateOf<List<RemoteApp>>(emptyList()) }
    var showAppPicker by remember { mutableStateOf(false) }
    var appListing by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var appIcons by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var pickerLoading by remember { mutableStateOf(false) }
    var pickerError by remember { mutableStateOf<String?>(null) }
    var pendingRemoveApp by remember { mutableStateOf<RemoteApp?>(null) }

    LaunchedEffect(Unit) {
        // Give the sheet a moment before the first (fairly heavy) dumpsys runs.
        delay(1_500)
        var tick = 0
        while (true) {
            // Never let status polling compete with the user's key presses: on a
            // cheap TV `dumpsys media_session` can take seconds and delay input.
            if (broadcastSelection == null && !broadcastBusy && !adb.recentlyInteracted(3_000)) {
                // Foreground app changes rarely; media sessions can start/stop any time.
                if (tick % 4 == 0) {
                    val pkg = runCatching { adb.foregroundPackage() }.getOrNull()
                    if (pkg != null) foregroundApp = pkg
                }
                nowPlaying = runCatching { adb.nowPlaying() }.getOrNull()
            }
            tick++
            delay(12_000)
        }
    }

    LaunchedEffect(Unit) {
        macros = AppServices.prefs.loadMacros()
        savedDevices = AppServices.prefs.loadDevices()
        deviceRooms = AppServices.prefs.loadDeviceRooms()
    }

    LaunchedEffect(Unit) {
        val host = initialLayoutHost ?: adb.connections.filterNotNull().first().preferencesHost
        val storedQuick = AppServices.prefs.loadQuickKeys()
        val profile = AppServices.prefs.loadDeviceProfile(host)
        layout = profile?.layout ?: com.tvtools.app.data.RemoteLayout(
            quickOrder = storedQuick ?: com.tvtools.app.data.QuickKeys.defaultIds,
        )
        layoutHost = host
    }

    // Single worker so broadcast presses queue instead of fighting over the ADB socket.
    LaunchedEffect(Unit) {
        for (code in broadcastQueue) {
            val selection = broadcastSelection ?: continue
            val all = AppServices.prefs.loadDevices()
            val rooms = AppServices.prefs.loadDeviceRooms()
            savedDevices = all
            deviceRooms = rooms
            val targets = if (selection == ALL_BROADCAST) all
            else all.filter { rooms[it.host] == selection }
            if (targets.isEmpty()) continue

            broadcastBusy = true
            val origin = adb.connectedDevice
            if (origin != null) runCatching { adb.keyEvent(code) }
            for (device in targets) {
                if (origin != null && device.host == origin.host) continue
                if (adb.connect(device.host, device.port) == AdbClient.ConnectResult.Success) {
                    runCatching { adb.keyEvent(code) }
                }
            }
            if (origin != null) runCatching { adb.connect(origin.host, origin.port) }
            broadcastBusy = false
        }
    }

    fun send(code: Int) {
        if (macroRecording) {
            val now = System.currentTimeMillis()
            val gap = if (recordedSteps.isEmpty()) 0L else (now - lastStepAt).coerceIn(0, 10_000)
            recordedSteps = recordedSteps + com.tvtools.app.data.MacroStep(code, gap)
            lastStepAt = now
        }
        keyHistory = (keyHistory + KeyPress(code, keyLabel(context, code), System.currentTimeMillis()))
            .takeLast(30)
        if (broadcastSelection != null) {
            broadcastQueue.trySend(code)
            return
        }
        scope.launch { adb.keyEvent(code) }
    }

    fun undoLast() {
        val last = keyHistory.lastOrNull() ?: return
        val inverse = when (last.code) {
            KEY_VOL_UP -> KEY_VOL_DOWN
            KEY_VOL_DOWN -> KEY_VOL_UP
            KEY_CH_UP -> KEY_CH_DOWN
            KEY_CH_DOWN -> KEY_CH_UP
            KEY_MUTE -> KEY_MUTE
            KEY_MEDIA_PLAY_PAUSE -> KEY_MEDIA_PLAY_PAUSE
            else -> KEY_BACK
        }
        send(inverse)
    }

    /** Apply a layout immediately and persist it on this TV's profile. */
    fun applyLayout(next: com.tvtools.app.data.RemoteLayout) {
        layout = next
        val host = layoutHost
        scope.launch {
            AppServices.prefs.saveQuickKeys(next.quickOrder)
            if (host == null) return@launch
            val profile = AppServices.prefs.loadDeviceProfile(host)
                ?: AppServices.settings.currentProfile()
            AppServices.prefs.saveDeviceProfile(host, profile.copy(layout = next))
        }
    }

    // Custom app shortcuts are per-TV, like the look and layout profile.
    LaunchedEffect(layoutHost) {
        val host = layoutHost ?: return@LaunchedEffect
        remoteApps = AppServices.prefs.loadRemoteApps(host)
    }

    LaunchedEffect(Unit) {
        val dir = java.io.File(context.cacheDir, "app_icons")
        appIcons = dir.listFiles { file -> file.name.endsWith(".png") }
            ?.associate { it.name.removeSuffix(".png") to it.absolutePath }
            ?: emptyMap()
    }

    /** Maps a physical controller to TV key codes. Returns true when handled. */
    fun gamepadToTv(event: android.view.KeyEvent): Boolean {
        val mapped = when (event.keyCode) {
            android.view.KeyEvent.KEYCODE_BUTTON_A -> KEY_DPAD_CENTER
            android.view.KeyEvent.KEYCODE_BUTTON_B -> KEY_BACK
            android.view.KeyEvent.KEYCODE_BUTTON_X -> KEY_MENU
            android.view.KeyEvent.KEYCODE_BUTTON_Y -> KEY_HOME
            android.view.KeyEvent.KEYCODE_BUTTON_L1 -> KEY_MEDIA_REWIND
            android.view.KeyEvent.KEYCODE_BUTTON_R1 -> KEY_MEDIA_FF
            android.view.KeyEvent.KEYCODE_BUTTON_L2 -> KEY_VOL_DOWN
            android.view.KeyEvent.KEYCODE_BUTTON_R2 -> KEY_VOL_UP
            android.view.KeyEvent.KEYCODE_BUTTON_START -> KEY_MEDIA_PLAY_PAUSE
            android.view.KeyEvent.KEYCODE_BUTTON_THUMBL -> KEY_MUTE
            android.view.KeyEvent.KEYCODE_DPAD_UP -> KEY_DPAD_UP
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> KEY_DPAD_DOWN
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> KEY_DPAD_LEFT
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> KEY_DPAD_RIGHT
            android.view.KeyEvent.KEYCODE_DPAD_CENTER -> KEY_DPAD_CENTER
            else -> return false
        }
        if (event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            send(mapped)
        }
        return true
    }

    fun replayMacro(macro: com.tvtools.app.data.Macro) {
        if (replaying != null) return
        replaying = macro.name
        scope.launch {
            for (step in macro.steps) {
                if (step.delayMs > 0) delay(step.delayMs)
                adb.keyEventExact(step.keyCode)
            }
            replaying = null
        }
    }

    /** Push a generated beep to the TV and let its default player ring for 12 s. */
    fun ringTv() {
        if (ringing) return
        ringing = true
        scope.launch {
            val result = runCatching {
                val file = java.io.File(context.cacheDir, "tvtools_ring.wav")
                com.tvtools.app.util.BeepWav.write(file, 12)
                adb.pushFile(file, "/sdcard/Download/tvtools_ring.wav")
                adb.openFileOnTv("/sdcard/Download/tvtools_ring.wav", "audio/x-wav")
            }
            ringing = false
            powerMessage = result.fold(
                onSuccess = {
                    context.getString(R.string.ringing_the_tv_for_12_seconds_turn)
                },
                onFailure = {
                    context.getString(R.string.ring_tv_failed, it.message.orEmpty())
                },
            )
        }
    }

    // App shortcuts: listing, persistence, best-effort icon enrichment and launch.
    fun saveApps(apps: List<RemoteApp>) {
        scope.launch(Dispatchers.IO) { AppServices.prefs.saveRemoteApps(appHost, apps) }
    }

    fun openAppPicker() {
        showAppPicker = true
        pickerLoading = true
        pickerError = null
        scope.launch(Dispatchers.IO) {
            val result = runCatching { adb.exec("pm list packages -f -3", timeoutMs = 30_000) }
            withContext(Dispatchers.Main) {
                pickerLoading = false
                result.fold(
                    onSuccess = { appListing = parseUserAppListing(it) },
                    onFailure = {
                        appListing = emptyList()
                        pickerError = context.getString(R.string.rc_apps_error)
                    },
                )
            }
        }
    }

    fun enrichAppIcon(app: RemoteApp, apkPath: String) {
        if (apkPath.isBlank()) return
        scope.launch(Dispatchers.IO) {
            val tmp = java.io.File(context.cacheDir, "remote_${app.packageName}.apk")
            try {
                val size = runCatching { adb.statFile(apkPath).size }.getOrDefault(0L)
                if (size !in 1..60L * 1024 * 1024) return@launch
                adb.pullFile(apkPath, tmp)
                val pm = context.packageManager
                @Suppress("DEPRECATION")
                val info = pm.getPackageArchiveInfo(tmp.absolutePath, 0) ?: return@launch
                val ai = info.applicationInfo ?: return@launch
                ai.sourceDir = tmp.absolutePath
                ai.publicSourceDir = tmp.absolutePath
                val label = runCatching { ai.loadLabel(pm)?.toString() }.getOrNull()
                val iconFile = java.io.File(context.cacheDir, "app_icons/${app.packageName}.png")
                iconFile.parentFile?.mkdirs()
                val bitmap = ai.loadIcon(pm).toBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
                iconFile.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                val updated = remoteApps.map { item ->
                    if (item.packageName == app.packageName && !label.isNullOrBlank()) {
                        item.copy(label = label)
                    } else item
                }
                withContext(Dispatchers.Main) {
                    remoteApps = updated
                    appIcons = appIcons + (app.packageName to iconFile.absolutePath)
                }
                AppServices.prefs.saveRemoteApps(appHost, updated)
            } catch (_: Exception) {
                // Icons and labels are a nice-to-have: the shortcut itself already works.
            } finally {
                tmp.delete()
            }
        }
    }

    fun addRemoteApp(pkg: String, label: String, apkPath: String) {
        showAppPicker = false
        if (remoteApps.any { it.packageName == pkg }) return
        val app = RemoteApp(pkg, label)
        val next = (remoteApps + app).takeLast(8)
        remoteApps = next
        saveApps(next)
        enrichAppIcon(app, apkPath)
    }

    fun removeRemoteApp(app: RemoteApp) {
        pendingRemoveApp = null
        val next = remoteApps.filterNot { it.packageName == app.packageName }
        remoteApps = next
        saveApps(next)
    }

    fun launchRemoteApp(pkg: String) {
        scope.launch {
            if (runCatching { adb.launchApp(pkg) }.isFailure) {
                powerMessage = context.getString(R.string.rc_app_launch_failed, prettifyPackageLabel(pkg))
            }
        }
    }

    val renderPad: @Composable (RemoteMode) -> Unit = { current ->
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            val padSize = minOf(layout.dpadSize.dp, maxWidth, maxHeight).coerceAtLeast(180.dp)
            when (current) {
                RemoteMode.DPAD -> when (skin) {
                    com.tvtools.app.data.RemoteSkin.CLASSIC -> PhysicalRemotePad(onSend = ::send)
                    com.tvtools.app.data.RemoteSkin.MINIMAL -> MinimalPad(onSend = ::send)
                    com.tvtools.app.data.RemoteSkin.GLASS -> DPadPad(
                        onSend = ::send,
                        size = padSize,
                        expressive = layout.expressive,
                        style = PadStyle.GLASS,
                    )
                    com.tvtools.app.data.RemoteSkin.NEON -> DPadPad(
                        onSend = ::send,
                        size = padSize,
                        expressive = layout.expressive,
                        style = PadStyle.NEON,
                    )
                    com.tvtools.app.data.RemoteSkin.MEDIA -> MediaFirstPad(
                        onSend = ::send,
                        track = nowPlaying,
                    )
                    else -> DPadPad(
                        onSend = ::send,
                        size = padSize,
                        expressive = layout.expressive,
                    )
                }
                RemoteMode.TOUCHPAD -> TouchPad(onSend = ::send, size = padSize)
                RemoteMode.GAMEPAD -> GamepadPad(onSend = ::send, size = padSize)
                RemoteMode.GESTURE -> GestureMode(onSend = ::send, size = padSize)
            }
        }
    }
    val padContent: @Composable () -> Unit = {
        if (reducedMotion) renderPad(mode)
        else AnimatedContent(
            targetState = mode,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "remote-mode",
            content = { renderPad(it) },
        )
    }

    // One source of truth for the six secondary actions: the portrait tool row and
    // the landscape More sheet must do exactly the same thing.
    val toolActions = listOf(
        RemoteToolAction(Icons.Default.Bolt, R.string.macros, { showMacros = true }),
        RemoteToolAction(Icons.Default.Keyboard, R.string.send_text, { showTextDialog = true }),
        RemoteToolAction(
            Icons.Default.Mic,
            R.string.google_assistant_on_the_tv,
            { scope.launch { adb.assistant() } },
        ),
        RemoteToolAction(Icons.Default.Cast, R.string.screen_mirroring, onOpenMirror),
        RemoteToolAction(
            Icons.Default.Tune,
            R.string.layout,
            { layoutBackup = layout; showLayoutEditor = true },
            enabled = layoutHost != null,
        ),
        RemoteToolAction(
            Icons.Outlined.Info,
            R.string.remote_tips_button,
            {
                showTips = true
                if (!settings.remoteTipsSeen) AppServices.settings.setRemoteTipsSeen()
            },
            badgeWhenUnseen = true,
        ),
    )

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    val body: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event -> gamepadToTv(event.nativeKeyEvent) }
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Compact header.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.remote),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        deviceName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = { showMore = true },
                    modifier = Modifier.size(48.dp),
                ) {
                    if (compactRemote && !settings.remoteTipsSeen) {
                        BadgedBox(badge = { Badge() }) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.rc_more),
                            )
                        }
                    } else {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.rc_more),
                        )
                    }
                }
            }

            // Portrait keeps the tool row; landscape moves these into the More sheet
            // so the pad and keys get the whole short window.
            if (!compactRemote) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    toolActions.forEach { action ->
                        IconButton(
                            onClick = action.onClick,
                            enabled = action.enabled,
                            modifier = Modifier.size(48.dp),
                        ) {
                            if (action.badgeWhenUnseen && !settings.remoteTipsSeen) {
                                BadgedBox(badge = { Badge() }) {
                                    Icon(action.icon, contentDescription = stringResource(action.label))
                                }
                            } else {
                                Icon(action.icon, contentDescription = stringResource(action.label))
                            }
                        }
                    }
                }
            }

            if (session == null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.remote_no_session_title),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
            }

            // Macro recorder replaces the mode selector while recording, as before.
            if (macroRecording) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(MaterialTheme.colorScheme.error, CircleShape)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.recording_macro),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                pluralStringResource(R.plurals.macro_recording_count, recordedSteps.size, recordedSteps.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { showSaveMacro = true }, enabled = recordedSteps.isNotEmpty()) {
                            Text(stringResource(R.string.save))
                        }
                        IconButton(onClick = {
                            macroRecording = false
                            recordedSteps = emptyList()
                        }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.discard_recording))
                        }
                    }
                }
            } else {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = mode == RemoteMode.DPAD,
                        onClick = { mode = RemoteMode.DPAD },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 4),
                    ) { Text(stringResource(R.string.d_pad)) }
                    SegmentedButton(
                        selected = mode == RemoteMode.TOUCHPAD,
                        onClick = { mode = RemoteMode.TOUCHPAD },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 4),
                    ) { Text(stringResource(R.string.touch)) }
                    SegmentedButton(
                        selected = mode == RemoteMode.GAMEPAD,
                        onClick = { mode = RemoteMode.GAMEPAD },
                        shape = SegmentedButtonDefaults.itemShape(index = 2, count = 4),
                    ) { Text(stringResource(R.string.game)) }
                    SegmentedButton(
                        selected = mode == RemoteMode.GESTURE,
                        onClick = { mode = RemoteMode.GESTURE },
                        shape = SegmentedButtonDefaults.itemShape(index = 3, count = 4),
                    ) { Text(stringResource(R.string.gest)) }
                }
            }
            Spacer(Modifier.height(6.dp))

            val volumeKeys: @Composable () -> Unit = {
                if ("volume" !in layout.hidden) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        CircleKey(Icons.AutoMirrored.Filled.VolumeDown, stringResource(R.string.volume_down), repeatable = true) {
                            send(KEY_VOL_DOWN)
                        }
                        CircleKey(Icons.Default.VolumeOff, stringResource(R.string.mute)) { send(KEY_MUTE) }
                        CircleKey(Icons.AutoMirrored.Filled.VolumeUp, stringResource(R.string.volume_up), repeatable = true) {
                            send(KEY_VOL_UP)
                        }
                        TextButton(
                            onClick = { showNumberPad = true },
                            modifier = Modifier.height(48.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        ) { Text(stringResource(R.string.rc_num_0_9), fontSize = 13.sp) }
                        CircleKey(
                            Icons.Default.PowerSettingsNew,
                            stringResource(R.string.power_menu),
                            container = MaterialTheme.colorScheme.errorContainer,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        ) { showPowerMenu = true }
                    }
                }
            }

            if (compactRemote) {
                // Landscape: pad on the left, keys on the right, so neither is squeezed.
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .weight(1.15f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) { padContent() }
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if ("nav" !in layout.hidden) {
                            RemoteNavigationRow(layout, onSend = ::send)
                        }
                        volumeKeys()
                    }
                }
            } else if (layout.oneHanded) {
                if ("nav" !in layout.hidden) {
                    RemoteNavigationRow(layout, onSend = ::send)
                    Spacer(Modifier.height(6.dp))
                }
                volumeKeys()
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) { padContent() }
            } else {
                // Fixed pad height keeps the keys directly under the pad instead of
                // letting a weight(1f) box spread one large gap across the sheet.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(layout.dpadSize.dp),
                    contentAlignment = Alignment.Center,
                ) { padContent() }
                Spacer(Modifier.height(6.dp))
                if ("nav" !in layout.hidden) {
                    RemoteNavigationRow(layout, onSend = ::send)
                    Spacer(Modifier.height(6.dp))
                }
                volumeKeys()
                Spacer(Modifier.height(6.dp))
            }

            // App shortcuts hide first on very short windows and always in landscape;
            // nav and volume never clip.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val shortWindow = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp < 560.dp
                if (maxHeight >= 48.dp && !shortWindow && !compactRemote) {
                    RemoteAppsStrip(
                        apps = remoteApps,
                        iconPath = { pkg -> appIcons[pkg] },
                        onLaunch = ::launchRemoteApp,
                        onRemove = { pendingRemoveApp = it },
                        onAdd = ::openAppPicker,
                    )
                    Spacer(Modifier.height(4.dp))
                }
            }
            // The portrait stack is content-sized now; keep the spare room at the
            // bottom so the keys never float apart.
            if (!compactRemote && !layout.oneHanded) {
                Spacer(Modifier.weight(1f))
            }
        }
    }

    // Secondary blocks live in their own sheet so the remote itself never scrolls.
    val moreBody: @Composable () -> Unit = {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Landscape has no tool row, so the same six actions live here.
            if (compactRemote) {
                Text(
                    stringResource(R.string.rc_landscape_tools),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    maxItemsInEachRow = 3,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    toolActions.forEach { action ->
                        Column(
                            modifier = Modifier.width(96.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilledIconButton(
                                onClick = action.onClick,
                                enabled = action.enabled,
                                modifier = Modifier.size(48.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                            ) {
                                if (action.badgeWhenUnseen && !settings.remoteTipsSeen) {
                                    BadgedBox(badge = { Badge() }) {
                                        Icon(action.icon, contentDescription = stringResource(action.label))
                                    }
                                } else {
                                    Icon(action.icon, contentDescription = stringResource(action.label))
                                }
                            }
                            Text(
                                stringResource(action.label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                            )
                        }
                    }
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            }

            // Quick keys + broadcast target
            if ("quick" !in layout.hidden) {
                androidx.compose.foundation.lazy.LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(layout.quickOrder.size) { index ->
                        val key = com.tvtools.app.data.QuickKeys.byId(layout.quickOrder[index])
                        if (key != null) {
                            AssistChip(onClick = { send(key.keyCode) }, label = { Text(stringResource(key.label)) })
                        }
                    }
                    item {
                        FilterChip(
                            selected = broadcastSelection != null,
                            onClick = { showBroadcastDialog = true },
                            label = { Text(if (broadcastBusy) stringResource(R.string.sending) else stringResource(R.string.broadcast)) },
                            leadingIcon = { Icon(Icons.Default.Groups, null, Modifier.size(14.dp)) },
                        )
                    }
                    item {
                        AssistChip(
                            onClick = { showHistory = true },
                            label = { Text(stringResource(R.string.history)) },
                            leadingIcon = { Icon(Icons.Default.History, null, Modifier.size(14.dp)) },
                        )
                    }
                    item {
                        AssistChip(
                            onClick = { showQuickKeyEditor = true },
                            enabled = layoutHost != null,
                            label = { Text(stringResource(R.string.edit)) },
                            leadingIcon = { Icon(Icons.Default.Edit, null, Modifier.size(14.dp)) },
                        )
                    }
                }
            }

            // Media controls
            if ("media" !in layout.hidden) {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        val track = nowPlaying
                        if (track != null && (track.isPlaying || track.durationMs > 0)) {
                            NowPlayingBlock(
                                track = track,
                                onSeek = { delta -> scope.launch { adb.seekRelative(delta) } },
                                onPlayPause = { send(KEY_MEDIA_PLAY_PAUSE) },
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MediaButton(Icons.Default.SkipPrevious, stringResource(R.string.previous)) { send(KEY_MEDIA_PREV) }
                            MediaButton(Icons.Default.FastRewind, stringResource(R.string.rewind)) { send(KEY_MEDIA_REWIND) }
                            MediaButton(Icons.Default.PlayArrow, stringResource(R.string.play_pause_2)) { send(KEY_MEDIA_PLAY_PAUSE) }
                            MediaButton(Icons.Default.FastForward, stringResource(R.string.fast_forward)) { send(KEY_MEDIA_FF) }
                            MediaButton(Icons.Default.SkipNext, stringResource(R.string.media_next_action)) { send(KEY_MEDIA_NEXT) }
                        }
                    }
                }
            }

            // Contextual shortcuts for the app currently on the TV
            if ("app" !in layout.hidden) {
                appSpecificKeys(foregroundApp)?.let { extras ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                stringResource(R.string.app_shortcuts, extras.label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                maxItemsInEachRow = layout.columns,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                extras.keys.forEach { (label, code) ->
                                    AssistChip(onClick = { send(code) }, label = { Text(stringResource(label)) })
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (inline) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
            modifier = modifier.fillMaxHeight(),
        ) {
            body()
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.93f),
        ) {
            body()
        }
    }

    if (showMore) {
        ModalBottomSheet(
            onDismissRequest = { showMore = false },
            sheetState = moreSheetState,
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        ) {
            Text(
                stringResource(R.string.rc_more),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
            moreBody()
        }
    }

    if (showTextDialog) {
        LiveKeyboardDialog(
            onDismiss = { showTextDialog = false },
            onText = { chunk -> scope.launch { adb.inputText(chunk) } },
            onKey = { code -> send(code) },
            onCombo = { codes -> scope.launch { adb.inputKeyCombo(*codes.toIntArray()) } },
        )
    }

    if (showNumberPad) {
        NumberPadDialog(
            onDismiss = { showNumberPad = false },
            onKey = { code -> send(code) },
        )
    }

    if (showPowerMenu) {
        PowerMenuDialog(
            deviceName = deviceName,
            sleepMinutesLeft = sleepState?.let {
                ((it.remainingMs() + 59_999) / 60_000).toInt().coerceAtLeast(1)
            },
            ringing = ringing,
            onSleepTimer = { showPowerMenu = false; showSleepTimer = true },
            onRing = { showPowerMenu = false; ringTv() },
            onDismiss = { showPowerMenu = false },
            onSleep = { showPowerMenu = false; send(KEY_SLEEP) },
            onPowerToggle = { showPowerMenu = false; send(KEY_POWER) },
            onWake = {
                showPowerMenu = false
                scope.launch {
                    val mac = AppServices.prefs.loadLastMac()
                    powerMessage = if (mac == null) {
                        context.getString(R.string.no_mac_saved_yet_connect_to_the)
                    } else if (Wol.send(mac)) {
                        context.getString(R.string.wake_packet_sent)
                    } else {
                        context.getString(R.string.couldnt_send_the_wake_packet)
                    }
                }
            },
            onRestart = {
                showPowerMenu = false
                scope.launch {
                    powerMessage = try {
                        val out = adb.rebootTv().trim()
                        if (out.isBlank()) context.getString(R.string.restart_command_sent) else out
                    } catch (e: Exception) {
                        context.getString(R.string.tv_restart_failed, e.message.orEmpty())
                    }
                }
            },
            onAmbient = {
                showPowerMenu = false
                scope.launch { powerMessage = com.tvtools.app.ui.labs.ambientStart(adb) }
            },
            onTimeout = {
                showPowerMenu = false
                scope.launch {
                    powerMessage = com.tvtools.app.ui.labs.setScreenTimeout(adb, 30 * 60 * 1000)
                }
            },
        )
    }

    powerMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { powerMessage = null },
            confirmButton = { TextButton(onClick = { powerMessage = null }) { Text(stringResource(R.string.ok)) } },
            text = { Text(msg) },
        )
    }

    if (showHistory) {
        KeyHistoryDialog(
            history = keyHistory,
            onUndo = {
                undoLast()
                showHistory = false
            },
            onClear = {
                keyHistory = emptyList()
                showHistory = false
            },
            onSendAgain = { press ->
                send(press.code)
                showHistory = false
            },
            onDismiss = { showHistory = false },
        )
    }

    if (showBroadcastDialog) {
        BroadcastDialog(
            devices = savedDevices,
            rooms = deviceRooms,
            selected = broadcastSelection,
            onSelect = { selection ->
                broadcastSelection = selection
                showBroadcastDialog = false
            },
            onDismiss = { showBroadcastDialog = false },
        )
    }

    if (showTips) {
        RemoteTipsDialog(onDismiss = { showTips = false })
    }

    if (showQuickKeyEditor) {
        QuickKeyEditorDialog(
            selected = layout.quickOrder,
            onDismiss = { showQuickKeyEditor = false },
            onSave = { ids ->
                applyLayout(layout.copy(quickOrder = ids))
                showQuickKeyEditor = false
            },
        )
    }

    if (showLayoutEditor) {
        RemoteLayoutEditorDialog(
            layout = layoutBackup,
            allowAttachmentActions = !settings.guestMode,
            onPreview = { layout = it },
            onDismiss = {
                layout = layoutBackup
                showLayoutEditor = false
            },
            onSave = { next ->
                applyLayout(next)
                showLayoutEditor = false
            },
            onAttachToDiagnostics = onAttachToDiagnostics?.let { openDiagnostics ->
                { draft ->
                    layout = layoutBackup
                    showLayoutEditor = false
                    if (!inline) onDismiss()
                    openDiagnostics(draft)
                }
            },
        )
    }

    if (showSleepTimer) {
        SleepTimerDialog(
            activeMinutesLeft = sleepState?.let {
                ((it.remainingMs() + 59_999) / 60_000).toInt().coerceAtLeast(1)
            },
            onStart = { minutes, fade ->
                com.tvtools.app.data.SleepTimer.start(minutes, if (fade) 20 else 0)
                showSleepTimer = false
            },
            onCancelTimer = {
                com.tvtools.app.data.SleepTimer.cancel()
                showSleepTimer = false
            },
            onDismiss = { showSleepTimer = false },
        )
    }

    if (showMacros) {
        MacroDialog(
            macros = macros,
            replaying = replaying,
            onReplay = { macro -> replayMacro(macro) },
            onDelete = { macro ->
                scope.launch {
                    AppServices.prefs.deleteMacro(macro.name)
                    macros = AppServices.prefs.loadMacros()
                }
            },
            onRecord = {
                showMacros = false
                recordedSteps = emptyList()
                lastStepAt = 0
                macroRecording = true
            },
            onDismiss = { showMacros = false },
        )
    }

    if (showSaveMacro) {
        SaveMacroDialog(
            defaultName = context.getString(R.string.default_macro_name, macros.size + 1),
            stepCount = recordedSteps.size,
            onDismiss = { showSaveMacro = false },
            onSave = { name ->
                val macro = com.tvtools.app.data.Macro(name, recordedSteps)
                scope.launch {
                    AppServices.prefs.saveMacro(macro)
                    macros = AppServices.prefs.loadMacros()
                    showSaveMacro = false
                    macroRecording = false
                    recordedSteps = emptyList()
                    lastStepAt = 0
                    powerMessage = context.getString(R.string.macro_saved, macro.name)
                }
            },
        )
    }

    if (showAppPicker) {
        RemoteAppsPickerDialog(
            apps = appListing,
            iconPaths = appIcons,
            loading = pickerLoading,
            error = pickerError,
            onAdd = { pkg, label, apkPath -> addRemoteApp(pkg, label, apkPath) },
            onDismiss = { showAppPicker = false },
        )
    }

    pendingRemoveApp?.let { app ->
        RemoteAppRemoveDialog(
            app = app,
            onConfirm = { removeRemoteApp(app) },
            onDismiss = { pendingRemoveApp = null },
        )
    }
}

/** A secondary remote action, shared by the portrait tool row and the landscape More sheet. */
private data class RemoteToolAction(
    val icon: ImageVector,
    val label: Int,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val badgeWhenUnseen: Boolean = false,
)

/** Four short, non-blocking tips: the things people miss on a TV remote. */
@Composable
private fun RemoteTipsDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.remote_tips_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    R.string.remote_tips_repeat,
                    R.string.remote_tips_modes,
                    R.string.remote_tips_layout,
                    R.string.remote_tips_quick_keys,
                ).forEach { tip ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "\u2022",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(stringResource(tip), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.remote_tips_dismiss)) }
        },
    )
}
