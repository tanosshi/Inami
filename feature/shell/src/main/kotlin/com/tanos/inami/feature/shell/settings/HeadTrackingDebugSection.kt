package com.tanos.inami.feature.shell.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.feature.shell.headgestures.shareHeadTrackingLog
import com.tanos.inami.playback.headgesture.AttachMode
import com.tanos.inami.playback.headgesture.BudsDevice
import com.tanos.inami.playback.headgesture.BudsHeadTracker
import com.tanos.inami.playback.headgesture.HeadSample
import com.tanos.inami.playback.headgesture.HeadTrackerDiagnostics
import com.tanos.inami.playback.headgesture.HeadTrackerState
import com.tanos.inami.playback.headgesture.Quaternion
import com.tanos.inami.playback.headgesture.toDegrees
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Raw view of the Galaxy Buds head-tracking link, for protocol checks and bug reports. */
@Composable
internal fun HeadTrackingDebugSection(viewModel: HeadTrackingDebugViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
    val candidates by viewModel.candidates.collectAsStateWithLifecycle()
    val device by viewModel.device.collectAsStateWithLifecycle()
    val sample by viewModel.latest.collectAsStateWithLifecycle()
    val zero by viewModel.zero.collectAsStateWithLifecycle()
    val spatialFlag by viewModel.spatialFlag.collectAsStateWithLifecycle()
    val holding by viewModel.holding.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.refresh()
    }
    DisposableEffect(viewModel) {
        viewModel.onShown()
        onDispose { viewModel.onHidden() }
    }
    val mono = MaterialTheme.typography.bodySmall.merge(TextStyle(fontFamily = FontFamily.Monospace))

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Head tracking (Galaxy Buds)", style = MaterialTheme.typography.titleLarge)
        if (!viewModel.hasPermission() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Button(
                onClick = { permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                shapes = ButtonDefaults.shapes(),
            ) { Text("Allow Nearby devices") }
        }
        if (candidates.isEmpty()) {
            Text("No paired Galaxy Buds found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            candidates.forEach { candidate ->
                FilterChip(
                    selected = candidate.address == device?.address,
                    onClick = { viewModel.select(candidate) },
                    label = { Text(candidate.label()) },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = viewModel::connect, enabled = holding == null, shapes = ButtonDefaults.shapes()) {
                Text("Connect")
            }
            FilledTonalButton(onClick = viewModel::attach, enabled = holding == false, shapes = ButtonDefaults.shapes()) {
                Text("Attach")
            }
            FilledTonalButton(onClick = viewModel::detach, enabled = holding == true, shapes = ButtonDefaults.shapes()) {
                Text("Detach")
            }
            OutlinedButton(onClick = viewModel::disconnect, enabled = holding != null, shapes = ButtonDefaults.shapes()) {
                Text("Disconnect")
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = spatialFlag, role = Role.Checkbox, onValueChange = viewModel::setSpatialFlag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = spatialFlag, onCheckedChange = null)
            Text("Send SET_SPATIAL_AUDIO on attach")
        }
        Text(describe(state, diagnostics), style = mono)
        Text(describeSample(sample, zero), style = mono)
        Text(
            "Frames: " + diagnostics.framesById.entries.sortedBy { it.key }
                .joinToString { (id, count) -> String.format(Locale.US, "%02x:%d", id, count) }
                .ifEmpty { "none" },
            style = mono,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = viewModel::setZero, enabled = sample != null, shapes = ButtonDefaults.shapes()) {
                Text("Zero")
            }
            OutlinedButton(
                onClick = { scope.launch { shareHeadTrackingLog(context, viewModel.rawFrameLog()) } },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Share raw frames")
            }
        }
    }
}

private fun BudsDevice.label(): String = buildString {
    append(name)
    if (audioConnected) append(" · audio")
    if (advertisesService) append(" · svc")
}

