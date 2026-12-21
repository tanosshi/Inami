package com.tanos.inami.feature.shell.settings

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncStatus
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.songCountLabel

@Composable
fun CrossSyncingScreen(
    onNavigateUp: () -> Unit,
    onOpenPlaylistSync: (Long) -> Unit,
    onConnectYouTubeMusic: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val scrollState = rememberScrollState()
    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = "Playlist sync", onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        CrossSyncingSettingsContent(
            onOpenPlaylistSync = onOpenPlaylistSync,
            onConnectYouTubeMusic = onConnectYouTubeMusic,
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .scrollTopFade(scrollState)
                .verticalScroll(scrollState)
                .padding(16.dp),
            viewModel = viewModel,
        )
    }
}

/** Every synced playlist and how it is doing. Each one is set up and looked after on its own sync screen. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CrossSyncingSettingsContent(
    onOpenPlaylistSync: (Long) -> Unit,
    onConnectYouTubeMusic: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connection by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    val status by viewModel.crossSyncStatus.collectAsStateWithLifecycle()
    val localPlaylists by viewModel.localPlaylists.collectAsStateWithLifecycle()
    val links by viewModel.crossSyncLinks.collectAsStateWithLifecycle()
    val openSongs by viewModel.songsNeedingAnswer.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current

    val connected = connection is YouTubeMusicConnection.Connected
    val hub = playlistSyncHub(
        enabled = settings.crossSyncEnabled,
        connected = connected || connection is YouTubeMusicConnection.Loading,
        links = links,
        status = status,
        openSongs = openSongs,
    )

    Column(modifier = modifier) {
        SyncHubHero(hub, status) {
            when (hub.phase) {
                PlaylistSyncHubPhase.OFF -> viewModel.setCrossSyncEnabled(true)
                PlaylistSyncHubPhase.DISCONNECTED -> onConnectYouTubeMusic()
                PlaylistSyncHubPhase.EMPTY -> picking = true
                else -> viewModel.syncNow()
            }
        }
        AnimatedVisibility(
            visible = settings.crossSyncEnabled && links.isNotEmpty(),
            enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
            exit = shrinkVertically(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                SegmentedListHeader("Synced playlists")
                links.forEachIndexed { index, link ->
                    SyncedPlaylistRow(
                        index = index,
                        count = links.size,
                        playlist = localPlaylists.firstOrNull { it.id == link.localPlaylistId },
                        link = link,
                        syncing = link.localPlaylistId in status.syncing,
                        failure = status.failures[link.localPlaylistId],
                        openSongs = openSongs[link.localPlaylistId] ?: 0,
                        onClick = { onOpenPlaylistSync(link.localPlaylistId) },
                    )
                }
                val height = ButtonDefaults.MediumContainerHeight
                FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
                        picking = true
                    },
                    enabled = connected,
                    modifier = Modifier.padding(top = 12.dp).heightIn(min = height),
                    shapes = ButtonDefaults.shapesFor(height),
                    contentPadding = ButtonDefaults.contentPaddingFor(height),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                    Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                    Text("Sync a playlist", style = ButtonDefaults.textStyleFor(height))
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            SegmentedListHeader("Options")
            SegmentedListItem(index = 0, count = 2) {
                Column(Modifier.weight(1f)) {
                    Text("Playlist sync", style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        if (settings.crossSyncEnabled) "Songs you add go online right away" else "Changes wait on this phone",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                InamiSwitch(
                    checked = settings.crossSyncEnabled,
                    onCheckedChange = {
                        haptic.toggleSwitch()
                        viewModel.setCrossSyncEnabled(it)
                    },
                    modifier = Modifier.semantics { contentDescription = "Playlist sync" },
                )
            }
            SegmentedListItem(index = 1, count = 2, enabled = settings.crossSyncEnabled) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Check for songs added online", style = MaterialTheme.typography.titleMediumEmphasized)
                    InamiConnectedChoiceGroup(
                        options = listOf(CrossSyncTrigger.ON_LAUNCH, CrossSyncTrigger.MANUAL),
                        selected = if (settings.crossSyncTrigger == CrossSyncTrigger.MANUAL) CrossSyncTrigger.MANUAL else CrossSyncTrigger.ON_LAUNCH,
                        onSelect = viewModel::setCrossSyncTrigger,
                        label = { if (it == CrossSyncTrigger.MANUAL) "When I ask" else "When Inami opens" },
                        disabledReason = { if (settings.crossSyncEnabled) null else "Playlist sync is off" },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (picking) {
        val linkedIds = remember(links) { links.mapTo(HashSet()) { it.localPlaylistId } }
        PlaylistPickSheet(
            playlists = remember(localPlaylists, linkedIds) { localPlaylists.filterNot { it.id in linkedIds } },
            onDismiss = { picking = false },
            onPick = {
                picking = false
                onOpenPlaylistSync(it)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SyncHubHero(hub: PlaylistSyncHub, status: CrossSyncStatus, onAction: () -> Unit) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    Surface(
        shape = HubHeroShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(24.dp)) {
            AnimatedContent(
                targetState = hub.title to hub.text,
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                label = "syncHub",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) { (title, text) ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, style = MaterialTheme.typography.displaySmallEmphasized)
                    Text(text, style = MaterialTheme.typography.bodyLarge)
                }
            }
            AnimatedVisibility(
                visible = hub.phase == PlaylistSyncHubPhase.SYNCING,
                enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
                exit = shrinkVertically(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
            ) {
                val progress by animateFloatAsState(
                    targetValue = if (status.total == 0) 0f else status.done.toFloat() / status.total,
                    animationSpec = motion.effects(),
                    label = "syncHubProgress",
                )
                LinearWavyProgressIndicator(
                    progress = { progress },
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
                    onAction()
                },
                enabled = hub.phase != PlaylistSyncHubPhase.SYNCING,
                modifier = Modifier.heightIn(min = height),
                shapes = ButtonDefaults.shapesFor(height),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
            ) { Text(hub.action, style = ButtonDefaults.textStyleFor(height)) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SyncedPlaylistRow(
    index: Int,
    count: Int,
    playlist: Playlist?,
    link: CrossSyncPlaylistLink,
    syncing: Boolean,
    failure: String?,
    openSongs: Int,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val problem = when {
        failure != null -> failure
        openSongs == 1 -> "1 song needs you"
        openSongs > 1 -> "$openSongs songs need you"
        else -> null
    }
    SegmentedListItem(
        index = index,
        count = count,
        onClick = {
            haptic.quickClick()
            onClick()
        },
        onClickLabel = "Open sync details",
    ) {
        ArtworkImage(
            model = playlist?.coverModel,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            shape = MaterialTheme.shapes.medium,
            fallbackIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
        )
        Column(Modifier.weight(1f)) {
            Text(
                playlist?.name ?: "Playlist",
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    syncing -> "Syncing"
                    problem != null -> problem
                    else -> listOfNotNull("Kept offline".takeIf { link.keepsOffline }, checkedLabel(link.lastSyncedAtSec)).joinToString(" · ")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (problem != null && !syncing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (syncing) {
            LoadingIndicator(Modifier.size(32.dp))
        } else {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun checkedLabel(epochSec: Long?): String =
    if (epochSec == null) {
        "Not synced yet"
    } else {
        "Checked " + DateUtils.getRelativeTimeSpanString(epochSec * 1_000, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistPickSheet(playlists: List<Playlist>, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val haptic = LocalHapticController.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        Text(
            "Which playlist?",
            style = MaterialTheme.typography.headlineSmallEmphasized,
            modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp),
        )
        if (playlists.isEmpty()) {
            Text(
                "All your playlists sync already. Create a new one in the Playlists tab first.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp),
            )
            return@ModalBottomSheet
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            itemsIndexed(playlists, key = { _, playlist -> playlist.id }) { index, playlist ->
                SegmentedListItem(
                    index = index,
                    count = playlists.size,
                    onClick = {
                        haptic.quickClick()
                        onPick(playlist.id)
                    },
                ) {
                    ArtworkImage(
                        model = playlist.coverModel,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        shape = MaterialTheme.shapes.medium,
                        fallbackIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
                    )
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            playlist.songCountLabel(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

internal enum class PlaylistSyncHubPhase { OFF, DISCONNECTED, EMPTY, SYNCING, FAILED, NEEDS_ANSWER, READY }

internal data class PlaylistSyncHub(
    val phase: PlaylistSyncHubPhase,
    val title: String,
    val text: String,
    val action: String,
)

internal fun playlistSyncHub(
    enabled: Boolean,
    connected: Boolean,
    links: List<CrossSyncPlaylistLink>,
    status: CrossSyncStatus,
    openSongs: Map<Long, Int>,
): PlaylistSyncHub {
    val ids = links.map { it.localPlaylistId }
    val failed = ids.count { it in status.failures }
    val open = ids.sumOf { openSongs[it] ?: 0 }
    return when {
        !enabled -> PlaylistSyncHub(
            PlaylistSyncHubPhase.OFF,
            "Sync is off",
            "Turn it on to have the same playlists here and on YouTube Music.",
            "Turn on",
        )
        !connected && links.none { it.followOnly } -> PlaylistSyncHub(
            PlaylistSyncHubPhase.DISCONNECTED,
            "Connect YouTube Music",
            "Playlist sync needs your account to read and update your playlists there.",
            "Connect",
        )
        links.isEmpty() -> PlaylistSyncHub(
            PlaylistSyncHubPhase.EMPTY,
            "Same playlist, both places",
            "Add a song here or on YouTube Music and it shows up on the other side.",
            "Pick a playlist",
        )
        status.running || status.syncing.isNotEmpty() -> PlaylistSyncHub(
            PlaylistSyncHubPhase.SYNCING,
            "Syncing",
            if (status.total > 1) "${status.done} of ${status.total} playlists checked" else "Comparing with YouTube Music",
            "Sync now",
        )
        failed > 0 -> PlaylistSyncHub(
            PlaylistSyncHubPhase.FAILED,
            if (failed == 1) "1 playlist didn't sync" else "$failed playlists didn't sync",
            "See the reason in the list below.",
            "Try again",
        )
        open > 0 -> PlaylistSyncHub(
            PlaylistSyncHubPhase.NEEDS_ANSWER,
            if (open == 1) "1 song needs you" else "$open songs need you",
            "Open the marked playlist to decide. Everything else is in sync.",
            "Sync now",
        )
        else -> PlaylistSyncHub(
            PlaylistSyncHubPhase.READY,
            if (links.any { it.lastSyncedAtSec == null }) "Ready to sync" else "In sync",
            if (links.size == 1) "1 playlist is the same here and online." else "${links.size} playlists are the same here and online.",
            "Sync now",
        )
    }
}

private val HubHeroShape = RoundedCornerShape(topStart = 48.dp, topEnd = 48.dp, bottomEnd = 48.dp, bottomStart = 12.dp)
