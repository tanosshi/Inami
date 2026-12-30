package com.tanos.inami.feature.shell.settings.equalizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.equalizerAlbumAssignmentKey
import com.tanos.inami.data.equalizerArtistAssignmentKey
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiRowIcon
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.EqualizerAssignment
import com.tanos.inami.model.EqualizerAssignmentTargetType
import com.tanos.inami.model.Song
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Something a sound can be saved for. [name] is what the person calls it, [key] what the player compares. */
private data class SoundTarget(val type: EqualizerAssignmentTargetType, val key: String, val name: String)

@Composable
internal fun AssignmentSection(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    val haptic = LocalHapticController.current
    var picking by rememberSaveable { mutableStateOf(false) }
    var pendingType by rememberSaveable { mutableStateOf<EqualizerAssignmentTargetType?>(null) }
    var pendingKey by rememberSaveable { mutableStateOf("") }
    val names = rememberTargetNames(state)
    val saved = remember(state.assignments, names) {
        state.assignments.sortedWith(compareBy({ it.targetType.ordinal }, { names[it.targetKey] ?: it.targetKey }))
    }

    fun save(type: EqualizerAssignmentTargetType, key: String) {
        if (state.isDirty) {
            pendingType = type
            pendingKey = key
        } else {
            haptic.successPulse()
            viewModel.copyCurrentConfigurationToAssignment(type, key)
        }
    }

    Surface(shape = cardShapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SectionTitle()
            AutomationRow(state.settings.assignmentAutomationEnabled, viewModel::setAssignmentAutomationEnabled)
            if (saved.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                    SegmentedListHeader(stringResource(R.string.eq_auto_saved))
                    saved.forEachIndexed { index, assignment ->
                        key(assignment.id) {
                            SavedSoundRow(
                                assignment = assignment,
                                name = names[assignment.targetKey] ?: assignment.targetKey.readableTarget(),
                                index = index,
                                count = saved.size,
                                onEnabled = { viewModel.setAssignmentEnabled(assignment, it) },
                                onUpdate = { save(assignment.targetType, assignment.targetKey) },
                                onRemove = { viewModel.removeAssignment(assignment) },
                            )
                        }
                    }
                }
            }
            SaveTargets(state, onSave = { save(it.type, it.key) }, onPick = { picking = true })
        }
    }
    if (picking) {
        TargetPickerSheet(
            songs = state.librarySongs,
            onPick = {
                picking = false
                save(it.type, it.key)
            },
            onDismiss = { picking = false },
        )
    }
    pendingType?.let { type ->
        InamiConfirmDialog(
            title = stringResource(R.string.settings_use_unsaved_settings),
            text = stringResource(R.string.settings_this_assignment_will_use_your_current),
            confirmLabel = stringResource(R.string.settings_use_current_settings),
            onConfirm = {
                viewModel.copyCurrentConfigurationToAssignment(type, pendingKey)
                pendingType = null
            },
            onDismiss = { pendingType = null },
            icon = Icons.Rounded.GraphicEq,
            dismissLabel = stringResource(R.string.shell_cancel),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SectionTitle() {
    Text(stringResource(R.string.eq_auto_title), style = MaterialTheme.typography.titleLargeEmphasized)
}

@Composable
private fun AutomationRow(on: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    SegmentedListItem(
        index = 0,
        count = 1,
        onClick = {
            haptic.toggleSwitch()
            onChange(!on)
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(on)
        },
    ) {
        InamiRowText(stringResource(R.string.eq_auto_switch), stringResource(R.string.eq_auto_switch_detail))
        InamiSwitch(checked = on, onCheckedChange = null)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SavedSoundRow(
    assignment: EqualizerAssignment,
    name: String,
    index: Int,
    count: Int,
    onEnabled: (Boolean) -> Unit,
    onUpdate: () -> Unit,
    onRemove: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var menu by remember { mutableStateOf(false) }
    val sound = assignment.sourcePresetNameAtCopyTime ?: assignment.configurationSnapshot?.name
    SegmentedListItem(
        index = index,
        count = count,
        onClick = {
            haptic.toggleSwitch()
            onEnabled(!assignment.enabled)
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(assignment.enabled)
        },
    ) {
        InamiRowIcon(assignment.targetType.icon())
        InamiRowText(name, listOfNotNull(stringResource(assignment.targetType.label()), sound).joinToString(" · "))
        InamiSwitch(checked = assignment.enabled, onCheckedChange = null)
        Box {
            val more = stringResource(R.string.eq_auto_more, name)
            InamiTooltip(more) {
                IconButton(
                    onClick = {
                        haptic.quickClick()
                        menu = true
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) { Icon(Icons.Filled.MoreVert, contentDescription = more) }
            }
            InamiDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                InamiDropdownMenuItem(
                    text = stringResource(R.string.eq_auto_update),
                    leadingIcon = { Icon(Icons.Rounded.Sync, contentDescription = null) },
                    onClick = {
                        menu = false
                        onUpdate()
                    },
                )
                InamiDropdownMenuItem(
                    text = stringResource(R.string.settings_remove),
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                    destructive = true,
                    onClick = {
                        menu = false
                        onRemove()
                    },
                )
            }
        }
    }
}

@Composable
private fun SaveTargets(state: EqualizerUiState, onSave: (SoundTarget) -> Unit, onPick: () -> Unit) {
    val haptic = LocalHapticController.current
    val song = state.playback.currentSong
    val targets = remember(state.outputRoute, song?.album, song?.artist) { suggestedTargets(state) }
    val savedKeys = remember(state.assignments) { state.assignments.mapTo(HashSet()) { it.targetKey } }
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        SegmentedListHeader(stringResource(R.string.eq_auto_save_for))
        targets.forEachIndexed { index, target ->
            val what = stringResource(
                when (target.type) {
                    EqualizerAssignmentTargetType.ALBUM -> R.string.eq_auto_album_playing
                    EqualizerAssignmentTargetType.ARTIST -> R.string.eq_auto_artist_playing
                    else -> R.string.eq_auto_connected
                },
            )
            SegmentedListItem(
                index = index,
                count = targets.size + 1,
                onClick = {
                    haptic.quickClick()
                    onSave(target)
                },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                InamiRowIcon(target.type.icon())
                InamiRowText(target.name, if (target.key in savedKeys) stringResource(R.string.eq_auto_replaces, what) else what)
            }
        }
        SegmentedListItem(
            index = targets.size,
            count = targets.size + 1,
            onClick = {
                haptic.quickClick()
                onPick()
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            InamiRowIcon(Icons.Rounded.LibraryMusic)
            InamiRowText(stringResource(R.string.eq_auto_something_else), stringResource(R.string.eq_auto_something_else_detail))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TargetPickerSheet(songs: List<Song>, onPick: (SoundTarget) -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    var albums by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val targets by produceState<Pair<Boolean, List<SoundTarget>>?>(null, songs, albums) {
        value = withContext(Dispatchers.Default) { albums to songs.targets(albums) }
    }
    InamiSheet(title = stringResource(R.string.eq_auto_pick_title), onDismiss = onDismiss, scrollable = false) {
        val artistLabel = stringResource(R.string.eq_auto_artists)
        val albumLabel = stringResource(R.string.eq_auto_albums)
        InamiConnectedChoiceGroup(
            options = listOf(false, true),
            selected = albums,
            onSelect = { albums = it },
            label = { if (it) albumLabel else artistLabel },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        InamiSearchField(query, { query = it }, stringResource(R.string.eq_auto_search))
        val loaded = targets?.takeIf { it.first == albums }?.second
        val shown = remember(loaded, query) { loaded?.filter { it.name.contains(query.trim(), ignoreCase = true) } }
        when {
            shown == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
            shown.isEmpty() -> InamiEmptyState(stringResource(R.string.eq_auto_nothing), icon = Icons.Rounded.SearchOff, compact = true)
            else -> LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                itemsIndexed(shown, key = { _, target -> target.key }) { index, target ->
                    SegmentedListItem(
                        index = index,
                        count = shown.size,
                        onClick = {
                            haptic.quickClick()
                            onPick(target)
                        },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        InamiRowIcon(target.type.icon())
                        InamiRowText(target.name, detail = null)
                    }
                }
            }
        }
    }
}

/** The names behind the saved keys. A key only holds a simplified name, so the library is asked for the real one. */
@Composable
private fun rememberTargetNames(state: EqualizerUiState): Map<String, String> {
    val assignments = state.assignments
    val route = state.outputRoute
    return produceState(emptyMap(), assignments, route, state.librarySongs) {
        value = withContext(Dispatchers.Default) {
            val wanted = assignments.mapTo(HashSet()) { it.targetKey }
            buildMap {
                route.assignmentKeys.forEach { (_, key) -> if (key in wanted) put(key, route.label) }
                if (assignments.any { it.targetType == EqualizerAssignmentTargetType.ALBUM }) {
                    state.librarySongs.targets(albums = true).forEach { if (it.key in wanted) put(it.key, it.name) }
                }
                if (assignments.any { it.targetType == EqualizerAssignmentTargetType.ARTIST }) {
                    state.librarySongs.targets(albums = false).forEach { if (it.key in wanted) put(it.key, it.name) }
                }
            }
        }
    }.value
}

private fun List<Song>.targets(albums: Boolean): List<SoundTarget> =
    mapTo(HashSet()) { if (albums) it.album else it.artist }
        .filter(String::isNotBlank)
        .map { name ->
            if (albums) {
                SoundTarget(EqualizerAssignmentTargetType.ALBUM, equalizerAlbumAssignmentKey(name), name)
            } else {
                SoundTarget(EqualizerAssignmentTargetType.ARTIST, equalizerArtistAssignmentKey(name), name)
            }
        }
        .distinctBy(SoundTarget::key)
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, SoundTarget::name))

private fun suggestedTargets(state: EqualizerUiState): List<SoundTarget> = buildList {
    state.outputRoute.assignmentKeys.firstOrNull()?.let { (type, key) -> add(SoundTarget(type, key, state.outputRoute.label)) }
    val song = state.playback.currentSong ?: return@buildList
    if (song.album.isNotBlank()) add(SoundTarget(EqualizerAssignmentTargetType.ALBUM, equalizerAlbumAssignmentKey(song.album), song.album))
    if (song.artist.isNotBlank()) add(SoundTarget(EqualizerAssignmentTargetType.ARTIST, equalizerArtistAssignmentKey(song.artist), song.artist))
}

/** "bluetooth_device:pixel buds" is all that is left of a device that isn't connected right now. */
internal fun String.readableTarget(): String = substringAfterLast(':')
    .split(' ')
    .joinToString(" ") { word -> word.replaceFirstChar { it.titlecase(Locale.getDefault()) } }

private fun EqualizerAssignmentTargetType.icon(): ImageVector = when (this) {
    EqualizerAssignmentTargetType.OUTPUT_DEVICE -> Icons.Rounded.Speaker
    EqualizerAssignmentTargetType.HEADPHONES -> Icons.Rounded.Headphones
    EqualizerAssignmentTargetType.BLUETOOTH_DEVICE -> Icons.Rounded.Bluetooth
    EqualizerAssignmentTargetType.USB_DAC -> Icons.Rounded.Usb
    EqualizerAssignmentTargetType.ALBUM -> Icons.Rounded.Album
    EqualizerAssignmentTargetType.ARTIST -> Icons.Rounded.Person
}

private fun EqualizerAssignmentTargetType.label(): Int = when (this) {
    EqualizerAssignmentTargetType.OUTPUT_DEVICE -> R.string.eq_target_speaker
    EqualizerAssignmentTargetType.HEADPHONES -> R.string.eq_target_headphones
    EqualizerAssignmentTargetType.BLUETOOTH_DEVICE -> R.string.eq_target_bluetooth
    EqualizerAssignmentTargetType.USB_DAC -> R.string.eq_target_usb
    EqualizerAssignmentTargetType.ALBUM -> R.string.eq_target_album
    EqualizerAssignmentTargetType.ARTIST -> R.string.eq_target_artist
}
