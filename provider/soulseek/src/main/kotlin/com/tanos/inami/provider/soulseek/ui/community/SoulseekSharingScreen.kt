package com.tanos.inami.provider.soulseek.ui.community

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.MetricChip
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.provider.soulseek.network.soulseek.PortStatus
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekUpload
import com.tanos.inami.provider.soulseek.network.soulseek.UploadPhase
import com.tanos.inami.provider.soulseek.presence.PresencePhase
import com.tanos.inami.provider.soulseek.share.SharePhase
import com.tanos.inami.provider.soulseek.share.ShareQuality
import com.tanos.inami.provider.soulseek.share.ShareState

private val SPEED_OPTIONS = listOf(256, 512, 1024, 0)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekSharingScreen(
    onNavigateUp: () -> Unit,
    onOpenSongs: () -> Unit,
    viewModel: SoulseekSharingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbar = remember { SnackbarHostState() }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addFolder(uri)
    }
    val openPicker = {
        haptic.quickClick()
        runCatching { pickFolder.launch(null) }
        Unit
    }
    LaunchedEffect(error) {
        val message = error ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        viewModel.consumeError()
    }
    var wasUnlocked by remember { mutableStateOf<Boolean?>(null) }
    val unlocked = state.config.sharingEnabled && state.share.meetsMinimum
    LaunchedEffect(unlocked) {
        if (wasUnlocked == false && unlocked) haptic.successPulse()
        wasUnlocked = unlocked
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Sharing", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = { Text("What you give back to Soulseek", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(onNavigateUp) },
                actions = {
                    InamiTooltip("Count again") {
                        IconButton(
                            onClick = {
                                haptic.quickClick()
                                viewModel.rescan()
                            },
                            enabled = state.config.hasSources && state.share.phase != SharePhase.SCANNING,
                            shapes = IconButtonDefaults.shapes(),
                        ) { Icon(Icons.Rounded.Refresh, contentDescription = "Count again") }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = CommunityContentMaxWidth),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
            ) {
                item(key = "hero", contentType = "hero") {
                    ShareHero(
                        share = state.share,
                        sharingOn = state.config.sharingEnabled,
                        phase = state.phase,
                        onAddFolder = openPicker,
                        onResume = { viewModel.setSharingEnabled(true) },
                        onReclaim = viewModel::reclaim,
                    )
                }
                foldersSection(state, onAddFolder = openPicker, onOpenSongs = onOpenSongs, viewModel = viewModel)
                if (state.share.preview.isNotEmpty() && state.share.phase == SharePhase.READY) {
                    item(key = "previewHeader", contentType = "header") { SegmentedListHeader("What others see") }
                    item(key = "preview", contentType = "preview") { SharePreview(state.share) }
                }
                uploadsSection(state.uploads)
                limitsSection(state, viewModel)
                networkSection(state)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShareHero(
    share: ShareState,
    sharingOn: Boolean,
    phase: PresencePhase,
    onAddFolder: () -> Unit,
    onResume: () -> Unit,
    onReclaim: () -> Unit,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val unlocked = sharingOn && share.meetsMinimum
    val container by animateColorAsState(
        if (unlocked) colors.primaryContainer else colors.surfaceContainerHigh,
        motion.slowEffects(),
        label = "shareHeroFill",
    )
    val content = if (unlocked) colors.onPrimaryContainer else colors.onSurface
    val shownFiles by animateIntAsState(share.files, motion.slowSpatial(), label = "sharedCount")
    val corner by animateDpAsState(if (unlocked) 48.dp else 12.dp, motion.slowSpatial(), label = "heroTension")
    Surface(
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(topStart = 48.dp, topEnd = corner, bottomStart = 48.dp, bottomEnd = 48.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ShapeBadge(
                    shape = presenceShape(phase, unlocked),
                    container = if (unlocked) colors.primary else colors.surfaceContainerHighest,
                    size = 56.dp,
                ) {
                    when {
                        share.phase == SharePhase.SCANNING -> LoadingIndicator(Modifier.size(48.dp))
                        unlocked -> Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = colors.onPrimary)
                        !sharingOn -> Icon(Icons.Rounded.PauseCircle, contentDescription = null)
                        else -> Icon(Icons.Rounded.Lock, contentDescription = null)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        formatCount(shownFiles),
                        style = MaterialTheme.typography.displayMediumEmphasized.tabularFigures(),
                        modifier = Modifier.semantics { contentDescription = "${share.files} files shared" },
                    )
                    Text(
                        if (share.files == 1) "file shared" else "files shared",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            Text(
                heroLine(share, sharingOn, phase),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            AnimatedVisibility(
                visible = !share.meetsMinimum && share.phase != SharePhase.SCANNING,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                val progress by animateFloatAsState(
                    share.files / ShareState.MIN_SHARED_FILES.toFloat(),
                    motion.effects(),
                    label = "unlockProgress",
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearWavyProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "${share.files.coerceAtMost(ShareState.MIN_SHARED_FILES)} of ${ShareState.MIN_SHARED_FILES} to unlock " +
                            "search, streaming and downloads",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            val haptic = LocalHapticController.current
            when {
                phase == PresencePhase.ELSEWHERE -> FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
                        onReclaim()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Smartphone, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text("Use this phone", modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
                !sharingOn -> Button(onClick = { haptic.toggleSwitch(); onResume() }, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text("Resume sharing", modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
                !share.meetsMinimum -> Button(
                    onClick = onAddFolder,
                    enabled = share.phase != SharePhase.SCANNING,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text("Share a music folder", modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
            }
        }
    }
}

private fun heroLine(share: ShareState, sharingOn: Boolean, phase: PresencePhase): String = when {
    phase == PresencePhase.ELSEWHERE ->
        "This account signed in on another device, so Inami stepped aside. Sharing resumes here when you choose."
    !sharingOn -> "Sharing is paused. Soulseek stays locked until it is back on."
    share.phase == SharePhase.SCANNING -> "Counting the music in your folders" +
        if (share.scanned > 0) " (${formatCount(share.scanned)} so far)" else ""
    share.phase == SharePhase.ERROR -> share.error ?: "Couldn't read your folders. Pick them again."
    share.phase == SharePhase.NO_SOURCES ->
        "Soulseek works because everyone shares. Pick a music folder and others can browse and download from it."
    !share.meetsMinimum && share.skipped > 0 ->
        "${formatCount(share.skipped)} files were below the quality bar. Soulseek unlocks at ${ShareState.MIN_SHARED_FILES} " +
            "lossless or high-bitrate files."
    !share.meetsMinimum -> "Share a few more songs. Soulseek unlocks at ${ShareState.MIN_SHARED_FILES} files."
    phase == PresencePhase.ONLINE -> "Online. Others can find and download your music now."
    else -> "Others can download from you while Inami is open, or always with Stay online below."
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.foldersSection(
    state: SharingUiState,
    onAddFolder: () -> Unit,
    onOpenSongs: () -> Unit,
    viewModel: SoulseekSharingViewModel,
) {
    val folders = state.config.folders
    val unreadable = state.share.unreadable
    val songs = state.share.phase == SharePhase.READY && (state.share.files + state.share.skipped + state.share.excluded) > 0
    val count = folders.size + if (songs) 3 else 2
    item(key = "foldersHeader", contentType = "header") { SegmentedListHeader("Shared folders") }
    itemsIndexed(folders, key = { _, folder -> "folder:${folder.treeUri}" }, contentType = { _, _ -> "row" }) { index, folder ->
        val lost = folder.label in unreadable
        val haptic = LocalHapticController.current
        SegmentedListItem(
            index = index,
            count = count,
            modifier = Modifier.animateItem(
                fadeInSpec = InamiMotion.current.effects(),
                placementSpec = InamiMotion.current.spatial(),
                fadeOutSpec = InamiMotion.current.effects(),
            ),
        ) {
            ShapeBadge(
                MaterialShapes.Square.toShape(),
                if (lost) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Icon(
                    if (lost) Icons.Rounded.FolderOff else Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = if (lost) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            RowTexts(
                folder.label,
                if (lost) "Inami lost access. Remove it and pick it again." else "Peers see it as \"${folder.label}\"",
                Modifier.weight(1f),
                supportingColor = if (lost) MaterialTheme.colorScheme.error else null,
            )
            InamiTooltip("Stop sharing ${folder.label}") {
                IconButton(
                    onClick = {
                        haptic.quickClick()
                        viewModel.removeFolder(folder)
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) { Icon(Icons.Rounded.Close, contentDescription = "Stop sharing ${folder.label}") }
            }
        }
    }
    item(key = "downloads", contentType = "row") {
        SwitchListRow(
            index = folders.size,
            count = count,
            title = "Share what Inami downloads",
            supporting = "Songs you get from Soulseek go back to the network",
            checked = state.config.shareDownloads,
            onCheckedChange = viewModel::setShareDownloads,
            icon = Icons.Rounded.Download,
        )
    }
    if (songs) {
        item(key = "songs", contentType = "row") {
            val haptic = LocalHapticController.current
            SegmentedListItem(
                index = folders.size + 1,
                count = count,
                onClick = {
                    haptic.quickClick()
                    onOpenSongs()
                },
                onClickLabel = "Choose songs",
            ) {
                ShapeBadge(MaterialShapes.Cookie7Sided.toShape(), MaterialTheme.colorScheme.tertiaryContainer) {
                    Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                RowTexts(
                    "Choose songs",
                    buildString {
                        append("${formatCount(state.share.files)} shared")
                        val out = state.share.skipped + state.share.excluded
                        if (out > 0) append(" · ${formatCount(out)} left out")
                    },
                    Modifier.weight(1f),
                )
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    item(key = "addFolder", contentType = "row") {
        SegmentedListItem(index = folders.size + if (songs) 2 else 1, count = count, onClick = onAddFolder, onClickLabel = "Add a folder") {
            ShapeBadge(MaterialShapes.Cookie4Sided.toShape(), MaterialTheme.colorScheme.primary) {
                Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
            }
            RowTexts(
                if (folders.isEmpty()) "Pick a music folder" else "Add another folder",
                "Lossless, plus MP3 and AAC from ${ShareQuality.MIN_MP3_KBPS} kbps, Opus and Ogg from " +
                    "${ShareQuality.MIN_OPEN_LOSSY_KBPS} kbps",
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SharePreview(share: ShareState) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(SegmentedListDefaults.OuterCorner),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Visibility, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    "${formatCount(share.files)} files in ${formatCount(share.folders)} folders, ${formatBytes(share.bytes)}",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
            if (share.skipped > 0) {
                Text(
                    "${formatCount(share.skipped)} lower-quality files left out, so searches stay worth answering",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            share.preview.forEach { path ->
                Text(
                    path,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
        }
    }
}

private fun LazyListScope.uploadsSection(uploads: List<SoulseekUpload>) {
    val active = uploads.count { it.phase == UploadPhase.SENDING || it.phase == UploadPhase.CONNECTING }
    item(key = "uploadsHeader", contentType = "header") {
        SegmentedListHeader("Uploads") {
            if (active > 0) {
                Text(
                    "$active active",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
    }
    if (uploads.isEmpty()) {
        item(key = "uploadsEmpty", contentType = "row") {
            SegmentedListItem(index = 0, count = 1) {
                ShapeBadge(MaterialShapes.Circle.toShape(), MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Icon(Icons.Rounded.Upload, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                RowTexts("Nobody is downloading right now", "Files others take from you show up here", Modifier.weight(1f))
            }
        }
        return
    }
    itemsIndexed(uploads, key = { _, upload -> "upload:${upload.id}" }, contentType = { _, _ -> "upload" }) { index, upload ->
        UploadRow(upload, index, uploads.size)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.UploadRow(upload: SoulseekUpload, index: Int, count: Int) {
    val motion = InamiMotion.current
    SegmentedListItem(
        index = index,
        count = count,
        modifier = Modifier.animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.effects()),
    ) {
        PeerAvatar(upload.peer)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(upload.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(
                "${upload.peer} · ${uploadPhaseLabel(upload)}",
                style = MaterialTheme.typography.bodyMedium,
                color = if (upload.phase == UploadPhase.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            AnimatedContent(upload.phase == UploadPhase.SENDING, transitionSpec = motion.crossfade(), label = "uploadProgress") { sending ->
                if (sending && upload.size > 0) {
                    val fraction by animateFloatAsState(upload.sent / upload.size.toFloat(), motion.effects(), label = "uploadFraction")
                    LinearWavyProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

private fun uploadPhaseLabel(upload: SoulseekUpload): String = when (upload.phase) {
    UploadPhase.QUEUED -> if (upload.place > 0) "waiting, place ${upload.place}" else "waiting"
    UploadPhase.CONNECTING -> "connecting"
    UploadPhase.SENDING -> "${formatBytes(upload.sent)} of ${formatBytes(upload.size)}"
    UploadPhase.DONE -> "sent"
    UploadPhase.FAILED -> "stopped"
}

private fun LazyListScope.limitsSection(state: SharingUiState, viewModel: SoulseekSharingViewModel) {
    item(key = "limitsHeader", contentType = "header") { SegmentedListHeader("Limits") }
    item(key = "slots", contentType = "choice") {
        ChoiceRow(index = 0, count = 5, title = "People downloading at once", supporting = "Others wait in your queue") {
            InamiConnectedChoiceGroup(
                options = (1..SoulseekSharingViewModel.MAX_SLOTS).toList(),
                selected = state.config.uploadSlots.coerceIn(1, SoulseekSharingViewModel.MAX_SLOTS),
                onSelect = viewModel::setUploadSlots,
                label = { it.toString() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    item(key = "speed", contentType = "choice") {
        ChoiceRow(index = 1, count = 5, title = "Upload speed", supporting = "Shared across everyone downloading") {
            InamiConnectedChoiceGroup(
                options = SPEED_OPTIONS,
                selected = state.config.uploadSpeedKbps.takeIf { it in SPEED_OPTIONS } ?: 512,
                onSelect = viewModel::setUploadSpeed,
                label = { if (it == 0) "No cap" else if (it >= 1024) "${it / 1024} MB/s" else "$it KB/s" },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    item(key = "mobile", contentType = "row") {
        SwitchListRow(
            index = 2,
            count = 5,
            title = "Upload on mobile data",
            supporting = if (!state.unmetered && !state.config.uploadOnMobileData) {
                "On mobile data now: others stay queued until Wi-Fi"
            } else {
                "Off keeps your data plan for yourself; people still queue"
            },
            checked = state.config.uploadOnMobileData,
            onCheckedChange = viewModel::setMobileData,
            icon = Icons.Rounded.SignalCellularAlt,
        )
    }
    item(key = "background", contentType = "row") {
        SwitchListRow(
            index = 3,
            count = 5,
            title = "Stay online in the background",
            supporting = "Keeps sharing and messages going with a quiet notification",
            checked = state.config.stayOnlineInBackground,
            onCheckedChange = viewModel::setStayOnline,
            icon = Icons.Rounded.CloudUpload,
        )
    }
    item(key = "pause", contentType = "row") {
        SwitchListRow(
            index = 4,
            count = 5,
            title = "Share",
            supporting = "Turning this off locks Soulseek search, streaming and downloads",
            checked = state.config.sharingEnabled,
            onCheckedChange = viewModel::setSharingEnabled,
            icon = Icons.Rounded.PauseCircle,
        )
    }
}

@Composable
private fun ChoiceRow(index: Int, count: Int, title: String, supporting: String, content: @Composable () -> Unit) {
    SegmentedListItem(index = index, count = count) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RowTexts(title, supporting)
            content()
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun LazyListScope.networkSection(state: SharingUiState) {
    item(key = "networkHeader", contentType = "header") { SegmentedListHeader("Network") }
    item(key = "port", contentType = "row") {
        SegmentedListItem(index = 0, count = 2) {
            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            RowTexts(
                when (state.port) {
                    PortStatus.OPEN -> "Reachable directly"
                    PortStatus.CLOSED -> "Reached through the server"
                    PortStatus.CHECKING -> "Checking how peers reach you"
                },
                when (state.port) {
                    PortStatus.OPEN -> "Others connect straight to this phone"
                    PortStatus.CLOSED -> "Normal on mobile and most Wi-Fi. Inami connects out to peers instead"
                    PortStatus.CHECKING -> "Known once someone connects, or after ten minutes online"
                },
                Modifier.weight(1f),
            )
        }
    }
    item(key = "stats", contentType = "stats") {
        SegmentedListItem(index = 1, count = 2) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricChip(Icons.Rounded.Upload, formatCount(state.stats.uploadedFiles), label = "Files sent")
                MetricChip(Icons.Rounded.CloudUpload, formatBytes(state.stats.uploadedBytes), label = "Sent")
                MetricChip(Icons.Rounded.People, formatCount(state.stats.peersServed), label = "People")
                MetricChip(Icons.Rounded.Search, formatCount(state.stats.searchesAnswered), label = "Searches answered")
            }
        }
    }
}
