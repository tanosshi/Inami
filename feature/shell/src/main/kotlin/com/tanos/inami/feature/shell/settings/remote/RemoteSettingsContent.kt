package com.tanos.inami.feature.shell.settings.remote

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.graphics.shapes.Morph
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.feature.shell.settings.LocalSettingsSearchTargetTitle
import com.tanos.inami.feature.shell.settings.SettingsGroupedColumn
import com.tanos.inami.feature.shell.settings.SettingsIconTile
import com.tanos.inami.feature.shell.settings.SettingsItemRole
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsNote
import com.tanos.inami.feature.shell.settings.SettingsRowIcon
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.rememberSettingsCardSurface
import com.tanos.inami.feature.shell.settings.settingsCardSurface
import com.tanos.inami.feature.shell.settings.settingsRole
import com.tanos.inami.feature.shell.setup.MorphShape
import com.tanos.inami.platform.InamiLayoutMode
import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.session.RemoteSessionMode
import com.tanos.inami.remote.ui.RemoteDeviceDetailHost
import com.tanos.inami.remote.ui.RemoteUiText
import com.tanos.inami.remote.ui.deviceSelectorModel
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The Remote settings page (FOCUS §125-126, D13). A status card on top, then one of two panes:
 * "Use other devices" (control or play from them) and "Share this device" (let them control this one).
 * A side whose controller is null says it is not available instead of pretending.
 */
@Composable
fun RemoteSettingsContent(
    client: RemoteClientSettingsController?,
    host: RemoteHostSettingsController?,
    layoutMode: InamiLayoutMode,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val searchTarget = LocalSettingsSearchTargetTitle.current
    var pane by rememberSaveable {
        mutableStateOf(RemotePane.forSearchTarget(searchTarget) ?: if (client == null && host != null) RemotePane.SHARE else RemotePane.USE)
    }
    LaunchedEffect(searchTarget) { RemotePane.forSearchTarget(searchTarget)?.let { pane = it } }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        RemoteStatusCard(client = client, host = host, onOpenPane = { pane = it })
        InamiConnectedChoiceGroup(
            options = RemotePane.entries,
            selected = pane,
            onSelect = { pane = it },
            label = { it.label },
            icon = { it.icon },
            modifier = Modifier.fillMaxWidth(),
        )
        AnimatedContent(
            targetState = pane,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                (slideInHorizontally(motion.spatial()) { width -> if (forward) width / 6 else -width / 6 } + fadeIn(motion.effects()))
                    .togetherWith(slideOutHorizontally(motion.spatial()) { width -> if (forward) -width / 6 else width / 6 } + fadeOut(motion.fastEffects()))
                    .using(SizeTransform(clip = false))
            },
            label = "remoteSettingsPane",
        ) { target ->
            SettingsGroupedColumn {
                when (target) {
                    RemotePane.USE -> if (client == null) RemoteUnavailable(RemotePane.USE) else RemoteClientPane(client, layoutMode)
                    RemotePane.SHARE -> if (host == null) RemoteUnavailable(RemotePane.SHARE) else RemoteHostPane(host)
                }
            }
        }
    }
}

internal enum class RemotePane(val label: String, val icon: ImageVector) {
    USE("Use other devices", Icons.Filled.SettingsRemote),
    SHARE("Share this device", Icons.Filled.WifiTethering),
    ;

    companion object {
        private val SHARE_TITLES = setOf(
            "Remote access", "Paired devices", "Sharing", "Audio", "Require approval for new devices",
        )
        private val USE_TITLES = setOf(
            "Control other devices", "Reconnect automatically", "Playing other libraries here",
            "Saved songs", "Online matches", "Report plays",
        )

        fun forSearchTarget(title: String?): RemotePane? = when (title) {
            null -> null
            in SHARE_TITLES -> SHARE
            in USE_TITLES -> USE
            else -> null
        }
    }
}

