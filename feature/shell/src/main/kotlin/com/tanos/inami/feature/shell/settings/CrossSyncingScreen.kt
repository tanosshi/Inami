package com.tanos.inami.feature.shell.settings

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
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.timeAgo
import com.tanos.inami.data.AccountConnections
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncStatus
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.HeroButton
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.songCountLabel
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.accountServices

@Composable
fun CrossSyncingScreen(
    onNavigateUp: () -> Unit,
    onOpenPlaylistSync: (Long) -> Unit,
    onConnectAccount: (OnlineService) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val scrollState = rememberScrollState()
    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = stringResource(R.string.settings_playlist_sync), onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        CrossSyncingSettingsContent(
            onOpenPlaylistSync = onOpenPlaylistSync,
            onConnectAccount = onConnectAccount,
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
    onConnectAccount: (OnlineService) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val youtubeMusic by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    val spotify by viewModel.spotifyConnection.collectAsStateWithLifecycle()
    val services = LocalProviders.current.accountServices
    val status by viewModel.crossSyncStatus.collectAsStateWithLifecycle()
    val localPlaylists by viewModel.localPlaylists.collectAsStateWithLifecycle()
    val links by viewModel.crossSyncLinks.collectAsStateWithLifecycle()
    val openSongs by viewModel.songsNeedingAnswer.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current

    val connections = AccountConnections(youtubeMusic, spotify)
    val connected = services.any { connections.library(it) != null }
    // One that still loads isn't missing yet.
    val reachable = services.filterTo(HashSet()) { connections.library(it) != null || connections[it] == YouTubeMusicConnection.Loading }
    val hub = playlistSyncHub(
        enabled = settings.crossSyncEnabled,
        missing = accountsToConnect(links, services, reachable),
        links = links,
        status = status,
        openSongs = openSongs,
    )

    Column(modifier = modifier) {
        SyncHubHero(hub, status, onConnect = onConnectAccount) {
            when (hub.phase) {
                PlaylistSyncHubPhase.OFF -> viewModel.setCrossSyncEnabled(true)
                PlaylistSyncHubPhase.DISCONNECTED -> Unit
                PlaylistSyncHubPhase.EMPTY -> picking = true
                else -> viewModel.syncNow()
            }
        }
        val shownLinks = rememberLastShown(links.takeIf { it.isNotEmpty() }).orEmpty()
        AnimatedVisibility(
            visible = settings.crossSyncEnabled && links.isNotEmpty(),
            enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
            exit = shrinkVertically(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                SegmentedListHeader(stringResource(R.string.settings_synced_playlists))
                shownLinks.forEachIndexed { index, link ->
                    SyncedPlaylistRow(
                        index = index,
                        count = shownLinks.size,
                        playlist = localPlaylists.firstOrNull { it.id == link.localPlaylistId },
                        link = link,
                        showService = services.size > 1,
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
                    shapes = buttonShapesFor(height),
                    contentPadding = ButtonDefaults.contentPaddingFor(height),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                    Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                    Text(stringResource(R.string.settings_sync_a_playlist), style = ButtonDefaults.textStyleFor(height))
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            SegmentedListHeader(stringResource(R.string.settings_options))
            SegmentedListItem(index = 0, count = 2) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_playlist_sync), style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        if (settings.crossSyncEnabled) stringResource(R.string.settings_songs_you_add_go_online_right_away) else stringResource(R.string.settings_changes_wait_on_this_phone),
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
                    Text(stringResource(R.string.settings_check_for_songs_added_online), style = MaterialTheme.typography.titleMediumEmphasized)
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
private fun SyncHubHero(hub: PlaylistSyncHub, status: CrossSyncStatus, onConnect: (OnlineService) -> Unit, onAction: () -> Unit) {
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
            if (hub.phase == PlaylistSyncHubPhase.DISCONNECTED) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    hub.missing.forEach { service ->
                        HeroButton(if (hub.missing.size == 1) hub.action else service.label) { onConnect(service) }
                    }
                }
            } else {
                HeroButton(hub.action, enabled = hub.phase != PlaylistSyncHubPhase.SYNCING, onClick = onAction)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeroButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    val height = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = {
            haptic.successPulse()
            onClick()
        },
        enabled = enabled,
        modifier = Modifier.heightIn(min = height),
        shapes = buttonShapesFor(height),
        contentPadding = ButtonDefaults.contentPaddingFor(height),
    ) { Text(label, style = ButtonDefaults.textStyleFor(height)) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SyncedPlaylistRow(
    index: Int,
    count: Int,
    playlist: Playlist?,
    link: CrossSyncPlaylistLink,
    showService: Boolean,
    syncing: Boolean,
    failure: String?,
    openSongs: Int,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val problem = when {
        failure != null -> failure
        openSongs == 1 -> stringResource(R.string.settings_1_song_needs_you)
        openSongs > 1 -> stringResource(R.string.settings_songs_need_you, openSongs)
        else -> null
    }
    SegmentedListItem(
        index = index,
        count = count,
        onClick = {
            haptic.quickClick()
            onClick()
        },
        onClickLabel = stringResource(R.string.settings_open_sync_details),
    ) {
        ArtworkImage(
            model = playlist?.coverModel,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            shape = InamiArtworkShapes.thumbnail,
            fallbackIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
        )
        Column(Modifier.weight(1f)) {
            Text(
                playlist?.name ?: stringResource(R.string.settings_playlist),
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    syncing -> stringResource(R.string.settings_syncing)
                    problem != null -> problem
                    else -> listOfNotNull(
                        link.service.label.takeIf { showService },
                        stringResource(R.string.settings_kept_offline).takeIf { link.keepsOffline },
                        checkedLabel(link.lastSyncedAtSec),
                    ).joinToString(" · ")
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
        "Checked " + timeAgo(epochSec * 1_000)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistPickSheet(playlists: List<Playlist>, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val haptic = LocalHapticController.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        Text(
            stringResource(R.string.settings_which_playlist),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp),
        )
        if (playlists.isEmpty()) {
            Text(
                stringResource(R.string.settings_all_your_playlists_sync_already_create_a),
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
                        shape = InamiArtworkShapes.thumbnail,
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
    val missing: List<OnlineService> = emptyList(),
)

/**
 * Empty as soon as one playlist can sync; the others then say themselves which account they lack. Public playlists on
 * YouTube Music can be followed without one.
 */
internal fun accountsToConnect(
    links: List<CrossSyncPlaylistLink>,
    available: List<OnlineService>,
    reachable: Set<OnlineService>,
): List<OnlineService> =
    when {
        links.isEmpty() -> if (reachable.isEmpty()) available else emptyList()
        links.any { it.service in reachable || it.followOnly && it.service == OnlineService.YOUTUBE_MUSIC } -> emptyList()
        else -> links.map { it.service }.distinct()
    }

internal fun playlistSyncHub(
    enabled: Boolean,
    missing: List<OnlineService>,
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
            "Turn it on to have the same playlists here and in your online account.",
            "Turn on",
        )
        missing.isNotEmpty() -> PlaylistSyncHub(
            PlaylistSyncHubPhase.DISCONNECTED,
            "Connect ${missing.singleOrNull()?.label ?: "an account"}",
            "Playlist sync needs your account to read and update your playlists there.",
            "Connect",
            missing,
        )
        links.isEmpty() -> PlaylistSyncHub(
            PlaylistSyncHubPhase.EMPTY,
            "Same playlist, both places",
            "Add a song here or online and it shows up on the other side.",
            "Pick a playlist",
        )
        status.running || status.syncing.isNotEmpty() -> PlaylistSyncHub(
            PlaylistSyncHubPhase.SYNCING,
            "Syncing",
            if (status.total > 1) "${status.done} of ${status.total} playlists checked" else "Comparing with the one online",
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

private val HubHeroShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(topStart = 48.dp, topEnd = 48.dp, bottomEnd = 48.dp, bottomStart = 12.dp)
