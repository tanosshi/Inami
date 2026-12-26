@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tanos.inami.feature.shell.setup

import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.ScanState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.AudioAccess
import com.tanos.inami.feature.shell.rememberAudioAccess
import com.tanos.inami.feature.shell.remote.RemoteClientViewModel
import com.tanos.inami.feature.shell.settings.remote.AndroidRemoteSettingsViewModel
import com.tanos.inami.feature.shell.settings.remote.PairingRequestCard
import com.tanos.inami.feature.shell.settings.remote.RemoteClientSettingsController
import com.tanos.inami.feature.shell.settings.remote.RemoteHostSettingsUiState
import com.tanos.inami.feature.shell.settings.remote.RemoteSettingsText
import com.tanos.inami.feature.shell.settings.remote.SettingsConnectionFlow
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.session.RemoteSessionMode
import com.tanos.inami.remote.ui.RemotePairingPromptOwner
import com.tanos.inami.remote.ui.RemoteSessionAction
import com.tanos.inami.remote.ui.runSessionAction
import java.text.NumberFormat
import kotlinx.coroutines.launch

/** Android built into the car. Android Auto runs Inami on the phone instead, which has the phone's own setup. */
@Composable
internal fun rememberIsCar(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE) }
}

private enum class CarPane { CHOICES, PHONE, SHARE }

/** Setup for a car: one page that only asks where the music comes from. */
@Composable
internal fun CarSetup(
    onAudioPermissionGranted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SetupViewModel = hiltViewModel(),
    remote: RemoteClientViewModel = hiltViewModel(),
    host: AndroidRemoteSettingsViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val scope = rememberCoroutineScope()
    val client by remote.clientSettings.collectAsStateWithLifecycle()
    val hostState by host.state.collectAsStateWithLifecycle()
    val songCount by viewModel.songCount.collectAsStateWithLifecycle()
    val scan by viewModel.scanState.collectAsStateWithLifecycle()
    val session = client?.sessionManager?.activeSession?.collectAsStateWithLifecycle()?.value
    val phone = (session as? InamiSession.RemoteConnected)?.device?.displayName
    val audio = rememberAudioAccess(
        onAllowed = {
            haptic.successPulse()
            onAudioPermissionGranted()
        },
    )
    var opened by rememberSaveable { mutableStateOf(CarPane.CHOICES) }
    var finishing by rememberSaveable { mutableStateOf(false) }
    // A phone that asks to connect is waiting with its code on screen, so its request comes first.
    val pane = if (hostState.pendingPairing != null) CarPane.SHARE else opened

    // This page shows the request itself, so the app-wide dialog stays away.
    DisposableEffect(Unit) {
        val release = RemotePairingPromptOwner.claim()
        onDispose { release() }
    }

    fun back() {
        val manager = client?.sessionManager
        if (opened == CarPane.PHONE && (session is InamiSession.Pairing || session is InamiSession.Connecting)) {
            scope.launch { runSessionAction(RemoteSessionAction.USE_THIS_DEVICE) { manager?.useLocalDevice() } }
        }
        opened = CarPane.CHOICES
    }
    BackHandler(enabled = opened != CarPane.CHOICES) { back() }

    val heading: @Composable (Modifier) -> Unit = { CarHeading(it) }
    val panes: @Composable (Modifier) -> Unit = { paneModifier ->
        AnimatedContent(
            targetState = pane,
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally(motion.spatial()) { if (forward) it / 6 else -it / 6 } + fadeIn(motion.effects())) togetherWith
                    fadeOut(motion.fastEffects())
            },
            contentAlignment = Alignment.Center,
            label = "carPane",
            modifier = paneModifier,
        ) { shown ->
            when (shown) {
                CarPane.CHOICES -> CarColumn {
                    CarChoice(
                        index = 0,
                        icon = Icons.Rounded.PhoneAndroid,
                        title = stringResource(R.string.setup_car_phone),
                        detail = phone?.let { stringResource(R.string.setup_car_phone_connected, it) }
                            ?: stringResource(R.string.setup_car_phone_detail),
                        done = phone != null,
                        onClick = { opened = CarPane.PHONE },
                    )
                    CarChoice(
                        index = 1,
                        icon = Icons.Rounded.SettingsRemote,
                        title = stringResource(R.string.setup_car_share),
                        detail = stringResource(if (hostState.running) R.string.setup_car_share_on else R.string.setup_car_share_detail),
                        done = hostState.running,
                        onClick = {
                            if (!hostState.running) host.shareAlways(true)
                            opened = CarPane.SHARE
                        },
                    )
                    CarChoice(
                        index = 2,
                        icon = Icons.Rounded.LibraryMusic,
                        title = stringResource(R.string.setup_car_local),
                        detail = localDetail(audio, songCount, scan),
                        done = audio.allowed,
                        busy = audio.allowed && scan is ScanState.Scanning,
                        onClick = { if (audio.allowed) viewModel.rescanLibrary() else audio.ask() },
                    )
                }
                CarPane.PHONE -> CarDetail(onBack = ::back) { CarPhone(client, onDone = { opened = CarPane.CHOICES }) }
                CarPane.SHARE -> CarDetail(onBack = ::back) {
                    CarShare(
                        state = hostState,
                        onAllow = { id -> scope.launch { host.approvePairing(id) } },
                        onDeny = { id -> scope.launch { host.denyPairing(id) } },
                        onRetry = { host.shareAlways(true) },
                        onStop = {
                            host.shareAlways(false)
                            opened = CarPane.CHOICES
                        },
                    )
                }
            }
        }
    }
    val finish: @Composable (Modifier) -> Unit = { buttonModifier ->
        val ready = phone != null || hostState.running || audio.allowed
        val complete = {
            finishing = true
            haptic.successPulse()
            viewModel.completeCar()
        }
        val target = buttonModifier.heightIn(min = CarTarget)
        AnimatedContent(
            targetState = ready,
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            label = "carFinish",
        ) { filled ->
            if (filled) {
                SetupPrimaryButton(stringResource(R.string.setup_car_start), complete, target, enabled = !finishing)
            } else {
                OutlinedButton(
                    onClick = complete,
                    enabled = !finishing,
                    shapes = ButtonDefaults.shapes(),
                    modifier = target.widthIn(max = SetupContentMaxWidth).fillMaxWidth(),
                ) { Text(stringResource(R.string.setup_skip_for_now), style = MaterialTheme.typography.titleMedium) }
            }
        }
    }

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp)) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Column(Modifier.weight(0.4f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        heading(Modifier.weight(1f))
                        finish(Modifier)
                    }
                    panes(Modifier.weight(0.6f).fillMaxHeight())
                }
            } else {
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    heading(Modifier.weight(0.4f))
                    panes(Modifier.weight(0.6f))
                    finish(Modifier)
                }
            }
        }
    }
}