/** The one hero on this page: what this device is doing right now, with the single most useful next step. */
@Composable
private fun RemoteStatusCard(
    client: RemoteClientSettingsController?,
    host: RemoteHostSettingsController?,
    onOpenPane: (RemotePane) -> Unit,
) {
    val session = client?.sessionManager?.activeSession?.collectAsStateWithLifecycle()?.value
    val hostState = host?.state?.collectAsStateWithLifecycle()?.value
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticController.current
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun perform(failure: String, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = failure
            } finally {
                busy = false
            }
        }
    }

    val remote = session as? InamiSession.Remote
    val sharing = hostState?.settings?.enabled == true && hostState.running
    val active = remote is InamiSession.RemoteConnected || sharing
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val container by animateColorAsState(
        if (active) colors.primaryContainer else colors.surfaceContainerHigh,
        motion.effects(),
        label = "remoteStatusContainer",
    )
    val content = if (active) colors.onPrimaryContainer else colors.onSurface

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .drawBehind { drawRect(container) }
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            RemoteStatusShape(
                active = active,
                icon = when {
                    remote?.mode == RemoteSessionMode.PLAY_HERE -> Icons.Filled.Speaker
                    remote != null -> Icons.Filled.SettingsRemote
                    sharing -> Icons.Filled.WifiTethering
                    else -> Icons.Filled.PhoneAndroid
                },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    RemoteSettingsText.statusTitle(remote, sharing),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = content,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    RemoteSettingsText.statusSubtitle(hostState, hostAvailable = host != null),
                    style = MaterialTheme.typography.bodyMedium,
                    color = content.copy(alpha = 0.8f),
                )
            }
        }
        val manager = client?.sessionManager
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (remote != null && manager != null) {
                FilledTonalButton(
                    onClick = { haptic.quickClick(); perform("Couldn't switch back. Try again") { manager.useLocalDevice() } },
                    enabled = !busy,
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Use this device") }
            }
            if (host != null && hostState?.settings?.enabled == false) {
                Button(
                    onClick = {
                        haptic.successPulse()
                        onOpenPane(RemotePane.SHARE)
                        perform("Couldn't turn on sharing. Try again") {
                            host.updateSettings(host.state.value.settings.copy(enabled = true))
                        }
                    },
                    enabled = !busy,
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Turn on sharing") }
            }
        }
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error) }
    }
}

