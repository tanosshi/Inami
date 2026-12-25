package com.tanos.inami.feature.shell.headgestures

import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.component.InamiTooltip
import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Earbuds
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import com.tanos.inami.feature.shell.R
import com.tanos.inami.playback.headgesture.HeadGestureEngine
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.adaptive.supportsTwoPane
import com.tanos.inami.feature.shell.settings.SettingsGroupedColumn
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.playback.headgesture.HeadGestureSensitivity
import com.tanos.inami.playback.headgesture.HeadSync
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HeadGesturesRoute(
    onNavigateUp: () -> Unit,
    targetSettingId: String? = null,
    viewModel: HeadGesturesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val compatibility by viewModel.compatibility.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val sync by viewModel.sync.collectAsStateWithLifecycle()
    val fixRun by viewModel.fixRun.collectAsStateWithLifecycle()
    val hasSamples by viewModel.hasSamples.collectAsStateWithLifecycle()
    val device by viewModel.device.collectAsStateWithLifecycle()
    val candidates by viewModel.candidates.collectAsStateWithLifecycle()
    val teachUi by viewModel.teachUi.collectAsStateWithLifecycle()
    var sheetPresetId by rememberSaveable { mutableStateOf<String?>(null) }
    var sensitivityExpanded by rememberSaveable { mutableStateOf(SEARCH_TARGET_ITEMS[targetSettingId] == "sensitivity") }
    var firedChip by remember { mutableStateOf<HeadGestureEngine.Fired?>(null) }
    var showModels by rememberSaveable { mutableStateOf(false) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    // Read only inside the Stage's draw, so dragging never recomposes this screen.
    val sensitivityPreview = remember { mutableStateOf<Float?>(null) }
    val savedSensitivity by rememberUpdatedState(settings.sensitivity)
    val needsAttention = compatibility !is Compatibility.Live || fixRun != null
    val awaitingConnect = compatibility is Compatibility.NotConnected
    var showStatus by rememberSaveable { mutableStateOf(needsAttention && compatibility !is Compatibility.Connecting) }
    LaunchedEffect(needsAttention, fixRun != null, awaitingConnect) {
        if (!needsAttention) {
            showStatus = false
        } else if (!showStatus) {
            if (fixRun == null && !awaitingConnect) delay(STATUS_DELAY_MS)
            showStatus = true
        }
    }
    var showConnectWarning by rememberSaveable { mutableStateOf(false) }
    val warningDismissed by rememberUpdatedState(settings.connectionWarningDismissed)
    var highlightedKey by remember(targetSettingId) { mutableStateOf(SEARCH_TARGET_ITEMS[targetSettingId]) }
    val motion = InamiMotion.current
    val budsHighlight by animateFloatAsState(
        if (highlightedKey == "buds") 1f else 0f,
        motion.effects(),
        label = "headGestureBudsTarget",
    )
    val sensitivityHighlight by animateFloatAsState(
        if (highlightedKey == "sensitivity") 1f else 0f,
        motion.effects(),
        label = "headGestureSensitivityTarget",
    )
    val gesturesHighlight by animateFloatAsState(
        if (highlightedKey == "gestures") 1f else 0f,
        motion.effects(),
        label = "headGestureGesturesTarget",
    )

    LifecycleStartEffect(viewModel) {
        viewModel.onScreenStarted()
        onStopOrDispose { viewModel.onScreenStopped() }
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { haptic.successPulse() }
    }
    LaunchedEffect(viewModel) {
        viewModel.teachEvents.collect { event ->
            when (event) {
                TeachEvent.Go, TeachEvent.Bump, TeachEvent.Miss -> haptic.quickClick()
                TeachEvent.TakeKept, TeachEvent.Hit, TeachEvent.Saved -> haptic.successPulse()
                TeachEvent.TakeRejected, TeachEvent.Wrong -> haptic.elasticBounce()
            }
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.fired.collectLatest { fired ->
            firedChip = fired
            delay(FIRED_CHIP_MS)
            firedChip = null
        }
    }
    val waitingForNod = (sync as? SyncUi.Active)?.phase is HeadSync.Phase.WaitingForNod
    LaunchedEffect(waitingForNod) {
        if (waitingForNod) haptic.quickClick()
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val activity = context.findActivity()
        val canAskAgain = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && activity != null &&
            activity.shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT)
        viewModel.onPermissionResult(granted, canAskAgain)
    }
    val enableLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.refresh()
    }
    val actions = remember(viewModel, context) {
        CompatibilityActions(
            connect = {
                if (isSamsungPhone() && !warningDismissed) showConnectWarning = true else viewModel.connect()
            },
            requestPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                } else {
                    viewModel.refresh()
                }
            },
            openAppSettings = {
                context.startSafely(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            },
            enableBluetooth = {
                try {
                    enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                } catch (e: ActivityNotFoundException) {
                    context.startSafely(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                } catch (e: SecurityException) {
                    context.startSafely(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }
            },
            openBluetoothSettings = { context.startSafely(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            retry = viewModel::restartTracking,
            refreshDeviceInfo = viewModel::refreshDeviceInfo,
            showCompatibleModels = { showModels = true },
            fixIt = viewModel::fixItForMe,
            dismissFix = viewModel::dismissFixRun,
        )
    }

    val fitInUse by viewModel.fitInUse.collectAsStateWithLifecycle()
    val synced = fitInUse.synced
    val needsSync = settings.enabled && !synced
    val showSync = settings.enabled || sync !is SyncUi.Inactive
    val mood = when {
        compatibility is Compatibility.Connecting || compatibility is Compatibility.NoBuds || awaitingConnect ->
            StageMood.SEARCHING
        !compatibility.isLive -> StageMood.ERROR
        needsSync -> StageMood.NEEDS_SYNC
        else -> StageMood.LIVE
    }
    val demonstrateNod = when (val state = sync) {
        is SyncUi.Active -> state.phase is HeadSync.Phase.Settling ||
            (state.phase as? HeadSync.Phase.WaitingForNod)?.let { it.degrees < 4f } == true
        else -> compatibility.isLive && needsSync && !hasSamples
    }
    val triggerDegrees = {
        HeadGestureSensitivity.triggerDegrees(sensitivityPreview.value ?: savedSensitivity).toFloat()
    }
    val listState = rememberLazyListState()

    val activeTeach = teachUi
    AnimatedContent(
        targetState = activeTeach != null,
        transitionSpec = {
            (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.92f)) togetherWith
                (fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 1.04f))
        },
        label = "headTeach",
    ) { teaching ->
        val teach = teachUi
        if (teaching && teach != null) {
            HeadTeachScreen(
                ui = teach,
                sync = sync,
                pose = viewModel.pose,
                angles = viewModel.angles,
                triggerDegrees = triggerDegrees,
                actions = remember(viewModel) {
                    TeachActions(
                        close = viewModel::closeTeach,
                        pick = viewModel::pickMotion,
                        confirmPick = viewModel::confirmPick,
                        redoTake = viewModel::redoTake,
                        recordAgain = viewModel::recordAgain,
                        retest = viewModel::retest,
                        continueAfterTest = viewModel::continueAfterTest,
                        chooseAction = viewModel::chooseTeachAction,
                        save = viewModel::saveNewGesture,
                        recenter = viewModel::recenter,
                    )
                },
            )
        } else {
            val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
            val twoPane = supportsTwoPane() || LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
            Scaffold(
                modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                topBar = {
                    LargeFlexibleTopAppBar(
                        title = { Text(stringResource(R.string.shell_head_gestures), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        subtitle = { Text(compatibility.subtitle(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        navigationIcon = {
                            InamiTooltip(stringResource(R.string.shell_back)) {
                                IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.shell_back))
                                }
                            }
                        },
                        scrollBehavior = scrollBehavior,
                    )
                },
            ) { padding ->
                if (compatibility == Compatibility.NoHardware) {
                    Unavailable(Modifier.padding(padding))
                    return@Scaffold
                }
                val stage: @Composable (Modifier) -> Unit = { stageModifier ->
                    Box(stageModifier) {
                        HeadStage(
                            pose = viewModel.pose,
                            angles = viewModel.angles,
                            mood = mood,
                            demo = StageDemo.NOD.takeIf { demonstrateNod },
                            triggerDegrees = triggerDegrees,
                            onRecenter = viewModel::recenter,
                            modifier = Modifier.fillMaxSize(),
                        )
                        FiredChip(firedChip, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
                    }
                }
                val details: LazyListScope.() -> Unit = {
                    if (showStatus) {
                        item(key = "compatibility") {
                            HeadCompatibilityCard(
                                compatibility,
                                fixRun,
                                viewModel.pose,
                                actions,
                                Modifier.animateItem(
                                    fadeInSpec = motion.effects(),
                                    placementSpec = motion.spatial(),
                                    fadeOutSpec = motion.fastEffects(),
                                ),
                            )
                        }
                    }
                    if (showSync) {
                        item(key = "sync") {
                            HeadSyncCard(
                                modifier = Modifier.animateItem(
                                    fadeInSpec = motion.effects(),
                                    placementSpec = motion.spatial(),
                                    fadeOutSpec = motion.fastEffects(),
                                ),
                                sync = sync,
                                fit = fitInUse,
                                live = compatibility.isLive,
                                onStart = viewModel::startSync,
                                onCancel = viewModel::cancelSync,
                                onDismissDone = viewModel::dismissSyncDone,
                            )
                        }
                    }
                    item(key = "gestures") {
                        HeadGesturesSection(
                            settings = settings,
                            hasBuds = device != null,
                            canRecord = compatibility.isLive,
                            onToggleEnabled = viewModel::setGesturesEnabled,
                            onOpenPreset = { sheetPresetId = it.id },
                            onTogglePreset = { preset, on -> viewModel.setPresetEnabled(preset.id, on) },
                            onToggleVibrate = viewModel::setVibrateOnGesture,
                            onRecord = { viewModel.startTeach(TeachMode.NEW, null) },
                            onRestoreDefaults = viewModel::restoreDefaults,
                            modifier = Modifier
                                .animateItem(fadeInSpec = null, placementSpec = motion.spatial(), fadeOutSpec = null)
                                .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = gesturesHighlight), MaterialTheme.shapes.extraLarge),
                        )
                    }
                    item(key = "sensitivity") {
                        HeadSensitivityCard(
                            sensitivity = settings.sensitivity,
                            expanded = sensitivityExpanded,
                            onExpandedChange = { sensitivityExpanded = it },
                            snapCheck = settings.snapCheck,
                            onSnapCheckChange = viewModel::setSnapCheck,
                            moveTime = settings.moveTime,
                            onMoveTimeCommit = viewModel::setMoveTime,
                            onPreview = { sensitivityPreview.value = it },
                            onCommit = viewModel::setSensitivity,
                            modifier = Modifier
                                .animateItem(fadeInSpec = null, placementSpec = motion.spatial(), fadeOutSpec = null)
                                .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = sensitivityHighlight), MaterialTheme.shapes.extraLarge),
                        )
                    }
                    item(key = "buds") {
                        SettingsGroupedColumn(
                            Modifier.animateItem(fadeInSpec = null, placementSpec = motion.spatial(), fadeOutSpec = null).border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = budsHighlight), MaterialTheme.shapes.extraLarge),
                        ) {
                            SettingsSubheader(stringResource(R.string.head_your_buds))
                            SettingsNavigationRow(
                                icon = Icons.Filled.Earbuds,
                                title = device?.name ?: settings.budsName ?: stringResource(R.string.head_no_buds_found),
                                subtitle = when {
                                    device == null -> stringResource(R.string.head_pair_galaxy_buds_in_bluetooth_settings)
                                    candidates.size > 1 -> stringResource(R.string.head_tap_to_choose_other_buds)
                                    device?.advertisesService == true -> stringResource(R.string.head_shares_head_tracking)
                                    else -> stringResource(R.string.head_head_tracking_not_confirmed_yet)
                                },
                                enabled = candidates.size > 1,
                                onClick = { showPicker = true },
                            )
                            if (settings.enabled) {
                                SettingsNavigationRow(
                                    icon = Icons.Filled.SwapVert,
                                    title = stringResource(R.string.head_re_sync_now),
                                    subtitle = if (compatibility.isLive) stringResource(R.string.head_look_ahead_nod_once) else stringResource(R.string.head_available_once_head_tracking_is_live),
                                    enabled = compatibility.isLive,
                                    onClick = viewModel::startSync,
                                )
                            }
                            if (isSamsungPhone()) {
                                SettingsNavigationRow(
                                    icon = Icons.Filled.GraphicEq,
                                    title = stringResource(R.string.head_sound_quality_and_effects),
                                    subtitle = stringResource(R.string.head_keep_dolby_atmos_off_and_eq_on),
                                    onClick = { openSoundEffectsSettings(context) },
                                )
                            }
                            SettingsNavigationRow(
                                icon = Icons.Filled.IosShare,
                                title = stringResource(R.string.head_share_diagnostics),
                                subtitle = stringResource(R.string.head_raw_buds_data_for_bug_reports),
                                onClick = {
                                    scope.launch { shareHeadTrackingLog(context, viewModel.rawFrameLog()) }
                                },
                            )
                        }
                    }
                }

                LaunchedEffect(targetSettingId) {
                    val key = highlightedKey ?: return@LaunchedEffect
                    val order = listOfNotNull(
                        "stage".takeIf { !twoPane },
                        "compatibility".takeIf { showStatus },
                        "sync".takeIf { showSync },
                        "gestures",
                        "sensitivity",
                        "buds",
                    )
                    listState.animateScrollToItem(order.indexOf(key).coerceAtLeast(0))
                    delay(SEARCH_HIGHLIGHT_MS)
                    highlightedKey = null
                }
                if (twoPane) {
                    Row(Modifier.fillMaxSize().padding(padding)) {
                        stage(Modifier.weight(1f).fillMaxHeight().padding(16.dp))
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            content = details,
                        )
                    }
                } else {
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        val stageHeight = (LocalConfiguration.current.screenHeightDp * 0.45f).dp
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            item(key = "stage") { stage(Modifier.fillMaxWidth().height(stageHeight.coerceAtLeast(280.dp))) }
                            details()
                        }
                    }
                }
            }
        }
    }

    val sheetPreset = settings.gestures.firstOrNull { it.id == sheetPresetId }
    if (sheetPreset != null && teachUi == null) {
        PresetSheet(
            preset = sheetPreset,
            sensitivity = settings.sensitivity,
            live = compatibility.isLive,
            pose = viewModel.pose,
            angles = viewModel.angles,
            onTry = {
                sheetPresetId = null
                viewModel.startTeach(TeachMode.TRY, sheetPreset)
            },
            onAddScans = {
                sheetPresetId = null
                viewModel.startTeach(TeachMode.MORE_SCANS, sheetPreset)
            },
            onAction = { viewModel.setPresetAction(sheetPreset.id, it) },
            onToggle = { viewModel.setPresetEnabled(sheetPreset.id, it) },
            onDelete = {
                sheetPresetId = null
                viewModel.deletePreset(sheetPreset.id)
            },
            onDismiss = { sheetPresetId = null },
        )
    }
    if (showModels) CompatibleModelsSheet(onDismiss = { showModels = false })
    if (showConnectWarning) {
        ConnectWarningDialog(
            onOpenSoundSettings = { openSoundEffectsSettings(context) },
            onConnect = { dontShowAgain ->
                haptic.quickClick()
                if (dontShowAgain) viewModel.dismissConnectionWarning()
                showConnectWarning = false
                viewModel.connect()
            },
            onDismiss = { showConnectWarning = false },
        )
    }
    if (showPicker) {
        BudsPickerDialog(
            candidates = candidates,
            selected = device,
            onSelect = { picked ->
                haptic.quickClick()
                viewModel.selectDevice(picked)
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }
}

private val SEARCH_TARGET_ITEMS = mapOf(
    "HEAD_GESTURE_SENSITIVITY" to "sensitivity",
    "HEAD_GESTURE_RESYNC" to "buds",
    "HEAD_GESTURE_DIAGNOSTICS" to "buds",
    "HEAD_GESTURE_PRESETS" to "gestures",
)
private const val FIRED_CHIP_MS = 1_800L
private const val SEARCH_HIGHLIGHT_MS = 2_400L
private const val STATUS_DELAY_MS = 2_000L

private fun Compatibility.subtitle(): String = when (this) {
    is Compatibility.Live -> "Listening to ${device.name}"
    is Compatibility.Patchy -> "Listening to ${device.name}, signal patchy"
    is Compatibility.OneBud -> "Listening to ${device.name} with one bud"
    is Compatibility.Connecting -> if (reconnecting) "Reconnecting…" else "Connecting to ${device.name}…"
    Compatibility.NoBuds -> "Buds not connected"
    is Compatibility.NotConnected -> "Not connected"
    Compatibility.BluetoothOff -> "Bluetooth is off"
    is Compatibility.PermissionMissing -> "Needs Nearby devices"
    is Compatibility.Unsupported -> "No head tracking from ${device.name}"
    is Compatibility.Busy -> "Buds busy"
    is Compatibility.NoData -> "Waiting for movement"
    is Compatibility.SensorStuck -> "Motion sensor stuck"
    Compatibility.NoHardware -> "Not available on this device"
}

/** Springs up over the head when the playback engine recognises a gesture. */
@Composable
private fun FiredChip(fired: HeadGestureEngine.Fired?, modifier: Modifier) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    AnimatedContent(
        targetState = fired,
        transitionSpec = {
            (scaleIn(motion.tuned(dampingRatio = 0.45f, stiffness = 500f), initialScale = 0.6f) + fadeIn(motion.fastEffects())) togetherWith
                fadeOut(motion.fastEffects())
        },
        label = "firedChip",
        modifier = modifier,
    ) { shown ->
        if (shown == null) {
            Box(Modifier.size(1.dp))
        } else {
            Row(
                Modifier
                    .background(colors.tertiary, RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(shown.preset.action.icon, contentDescription = null, tint = colors.onTertiary, modifier = Modifier.size(18.dp))
                Text(
                    if (shown.executed) shown.preset.action.label else "${shown.preset.name} recognised",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onTertiary,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Unavailable(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(96.dp).background(colors.surfaceContainerHighest, MaterialShapes.Puffy.toShape()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.BluetoothDisabled, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(40.dp))
        }
        Text(stringResource(R.string.head_this_device_cant_talk_to_earbuds), style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.head_head_gestures_read_motion_from_galaxy),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun Context.startSafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
