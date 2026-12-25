package com.tanos.inami.feature.library.picker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.ScanState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.ScanSource

private val ContentMaxWidth = 720.dp
private val HeroShape: Shape
    @Composable get() = cardShapes.extraLargeIncreased
private val IconTileShape: Shape
    @Composable get() = cardShapes.large

@Composable
fun FolderPickerScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibrarySourcesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val audioPermission = remember { audioLibraryPermission() }
    var audioGranted by remember { mutableStateOf(context.hasPermission(audioPermission)) }
    var audioDenied by rememberSaveable { mutableStateOf(false) }
    var pendingRemoval by remember { mutableStateOf<SourceFolder?>(null) }

    LifecycleResumeEffect(audioPermission) {
        audioGranted = context.hasPermission(audioPermission)
        viewModel.refreshAccess()
        onPauseOrDispose { }
    }
    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        viewModel.consumeMessage()
        snackbarHostState.showSnackbar(text)
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(viewModel::addFolder)
    }
    val excludePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(viewModel::excludeFolder)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        audioGranted = granted
        audioDenied = !granted
        viewModel.onAudioPermissionResult(granted)
    }
    val onAllowDeviceLibrary = {
        haptic.quickClick()
        if (audioDenied) {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } else {
            permissionLauncher.launch(audioPermission)
        }
    }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Music folders", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = {
                    Text(
                        text = sourcesSubtitle(state, audioGranted),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    InamiTooltip("Back") {
                        IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = rememberLazyListState(),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = ContentMaxWidth),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
            ) {
                item(key = "hero", contentType = "hero") {
                    LibraryScanHero(
                        state = state,
                        onRescan = {
                            haptic.quickClick()
                            viewModel.rescan(null)
                        },
                        onRescanDevice = {
                            haptic.quickClick()
                            viewModel.rescan(ScanSource.MEDIA_STORE)
                        },
                        deviceAllowed = audioGranted,
                    )
                }
                sourcesSection(
                    state = state,
                    audioGranted = audioGranted,
                    audioDenied = audioDenied,
                    onAllowDeviceLibrary = onAllowDeviceLibrary,
                    onAddFolder = {
                        haptic.quickClick()
                        folderPicker.launch(null)
                    },
                    onReconnect = { folder ->
                        haptic.quickClick()
                        folderPicker.launch(Uri.parse(folder.treeUri))
                    },
                    onRemove = { folder ->
                        haptic.quickClick()
                        pendingRemoval = folder
                    },
                )
                excludedSection(
                    ignored = state.ignored,
                    busy = state.scanning,
                    onExclude = {
                        haptic.quickClick()
                        excludePicker.launch(null)
                    },
                    onInclude = { folder ->
                        haptic.quickClick()
                        viewModel.includeFolder(folder.treeUri)
                    },
                )
                automationSection(
                    periodicScan = state.periodicScan,
                    autoRescanOnGrant = state.autoRescanOnGrant,
                    onPeriodicScanChange = {
                        haptic.toggleSwitch()
                        viewModel.setPeriodicScan(it)
                    },
                    onAutoRescanChange = {
                        haptic.toggleSwitch()
                        viewModel.setAutoRescanOnGrant(it)
                    },
                )
            }
        }
    }

    pendingRemoval?.let { folder ->
        RemoveFolderDialog(
            folder = folder,
            onConfirm = {
                haptic.quickClick()
                pendingRemoval = null
                viewModel.removeFolder(folder.treeUri)
            },
            onDismiss = { pendingRemoval = null },
        )
    }
}