/** Circle while idle, nine-sided cookie while connected or sharing; the morph runs on a spatial spring at draw time. */
@Composable
private fun RemoteStatusShape(active: Boolean, icon: ImageVector) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val progress by animateFloatAsState(if (active) 1f else 0f, motion.spatial(), label = "remoteStatusMorph")
    val fill by animateColorAsState(if (active) colors.primary else colors.secondaryContainer, motion.effects(), label = "remoteStatusFill")
    val tint by animateColorAsState(if (active) colors.onPrimary else colors.onSecondaryContainer, motion.effects(), label = "remoteStatusTint")
    Box(
        modifier = Modifier
            .size(64.dp)
            .graphicsLayer {
                shape = MorphShape(morph, progress.coerceIn(0f, 1f))
                clip = true
            }
            .drawBehind { drawRect(fill) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun RemoteClientPane(client: RemoteClientSettingsController, layoutMode: InamiLayoutMode) {
    val manager = client.sessionManager
    val session by manager.activeSession.collectAsStateWithLifecycle()
    val devices by manager.knownDevices.collectAsStateWithLifecycle()
    val restoreLast by client.restoreLastDevice.collectAsStateWithLifecycle()
    val reconnect by client.reconnectAutomatically.collectAsStateWithLifecycle()
    val deviceControls = com.tanos.inami.app.LocalDeviceControls.current
    var detailsFor by remember { mutableStateOf<String?>(null) }
    var connecting by remember { mutableStateOf(false) }
    var initialDevice by remember { mutableStateOf<InamiDevice?>(null) }
    DisposableEffect(client) {
        client.setDiscoveryActive(true)
        onDispose { client.setDiscoveryActive(false) }
    }
    val model = remember(client.thisDeviceName, session, devices) { deviceSelectorModel(client.thisDeviceName, session, devices) }
    fun connect(device: InamiDevice?) {
        if (deviceControls != null) { deviceControls.connect(device); return }
        initialDevice = device
        connecting = true
    }

    SettingsSubheader("Paired devices")
    if (model.paired.isEmpty()) {
        SettingsNote("No paired devices yet. Pick one under Nearby, or add it by its address.")
    }
    model.paired.forEach { entry ->
        key(entry.device.id) {
            RemoteDeviceRow(
                name = entry.device.displayName,
                platform = entry.device.platform,
                status = listOfNotNull(entry.status, "In use".takeIf { entry.active }, "Playing".takeIf { entry.playing })
                    .joinToString(" · "),
                active = entry.active,
                onClick = { detailsFor = entry.device.id },
            ) {
                if (!entry.active) {
                    FilledTonalButton(onClick = { connect(entry.device) }, shapes = ButtonDefaults.shapes()) {
                        Text(entry.action ?: "Connect")
                    }
                }
                DetailsButton(entry.device.displayName) { detailsFor = entry.device.id }
            }
        }
    }

    SettingsSubheader("Nearby")
    if (model.nearby.isEmpty()) SearchingRow()
    model.nearby.forEach { entry ->
        key(entry.device.id) {
            RemoteDeviceRow(
                name = entry.device.displayName,
                platform = entry.device.platform,
                status = RemoteUiText.platform(entry.device.platform),
                active = false,
                onClick = { connect(entry.device) },
            ) {
                FilledTonalButton(onClick = { connect(entry.device) }, shapes = ButtonDefaults.shapes()) {
                    Text(entry.action ?: "Pair")
                }
            }
        }
    }
    SettingsNavigationRow(
        icon = Icons.Filled.Add,
        title = "Add by address",
        subtitle = "For a device that doesn't show up, e.g. 192.168.1.20:3001",
        onClick = { connect(null) },
        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
    )

    SettingsSubheader("Connection")
    SwitchRow(
        title = "Reconnect when Inami starts",
        subtitle = "Go back to the last device you used",
        checked = restoreLast,
        onCheckedChange = { client.setRestoreLastDevice(it) },
        icon = Icons.Filled.Restore,
    )
    SwitchRow(
        title = "Reconnect automatically",
        subtitle = "Keep trying when the connection drops",
        checked = reconnect,
        onCheckedChange = { client.setReconnectAutomatically(it) },
        icon = Icons.Filled.Sync,
    )

    client.playHere?.let { PlayHereSettingsSection(it) }

    detailsFor?.let { id ->
        RemoteDeviceDetailHost(sessionManager = manager, deviceId = id, layoutMode = layoutMode, onDismiss = { detailsFor = null })
    }
    if (connecting) {
        Dialog(onDismissRequest = { connecting = false }) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                SettingsConnectionFlow(
                    sessionManager = manager,
                    initialDevice = initialDevice,
                    onDone = { connecting = false },
                    modifier = Modifier
                        .widthIn(min = 320.dp, max = 460.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                )
            }
        }
    }
}

@Composable
private fun SearchingRow() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(40.dp)) }
        Column(Modifier.weight(1f)) {
            Text("Looking for devices…", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Open Inami on the other device and turn on sharing there. Both need the same Wi-Fi.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RemoteUnavailable(pane: RemotePane) {
    SettingsNote(
        when (pane) {
            RemotePane.USE -> "Using other devices isn't available on this device yet."
            RemotePane.SHARE -> "Sharing this device isn't available here yet."
        },
    )
}

/** A device as a full-bleed card row: platform tile, name and status, then its actions. */
@Composable
internal fun RemoteDeviceRow(
    name: String,
    platform: String,
    status: String,
    active: Boolean,
    onClick: (() -> Unit)?,
    statusColor: Color = Color.Unspecified,
    dimmed: Boolean = false,
    trailing: @Composable RowScope.() -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val surface = rememberSettingsCardSurface()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, colors.surfaceContainer, RectangleShape)
            .clickable(
                interactionSource = surface.interactionSource,
                indication = LocalIndication.current,
                enabled = onClick != null,
            ) {
                haptic.quickClick()
                onClick?.invoke()
            }
            .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.alpha(if (dimmed) 0.5f else 1f)) {
            SettingsIconTile(
                icon = platformIcon(platform),
                container = if (active) colors.primary else colors.secondaryContainer,
                tint = if (active) colors.onPrimary else colors.onSecondaryContainer,
            )
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (status.isNotEmpty()) {
                Text(
                    status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when {
                        statusColor != Color.Unspecified -> statusColor
                        active -> colors.primary
                        else -> colors.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

@Composable
private fun DetailsButton(name: String, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    InamiTooltip("Details for $name") {
        IconButton(onClick = { haptic.quickClick(); onClick() }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Outlined.Info, contentDescription = "Details for $name")
        }
    }
}

/** Same look as a [SwitchRow], ending in an edit button instead of a switch. */
@Composable
internal fun RemoteValueRow(
    title: String,
    value: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val haptic = LocalHapticController.current
    val surface = rememberSettingsCardSurface()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, MaterialTheme.colorScheme.surfaceContainer, RectangleShape)
            .clickable(
                interactionSource = surface.interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
            ) {
                haptic.quickClick()
                onClick()
            }
            .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp)
            .alpha(if (enabled) 1f else 0.38f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsRowIcon(title = title, icon = icon, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            Icons.Filled.Edit,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp),
        )
    }
}

/** A labelled block inside a card, for controls that are neither a switch nor a single value. */
@Composable
internal fun RemoteCardBlock(
    title: String,
    subtitle: String,
    icon: ImageVector,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth().settingsRole(SettingsItemRole.CARD), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsRowIcon(title = title, icon = icon)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        content()
    }
}

internal fun platformIcon(platform: String): ImageVector = when (platform.trim().uppercase()) {
    "ANDROID" -> Icons.Filled.PhoneAndroid
    "WINDOWS", "LINUX", "MACOS" -> Icons.Filled.Computer
    else -> Icons.Filled.Devices
}

@Composable
internal fun rememberMinuteClock(): Long {
    val now by produceState(Clock.System.now().toEpochMilliseconds()) {
        while (true) {
            delay(CLOCK_TICK_MS)
            value = Clock.System.now().toEpochMilliseconds()
        }
    }
    return now
}


private const val CLOCK_TICK_MS = 30_000L
