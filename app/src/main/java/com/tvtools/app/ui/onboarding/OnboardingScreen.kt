package com.tvtools.app.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.data.DeviceProto
import com.tvtools.app.ui.home.HomeConnectionFailure
import com.tvtools.app.ui.home.HomeEvent
import com.tvtools.app.ui.home.HomeViewModel
import com.tvtools.app.ui.home.formatEndpoint
import com.tvtools.app.ui.home.parseHostPort
import com.tvtools.app.ui.theme.LocalReducedMotion

private enum class SetupStep(val number: Int) {
    DEVICE(1), CUSTOMISE(2), HDMI(2), NETWORK(3), DEBUGGING(4), CONNECTION(5), CONNECTED(5),
}

private enum class Platform(
    @param:StringRes val title: Int,
    @param:StringRes val debugging: Int? = null,
    @param:StringRes val address: Int? = null,
) {
    ANDROID(R.string.setup_android, R.string.setup_android_debug, R.string.setup_android_address),
    XIAOMI(R.string.setup_xiaomi, R.string.setup_xiaomi_debug, R.string.setup_android_address),
    FIRE(R.string.setup_fire, R.string.setup_fire_debug, R.string.setup_fire_address),
    JIO(R.string.setup_jio, R.string.setup_jio_debug, R.string.setup_jio_address),
    LG(R.string.setup_lg),
    SAMSUNG(R.string.setup_samsung),
}

private enum class Debugging { WIRELESS, LEGACY }

private enum class ConnectionForm { DISCOVERY, ADDRESS, PAIR }