private fun describe(state: HeadTrackerState, diagnostics: HeadTrackerDiagnostics): String = buildString {
    appendLine(
        when (state) {
            HeadTrackerState.Idle -> "State: idle"
            is HeadTrackerState.Connecting -> "State: connecting (attempt ${state.attempt})"
            is HeadTrackerState.Connected -> if (state.attachedAtMs != null) "State: attached, waiting for data" else "State: connected"
            is HeadTrackerState.Streaming -> "State: streaming"
            is HeadTrackerState.Error -> "State: ${state.failure}" + (state.detail?.let { " ($it)" } ?: "") +
                if (state.retryAtMs != null) ", retrying" else ", stopped"
        },
    )
    appendLine(String.format(Locale.US, "Rate: %.0f samples/s", diagnostics.rateHz))
    appendLine(
        "Wear: " + when (diagnostics.wearing) {
            true -> "on"
            false -> "off"
            null -> "unknown"
        } + " · sensor stuck: " + (if (diagnostics.sensorStuckAtMs != null) "yes" else "no") +
            " · calibration: " + (diagnostics.lastCalibrationEvent?.let { String.format(Locale.US, "0x%02x", it) } ?: "-"),
    )
    appendLine(
        String.format(
            Locale.US,
            "Seq breaks: %d · CRC errors: %d · drops (10 s): %.1f%%",
            diagnostics.sequenceBreaks,
            diagnostics.crcErrors,
            diagnostics.recentDropRatio * 100,
        ),
    )
    appendLine(
        "Last ack: " + (diagnostics.lastAck?.let { String.format(Locale.US, "0x%02x", it) } ?: "-") +
            " · SET_SPATIAL_AUDIO sent: " + (if (diagnostics.spatialFlagSent) "yes" else "no"),
    )
    append("Last error: " + (diagnostics.lastError ?: "-"))
}

private fun describeSample(sample: HeadSample?, zero: Quaternion?): String {
    if (sample == null) return "Quaternion: no samples yet"
    val raw = sample.raw
    val relative = zero?.let { (it.conjugate() * sample.orientation).rotationVector() }
    return buildString {
        appendLine(String.format(Locale.US, "Raw q: x %.4f  y %.4f  z %.4f  w %.4f", raw.x, raw.y, raw.z, raw.w))
        if (relative == null) {
            append("Relative: press Zero")
        } else {
            append(
                String.format(
                    Locale.US,
                    "Relative: %.1f° about (%.2f, %.2f, %.2f) body frame",
                    relative.length.toDegrees(),
                    relative.normalized().x,
                    relative.normalized().y,
                    relative.normalized().z,
                ),
            )
        }
    }
}

@OptIn(FlowPreview::class)
@HiltViewModel
class HeadTrackingDebugViewModel @Inject constructor(
    private val tracker: BudsHeadTracker,
) : ViewModel() {
    val state: StateFlow<HeadTrackerState> = tracker.state
    val diagnostics: StateFlow<HeadTrackerDiagnostics> = tracker.diagnostics
    val candidates: StateFlow<List<BudsDevice>> = tracker.candidates
    val device: StateFlow<BudsDevice?> = tracker.device

    val latest: StateFlow<HeadSample?> = tracker.samples
        .sample(SAMPLE_INTERVAL_MS)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _zero = MutableStateFlow<Quaternion?>(null)
    val zero: StateFlow<Quaternion?> = _zero.asStateFlow()

    private val _spatialFlag = MutableStateFlow(false)
    val spatialFlag: StateFlow<Boolean> = _spatialFlag.asStateFlow()

    /** Null while the panel doesn't hold the link; otherwise whether it's streaming. */
    private val _holding = MutableStateFlow<Boolean?>(null)
    val holding: StateFlow<Boolean?> = _holding.asStateFlow()

    /** The panel may outlive its screen (activity-scoped), so visibility drives the link instead. */
    fun onShown() {
        tracker.setAttachMode(if (_spatialFlag.value) AttachMode.WITH_SPATIAL_FLAG else AttachMode.CONTROL_ONLY)
        tracker.refresh()
    }

    fun onHidden() {
        disconnect()
        tracker.setAttachMode(AttachMode.AUTO)
    }

    fun hasPermission() = tracker.hasPermission()

    fun refresh() = tracker.refresh()

    fun select(device: BudsDevice) = tracker.selectDevice(device)

    fun connect() = hold(stream = false)

    fun attach() = hold(stream = true)

    fun detach() = hold(stream = false)

    fun disconnect() {
        tracker.release(OWNER)
        _holding.value = null
    }

    fun setSpatialFlag(enabled: Boolean) {
        _spatialFlag.value = enabled
        tracker.setAttachMode(if (enabled) AttachMode.WITH_SPATIAL_FLAG else AttachMode.CONTROL_ONLY)
    }

    fun setZero() {
        _zero.value = latest.value?.orientation
    }

    fun rawFrameLog(): String = tracker.rawFrameLog()

    private fun hold(stream: Boolean) {
        tracker.acquire(OWNER, stream)
        _holding.value = stream
    }

    override fun onCleared() {
        tracker.release(OWNER)
        tracker.setAttachMode(AttachMode.AUTO)
    }

    private companion object {
        const val OWNER = "debug-panel"
        const val SAMPLE_INTERVAL_MS = 100L
    }
}