@Composable
private fun LibraryScanHero(
    state: LibrarySourcesUiState,
    onRescan: () -> Unit,
    onRescanDevice: () -> Unit,
    deviceAllowed: Boolean,
) {
    val motion = InamiMotion.current
    val scan = state.scan
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HeroShape,
        color = if (scan is ScanState.Error) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        contentColor = if (scan is ScanState.Error) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        },
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                val badgeShape = MaterialShapes.Cookie9Sided.toShape()
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .background(MaterialTheme.colorScheme.primary, badgeShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.LibraryMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Column {
                    Text(
                        text = if (state.loading) "—" else "%,d".format(state.totalSongs),
                        style = MaterialTheme.typography.displayMediumEmphasized.tabularFigures(),
                    )
                    Text(
                        text = if (state.totalSongs == 1) "song in your library" else "songs in your library",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            AnimatedContent(
                targetState = scan.statusKey(),
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                label = "scanStatus",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) { key ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(scan.statusText(key), style = MaterialTheme.typography.bodyMedium)
                    if (key == ScanStatusKey.DISCOVERING) {
                        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            if (scan is ScanState.Scanning && scan.total > 0) {
                LinearWavyProgressIndicator(
                    progress = { (scan.scanned.toFloat() / scan.total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            state.audioIndex
                ?.takeIf { it.passActive && scan !is ScanState.Scanning }
                ?.let { index ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (index.running) {
                                "Measuring audio · ${index.done} of ${index.total} songs"
                            } else {
                                "Audio analysis queued · ${index.remaining} songs to measure"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (index.fraction > 0f) {
                            LinearWavyProgressIndicator(
                                progress = { index.fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRescan, enabled = !state.scanning, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Rescan all")
                }
                FilledTonalButton(
                    onClick = onRescanDevice,
                    enabled = !state.scanning && deviceAllowed,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Device only")
                }
            }
        }
    }
}

private enum class ScanStatusKey { IDLE, DISCOVERING, SCANNING, DONE, ERROR }

private fun ScanState.statusKey(): ScanStatusKey = when (this) {
    ScanState.Idle -> ScanStatusKey.IDLE
    is ScanState.Scanning -> if (total > 0) ScanStatusKey.SCANNING else ScanStatusKey.DISCOVERING
    is ScanState.Done -> ScanStatusKey.DONE
    is ScanState.Error -> ScanStatusKey.ERROR
}

private fun ScanState.statusText(key: ScanStatusKey): String = when (val scan = this) {
    ScanState.Idle -> "Up to date. New music is picked up automatically."
    is ScanState.Scanning -> if (key == ScanStatusKey.SCANNING) {
        "Scanning ${scan.scanned} of ${scan.total} files…"
    } else {
        "Looking for music files…"
    }
    is ScanState.Done -> if (scan.added == 0 && scan.updated == 0 && scan.removed == 0) {
        "Scan finished. Nothing changed."
    } else {
        "Scan finished · ${scan.added} added · ${scan.updated} updated · ${scan.removed} removed"
    }
    is ScanState.Error -> scan.message
}

private fun LazyListScope.sourcesSection(
    state: LibrarySourcesUiState,
    audioGranted: Boolean,
    audioDenied: Boolean,
    onAllowDeviceLibrary: () -> Unit,
    onAddFolder: () -> Unit,
    onReconnect: (SourceFolder) -> Unit,
    onRemove: (SourceFolder) -> Unit,
) {
    val count = state.folders.size + 2
    item(key = "sources-header", contentType = "header") {
        SegmentedListHeader("Sources", Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()))
    }
    item(key = "device-library", contentType = "row") {
        SegmentedListItem(index = 0, count = count, modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects())) {
            IconTile(Icons.Filled.PhoneAndroid, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
            RowText(
                title = "Device library",
                subtitle = if (audioGranted) {
                    "Music Android already knows about · ${songCount(state.deviceSongs)}"
                } else {
                    "Allow audio access to include music Android already indexes"
                },
                modifier = Modifier.weight(1f),
            )
            if (audioGranted) {
                Icon(
                    Icons.Filled.Verified,
                    contentDescription = "Allowed",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 12.dp),
                )
            } else {
                FilledTonalButton(onClick = onAllowDeviceLibrary, shapes = ButtonDefaults.shapes()) {
                    Text(if (audioDenied) "Settings" else "Allow")
                }
            }
        }
    }
    itemsIndexed(state.folders, key = { _, folder -> "folder:${folder.treeUri}" }, contentType = { _, _ -> "row" }) { index, folder ->
        val context = LocalContext.current
        SegmentedListItem(index = index + 1, count = count, modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects())) {
            if (folder.accessible) {
                IconTile(Icons.Filled.Folder, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
            } else {
                IconTile(Icons.Filled.LinkOff, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
            }
            RowText(
                title = folder.name,
                subtitle = folder.location,
                detail = if (folder.accessible) {
                    buildString {
                        append(songCount(folder.songCount))
                        if (folder.sizeBytes > 0L) append(" · ").append(Formatter.formatShortFileSize(context, folder.sizeBytes))
                    }
                } else {
                    "Access lost. Reconnect to keep scanning it."
                },
                detailColor = if (folder.accessible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            if (!folder.accessible) {
                FilledTonalButton(onClick = { onReconnect(folder) }, shapes = ButtonDefaults.shapes()) {
                    Text("Reconnect")
                }
            }
            InamiTooltip("Remove ${folder.name}") {
                IconButton(onClick = { onRemove(folder) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove ${folder.name}")
                }
            }
        }
    }
    item(key = "add-folder", contentType = "row") {
        SegmentedListItem(
            index = count - 1,
            count = count,
            onClick = onAddFolder,
            onClickLabel = "Add a music folder",
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
        ) {
            IconTile(Icons.Filled.CreateNewFolder, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
            RowText(
                title = "Add folder",
                subtitle = if (state.folders.isEmpty()) {
                    "Index music Android misses and let the tag editor save changes"
                } else {
                    "Pick another folder to scan"
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun LazyListScope.excludedSection(
    ignored: List<SourceFolder>,
    busy: Boolean,
    onExclude: () -> Unit,
    onInclude: (SourceFolder) -> Unit,
) {
    val count = ignored.size + 1
    item(key = "excluded-header", contentType = "header") {
        SegmentedListHeader("Excluded", Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()))
    }
    itemsIndexed(ignored, key = { _, folder -> "ignored:${folder.treeUri}" }, contentType = { _, _ -> "row" }) { index, folder ->
        SegmentedListItem(index = index, count = count, modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects())) {
            IconTile(Icons.Filled.FolderOff, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant)
            RowText(
                title = folder.name,
                subtitle = folder.location,
                modifier = Modifier.weight(1f),
            )
            InamiTooltip("Include ${folder.name} again") {
                IconButton(onClick = { onInclude(folder) }, enabled = !busy, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Restore, contentDescription = "Include ${folder.name} again")
                }
            }
        }
    }
    item(key = "exclude-folder", contentType = "row") {
        SegmentedListItem(
            index = count - 1,
            count = count,
            onClick = onExclude,
            onClickLabel = "Exclude a folder",
            modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
        ) {
            IconTile(Icons.Filled.Security, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
            RowText(
                title = "Exclude a folder",
                subtitle = if (ignored.isEmpty()) {
                    "Keep ringtones, voice notes or podcasts out of your library"
                } else {
                    "Skip another folder"
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun LazyListScope.automationSection(
    periodicScan: Boolean,
    autoRescanOnGrant: Boolean,
    onPeriodicScanChange: (Boolean) -> Unit,
    onAutoRescanChange: (Boolean) -> Unit,
) {
    item(key = "automation-header", contentType = "header") {
        SegmentedListHeader("Automatic scanning", Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()))
    }
    item(key = "periodic", contentType = "row") {
        SwitchRow(
            index = 0,
            count = 2,
            icon = Icons.Filled.Schedule,
            title = "Rescan every 12 hours",
            subtitle = "Runs in the background when the battery isn't low",
            checked = periodicScan,
            onCheckedChange = onPeriodicScanChange,
        )
    }
    item(key = "auto-rescan", contentType = "row") {
        SwitchRow(
            index = 1,
            count = 2,
            icon = Icons.Filled.Sync,
            title = "Rescan when access is granted",
            subtitle = "Scan the device library as soon as audio access is allowed in system settings",
            checked = autoRescanOnGrant,
            onCheckedChange = onAutoRescanChange,
        )
    }
}

@Composable
private fun SwitchRow(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    SegmentedListItem(
        index = index,
        count = count,
        onClick = { onCheckedChange(!checked) },
        onClickLabel = if (checked) "Turn off" else "Turn on",
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        IconTile(icon, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        RowText(title = title, subtitle = subtitle, modifier = Modifier.weight(1f))
        InamiSwitch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun IconTile(icon: ImageVector, container: Color, tint: Color) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .background(container, IconTileShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun RowText(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    detailColor: Color = MaterialTheme.colorScheme.primary,
) {
    val shownDetail = rememberLastShown(detail)
    RevealColumn(modifier, spacing = 2.dp) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        AnimatedVisibility(
            visible = detail != null,
            enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
            exit = fadeOut(InamiMotion.current.fastEffects()) + shrinkVertically(InamiMotion.current.fastSpatial()),
        ) {
            Text(
                shownDetail.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                color = detailColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RemoveFolderDialog(
    folder: SourceFolder,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null) },
        title = { Text("Remove ${folder.name}?") },
        text = {
            Text(
                buildString {
                    if (folder.songCount > 0) {
                        append(songCount(folder.songCount).replaceFirstChar(Char::uppercase))
                        append(" from this folder will leave your library. ")
                    }
                    append("Files stay on your device, and you can add the folder again any time.")
                },
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Remove")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

private fun sourcesSubtitle(state: LibrarySourcesUiState, audioGranted: Boolean): String {
    val sources = state.folders.size + if (audioGranted) 1 else 0
    return when (sources) {
        0 -> "No sources yet"
        1 -> "1 source"
        else -> "$sources sources"
    } + if (state.ignored.isNotEmpty()) " · ${state.ignored.size} excluded" else ""
}

private fun songCount(count: Int): String = if (count == 1) "1 song" else "%,d songs".format(count)

private fun audioLibraryPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

private fun android.content.Context.hasPermission(permission: String): Boolean =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