@Composable
fun OnboardingScreen(
    onSkip: () -> Unit,
    onOpenRemote: (String) -> Unit,
    onBackToWelcome: (() -> Unit)? = null,
    onOpenDebloat: () -> Unit,
    viewModel: HomeViewModel = viewModel(key = "guided-setup"),
) {
    var step by rememberSaveable { mutableStateOf(SetupStep.DEVICE) }
    var platform by rememberSaveable { mutableStateOf<Platform?>(null) }
    var debugging by rememberSaveable { mutableStateOf(Debugging.WIRELESS) }
    var form by rememberSaveable { mutableStateOf<ConnectionForm?>(null) }
    var host by rememberSaveable { mutableStateOf("") }
    var connectionPort by rememberSaveable { mutableStateOf("") }
    var pairingPort by rememberSaveable { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var failure by rememberSaveable { mutableStateOf<HomeConnectionFailure?>(null) }
    var successName by rememberSaveable { mutableStateOf<String?>(null) }
    var successHost by rememberSaveable { mutableStateOf<String?>(null) }
    var successPort by rememberSaveable { mutableStateOf(0) }

    val ui by viewModel.ui.collectAsState()
    val connecting = ui.connectingTo != null
    val reducedMotion = LocalReducedMotion.current
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current
    val totalSteps = if (step == SetupStep.HDMI) 2 else 5
    val linearProgress = step.number.toFloat() / totalSteps
    val animatedProgress by animateFloatAsState(
        targetValue = linearProgress,
        animationSpec = tween(if (reducedMotion) 0 else 220),
        label = "setup progress",
    )

    fun clearError() {
        errorMessage = null
        failure = null
    }

    fun showForm(selected: ConnectionForm) {
        clearError()
        if (selected != ConnectionForm.PAIR) code = ""
        form = selected
        if (selected == ConnectionForm.DISCOVERY || selected == ConnectionForm.PAIR) {
            viewModel.startDiscovery()
        }
    }

    fun goBack() {
        clearError()
        code = ""
        step = when (step) {
            SetupStep.DEVICE -> SetupStep.DEVICE
            SetupStep.CUSTOMISE -> SetupStep.DEVICE
            SetupStep.HDMI -> SetupStep.DEVICE
            SetupStep.NETWORK -> SetupStep.CUSTOMISE
            SetupStep.DEBUGGING -> SetupStep.NETWORK
            SetupStep.CONNECTION -> SetupStep.DEBUGGING
            SetupStep.CONNECTED -> SetupStep.CONNECTION
        }
    }

    BackHandler(enabled = step != SetupStep.DEVICE || connecting) {
        if (!connecting) goBack()
    }

    LaunchedEffect(step) { scrollState.scrollTo(0) }

    LaunchedEffect(viewModel) {
        viewModel.connectionOutcome.collect { event ->
            if (event == null) return@collect
            when (event) {
                is HomeEvent.Connected -> {
                    clearError()
                    successName = event.device.name
                    successHost = event.device.host
                    successPort = event.device.port
                    code = ""
                    step = SetupStep.CONNECTED
                }
                is HomeEvent.Error -> {
                    errorMessage = event.message
                    failure = event.connectionFailure
                    code = ""
                    if (event.connectionFailure == HomeConnectionFailure.PAIRED_NEEDS_PORT ||
                        event.connectionFailure == HomeConnectionFailure.PAIRED_CONNECT
                    ) {
                        form = ConnectionForm.ADDRESS
                    }
                }
                is HomeEvent.PairingRequested -> {
                    host = event.device.host
                    if (event.device.pairing || event.device.proto == DeviceProto.TLS || debugging == Debugging.WIRELESS) {
                        debugging = Debugging.WIRELESS
                        if (event.device.pairing) pairingPort = event.device.port.toString()
                        else connectionPort = event.device.port.toString()
                        showForm(ConnectionForm.PAIR)
                    } else {
                        failure = HomeConnectionFailure.CONNECT
                        errorMessage = null
                    }
                }
                else -> Unit
            }
            viewModel.acknowledgeConnectionOutcome(event)
        }
    }

    if (step == SetupStep.CONNECTION) {
        DisposableEffect(viewModel) {
            if (form == ConnectionForm.DISCOVERY || form == ConnectionForm.PAIR) viewModel.startDiscovery()
            onDispose { viewModel.stopDiscovery() }
        }
    }

    val title = when (step) {
        SetupStep.DEVICE -> R.string.setup_pick_device
        SetupStep.CUSTOMISE -> R.string.setup_225_customise_title
        SetupStep.HDMI -> R.string.setup_hdmi_title
        SetupStep.NETWORK -> R.string.setup_network_title
        SetupStep.DEBUGGING -> R.string.setup_enable_debugging
        SetupStep.CONNECTION -> R.string.setup_connect_title
        SetupStep.CONNECTED -> R.string.setup_connected_title
    }

    Column(
        modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (step != SetupStep.DEVICE || onBackToWelcome != null) {
                IconButton(
                    onClick = {
                        if (step == SetupStep.DEVICE) onBackToWelcome?.invoke() else goBack()
                    },
                    enabled = !connecting,
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            }
            Text(
                stringResource(R.string.setup_progress, step.number, totalSteps),
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                style = MaterialTheme.typography.labelLarge,
            )
            // Kept in the fixed header so it never scrolls away, with a 48 dp target.
            // Always enabled: leaving setup only marks onboarding done and pops the
            // screen, so it must stay reachable even while a connection is running.
            TextButton(
                onClick = onSkip,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(if (step == SetupStep.CONNECTED) R.string.done else R.string.home_setup_skip))
            }
        }
        LinearProgressIndicator(
            progress = { if (reducedMotion) linearProgress else animatedProgress },
            modifier = Modifier.fillMaxWidth(),
        )

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState).padding(vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SetupIllustration(step, reducedMotion)
            Text(
                stringResource(title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            when (step) {
                SetupStep.DEVICE -> {
                    SetupText(R.string.home_setup_intro)
                    SetupText(R.string.setup_choose_device_body)
                    Column(
                        Modifier.selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Platform.entries.forEach { option ->
                            SetupChoice(option.title, platform == option) {
                                if (platform != option) {
                                    platform = option
                                    debugging = if (option == Platform.FIRE || option == Platform.JIO) {
                                        Debugging.LEGACY
                                    } else {
                                        Debugging.WIRELESS
                                    }
                                    form = null
                                    host = ""
                                    connectionPort = if (debugging == Debugging.LEGACY) "5555" else ""
                                    pairingPort = ""
                                    code = ""
                                }
                            }
                        }
                    }
                }
                SetupStep.CUSTOMISE -> {
                    SetupText(R.string.setup_225_customise_body)
                    val settings by AppServices.settings.state.collectAsState()
                    SetupToggle(
                        title = R.string.setup_225_haptics,
                        body = R.string.setup_225_haptics_body,
                        checked = settings.haptics,
                        onCheckedChange = AppServices.settings::setHaptics,
                    )
                    SetupToggle(
                        title = R.string.setup_225_reduced_motion,
                        body = R.string.setup_225_reduced_motion_body,
                        checked = settings.reducedMotion,
                        onCheckedChange = AppServices.settings::setReducedMotion,
                    )
                }
                SetupStep.HDMI -> {
                    SetupText(if (platform == Platform.LG) R.string.setup_lg_body else R.string.setup_samsung_body)
                    SetupText(R.string.setup_hdmi_body)
                }
                SetupStep.NETWORK -> SetupText(R.string.setup_network_body)
                SetupStep.DEBUGGING -> {
                    platform?.debugging?.let { SetupText(it) }
                    if (platform == Platform.XIAOMI) SetupText(R.string.setup_xiaomi_fire)
                    if (platform != Platform.FIRE) {
                        Column(
                            Modifier.selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Debugging.entries.forEach { option ->
                                val label = if (option == Debugging.WIRELESS) {
                                    R.string.setup_wireless
                                } else {
                                    R.string.setup_legacy
                                }
                                SetupChoice(label, debugging == option) {
                                    if (debugging != option) {
                                        debugging = option
                                        form = null
                                        connectionPort = if (option == Debugging.LEGACY) "5555" else ""
                                        pairingPort = ""
                                        code = ""
                                    }
                                }
                            }
                        }
                    }
                    SetupText(
                        if (debugging == Debugging.WIRELESS) R.string.setup_wireless_body
                        else R.string.setup_legacy_body,
                    )
                }
                SetupStep.CONNECTION -> {
                    if (platform == Platform.FIRE || debugging == Debugging.LEGACY) {
                        platform?.address?.let { SetupText(it) }
                    } else {
                        SetupText(R.string.setup_connection_address_wireless)
                    }
                    if (connecting) {
                        Row(
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (!reducedMotion) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            SetupText(R.string.setup_connecting)
                        }
                    }
                    if (errorMessage != null || failure != null) {
                        ConnectionHelp(errorMessage, failure, debugging)
                    }
                    OutlinedButton(
                        onClick = { showForm(ConnectionForm.DISCOVERY) },
                        enabled = !connecting,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(if (form == ConnectionForm.DISCOVERY) R.string.setup_scan_again else R.string.setup_find_device))
                    }
                    OutlinedButton(
                        onClick = { showForm(ConnectionForm.ADDRESS) },
                        enabled = !connecting,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.setup_enter_address)) }

                    if (debugging == Debugging.WIRELESS) {
                        OutlinedButton(
                            onClick = { showForm(ConnectionForm.PAIR) },
                            enabled = !connecting,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.setup_pair_with_code)) }
                    }

                    if (form == ConnectionForm.DISCOVERY) {
                        val protocol = if (debugging == Debugging.WIRELESS) DeviceProto.TLS else DeviceProto.TCP
                        val devices = ui.devices.filter { it.proto == protocol }
                        when {
                            ui.scanning -> SetupText(R.string.scanning)
                            devices.isEmpty() -> SetupText(R.string.setup_empty_discovery)
                        }
                        devices.forEach { device ->
                            OutlinedButton(
                                onClick = { clearError(); viewModel.connect(device) },
                                enabled = !connecting,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        if (device.pairing) stringResource(R.string.setup_pair_device, device.name)
                                        else device.name,
                                    )
                                    Text(
                                        formatEndpoint(device.host, device.port),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }

                    if (form == ConnectionForm.ADDRESS || form == ConnectionForm.PAIR) {
                        val pairing = form == ConnectionForm.PAIR
                        if (pairing) SetupText(R.string.setup_pair_form_body)
                        SetupField(host, { host = it.trim() }, R.string.ip_address, KeyboardType.Uri, !connecting)
                        if (pairing) {
                            SetupField(
                                pairingPort,
                                { pairingPort = it.filter { digit -> digit in '0'..'9' }.take(5) },
                                R.string.pairing_port,
                                KeyboardType.Number,
                                !connecting,
                            )
                            SetupField(
                                code,
                                { code = it.filter { digit -> digit in '0'..'9' }.take(6) },
                                R.string.six_digit_pairing_code,
                                KeyboardType.NumberPassword,
                                !connecting,
                            )
                        }
                        SetupField(
                            connectionPort,
                            { connectionPort = it.filter { digit -> digit in '0'..'9' }.take(5) },
                            if (pairing) R.string.setup_optional_connection_port else R.string.setup_connection_port,
                            KeyboardType.Number,
                            !connecting,
                        )
                        val fallbackPort = if (pairing) pairingPort.toIntOrNull() else connectionPort.toIntOrNull()
                        val (parsedHost, parsedPort) = parseHostPort(host, fallbackPort ?: 0)
                        val addressValid = parsedHost.isNotBlank() &&
                            parsedHost.none { it.isWhitespace() || it == '/' } && parsedPort in 1..65535
                        val explicitConnectPort = connectionPort.toIntOrNull()
                        val optionalPortValid = connectionPort.isBlank() || (
                            explicitConnectPort != null && explicitConnectPort in 1..65535 &&
                                explicitConnectPort != parsedPort
                            )
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                clearError()
                                host = parsedHost
                                if (pairing) {
                                    pairingPort = parsedPort.toString()
                                    viewModel.pairThenConnect(parsedHost, parsedPort, code, explicitConnectPort)
                                } else {
                                    connectionPort = parsedPort.toString()
                                    viewModel.connectManual(
                                        parsedHost,
                                        parsedPort,
                                        if (debugging == Debugging.WIRELESS) DeviceProto.TLS else DeviceProto.TCP,
                                    )
                                }
                            },
                            enabled = !connecting && addressValid &&
                                (!pairing || (code.length == 6 && optionalPortValid)),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            val retrying = if (pairing) failure == HomeConnectionFailure.PAIR
                            else failure == HomeConnectionFailure.CONNECT || failure == HomeConnectionFailure.PAIRED_CONNECT
                            Text(stringResource(
                                when {
                                    retrying -> R.string.retry
                                    pairing -> R.string.pair_connect
                                    else -> R.string.connect
                                },
                            ))
                        }
                    }
                }
                SetupStep.CONNECTED -> {
                    Text(
                        stringResource(R.string.setup_connected_body, successName.orEmpty()),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }

        val primaryAction = when (step) {
            SetupStep.DEVICE, SetupStep.CUSTOMISE, SetupStep.NETWORK, SetupStep.DEBUGGING -> R.string.next
            SetupStep.HDMI -> R.string.setup_choose_hdmi_device
            SetupStep.CONNECTED -> R.string.setup_open_remote
            SetupStep.CONNECTION -> null
        }
        if (primaryAction != null) {
            Button(
                onClick = {
                    when (step) {
                        SetupStep.DEVICE -> {
                            step = if (platform?.debugging == null) SetupStep.HDMI else SetupStep.CUSTOMISE
                        }
                        SetupStep.CUSTOMISE -> step = SetupStep.NETWORK
                        SetupStep.HDMI -> {
                            platform = null
                            step = SetupStep.DEVICE
                        }
                        SetupStep.NETWORK -> step = SetupStep.DEBUGGING
                        SetupStep.DEBUGGING -> step = SetupStep.CONNECTION
                        SetupStep.CONNECTED -> {
                            val liveDevice = AppServices.adb.connectedDevice
                            val name = successName
                            if (name != null && liveDevice?.host == successHost && liveDevice?.port == successPort) {
                                onOpenRemote(name)
                            } else {
                                failure = HomeConnectionFailure.CONNECT
                                errorMessage = null
                                step = SetupStep.CONNECTION
                            }
                        }
                        SetupStep.CONNECTION -> Unit
                    }
                },
                enabled = step != SetupStep.DEVICE || platform != null,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).heightIn(min = 48.dp),
            ) { Text(stringResource(primaryAction)) }
        }
        if (step == SetupStep.CONNECTED) {
            OutlinedButton(
                onClick = onOpenDebloat,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.setup_debloat)) }
        }
    }
}