@Composable
private fun CarHeading(modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SetupHeroShape(
            shape = MaterialShapes.Cookie9Sided,
            size = 96.dp,
            container = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.padding(bottom = 8.dp),
        ) {
            Icon(
                Icons.Rounded.DirectionsCar,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(44.dp),
            )
        }
        Text(
            stringResource(R.string.setup_car_title),
            style = MaterialTheme.typography.displaySmallEmphasized,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.setup_car_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CarColumn(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) { content() }
    }
}

@Composable
private fun CarDetail(onBack: () -> Unit, content: @Composable () -> Unit) {
    val haptic = LocalHapticController.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalIconButton(
            onClick = {
                haptic.quickClick()
                onBack()
            },
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(CarTarget),
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.shell_back), modifier = Modifier.size(32.dp))
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

/** A row big enough to hit from the driver's seat; its badge becomes a cookie once the source is ready. */
@Composable
private fun CarChoice(
    index: Int,
    icon: ImageVector,
    title: String,
    detail: String,
    done: Boolean,
    onClick: () -> Unit,
    busy: Boolean = false,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val container by animateColorAsState(if (done) colors.primaryContainer else colors.surfaceContainerHigh, motion.effects(), label = "carChoice")
    val content by animateColorAsState(if (done) colors.onPrimaryContainer else colors.onSurface, motion.effects(), label = "carChoiceContent")
    Surface(
        onClick = {
            haptic.quickClick()
            onClick()
        },
        shape = pressMorphShape(OuterCorners.stacked(index, CAR_CHOICES), interactionSource),
        color = container,
        contentColor = content,
        interactionSource = interactionSource,
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
    ) {
        Row(
            Modifier.heightIn(min = 112.dp).padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SetupMorphBadge(selected = done, icon = icon, size = 64.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(detail, style = MaterialTheme.typography.bodyLarge)
            }
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                when {
                    busy -> LoadingIndicator(Modifier.size(40.dp))
                    done -> Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(32.dp))
                    else -> Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(32.dp))
                }
            }
        }
    }
}

