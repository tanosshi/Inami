package com.tanos.inami.feature.shell.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.externalaudio.ExternalAudioConnectionState
import com.tanos.inami.externalaudio.ExternalAudioError
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.externalaudio.ExternalAudioState
import com.tanos.inami.externalaudio.UsbAudioDeviceInfo
import com.tanos.inami.externalaudio.UsbAudioSupportLevel
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.model.ExternalAudioSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ExternalAudioUiState(
    val settings: ExternalAudioSettings = ExternalAudioSettings(),
    val live: ExternalAudioState = ExternalAudioState(),
    val message: String? = null,
)

@HiltViewModel
class ExternalAudioSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val externalAudioManager: ExternalAudioManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val message = MutableStateFlow<String?>(null)
    val state: StateFlow<ExternalAudioUiState> = combine(
        settingsRepository.observeSettings(),
        externalAudioManager.state,
        message,
    ) { appSettings, live, currentMessage ->
        ExternalAudioUiState(appSettings.externalAudio, live, currentMessage)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ExternalAudioUiState(settings = AppSettings().externalAudio),
    )

    fun refresh() = externalAudioManager.refresh()

    fun selectDevice(deviceId: String) {
        externalAudioManager.selectDevice(deviceId)
        updateSettings { it.copy(preferredDeviceId = deviceId) }
    }

    fun requestPermission(deviceId: String) = externalAudioManager.requestPermission(deviceId)

    fun probe(deviceId: String) = externalAudioManager.probe(deviceId)

    fun setMode(mode: ExternalAudioMode) = updateSettings { it.copy(mode = mode) }
    fun setFailurePolicy(value: com.tanos.inami.model.ExternalAudioFailurePolicy) =
        updateSettings { it.copy(failurePolicy = value) }
    fun setUnsupportedPolicy(value: com.tanos.inami.model.UnsupportedUsbFormatPolicy) =
        updateSettings { it.copy(unsupportedFormatPolicy = value) }
    fun setBitPerfect(value: Boolean) = updateSettings { it.copy(bitPerfectEnabled = value) }
    fun setSampleRateMode(value: com.tanos.inami.model.UsbSampleRateMode) =
        updateSettings { it.copy(sampleRateMode = value) }
    fun setPreferredSampleRate(value: Int?) = updateSettings { it.copy(preferredSampleRate = value) }
    fun setBufferProfile(value: com.tanos.inami.model.UsbBufferProfile) =
        updateSettings { it.copy(bufferProfile = value) }
    fun setVolumeMode(value: com.tanos.inami.model.UsbVolumeMode) =
        updateSettings {
            it.copy(
                volumeMode = value,
                fixedOutputWarningAccepted = it.fixedOutputWarningAccepted ||
                    value == com.tanos.inami.model.UsbVolumeMode.FIXED,
            )
        }
    fun setPauseOnDisconnect(value: Boolean) = updateSettings { it.copy(pauseOnDisconnect = value) }
    fun setResumeAfterReconnect(value: Boolean) = updateSettings { it.copy(resumeAfterReconnect = value) }
    fun setKeepConnectionWhilePaused(value: Boolean) =
        updateSettings { it.copy(keepConnectionWhilePaused = value) }

    fun resetDeviceSelection() {
        externalAudioManager.resetDeviceSelection()
        updateSettings { it.copy(preferredDeviceId = null, mode = ExternalAudioMode.ANDROID_AUDIO) }
    }

    fun exportDiagnostics(destination: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(destination, "w")?.bufferedWriter()?.use { writer ->
                        writer.write(externalAudioManager.diagnosticsReport())
                    } ?: throw IOException("Destination unavailable")
                }
            }
            message.value = if (result.isSuccess) {
                "External-audio diagnostics exported"
            } else {
                "Could not export external-audio diagnostics"
            }
        }
    }

    fun clearMessage() {
        message.value = null
    }

    private fun updateSettings(transform: (ExternalAudioSettings) -> ExternalAudioSettings) {
        viewModelScope.launch {
            settingsRepository.setExternalAudio(transform(state.value.settings))
        }
    }
}

