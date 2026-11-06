package com.tanos.inami.remote.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.platform.InamiLayoutMode
import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.session.InamiSessionManager
import com.tanos.inami.remote.session.RemoteSessionMode
import kotlinx.coroutines.launch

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
    /** Rows shown above the devices, e.g. the player's audio output and handover actions. */
    header: (@Composable () -> Unit)? = null,
) {
    if (layoutMode == InamiLayoutMode.Compact) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            DeviceSelectorContent(
                model = model,
                error = error,
                onSelectThisDevice = onSelectThisDevice,
                onSelectDevice = onSelectDevice,
                onDeviceDetails = onDeviceDetails,
                onConnectManually = onConnectManually,
                onPlayHere = onPlayHere,
                header = header,
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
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
                header = header,
                modifier = Modifier.widthIn(min = 320.dp, max = 400.dp).padding(horizontal = 12.dp, vertical = 4.dp),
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
    header: (@Composable () -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            "Play on",
            style = MaterialTheme.typography.headlineSmallEmphasized,
            modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
        )
        error?.let { message ->
            Surface(shape = MaterialTheme.shapes.large, color = colors.errorContainer, modifier = Modifier.padding(vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = colors.onErrorContainer)
                    Text(message, style = MaterialTheme.typography.bodyMedium, color = colors.onErrorContainer)
                }
            }
        }

        header?.invoke()
        SegmentedListHeader("This device")
        SegmentedListItem(
            index = 0,
            count = 1,
            onClick = { haptic.quickClick(); onSelectThisDevice() },
            containerColor = if (model.thisDeviceActive) colors.primaryContainer else colors.surfaceContainer,
        ) {
            DeviceTile(Icons.Filled.PhoneAndroid, active = model.thisDeviceActive)
            DeviceText(
                title = model.thisDeviceName,
                subtitle = when {
                    model.thisDeviceActive -> "In use"
                    else -> "Tap to play on this device again"
                },
                playing = model.thisDevicePlaying,
                active = model.thisDeviceActive,
            )
            if (model.thisDeviceActive) ActiveMark()
        }

        if (model.paired.isNotEmpty()) {
            SegmentedListHeader("Your devices")
            model.paired.forEachIndexed { index, entry ->
                key(entry.device.id) {
                    val active = entry.active && !entry.playingHere
                    val playHere = onPlayHere?.takeIf { entry.device.paired && !entry.playingHere && !entry.active }
                    SegmentedListItem(
                        index = index,
                        count = model.paired.size,
                        onClick = { haptic.quickClick(); onSelectDevice(entry.device) },
                        containerColor = if (entry.active) colors.primaryContainer else colors.surfaceContainer,
                        contentPadding = RowPadding,
                    ) {
                        DeviceTile(
                            if (entry.playingHere) Icons.Filled.Speaker else platformIcon(entry.device.platform),
                            active = entry.active,
                        )
                        DeviceText(entry.device.displayName, entry.status, entry.playing, entry.active)
                        when {
                            active -> ActiveMark()
                            entry.action != null -> TextButton(onClick = { haptic.quickClick(); onSelectDevice(entry.device) }, shapes = ButtonDefaults.shapes()) {
                                Text(entry.action)
                            }
                            entry.playingHere -> TextButton(onClick = { haptic.quickClick(); onSelectDevice(entry.device) }, shapes = ButtonDefaults.shapes()) {
                                Text("Control")
                            }
                            playHere != null -> TextButton(onClick = { haptic.quickClick(); playHere(entry.device) }, shapes = ButtonDefaults.shapes()) {
                                Text("Play here")
                            }
                        }
                        InamiTooltip("Details for ${entry.device.displayName}") {
                            IconButton(onClick = { haptic.quickClick(); onDeviceDetails(entry.device) }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Outlined.Info, contentDescription = "Details for ${entry.device.displayName}", tint = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        if (model.nearby.isNotEmpty()) {
            SegmentedListHeader("Nearby")
            model.nearby.forEachIndexed { index, entry ->
                key(entry.device.id) {
                    SegmentedListItem(
                        index = index,
                        count = model.nearby.size,
                        onClick = { haptic.quickClick(); onSelectDevice(entry.device) },
                        containerColor = if (entry.active) colors.primaryContainer else colors.surfaceContainer,
                        contentPadding = RowPadding,
                    ) {
                        DeviceTile(platformIcon(entry.device.platform), active = entry.active)
                        DeviceText(entry.device.displayName, RemoteUiText.platform(entry.device.platform), entry.playing, entry.active)
                        if (entry.active) {
                            ActiveMark()
                        } else {
                            FilledTonalButton(onClick = { haptic.quickClick(); onSelectDevice(entry.device) }, shapes = ButtonDefaults.shapes()) {
                                Text(entry.action ?: "Connect")
                            }
                        }
                    }
                }
            }
        }

        SegmentedListHeader("Connect to Inami")
        SegmentedListItem(index = 0, count = 1, onClick = { haptic.quickClick(); onConnectManually() }) {
            DeviceTile(Icons.Filled.Add, active = false, container = colors.tertiaryContainer, tint = colors.onTertiaryContainer)
            DeviceText(
                title = "Connect by address",
                subtitle = "For a device that doesn't show up under Nearby",
                playing = false,
                active = false,
            )
        }
        // Discovery keeps running while the sheet is open; new devices appear above as they answer.
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LoadingIndicator(Modifier.size(28.dp))
            Column(Modifier.weight(1f)) {
                Text("Looking for devices…", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Turn on sharing in Inami on the other device. Both need the same Wi-Fi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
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

/** Platform icon in a tile; the tile turns into a cookie and fills with primary for the device in use. */
@Composable
internal fun DeviceTile(
    icon: ImageVector,
    active: Boolean,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    tint: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (active) colors.primary else container, motion.effects(), label = "deviceTileFill")
    val iconTint by animateColorAsState(if (active) colors.onPrimary else tint, motion.effects(), label = "deviceTileTint")
    val shape: Shape = if (active) MaterialShapes.Cookie9Sided.toShape() else MaterialTheme.shapes.large
    Box(Modifier.size(48.dp).background(fill, shape), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DeviceText(
    title: String,
    subtitle: String?,
    playing: Boolean,
    active: Boolean,
    subtitleLines: Int = 1,
) {
    val colors = MaterialTheme.colorScheme
    val content = if (active) colors.onPrimaryContainer else colors.onSurface
    val secondary = if (active) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val line = listOfNotNull(subtitle?.takeIf { it.isNotBlank() }, "Playing".takeIf { playing }).joinToString(" · ")
        if (line.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (playing) Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(14.dp), tint = if (active) content else colors.primary)
                Text(line, style = MaterialTheme.typography.bodyMedium, color = secondary, maxLines = subtitleLines, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ActiveMark() {
    Icon(
        Icons.Filled.CheckCircle,
        contentDescription = "In use",
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(end = 8.dp).size(24.dp),
    )
}

private val RowPadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)

internal fun platformIcon(platform: String): ImageVector = when (platform.trim().uppercase()) {
    "ANDROID" -> Icons.Filled.PhoneAndroid
    "WINDOWS", "LINUX", "MACOS" -> Icons.Filled.Computer
    else -> Icons.Filled.Devices
}
