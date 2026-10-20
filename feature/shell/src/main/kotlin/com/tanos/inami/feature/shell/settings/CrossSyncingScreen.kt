package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.WorkflowStatusCard
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.CrossSyncStrategy
import com.tanos.inami.model.songCountLabel
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.SyncProvider
import com.tanos.inami.model.YouTubeMusicPlaylist
import java.text.DateFormat
import java.util.Date

@Composable
fun CrossSyncingScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val scrollState = rememberScrollState()
    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = "Cross-syncing", onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        CrossSyncingSettingsContent(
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CrossSyncingSettingsContent(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connection by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    val syncState by viewModel.crossSyncState.collectAsStateWithLifecycle()
    val localPlaylists by viewModel.localPlaylists.collectAsStateWithLifecycle()
    val links by viewModel.crossSyncLinks.collectAsStateWithLifecycle()
    var linkDraft by remember { mutableStateOf<LinkDraft?>(null) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticController.current

    val connected = connection is YouTubeMusicConnection.Connected
    val providerSelected = SyncProvider.YOUTUBE_MUSIC in settings.crossSyncProviders
    val remotePlaylists = (connection as? YouTubeMusicConnection.Connected)?.library?.playlists.orEmpty()
    val workflow = crossSyncWorkflow(
        enabled = settings.crossSyncEnabled,
        connected = connected,
        providerSelected = providerSelected,
        linkCount = links.size,
        syncState = syncState,
    )
    val ready = settings.crossSyncEnabled && connected && providerSelected

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        WorkflowStatusCard(
            statusKey = workflow.key,
            icon = workflow.icon,
            title = workflow.title,
            supportingText = workflow.supportingText,
            animationSpeed = settings.animationSpeed,
            indeterminateProgress = syncState is CrossSyncUiState.Running,
        ) {
            if (ready && links.isNotEmpty()) {
                Button(
                    onClick = {
                        haptic.quickClick()
                        viewModel.syncNow()
                    },
                    enabled = syncState !is CrossSyncUiState.Running,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(
                        when (syncState) {
                            is CrossSyncUiState.Running -> "Syncing…"
                            is CrossSyncUiState.Complete, is CrossSyncUiState.Error -> "Sync again"
                            else -> "Sync now"
                        },
                    )
                }
            }
        }

        SetupSteps(
            enabled = settings.crossSyncEnabled,
            connected = connected,
            hasLinks = links.isNotEmpty(),
            onEnabledChange = viewModel::setCrossSyncEnabled,
        )

        AnimatedVisibility(visible = settings.crossSyncEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("Linked playlists", "Tap a link to change how it syncs.")
                if (links.isEmpty()) {
                    EmptyLinks()
                } else {
                    links.forEach { link ->
                        LinkCard(
                            link = link,
                            local = localPlaylists.firstOrNull { it.id == link.localPlaylistId },
                            remote = remotePlaylists.firstOrNull { it.id == link.remotePlaylistId },
                            onClick = {
                                haptic.quickClick()
                                linkDraft = LinkDraft.from(link)
                            },
                        )
                    }
                }
                val height = ButtonDefaults.MediumContainerHeight
                FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
                        pickerOpen = true
                    },
                    enabled = connected,
                    modifier = Modifier.fillMaxWidth().heightIn(min = height),
                    shapes = ButtonDefaults.shapesFor(height),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                    Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                    Text(if (connected) "Link a playlist" else "Connect YouTube Music to link playlists", style = ButtonDefaults.textStyleFor(height))
                }

                SectionTitle("When to sync", "Linked playlists update at these moments.")
                InamiConnectedChoiceGroup(
                    options = listOf(CrossSyncTrigger.MANUAL, CrossSyncTrigger.ON_LAUNCH),
                    selected = settings.crossSyncTrigger.takeIf { it != CrossSyncTrigger.PERIODIC } ?: CrossSyncTrigger.MANUAL,
                    onSelect = viewModel::setCrossSyncTrigger,
                    label = ::triggerLabel,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Automatic background syncing on a schedule is coming soon.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                SectionTitle("How to sync", strategyDescription(settings.crossSyncStrategy))
                InamiConnectedChoiceGroup(
                    options = listOf(CrossSyncStrategy.MAIN_SOURCE, CrossSyncStrategy.ADDED_DATE),
                    selected = settings.crossSyncStrategy,
                    onSelect = viewModel::setCrossSyncStrategy,
                    label = ::strategyLabel,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (pickerOpen) {
        val linkedRemote = links.mapTo(HashSet()) { it.remotePlaylistId }
        val remoteNames = remotePlaylists.associate { it.id.removePrefix("VL") to it.title }
        LinkWizardSheet(
            localPlaylists = localPlaylists,
            linkedTo = links.associate { link ->
                link.localPlaylistId to (remoteNames[link.remotePlaylistId.removePrefix("VL")] ?: "YouTube Music")
            },
            remotePlaylists = remotePlaylists.filter { it.id !in linkedRemote },
            onDismiss = { pickerOpen = false },
            onLink = { draft ->
                viewModel.linkPlaylists(draft.localPlaylistId, draft.remotePlaylistId, draft.primary, draft.missingTrackPolicy)
                pickerOpen = false
            },
        )
    }

    linkDraft?.let { draft ->
        EditLinkSheet(
            draft = draft,
            localName = localPlaylists.firstOrNull { it.id == draft.localPlaylistId }?.name ?: "Local playlist",
            remoteName = remotePlaylists.firstOrNull { it.id == draft.remotePlaylistId }?.title ?: "YouTube Music playlist",
            onDismiss = { linkDraft = null },
            onSave = { updated ->
                viewModel.linkPlaylists(updated.localPlaylistId, updated.remotePlaylistId, updated.primary, updated.missingTrackPolicy)
                linkDraft = null
            },
            onUnlink = {
                viewModel.unlinkPlaylist(draft.localPlaylistId)
                linkDraft = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SetupSteps(enabled: Boolean, connected: Boolean, hasLinks: Boolean, onEnabledChange: (Boolean) -> Unit) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            StepRow(
                number = 1,
                done = enabled,
                title = "Turn on cross-syncing",
                detail = "Keeps your local and YouTube Music playlists in step.",
                trailing = { Switch(checked = enabled, onCheckedChange = onEnabledChange) },
            )
            StepRow(
                number = 2,
                done = connected,
                title = "Connect YouTube Music",
                detail = if (connected) "Your account is linked." else "Link your account in Settings › YouTube Music.",
            )
            StepRow(
                number = 3,
                done = hasLinks,
                title = "Link a playlist",
                detail = if (hasLinks) "You're all set. Sync whenever you like." else "Pair a local playlist with one on YouTube Music.",
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StepRow(number: Int, done: Boolean, title: String, detail: String, trailing: (@Composable () -> Unit)? = null) {
    val motion = InamiMotion.current
    val container by animateColorAsState(
        if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        motion.effects(),
        label = "crossSyncStep",
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(container, CircleShape), contentAlignment = Alignment.Center) {
            if (done) {
                Icon(Icons.Rounded.Check, contentDescription = "Done", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
            } else {
                Text("$number", style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmallEmphasized)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Column(Modifier.padding(start = 4.dp, top = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyLinks() {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SyncAlt, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(16.dp))
            Text(
                "No playlists linked yet. Link one to keep it the same here and on YouTube Music.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LinkCard(link: CrossSyncPlaylistLink, local: Playlist?, remote: YouTubeMusicPlaylist?, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlaylistEnd(
                    artwork = local?.customArtworkUri ?: local?.artworkUris?.firstOrNull(),
                    name = local?.name ?: "Local playlist",
                    caption = "On this device",
                    icon = Icons.Rounded.PhoneAndroid,
                    primary = link.primary == CrossSyncPrimary.LOCAL,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.padding(horizontal = 8.dp).size(36.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.SyncAlt, contentDescription = "Linked with", tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
                }
                PlaylistEnd(
                    artwork = remote?.thumbnailUrl,
                    name = remote?.title ?: "YouTube Music playlist",
                    caption = "YouTube Music",
                    icon = Icons.Rounded.Cloud,
                    primary = link.primary == CrossSyncPrimary.YOUTUBE_MUSIC,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = buildString {
                    append(if (link.missingTrackPolicy == CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD) "Downloads missing songs" else "Missing songs play online")
                    append(" · Last synced ")
                    append(formatLastSync(link.lastSyncedAtSec))
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlaylistEnd(artwork: String?, name: String, caption: String, icon: ImageVector, primary: Boolean, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        ArtworkImage(
            model = artwork,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(12.dp),
            fallbackIcon = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        )
        Column(Modifier.padding(start = 10.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (primary) "$caption · main" else caption,
                style = MaterialTheme.typography.labelSmall,
                color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

private enum class WizardStep { LOCAL, REMOTE, POLICY }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LinkWizardSheet(
    localPlaylists: List<Playlist>,
    linkedTo: Map<Long, String>,
    remotePlaylists: List<YouTubeMusicPlaylist>,
    onDismiss: () -> Unit,
    onLink: (LinkDraft) -> Unit,
) {
    var step by rememberSaveable { mutableStateOf(WizardStep.LOCAL) }
    var localId by rememberSaveable { mutableStateOf<Long?>(null) }
    var remoteId by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<LinkDraft?>(null) }
    val motion = InamiMotion.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (step != WizardStep.LOCAL) {
                    IconButton(
                        onClick = { step = if (step == WizardStep.POLICY) WizardStep.REMOTE else WizardStep.LOCAL },
                        shapes = IconButtonDefaults.shapes(),
                    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                }
                Column(Modifier.weight(1f)) {
                    Text("Step ${step.ordinal + 1} of 3", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(
                        when (step) {
                            WizardStep.LOCAL -> "Pick a playlist on this device"
                            WizardStep.REMOTE -> "Pick its YouTube Music twin"
                            WizardStep.POLICY -> "Choose how they sync"
                        },
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                    )
                }
            }
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    (slideInHorizontally(motion.spatial()) { if (forward) it / 4 else -it / 4 } + fadeIn(motion.effects())) togetherWith
                        (slideOutHorizontally(motion.spatial()) { if (forward) -it / 4 else it / 4 } + fadeOut(motion.fastEffects()))
                },
                label = "crossSyncWizard",
            ) { current ->
                when (current) {
                    WizardStep.LOCAL -> PickerList(
                        items = localPlaylists,
                        empty = "Create a playlist on this device first.",
                        key = { "local-${it.id}" },
                        title = Playlist::name,
                        subtitle = { playlist ->
                            linkedTo[playlist.id]?.let { "Synced with $it" } ?: playlist.songCountLabel()
                        },
                        artwork = { it.customArtworkUri ?: it.artworkUris.firstOrNull() },
                        selected = { it.id == localId },
                        onPick = {
                            localId = it.id
                            step = WizardStep.REMOTE
                        },
                    )
                    WizardStep.REMOTE -> PickerList(
                        items = remotePlaylists,
                        empty = "No unlinked YouTube Music playlists. Refresh your account in YouTube Music settings.",
                        key = { "remote-${it.id}" },
                        title = YouTubeMusicPlaylist::title,
                        subtitle = { playlist -> playlist.trackCount?.let { "$it songs" } ?: "YouTube Music" },
                        artwork = YouTubeMusicPlaylist::thumbnailUrl,
                        selected = { it.id == remoteId },
                        onPick = {
                            remoteId = it.id
                            draft = LinkDraft(localPlaylistId = requireNotNull(localId), remotePlaylistId = it.id)
                            step = WizardStep.POLICY
                        },
                    )
                    WizardStep.POLICY -> draft?.let { current ->
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            PolicyChooser(current) { draft = it }
                            val height = ButtonDefaults.MediumContainerHeight
                            Button(
                                onClick = { onLink(current) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = height),
                                shapes = ButtonDefaults.shapesFor(height),
                            ) {
                                Text(
                                    if (current.localPlaylistId in linkedTo) "Replace link and sync" else "Link and sync",
                                    style = ButtonDefaults.textStyleFor(height),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T> PickerList(
    items: List<T>,
    empty: String,
    key: (T) -> String,
    title: (T) -> String,
    subtitle: (T) -> String,
    artwork: (T) -> String?,
    selected: (T) -> Boolean,
    onPick: (T) -> Unit,
) {
    val haptic = LocalHapticController.current
    if (items.isEmpty()) {
        Text(empty, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
        return
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(items, key = key) { item ->
            val isSelected = selected(item)
            Surface(
                onClick = {
                    haptic.quickClick()
                    onPick(item)
                },
                shape = RoundedCornerShape(18.dp),
                color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().semantics {
                    role = Role.RadioButton
                    this.selected = isSelected
                },
            ) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ArtworkImage(
                        model = artwork(item),
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        fallbackIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(title(item), style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(subtitle(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PolicyChooser(draft: LinkDraft, onChange: (LinkDraft) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Which copy is the main one?", style = MaterialTheme.typography.titleSmallEmphasized)
        InamiConnectedChoiceGroup(
            options = listOf(CrossSyncPrimary.YOUTUBE_MUSIC, CrossSyncPrimary.LOCAL),
            selected = draft.primary,
            onSelect = { onChange(draft.copy(primary = it)) },
            label = { if (it == CrossSyncPrimary.YOUTUBE_MUSIC) "YouTube Music" else "This device" },
            icon = { if (it == CrossSyncPrimary.YOUTUBE_MUSIC) Icons.Rounded.Cloud else Icons.Rounded.PhoneAndroid },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            if (draft.primary == CrossSyncPrimary.YOUTUBE_MUSIC) {
                "Your local playlist mirrors YouTube Music: new online songs are added, songs you removed online are removed here."
            } else {
                "Your local playlist stays exactly as it is and counts as the real copy."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(4.dp))
        Text("Songs that aren't on this device", style = MaterialTheme.typography.titleSmallEmphasized)
        InamiConnectedChoiceGroup(
            options = listOf(CrossSyncMissingTrackPolicy.SHOW_ONLINE, CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD),
            selected = draft.missingTrackPolicy,
            onSelect = { onChange(draft.copy(missingTrackPolicy = it)) },
            label = { if (it == CrossSyncMissingTrackPolicy.SHOW_ONLINE) "Play online" else "Download" },
            icon = { if (it == CrossSyncMissingTrackPolicy.SHOW_ONLINE) Icons.Rounded.Cloud else Icons.Rounded.CloudDownload },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EditLinkSheet(
    draft: LinkDraft,
    localName: String,
    remoteName: String,
    onDismiss: () -> Unit,
    onSave: (LinkDraft) -> Unit,
    onUnlink: () -> Unit,
) {
    var current by remember(draft) { mutableStateOf(draft) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("$localName ↔ $remoteName", style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
            PolicyChooser(current) { current = it }
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = { onSave(current) },
                modifier = Modifier.fillMaxWidth().heightIn(min = height),
                shapes = ButtonDefaults.shapesFor(height),
            ) { Text("Save and sync", style = ButtonDefaults.textStyleFor(height)) }
            OutlinedButton(
                onClick = onUnlink,
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Unlink")
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        }
    }
}

private data class LinkDraft(
    val localPlaylistId: Long,
    val remotePlaylistId: String,
    val primary: CrossSyncPrimary = CrossSyncPrimary.YOUTUBE_MUSIC,
    val missingTrackPolicy: CrossSyncMissingTrackPolicy = CrossSyncMissingTrackPolicy.SHOW_ONLINE,
    val existing: Boolean = false,
) {
    companion object {
        fun from(link: CrossSyncPlaylistLink) = LinkDraft(
            localPlaylistId = link.localPlaylistId,
            remotePlaylistId = link.remotePlaylistId,
            primary = link.primary,
            missingTrackPolicy = link.missingTrackPolicy,
            existing = true,
        )
    }
}

private fun strategyLabel(strategy: CrossSyncStrategy): String = when (strategy) {
    CrossSyncStrategy.MAIN_SOURCE -> "Mirror main side"
    CrossSyncStrategy.ADDED_DATE -> "Merge both"
}

private fun strategyDescription(strategy: CrossSyncStrategy): String = when (strategy) {
    CrossSyncStrategy.MAIN_SOURCE -> "Each link follows its main side, so the other side matches it."
    CrossSyncStrategy.ADDED_DATE -> "New songs from either side are added to the other. Nothing is removed."
}

private fun triggerLabel(trigger: CrossSyncTrigger): String = when (trigger) {
    CrossSyncTrigger.MANUAL -> "Manually"
    CrossSyncTrigger.ON_LAUNCH -> "On app launch"
    CrossSyncTrigger.PERIODIC -> "Periodically"
}

private fun formatLastSync(epochSec: Long?): String = epochSec?.let {
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it * 1_000))
} ?: "never"

internal data class CrossSyncWorkflow(
    val key: String,
    val icon: ImageVector,
    val title: String,
    val supportingText: String,
)

internal fun crossSyncWorkflow(
    enabled: Boolean,
    connected: Boolean,
    providerSelected: Boolean,
    linkCount: Int,
    syncState: CrossSyncUiState,
): CrossSyncWorkflow = when {
    !enabled -> CrossSyncWorkflow(
        key = "disabled",
        icon = Icons.Filled.Sync,
        title = "Cross-sync is disabled",
        supportingText = "Enable it to connect local and online playlists.",
    )
    !connected || !providerSelected -> CrossSyncWorkflow(
        key = "needs_connection",
        icon = Icons.Filled.Sync,
        title = "Needs connection",
        supportingText = if (!connected) {
            "Connect YouTube Music in Settings."
        } else {
            "Select YouTube Music as a provider."
        },
    )
    syncState is CrossSyncUiState.Running -> CrossSyncWorkflow(
        key = "running",
        icon = Icons.Filled.Sync,
        title = "Syncing playlists",
        supportingText = "Each linked playlist is processed independently.",
    )
    syncState is CrossSyncUiState.Complete && syncState.report.downloadsPaused > 0 -> CrossSyncWorkflow(
        key = "downloads-paused",
        icon = Icons.Filled.PauseCircle,
        title = "Synced, downloads paused",
        supportingText = syncState.report.playlistsSynced.toString() + " playlists • " +
            syncState.report.downloadsPaused + " missing songs waiting. " +
            syncState.report.downloadsPausedReason.orEmpty(),
    )
    syncState is CrossSyncUiState.Complete -> CrossSyncWorkflow(
        key = "complete",
        icon = Icons.Filled.CheckCircle,
        title = "Sync complete",
        supportingText = syncState.report.playlistsSynced.toString() + " playlists • " +
            syncState.report.tracksMatched + " matched • " +
            syncState.report.tracksNotFound + " not found" +
            if (syncState.report.downloadsQueued > 0) {
                " • " + syncState.report.downloadsQueued + " downloads queued"
            } else {
                ""
            },
    )
    syncState is CrossSyncUiState.Error -> CrossSyncWorkflow(
        key = "error",
        icon = Icons.Filled.ErrorOutline,
        title = "Sync needs attention",
        supportingText = syncState.message,
    )
    else -> CrossSyncWorkflow(
        key = "ready",
        icon = Icons.Filled.Sync,
        title = "Ready to sync",
        supportingText = if (linkCount == 0) {
            "Link a local and YouTube Music playlist to begin."
        } else {
            linkCount.toString() + " linked " +
                if (linkCount == 1) "playlist ready." else "playlists ready."
        },
    )
}