@Composable
fun ExternalAudioRoute(
    onNavigateUp: () -> Unit,
    viewModel: ExternalAudioSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri -> uri?.let(viewModel::exportDiagnostics) }
    ExternalAudioScreen(
        state = state,
        onNavigateUp = onNavigateUp,
        onRefresh = viewModel::refresh,
        onSelectDevice = viewModel::selectDevice,
        onRequestPermission = viewModel::requestPermission,
        onProbe = viewModel::probe,
        onMode = viewModel::setMode,
        onFailurePolicy = viewModel::setFailurePolicy,
        onUnsupportedPolicy = viewModel::setUnsupportedPolicy,
        onBitPerfect = viewModel::setBitPerfect,
        onSampleRateMode = viewModel::setSampleRateMode,
        onPreferredSampleRate = viewModel::setPreferredSampleRate,
        onBufferProfile = viewModel::setBufferProfile,
        onVolumeMode = viewModel::setVolumeMode,
        onPauseOnDisconnect = viewModel::setPauseOnDisconnect,
        onResumeAfterReconnect = viewModel::setResumeAfterReconnect,
        onKeepConnectionWhilePaused = viewModel::setKeepConnectionWhilePaused,
        onReset = viewModel::resetDeviceSelection,
        onExportDiagnostics = { exportLauncher.launch("inami-external-audio-diagnostics.txt") },
        onMessageShown = viewModel::clearMessage,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExternalAudioScreen(
    state: ExternalAudioUiState,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onRequestPermission: (String) -> Unit,
    onProbe: (String) -> Unit,
    onMode: (ExternalAudioMode) -> Unit,
    onFailurePolicy: (com.tanos.inami.model.ExternalAudioFailurePolicy) -> Unit,
    onUnsupportedPolicy: (com.tanos.inami.model.UnsupportedUsbFormatPolicy) -> Unit,
    onBitPerfect: (Boolean) -> Unit,
    onSampleRateMode: (com.tanos.inami.model.UsbSampleRateMode) -> Unit,
    onPreferredSampleRate: (Int?) -> Unit,
    onBufferProfile: (com.tanos.inami.model.UsbBufferProfile) -> Unit,
    onVolumeMode: (com.tanos.inami.model.UsbVolumeMode) -> Unit,
    onPauseOnDisconnect: (Boolean) -> Unit,
    onResumeAfterReconnect: (Boolean) -> Unit,
    onKeepConnectionWhilePaused: (Boolean) -> Unit,
    onReset: () -> Unit,
    onExportDiagnostics: () -> Unit,
    onMessageShown: () -> Unit,
) {
    val selected = state.live.devices.firstOrNull { it.id == state.live.selectedDeviceId }
    val directVerified = selected?.supportLevel in setOf(
        UsbAudioSupportLevel.PROBE_WORKS,
        UsbAudioSupportLevel.DIRECT_PCM_EXPERIMENTAL,
        UsbAudioSupportLevel.DIRECT_PCM_VALIDATED,
        UsbAudioSupportLevel.HARDWARE_VOLUME_VALIDATED,
    )
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("External Audio")
                        Text(
                            "USB DACs, output routing and bit-perfect playback",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Navigate up")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                end = 16.dp,
                bottom = 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                DeviceStatusCard(
                    live = state.live,
                    selected = selected,
                    onRefresh = onRefresh,
                )
            }
            if (state.live.devices.size > 1) {
                item {
                    SettingsCard("Select DAC") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.live.devices, key = UsbAudioDeviceInfo::id) { device ->
                                FilterChip(
                                    shape = RoundedCornerShape(32.dp),
                                    selected = device.id == state.live.selectedDeviceId,
                                    onClick = { onSelectDevice(device.id) },
                                    label = { Text(device.displayName) },
                                )
                            }
                        }
                    }
                }
            }
            item {
                SettingsCard("Output routing") {
                    Text(
                        "Android audio remains the safe default. Direct USB unlocks only after the complete non-audible probe succeeds.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ExternalAudioMode.entries.forEach { mode ->
                        val enabled = mode == ExternalAudioMode.ANDROID_AUDIO || directVerified
                        FilterChip(
                            shape = RoundedCornerShape(32.dp),
                            selected = state.settings.mode == mode,
                            onClick = { onMode(mode) },
                            enabled = enabled,
                            label = { Text(mode.label()) },
                        )
                    }
                    AnimatedVisibility(visible = !directVerified) {
                        Text(
                            "Direct playback unavailable: isochronous transfer readiness has not been verified on this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }
            item {
                ExternalAudioAdvancedSettings(
                    settings = state.settings,
                    live = state.live,
                    onFailurePolicy = onFailurePolicy,
                    onUnsupportedPolicy = onUnsupportedPolicy,
                    onBitPerfect = onBitPerfect,
                    onSampleRateMode = onSampleRateMode,
                    onPreferredSampleRate = onPreferredSampleRate,
                    onBufferProfile = onBufferProfile,
                    onVolumeMode = onVolumeMode,
                    onPauseOnDisconnect = onPauseOnDisconnect,
                    onResumeAfterReconnect = onResumeAfterReconnect,
                    onKeepConnectionWhilePaused = onKeepConnectionWhilePaused,
                )
            }
            item {
                SettingsCard("Device actions") {
                    if (selected == null) {
                        Text("Connect a USB audio device, then refresh.")
                    } else {
                        if (!selected.hasPermission) {
                            Button(onClick = { onRequestPermission(selected.id) }) {
                                Text("Request USB access")
                            }
                        } else {
                            Button(
                                onClick = { onProbe(selected.id) },
                                enabled = state.live.connectionState != ExternalAudioConnectionState.PROBING,
                            ) {
                                Text(if (state.live.connectionState == ExternalAudioConnectionState.PROBING) "Probing…" else "Run compatibility probe")
                            }
                        }
                        OutlinedButton(onClick = onRefresh) { Text("Reconnect / refresh") }
                        TextButton(onClick = onReset) { Text("Reset device-specific state") }
                    }
                    OutlinedButton(onClick = onExportDiagnostics) {
                        Text("Export external-audio diagnostics")
                    }
                }
            }
            selected?.let { device ->
                item { DeviceDetailsCard(device) }
            }
            state.message?.let { message ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(message, modifier = Modifier.weight(1f))
                            TextButton(onClick = onMessageShown) { Text("Dismiss") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceStatusCard(
    live: ExternalAudioState,
    selected: UsbAudioDeviceInfo?,
    onRefresh: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth().animateContentSize(tween(180)),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Device status", style = MaterialTheme.typography.titleLarge)
            AnimatedContent(
                targetState = live.connectionState,
                transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(100)) },
                label = "External audio device status",
            ) { connectionState ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(connectionState.label(), style = MaterialTheme.typography.titleMedium)
                    Text(
                        selected?.displayName ?: "No USB DAC selected",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            selected?.error?.let { error ->
                Text(
                    error.userMessage(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            OutlinedButton(onClick = onRefresh) { Text("Refresh") }
        }
    }
}

@Composable
private fun DeviceDetailsCard(device: UsbAudioDeviceInfo) {
    SettingsCard("Device details") {
        Detail("Name", device.displayName)
        Detail("Vendor / product", "%04x / %04x".format(device.vendorId, device.productId))
        Detail("Identity", device.identityStrength.name.lowercase().replaceFirstChar(Char::uppercase))
        Detail("Support", device.supportLevel.label())
        Detail("USB Audio Class", device.capabilities?.usbAudioClassVersion?.toBcdVersion() ?: "Unknown")
        Detail("AudioControl interfaces", device.capabilities?.audioControlInterfaceCount?.toString() ?: "Unknown")
        Detail("AudioStreaming interfaces", device.capabilities?.audioStreamingInterfaceCount?.toString() ?: "Unknown")
        Detail("Hardware volume", "Unavailable until validated for this DAC")
        Detail("Active quirks", "None")
        device.capabilities?.formats?.forEachIndexed { index, format ->
            val rates = format.sampleRatesHz.sorted().joinToString { "${it / 1_000.0} kHz" }
                .ifBlank { "Clock query required" }
            val syncMode = when ((format.endpointAttributes ushr 2) and 0x3) {
                1 -> "Asynchronous"
                2 -> "Adaptive"
                3 -> "Synchronous"
                else -> "None"
            }
            val feedback = format.feedbackEndpointAddress
                ?.let { "0x${it.toString(16)}" }
                ?: "None"
            Detail(
                "Format ${index + 1}",
                "Interface ${format.interfaceNumber}, alt ${format.alternateSetting} · " +
                    "${format.channelCount} ch · ${format.bitDepth}-bit in ${format.subslotSizeBytes * 8}-bit slot · " +
                    "$rates · endpoint 0x${format.endpointAddress.toString(16)} · $syncMode · " +
                    "clock ${format.clockSourceId ?: "unknown"} · feedback $feedback",
            )
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth().animateContentSize(tween(160)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    )
                }
            }
            AnimatedVisibility(expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
            }
        }
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun ExternalAudioMode.label(): String = when (this) {
    ExternalAudioMode.ANDROID_AUDIO -> "Android audio"
    ExternalAudioMode.ASK_WHEN_CONNECTED -> "Ask when a DAC connects"
    ExternalAudioMode.DIRECT_WHEN_AVAILABLE -> "Use direct USB when available"
}

private fun ExternalAudioConnectionState.label(): String = when (this) {
    ExternalAudioConnectionState.NO_DEVICE -> "No device"
    ExternalAudioConnectionState.DEVICE_AVAILABLE -> "Device detected"
    ExternalAudioConnectionState.PERMISSION_REQUIRED -> "USB access required"
    ExternalAudioConnectionState.PERMISSION_PENDING -> "Waiting for USB access"
    ExternalAudioConnectionState.OPENING -> "Reading device capabilities"
    ExternalAudioConnectionState.READY -> "Claim probe ready"
    ExternalAudioConnectionState.PROBING -> "Running silent isochronous probe"
    ExternalAudioConnectionState.CONFIGURING -> "Configuring direct USB"
    ExternalAudioConnectionState.STREAMING -> "Direct playback active"
    ExternalAudioConnectionState.PAUSED -> "Direct playback paused"
    ExternalAudioConnectionState.RECOVERING -> "Recovering direct output"
    ExternalAudioConnectionState.DETACHED -> "Selected DAC detached"
    ExternalAudioConnectionState.FALLBACK_ACTIVE -> "Android fallback active"
    ExternalAudioConnectionState.STOPPED -> "Direct output stopped"
    ExternalAudioConnectionState.UNSUPPORTED -> "Direct USB unavailable"
    ExternalAudioConnectionState.ERROR -> "Probe failed"
}

private fun UsbAudioSupportLevel.label(): String = name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)

private fun ExternalAudioError.userMessage(): String = when (this) {
    ExternalAudioError.NoDevice -> "No USB audio device is connected."
    ExternalAudioError.PermissionDenied -> "USB access was denied. Android audio remains available."
    ExternalAudioError.PermissionLost -> "USB access was lost. Reconnect the DAC and grant access again."
    ExternalAudioError.DeviceDetached -> "The selected USB DAC was disconnected."
    ExternalAudioError.DeviceBusy -> "The DAC audio interface is already in use. Close other audio apps and retry."
    ExternalAudioError.UsbHostUnsupported -> "This device does not provide Android USB host support."
    ExternalAudioError.DescriptorMalformed -> "The DAC descriptors could not be parsed safely."
    ExternalAudioError.AudioStreamingInterfaceMissing -> "No USB AudioStreaming interface was found."
    ExternalAudioError.IsochronousEndpointMissing -> "No compatible USB audio output endpoint was found."
    ExternalAudioError.InterfaceClaimFailed -> "Inami could not claim the DAC audio interface."
    ExternalAudioError.AlternateSettingFailed -> "The DAC rejected its audio streaming configuration."
    ExternalAudioError.NativeBackendUnavailable -> "The direct USB backend is unavailable in this build."
    ExternalAudioError.DirectOutputNotVerified -> "Direct USB has not passed the isochronous probe."
    ExternalAudioError.UnsupportedPcmFormat -> "The source PCM format is not supported by the selected DAC."
    ExternalAudioError.HardwareVolumeUnavailable -> "Validated DAC hardware volume is unavailable."
    ExternalAudioError.TransferStalled -> "The USB audio transfer stalled."
    ExternalAudioError.ReconnectTimedOut -> "The selected DAC did not reconnect in time."
    ExternalAudioError.MultipleDevicesRequireSelection -> "Select one DAC before using direct output."
    is ExternalAudioError.NativeFailure -> "Direct USB failed during $operation (code $code)."
}

private fun Int.toBcdVersion(): String = "%x.%02x".format(this ushr 8, this and 0xff)