@Composable
private fun CarPhone(client: RemoteClientSettingsController?, onDone: () -> Unit) {
    if (client == null) {
        CarWaiting()
        return
    }
    DisposableEffect(client) {
        client.setDiscoveryActive(true)
        // Tapping a device later, in the selector, should play here as well instead of steering the phone.
        client.playHere?.let { it.update(it.settings.value.copy(tapAction = RemoteSessionMode.PLAY_HERE)) }
        onDispose { client.setDiscoveryActive(false) }
    }
    SettingsConnectionFlow(
        sessionManager = client.sessionManager,
        initialDevice = null,
        onDone = onDone,
        modifier = Modifier.fillMaxWidth(),
        mode = RemoteSessionMode.PLAY_HERE,
    )
}

@Composable
private fun CarShare(
    state: RemoteHostSettingsUiState,
    onAllow: (String) -> Unit,
    onDeny: (String) -> Unit,
    onRetry: () -> Unit,
    onStop: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val request = state.pendingPairing
    if (request != null) {
        PairingRequestCard(request, onAllow = { onAllow(request.requestId) }, onDeny = { onDeny(request.requestId) })
        return
    }
    when {
        state.running -> {
            Text(state.settings.deviceName, style = MaterialTheme.typography.headlineMediumEmphasized)
            val address = RemoteSettingsText.addresses(state.addresses, state.port)
            if (address.isNullOrBlank()) {
                Text(stringResource(R.string.setup_car_share_no_network), style = MaterialTheme.typography.bodyLarge)
            } else {
                Text(stringResource(R.string.setup_car_share_how), style = MaterialTheme.typography.bodyLarge)
                Column {
                    Text(stringResource(R.string.setup_car_share_address), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                    Text(address, style = MaterialTheme.typography.headlineSmallEmphasized, color = colors.primary)
                }
            }
            state.pairedDevices.filterNot { it.revoked }.forEach { device ->
                Text(stringResource(R.string.setup_car_paired, device.name), style = MaterialTheme.typography.titleLargeEmphasized)
            }
            OutlinedButton(
                onClick = {
                    haptic.quickClick()
                    onStop()
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.heightIn(min = CarTarget),
            ) { Text(stringResource(R.string.setup_car_share_stop), style = MaterialTheme.typography.titleMedium) }
        }
        state.error != null -> {
            Text(stringResource(R.string.setup_car_share_failed), style = MaterialTheme.typography.headlineSmallEmphasized, color = colors.error)
            Text(state.error.orEmpty(), style = MaterialTheme.typography.bodyLarge)
            FilledTonalButton(
                onClick = {
                    haptic.quickClick()
                    onRetry()
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.heightIn(min = CarTarget),
            ) { Text(stringResource(R.string.setup_car_try_again), style = MaterialTheme.typography.titleMedium) }
        }
        else -> CarWaiting()
    }
}

@Composable
private fun CarWaiting() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LoadingIndicator(Modifier.size(48.dp))
        Text(stringResource(R.string.setup_car_share_starting), style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun localDetail(audio: AudioAccess, songCount: Int, scan: ScanState): String = when {
    !audio.allowed -> stringResource(if (audio.declined) R.string.setup_car_local_declined else R.string.setup_car_local_detail)
    songCount == 1 -> stringResource(R.string.setup_1_song_found)
    songCount > 1 -> {
        val formatter = remember { NumberFormat.getIntegerInstance() }
        stringResource(R.string.setup_songs_found, formatter.format(songCount))
    }
    scan is ScanState.Scanning -> stringResource(R.string.setup_scanning_your_music)
    scan is ScanState.Error -> stringResource(R.string.setup_the_last_scan_failed_try_again)
    else -> stringResource(R.string.setup_car_local_none)
}

private const val CAR_CHOICES = 3

/** Cars ask for touch targets of at least 76 dp. */
private val CarTarget = 76.dp
