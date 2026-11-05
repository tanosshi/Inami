package com.tanos.inami.remote.ui

import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.platform.InamiLayoutMode
import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.session.InamiSessionManager
import com.tanos.inami.remote.session.RemoteSessionMode
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Device selector (FOCUS §29-30, §175-177): a sheet on compact layouts, a popover on medium and
 * expanded ones. In the popover case, call it inside the Box that holds the anchor (the target chip)
 * so it opens next to it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceSelector(
    model: DeviceSelectorModel,
    layoutMode: InamiLayoutMode,
    onSelectThisDevice: () -> Unit,
    onSelectDevice: (InamiDevice) -> Unit,
    onDeviceDetails: (InamiDevice) -> Unit,
    onConnectManually: () -> Unit,
    onDismiss: () -> Unit,
    error: String? = null,
    /** Plays a paired device's library on this device instead of controlling its player (D1). */
    onPlayHere: ((InamiDevice) -> Unit)? = null,
) {
    if (!com.tanos.inami.remote.RemoteFeatures.ENABLED) return
    if (layoutMode == InamiLayoutMode.Compact) {
        ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
            DeviceSelectorContent(
                model = model,
                error = error,
                onSelectThisDevice = onSelectThisDevice,
                onSelectDevice = onSelectDevice,
                onDeviceDetails = onDeviceDetails,
                onConnectManually = onConnectManually,
                onPlayHere = onPlayHere,
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    } else {
        InamiDropdownMenu(expanded = true, onDismissRequest = onDismiss) {
            DeviceSelectorContent(
                model = model,
                error = error,
                onSelectThisDevice = onSelectThisDevice,
                onSelectDevice = onSelectDevice,
                onDeviceDetails = onDeviceDetails,
                onConnectManually = onConnectManually,
                onPlayHere = onPlayHere,
                modifier = Modifier.widthIn(min = 300.dp, max = 380.dp).padding(horizontal = 8.dp),
            )
        }
    }
}

/** The selector's sections without a container, for embedding in an existing panel. */
@Composable
fun DeviceSelectorContent(
    model: DeviceSelectorModel,
    onSelectThisDevice: () -> Unit,
    onSelectDevice: (InamiDevice) -> Unit,
    onDeviceDetails: (InamiDevice) -> Unit,
    onConnectManually: () -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    onPlayHere: ((InamiDevice) -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        SectionHeader("This device")
        DeviceRow(
            icon = Icons.Filled.Computer,
            title = model.thisDeviceName,
            subtitle = null,
            active = model.thisDeviceActive,
            playing = model.thisDevicePlaying,
            action = null,
            onClick = {
                haptic.quickClick()
                onSelectThisDevice()
            },
            onDetails = null,
        )
        if (model.nearby.isNotEmpty()) {
            SectionDivider()
            SectionHeader("Nearby")
            model.nearby.forEach { entry ->
                DeviceRow(
                    icon = platformIcon(entry.device.platform),
                    title = entry.device.displayName,
                    subtitle = entry.status,
                    active = entry.active,
                    playing = entry.playing,
                    action = entry.action,
                    onClick = {
                        haptic.quickClick()
                        onSelectDevice(entry.device)
                    },
                    onDetails = null,
                )
            }
        }
        if (model.paired.isNotEmpty()) {
            SectionDivider()
            SectionHeader("Paired")
            model.paired.forEach { entry ->
                // Tapping a device controls it; "Play here" plays its library on this device instead.
                val playHere = onPlayHere?.takeIf { entry.device.paired && !entry.playingHere }
                DeviceRow(
                    icon = platformIcon(entry.device.platform),
                    title = entry.device.displayName,
                    subtitle = entry.status,
                    active = entry.active && !entry.playingHere,
                    playing = entry.playing,
                    action = entry.action ?: if (entry.playingHere) "Control" else null,
                    onClick = {
                        haptic.quickClick()
                        onSelectDevice(entry.device)
                    },
                    onDetails = { onDeviceDetails(entry.device) },
                    secondaryAction = playHere?.let { callback -> "Play here" to { callback(entry.device) } },
                )
            }
        }
        SectionDivider()
        TextButton(
            onClick = {
                haptic.quickClick()
                onConnectManually()
            },
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Connect to another device", modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/**
 * [DeviceSelector] bound to the session manager. Every target change goes through
 * [InamiSessionManager] (FOCUS §128); the selector closes once the manager has taken the choice.
 */
@Composable
fun RemoteDeviceSelectorHost(
    sessionManager: InamiSessionManager,
    thisDeviceName: String,
    layoutMode: InamiLayoutMode,
    onDeviceDetails: (InamiDevice) -> Unit,
    onConnectManually: () -> Unit,
    onDismiss: () -> Unit,
) {
    val session by sessionManager.activeSession.collectAsStateWithLifecycle()
    val devices by sessionManager.knownDevices.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    val model = remember(thisDeviceName, session, devices) { deviceSelectorModel(thisDeviceName, session, devices) }
    // The selector closes only once the manager accepted the choice; a failed call stays visible here.
    fun choose(action: RemoteSessionAction, call: suspend () -> Unit) {
        error = null
        scope.launch {
            val failure = runSessionAction(action, call)
            error = failure
            if (failure == null) onDismiss()
        }
    }
    DeviceSelector(
        model = model,
        layoutMode = layoutMode,
        error = error,
        onSelectThisDevice = { choose(RemoteSessionAction.USE_THIS_DEVICE) { sessionManager.useLocalDevice() } },
        onSelectDevice = { device -> choose(RemoteSessionAction.CONNECT) { sessionManager.connect(device.id) } },
        onPlayHere = { device ->
            choose(RemoteSessionAction.CONNECT) { sessionManager.connect(device.id, RemoteSessionMode.PLAY_HERE) }
        },
        onDeviceDetails = { device ->
            onDismiss()
            onDeviceDetails(device)
        },
        onConnectManually = {
            onDismiss()
            onConnectManually()
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp),
    )
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun DeviceRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    active: Boolean,
    playing: Boolean,
    action: String?,
    onClick: () -> Unit,
    onDetails: (() -> Unit)?,
    secondaryAction: Pair<String, () -> Unit>? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.largeIncreased)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null || playing) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (playing) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = listOfNotNull(subtitle, "Playing".takeIf { playing }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        when {
            active -> Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Active",
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            action != null -> TextButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(action) }
        }
        secondaryAction?.let { (label, run) -> TextButton(onClick = run, shapes = ButtonDefaults.shapes()) { Text(label) } }
        if (onDetails != null) {
            InamiTooltip("Device details") {
                IconButton(onClick = onDetails, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Outlined.Info, contentDescription = "Device details", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

internal fun platformIcon(platform: String): ImageVector = when (platform.trim().uppercase()) {
    "ANDROID" -> Icons.Filled.PhoneAndroid
    "WINDOWS", "LINUX", "MACOS" -> Icons.Filled.Computer
    else -> Icons.Filled.Devices
}
