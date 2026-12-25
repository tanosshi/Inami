package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.timeAgo
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.PlaylistChange
import com.tanos.inami.data.PlaylistChangeKind
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.model.service
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.accountServices

@Composable
fun PlaylistCrossSyncScreen(
    playlistId: Long,
    onNavigateUp: () -> Unit,
    onConnectAccount: (OnlineService) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: PlaylistCrossSyncViewModel = hiltViewModel(),
) {
    LaunchedEffect(playlistId) { viewModel.load(playlistId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbars.showSnackbar(it) } }

    PlaylistSyncContent(
        state = state,
        actions = remember(viewModel, onConnectAccount) {
            PlaylistSyncActions(
                onTurnOn = viewModel::turnOn,
                onConnect = onConnectAccount,
                onChooseService = viewModel::chooseService,
                onSyncNow = viewModel::syncNow,
                onKeepOffline = viewModel::setKeepOffline,
                onRetryDownloads = viewModel::retryDownloads,
                onRetryChanges = viewModel::retryChanges,
                onSettleRemoved = viewModel::settleRemovedOnline,
                onStopSyncing = viewModel::stopSyncing,
                onPickPartner = viewModel::syncWith,
                onCreatePartner = viewModel::syncWithNewPlaylist,
            )
        },
        snackbars = snackbars,
        onNavigateUp = onNavigateUp,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

internal class PlaylistSyncActions(
    val onTurnOn: () -> Unit,
    val onConnect: (OnlineService) -> Unit,
    val onChooseService: (OnlineService) -> Unit,
    val onSyncNow: () -> Unit,
    val onKeepOffline: (Boolean) -> Unit,
    val onRetryDownloads: () -> Unit,
    val onRetryChanges: () -> Unit,
    val onSettleRemoved: (removeHere: Boolean) -> Unit,
    val onStopSyncing: () -> Unit,
    val onPickPartner: (YouTubeMusicPlaylist) -> Unit,
    val onCreatePartner: () -> Unit,
)

@Composable
internal fun PlaylistSyncContent(
    state: PlaylistSyncUiState,
    actions: PlaylistSyncActions,
    snackbars: SnackbarHostState,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val bottom = contentPadding.calculateBottomPadding()
    val services = LocalProviders.current.accountServices
    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = "Playlist sync", onNavigateUp = onNavigateUp) },
        snackbarHost = { SnackbarHost(snackbars, Modifier.padding(bottom = bottom)) },
    ) { innerPadding ->
        if (!state.loaded) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) { LoadingIndicator() }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                end = 16.dp,
                bottom = bottom + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            if (state.link == null) partnerPicker(state, services, actions) else linkedPlaylist(state, actions)
        }
    }
}

private fun LazyListScope.linkedPlaylist(state: PlaylistSyncUiState, actions: PlaylistSyncActions) {
    val link = state.link ?: return
    item(key = "hero") { SyncHero(state, actions) }
    item(key = "offline") {
        Column(Modifier.padding(top = SegmentedListDefaults.SectionSpacing)) {
            KeepOfflineRow(state, actions.onKeepOffline)
        }
    }
    val removed = state.removedOnline
    if (removed.isNotEmpty()) {
        item(key = "removed-header") { SegmentedListHeader("Removed on ${state.service.label}") }
        itemsIndexed(removed, key = { _, change -> "removed-${change.key}" }) { index, change ->
            SongLine(index, removed.size + 1, change.title, change.artist, null, Modifier.animateItem())
        }
        item(key = "removed-actions") {
            RowActions(index = removed.size, count = removed.size + 1) {
                ActionButton("Keep here", Modifier.weight(1f)) { actions.onSettleRemoved(false) }
                ActionButton("Remove here too", Modifier.weight(1f)) { actions.onSettleRemoved(true) }
            }
        }
    }
    val notSent = state.notSent
    if (notSent.isNotEmpty()) {
        item(key = "unsent-header") { SegmentedListHeader("Not on ${state.service.label} yet") }
        itemsIndexed(notSent, key = { _, change -> "unsent-${change.key}" }) { index, change ->
            SongLine(index, notSent.size + 1, change.title, change.artist, change.reason(state.service), Modifier.animateItem())
        }
        item(key = "unsent-actions") {
            RowActions(index = notSent.size, count = notSent.size + 1) {
                ActionButton("Try again", Modifier.weight(1f), actions.onRetryChanges)
            }
        }
    }
    val failed = state.failedDownloads
    if (failed.isNotEmpty()) {
        item(key = "failed-header") { SegmentedListHeader("Downloads that failed") }
        itemsIndexed(failed, key = { _, item -> "failed-${item.downloadId}" }) { index, item ->
            SongLine(
                index = index,
                count = failed.size + 1,
                title = item.remoteTrack.title,
                artist = item.remoteTrack.artist,
                problem = item.errorReason ?: "The download stopped. Try it again.",
                modifier = Modifier.animateItem(),
            )
        }
        item(key = "failed-actions") {
            RowActions(index = failed.size, count = failed.size + 1) {
                ActionButton("Try again", Modifier.weight(1f), actions.onRetryDownloads)
            }
        }
    }
    item(key = "stop") { StopSyncing(link, onStop = actions.onStopSyncing) }
}