@Composable
private fun SetupField(value: String, onChange: (String) -> Unit, @StringRes label: Int, type: KeyboardType, enabled: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        keyboardOptions = KeyboardOptions(keyboardType = type),
        singleLine = true,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ConnectionHelp(message: String?, failure: HomeConnectionFailure?, debugging: Debugging) {
    val hint = when (failure) {
        HomeConnectionFailure.PAIR -> R.string.setup_pair_retry
        HomeConnectionFailure.PAIRED_NEEDS_PORT, HomeConnectionFailure.PAIRED_CONNECT -> R.string.setup_pair_connection_retry
        HomeConnectionFailure.CONNECT, null -> if (debugging == Debugging.LEGACY) {
            R.string.setup_legacy_retry
        } else {
            R.string.setup_wireless_retry
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            message?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
            SetupText(hint)
        }
    }
}

@Composable
private fun SetupChoice(@StringRes label: Int, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RadioButton(selected = selected, onClick = null)
            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun SetupText(@StringRes text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun SetupToggle(
    @StringRes title: Int,
    @StringRes body: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SetupIllustration(step: SetupStep, reducedMotion: Boolean) {
    val symbol = when (step) {
        SetupStep.DEVICE, SetupStep.HDMI -> Icons.Default.Tv
        SetupStep.CUSTOMISE -> Icons.Default.Palette
        SetupStep.NETWORK -> Icons.Default.Wifi
        SetupStep.DEBUGGING -> Icons.Default.Settings
        SetupStep.CONNECTION -> Icons.Default.Search
        SetupStep.CONNECTED -> Icons.Default.CheckCircle
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
        ) {
            if (step == SetupStep.NETWORK || step == SetupStep.CONNECTED) {
                Icon(Icons.Default.PhoneAndroid, contentDescription = null, Modifier.size(30.dp))
            }
            if (reducedMotion) SetupSymbol(symbol) else Crossfade(symbol, label = "setup diagram") {
                SetupSymbol(it)
            }
            if (step == SetupStep.NETWORK || step == SetupStep.CONNECTED) {
                Icon(Icons.Default.Tv, contentDescription = null, Modifier.size(30.dp))
            }
        }
    }
}

@Composable
private fun SetupSymbol(icon: ImageVector) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(38.dp))
}