private fun PlaylistChange.reason(service: OnlineService): String = when (kind) {
    PlaylistChangeKind.NOT_FOUND_ONLINE -> "${service.label} doesn't seem to have this song."
    PlaylistChangeKind.REMOVING -> errorReason ?: "Couldn't remove it online."
    else -> errorReason ?: "Couldn't add it online."
}

/** The screen's one loud spot: which two playlists belong together, and whether they do right now. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SyncHero(state: PlaylistSyncUiState, actions: PlaylistSyncActions) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val phase = state.phase()
    val busy = phase == PlaylistSyncPhase.SYNCING || phase == PlaylistSyncPhase.SENDING
    Surface(
        shape = HeroShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(24.dp)) {
            if (state.link?.fromYouTubeMusic == true) Row(verticalAlignment = Alignment.CenterVertically) {
                HeroCover(state.playlist?.coverModel)
                Column(Modifier.padding(start = 16.dp)) {
                    Text(state.service.label, style = MaterialTheme.typography.labelLargeEmphasized)
                    Text(
                        state.playlist?.name.orEmpty(),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                HeroCover(state.playlist?.coverModel)
                Icon(Icons.Rounded.SyncAlt, contentDescription = null, modifier = Modifier.padding(horizontal = 16.dp).size(28.dp))
                HeroCover(state.partner?.thumbnailUrl ?: state.playlist?.coverModel)
            }
            Spacer(Modifier.size(20.dp))
            AnimatedContent(
                targetState = state.headline(phase) to state.explanation(phase),
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                label = "syncHeadline",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) { (headline, explanation) ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(headline, style = MaterialTheme.typography.displaySmallEmphasized)
                    Text(explanation, style = MaterialTheme.typography.bodyLarge)
                }
            }
            AnimatedVisibility(
                visible = busy,
                enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
                exit = shrinkVertically(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
            ) {
                LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    trackColor = MaterialTheme.colorScheme.surfaceContainer,
                )
            }
            Spacer(Modifier.size(20.dp))
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = {
                    haptic.successPulse()
                    when (phase) {
                        PlaylistSyncPhase.OFF -> actions.onTurnOn()
                        PlaylistSyncPhase.DISCONNECTED -> actions.onConnect(state.service)
                        else -> actions.onSyncNow()
                    }
                },
                enabled = phase != PlaylistSyncPhase.SYNCING,
                modifier = Modifier.heightIn(min = height),
                shapes = buttonShapesFor(height),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
            ) {
                Text(
                    when (phase) {
                        PlaylistSyncPhase.OFF -> "Turn on"
                        PlaylistSyncPhase.DISCONNECTED -> "Connect"
                        PlaylistSyncPhase.FAILED -> "Try again"
                        else -> "Sync now"
                    },
                    style = ButtonDefaults.textStyleFor(height),
                )
            }
        }
    }
}

@Composable
private fun HeroCover(model: Any?) {
    ArtworkImage(
        model = model,
        contentDescription = null,
        modifier = Modifier.size(88.dp),
        shape = InamiArtworkShapes.hero,
        fallbackIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
    )
}

internal fun PlaylistSyncUiState.headline(phase: PlaylistSyncPhase): String = when (phase) {
    PlaylistSyncPhase.OFF -> "Sync is off"
    PlaylistSyncPhase.DISCONNECTED -> "Not connected"
    PlaylistSyncPhase.SYNCING -> "Syncing"
    PlaylistSyncPhase.FAILED -> "Sync failed"
    PlaylistSyncPhase.NEEDS_ANSWER -> {
        val open = removedOnline.size + notSent.size + failedDownloads.size
        if (open == 1) "1 song needs you" else "$open songs need you"
    }
    PlaylistSyncPhase.SENDING -> "Updating ${service.label}"
    PlaylistSyncPhase.DOWNLOADING -> "In sync, downloading"
    PlaylistSyncPhase.UP_TO_DATE -> "In sync"
    PlaylistSyncPhase.NEVER_SYNCED -> "Ready to sync"
}

private fun PlaylistSyncUiState.explanation(phase: PlaylistSyncPhase): String {
    val here = playlist?.name ?: "This playlist"
    val there = partner?.title?.takeIf { it != here }
    return when (phase) {
        PlaylistSyncPhase.OFF -> "Changes wait on this phone until you turn playlist sync on."
        PlaylistSyncPhase.DISCONNECTED -> "Connect ${service.label} again to keep $here in sync."
        PlaylistSyncPhase.SYNCING -> "Comparing $here with ${service.label}."
        PlaylistSyncPhase.FAILED -> failure.orEmpty()
        PlaylistSyncPhase.NEEDS_ANSWER -> "Everything else is in sync. See the songs below."
        PlaylistSyncPhase.SENDING -> if (waiting == 1) "Sending 1 change." else "Sending $waiting changes."
        PlaylistSyncPhase.NEVER_SYNCED -> if (link?.fromYouTubeMusic == true) "The first sync loads the songs." else "The first sync brings both playlists together."
        PlaylistSyncPhase.DOWNLOADING, PlaylistSyncPhase.UP_TO_DATE -> {
            val synced = link?.lastSyncedAtSec?.let {
                timeAgo(it * 1_000)
            }
            val pair = when {
                link?.followOnly == true -> "$here follows the playlist on ${service.label}. New songs come from there."
                link?.fromYouTubeMusic == true -> "$here is the same here and on ${service.label}. Changes go both ways."
                there != null -> "$here and $there on ${service.label} have the same songs."
                else -> "$here has the same songs here and on ${service.label}."
            }
            if (synced == null) pair else "$pair Last checked $synced."
        }
    }
}

@Composable
private fun KeepOfflineRow(state: PlaylistSyncUiState, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    val keeps = state.link?.keepsOffline == true
    SegmentedListItem(index = 0, count = 1) {
        Icon(Icons.Rounded.CloudDownload, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text("Keep offline", style = MaterialTheme.typography.titleMediumEmphasized)
            Text(
                text = when {
                    state.preparingDownloads -> "Looking up songs"
                    state.downloading > 0 -> "${state.saved} of ${state.total} on this phone, ${state.downloading} downloading"
                    keeps -> "${state.saved} of ${state.total} on this phone. New songs download too."
                    else -> "${state.saved} of ${state.total} on this phone. The others play online."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        InamiSwitch(
            checked = keeps,
            onCheckedChange = { on ->
                if (on) haptic.successPulse() else haptic.toggleSwitch()
                onChange(on)
            },
            modifier = Modifier.semantics { contentDescription = "Keep this playlist offline" },
        )
    }
}

@Composable
private fun SongLine(index: Int, count: Int, title: String, artist: String?, problem: String?, modifier: Modifier = Modifier) {
    SegmentedListItem(index = index, count = count, modifier = modifier) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!artist.isNullOrBlank()) {
                Text(
                    artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (problem != null) {
                Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun RowActions(index: Int, count: Int, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    SegmentedListItem(index = index, count = count) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun ActionButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    FilledTonalButton(
        onClick = {
            haptic.quickClick()
            onClick()
        },
        modifier = modifier,
        shapes = ButtonDefaults.shapes(),
    ) { Text(label) }
}

@Composable
private fun StopSyncing(link: CrossSyncPlaylistLink, onStop: () -> Unit) {
    val haptic = LocalHapticController.current
    var asking by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
        OutlinedButton(
            onClick = {
                haptic.quickClick()
                asking = true
            },
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text("Stop syncing") }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Stop syncing?") },
            text = {
                Text(
                    if (link.fromYouTubeMusic) {
                        "This becomes a normal playlist on this phone and keeps its songs. The one on ${link.service.label} stays as it is."
                    } else if (link.followOnly) {
                        "This playlist keeps its songs, but new ones from ${link.service.label} no longer show up."
                    } else {
                        "Both playlists keep their songs. From then on, changes in one stay out of the other."
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        asking = false
                        onStop()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Stop syncing") }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.partnerPicker(state: PlaylistSyncUiState, services: List<OnlineService>, actions: PlaylistSyncActions) {
    item(key = "intro") {
        Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Have ${state.playlist?.name ?: "this playlist"} on ${state.service.label} too", style = MaterialTheme.typography.displaySmallEmphasized)
            Text(
                "Add a song on either side and it shows up on the other. Nothing gets removed without asking you.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (state.enabled && services.size > 1) {
        item(key = "service") {
            InamiConnectedChoiceGroup(
                options = services,
                selected = state.service,
                onSelect = actions.onChooseService,
                label = { it.label },
                disabledReason = { if (state.linking) "Wait until the playlists are connected" else null },
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            )
        }
    }
    when {
        !state.enabled -> item(key = "off") {
            PickerNotice("Playlist sync is turned off.", "Turn on", actions.onTurnOn)
        }
        state.connection == PlaylistSyncConnection.LOADING -> item(key = "loading") {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
        }
        state.connection == PlaylistSyncConnection.DISCONNECTED -> item(key = "disconnected") {
            PickerNotice("Connect your ${state.service.label} account first.", "Connect") { actions.onConnect(state.service) }
        }
        else -> {
            item(key = "create") { CreatePartner(state.linking, actions.onCreatePartner) }
            if (state.partners.isNotEmpty()) {
                item(key = "partners-header") { SegmentedListHeader("Or use one you already have") }
                itemsIndexed(state.partners, key = { _, partner -> "partner-${partner.id}" }) { index, partner ->
                    PartnerRow(index, state.partners.size, partner, enabled = !state.linking) { actions.onPickPartner(partner) }
                }
            }
        }
    }
}

@Composable
private fun PickerNotice(text: String, action: String, onAction: () -> Unit) {
    SegmentedListItem(index = 0, count = 1) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        ActionButton(action, onClick = onAction)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CreatePartner(linking: Boolean, onCreate: () -> Unit) {
    val haptic = LocalHapticController.current
    val height = ButtonDefaults.MediumContainerHeight
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Button(
            onClick = {
                haptic.successPulse()
                onCreate()
            },
            enabled = !linking,
            modifier = Modifier.heightIn(min = height),
            shapes = buttonShapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
            Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
            Text("Create it there", style = ButtonDefaults.textStyleFor(height))
        }
        if (linking) LoadingIndicator(Modifier.semantics { contentDescription = "Connecting playlists" })
    }
}

@Composable
private fun PartnerRow(index: Int, count: Int, partner: YouTubeMusicPlaylist, enabled: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    SegmentedListItem(
        index = index,
        count = count,
        enabled = enabled,
        onClick = {
            haptic.successPulse()
            onClick()
        },
        onClickLabel = "Sync with this playlist",
    ) {
        ArtworkImage(
            model = partner.thumbnailUrl,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            shape = InamiArtworkShapes.thumbnail,
            fallbackIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
        )
        Column(Modifier.weight(1f)) {
            Text(partner.title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = when {
                    partner.isLikedSongs || !partner.canEdit -> "Songs come from here only"
                    partner.trackCount == 1 -> "1 song"
                    partner.trackCount != null -> "${partner.trackCount} songs"
                    else -> partner.service.label
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val HeroShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(topStart = 48.dp, topEnd = 48.dp, bottomEnd = 48.dp, bottomStart = 12.dp)
