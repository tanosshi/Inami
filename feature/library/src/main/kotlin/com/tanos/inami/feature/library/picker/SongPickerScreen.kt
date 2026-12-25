package com.tanos.inami.feature.library.picker

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.FabScrollState
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiErrorState
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.designsystem.component.rememberFabScrollState
import com.tanos.inami.designsystem.theme.partCorner
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.SongListItem
import kotlinx.coroutines.launch

private val ContentMaxWidth = 720.dp
private val ArtworkSize = 56.dp
private val ArtworkCorner = 12.dp

/** Space the last row keeps clear of the extended FAB: its 56dp height plus 16dp margins. */
private val FabClearance = 88.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongPickerScreen(
    target: SongPickerTarget,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SongPickerViewModel = hiltViewModel(),
) {
    LaunchedEffect(target) { viewModel.bind(target) }
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val tracks = viewModel.tracks.collectAsLazyPagingItems()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val artists by viewModel.artists.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val targetName by viewModel.targetName.collectAsStateWithLifecycle()
    val saveState by viewModel.saveState.collectAsStateWithLifecycle()
    val selection = viewModel.selected.collectAsStateWithLifecycle()
    val existing = viewModel.existing.collectAsStateWithLifecycle()
    val groupStates = viewModel.groupStates.collectAsStateWithLifecycle()
    val loadingGroups = viewModel.loadingGroups.collectAsStateWithLifecycle()
    val pickedEntities = viewModel.pickedEntityCount.collectAsStateWithLifecycle()
    val count = remember { derivedStateOf { selection.value.size + pickedEntities.value } }
    val favourites = target is SongPickerTarget.Favourites
    var tab by rememberSaveable { mutableStateOf(PickerTab.TRACKS) }
    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val fabScroll = rememberFabScrollState()
    val trackListState = rememberLazyListState()
    val albumListState = rememberLazyListState()
    val artistListState = rememberLazyListState()
    val busy = saveState != PickerSaveState.Idle
    val name = targetName ?: if (target is SongPickerTarget.Favourites) "Favourites" else null

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is SongPickerEvent.Saved -> {
                    haptic.successPulse()
                    Toast.makeText(context, savedText(event), Toast.LENGTH_SHORT).show()
                    onNavigateUp()
                }
                is SongPickerEvent.Message -> launch { snackbar.showSnackbar(event.text) }
            }
        }
    }

    val toggle: (() -> Unit) -> Unit = { action ->
        haptic.quickClick()
        action()
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(fabScroll)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            PickerTopBar(
                name = name,
                songsOnly = !favourites,
                count = count,
                busy = busy,
                scrollBehavior = scrollBehavior,
                onNavigateUp = onNavigateUp,
                onClear = {
                    haptic.quickClick()
                    viewModel.clearSelection()
                },
            )
        },
        floatingActionButton = {
            PickerFab(
                count = count,
                saveState = saveState,
                targetName = name,
                songsOnly = !favourites,
                icon = if (favourites) Icons.Rounded.Favorite else Icons.AutoMirrored.Rounded.PlaylistAdd,
                fabScroll = fabScroll,
                onClick = {
                    haptic.quickClick()
                    viewModel.save()
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = ContentMaxWidth)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                InamiSearchField(
                    query = query,
                    onQueryChange = viewModel::setQuery,
                    placeholder = "Search ${tab.noun}",
                )
                InamiConnectedChoiceGroup(
                    options = PickerTab.entries,
                    selected = tab,
                    onSelect = { tab = it },
                    label = PickerTab::label,
                    icon = PickerTab::icon,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val listPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = innerPadding.calculateBottomPadding() + FabClearance,
            )
            AnimatedContent(
                targetState = tab,
                transitionSpec = motion.crossfade(),
                label = "pickerTab",
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = ContentMaxWidth)
                    .fillMaxWidth(),
            ) { current ->
                when (current) {
                    PickerTab.TRACKS -> TrackList(
                        tracks = tracks,
                        query = query,
                        targetName = name,
                        selection = selection,
                        existing = existing,
                        listState = trackListState,
                        contentPadding = listPadding,
                        onToggle = { id -> toggle { viewModel.toggleSong(id) } },
                    )
                    PickerTab.ALBUMS -> GroupList(
                        groups = albums,
                        query = query,
                        noun = "albums",
                        targetName = name,
                        groupStates = groupStates,
                        loadingGroups = loadingGroups,
                        listState = albumListState,
                        contentPadding = listPadding,
                        keyOf = { SongPickerViewModel.albumKey(it.id) },
                        titleOf = Album::name,
                        supportingOf = { "${songCount(it.trackCount)} · ${it.artistName}" },
                        artworkOf = Album::artworkUri,
                        circularArt = false,
                        addedLabel = if (favourites) "Already in" else "All in",
                        onToggle = { album -> toggle { viewModel.toggleAlbum(album) } },
                    )
                    PickerTab.ARTISTS -> GroupList(
                        groups = artists,
                        query = query,
                        noun = "artists",
                        targetName = name,
                        groupStates = groupStates,
                        loadingGroups = loadingGroups,
                        listState = artistListState,
                        contentPadding = listPadding,
                        keyOf = { SongPickerViewModel.artistKey(it.id) },
                        titleOf = Artist::name,
                        supportingOf = { songCount(it.trackCount) },
                        artworkOf = Artist::imageUri,
                        circularArt = true,
                        addedLabel = if (favourites) "Already in" else "All in",
                        onToggle = { artist -> toggle { viewModel.toggleArtist(artist) } },
                    )
                }
            }
        }
    }
}

private enum class PickerTab(val label: String, val icon: ImageVector, val noun: String) {
    TRACKS("Tracks", Icons.Rounded.MusicNote, "tracks"),
    ALBUMS("Albums", Icons.Rounded.Album, "albums"),
    ARTISTS("Artists", Icons.Rounded.Person, "artists"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PickerTopBar(
    name: String?,
    songsOnly: Boolean,
    count: State<Int>,
    busy: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
    onNavigateUp: () -> Unit,
    onClear: () -> Unit,
) {
    val motion = InamiMotion.current
    LargeFlexibleTopAppBar(
        title = {
            Text(
                text = if (name == null) "Add songs" else "Add to $name",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        subtitle = {
            AnimatedContent(
                targetState = count.value,
                transitionSpec = {
                    val up = targetState > initialState
                    (slideInVertically(motion.fastSpatial()) { if (up) it else -it } + fadeIn(motion.fastEffects()))
                        .togetherWith(slideOutVertically(motion.fastSpatial()) { if (up) -it else it } + fadeOut(motion.fastEffects()))
                },
                label = "pickerCount",
            ) { selected ->
                Text(
                    text = when (selected) {
                        0 -> "Pick tracks, albums or artists"
                        else -> if (songsOnly) "${songCount(selected)} selected" else "$selected selected"
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        navigationIcon = {
            InamiTooltip("Back") {
                IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        },
        actions = {
            AnimatedVisibility(
                visible = count.value > 0 && !busy,
                enter = scaleIn(motion.fastSpatial()) + fadeIn(motion.fastEffects()),
                exit = scaleOut(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
            ) {
                InamiTooltip("Clear selection") {
                    IconButton(onClick = onClear, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Deselect, contentDescription = "Clear selection")
                    }
                }
            }
        },
        scrollBehavior = scrollBehavior,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PickerFab(
    count: State<Int>,
    saveState: PickerSaveState,
    targetName: String?,
    songsOnly: Boolean,
    icon: ImageVector,
    fabScroll: FabScrollState,
    onClick: () -> Unit,
) {
    val motion = InamiMotion.current
    val busy = saveState != PickerSaveState.Idle
    val selected = count.value
    AnimatedVisibility(
        visible = selected > 0 || busy,
        enter = scaleIn(motion.spatial(), initialScale = 0.6f) + fadeIn(motion.effects()),
        exit = scaleOut(motion.fastSpatial(), targetScale = 0.6f) + fadeOut(motion.fastEffects()),
    ) {
        val description = when (saveState) {
            PickerSaveState.Idle -> "Add ${if (songsOnly) songCount(selected) else selected} to ${targetName ?: "the playlist"}"
            PickerSaveState.Saving -> if (songsOnly) "Adding songs" else "Adding"
            is PickerSaveState.Matching -> "Matching songs on ${saveState.service.label}, ${saveState.done} of ${saveState.total}"
        }
        SmallExtendedFloatingActionButton(
            onClick = { if (!busy) onClick() },
            expanded = fabScroll.expanded || busy,
            modifier = Modifier.semantics { contentDescription = description },
            icon = {
                when (saveState) {
                    PickerSaveState.Idle -> Icon(icon, contentDescription = null)
                    PickerSaveState.Saving -> LoadingIndicator(
                        modifier = Modifier.size(24.dp),
                        color = LocalContentColor.current,
                    )
                    is PickerSaveState.Matching -> CircularWavyProgressIndicator(
                        progress = { saveState.done.toFloat() / saveState.total.coerceAtLeast(1) },
                        modifier = Modifier.size(24.dp),
                        color = LocalContentColor.current,
                    )
                }
            },
            text = {
                when (saveState) {
                    PickerSaveState.Idle -> AnimatedContent(
                        targetState = selected,
                        transitionSpec = {
                            val up = targetState > initialState
                            (slideInVertically(motion.fastSpatial()) { if (up) it else -it } + fadeIn(motion.fastEffects()))
                                .togetherWith(slideOutVertically(motion.fastSpatial()) { if (up) -it else it } + fadeOut(motion.fastEffects()))
                        },
                        label = "fabCount",
                    ) { value -> Text("Add $value") }
                    PickerSaveState.Saving -> Text("Adding")
                    is PickerSaveState.Matching -> Text("Matching ${saveState.done}/${saveState.total}")
                }
            },
        )
    }
}

@Composable
private fun TrackList(
    tracks: LazyPagingItems<SongListItem>,
    query: String,
    targetName: String?,
    selection: State<Set<Long>>,
    existing: State<Set<Long>>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onToggle: (Long) -> Unit,
) {
    val refresh = tracks.loadState.refresh
    when {
        tracks.itemCount == 0 && refresh is LoadState.Loading -> PickerLoading()
        tracks.itemCount == 0 && refresh is LoadState.Error -> InamiErrorState(
            message = "Couldn't load your tracks",
            actionLabel = "Retry",
            onAction = tracks::retry,
        )
        tracks.itemCount == 0 && query.isBlank() -> InamiEmptyState(
            message = "No tracks yet",
            hint = "Scan a music folder and its songs show up here.",
        )
        tracks.itemCount == 0 -> NoMatches(query)
        else -> LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            items(
                count = tracks.itemCount,
                key = tracks.itemKey { it.id },
                contentType = tracks.itemContentType { "pickerTrack" },
            ) { index ->
                val song = tracks[index] ?: return@items
                val checked by remember(song.id, selection) { derivedStateOf { song.id in selection.value } }
                val added by remember(song.id, existing) { derivedStateOf { song.id in existing.value } }
                PickerItem(
                    index = index,
                    count = tracks.itemCount,
                    title = song.title,
                    supporting = if (added) "Already in ${targetName ?: "this playlist"}" else "${song.artist} · ${song.album}",
                    artworkUri = song.artworkUri,
                    circularArt = false,
                    checked = checked,
                    added = added,
                    onToggle = { onToggle(song.id) },
                ) {
                    if (added) AddedMark() else Checkbox(checked = checked, onCheckedChange = null)
                }
            }
        }
    }
}

@Composable
private fun <T> GroupList(
    groups: PickerGroups<T>,
    query: String,
    noun: String,
    targetName: String?,
    groupStates: State<Map<String, GroupSelection>>,
    loadingGroups: State<Set<String>>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    keyOf: (T) -> String,
    titleOf: (T) -> String,
    supportingOf: (T) -> String,
    artworkOf: (T) -> String?,
    circularArt: Boolean,
    addedLabel: String,
    onToggle: (T) -> Unit,
) {
    when {
        groups.loading -> PickerLoading()
        groups.failed -> InamiErrorState(message = "Couldn't load your $noun")
        groups.libraryCount == 0 -> InamiEmptyState(
            message = "No $noun yet",
            hint = "Scan a music folder and its $noun show up here.",
        )
        groups.items.isEmpty() -> NoMatches(query)
        else -> LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            val total = groups.items.size
            items(
                count = total,
                key = { keyOf(groups.items[it]) },
                contentType = { "pickerGroup" },
            ) { index ->
                val group = groups.items[index]
                val key = keyOf(group)
                val state by remember(key, groupStates) {
                    derivedStateOf { groupStates.value[key] ?: GroupSelection.NONE }
                }
                val loading by remember(key, loadingGroups) { derivedStateOf { key in loadingGroups.value } }
                val added = state == GroupSelection.ADDED
                PickerItem(
                    index = index,
                    count = total,
                    title = titleOf(group),
                    supporting = if (added) "$addedLabel ${targetName ?: "this playlist"}" else supportingOf(group),
                    artworkUri = artworkOf(group),
                    circularArt = circularArt,
                    checked = state == GroupSelection.ALL,
                    added = added,
                    partial = state == GroupSelection.PARTIAL,
                    onToggle = { onToggle(group) },
                ) {
                    when {
                        loading -> LoadingIndicator(Modifier.size(32.dp))
                        added -> AddedMark()
                        else -> TriStateCheckbox(
                            state = when (state) {
                                GroupSelection.ALL -> ToggleableState.On
                                GroupSelection.PARTIAL -> ToggleableState.Indeterminate
                                else -> ToggleableState.Off
                            },
                            onClick = null,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PickerItem(
    index: Int,
    count: Int,
    title: String,
    supporting: String,
    artworkUri: String?,
    circularArt: Boolean,
    checked: Boolean,
    added: Boolean,
    onToggle: () -> Unit,
    partial: Boolean = false,
    trailing: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        checked = checked,
        onCheckedChange = { onToggle() },
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        enabled = !added,
        colors = ListItemDefaults.segmentedColors(
            containerColor = colors.surfaceContainer,
            disabledContainerColor = colors.surfaceContainerLow,
        ),
        modifier = Modifier.semantics { if (partial) stateDescription = "Some songs selected" },
        leadingContent = { PickerArtwork(artworkUri, selected = checked, circular = circularArt) },
        trailingContent = trailing,
        supportingContent = { Text(supporting, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    ) {
        Text(
            text = title,
            style = if (checked) MaterialTheme.typography.bodyLargeEmphasized else MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PickerArtwork(model: String?, selected: Boolean, circular: Boolean) {
    val motion = InamiMotion.current
    val round = selected != circular
    val corner = animateDpAsState(
        targetValue = if (round) ArtworkSize / 2 else partCorner(CornerPart.LIST_COVER, ArtworkCorner),
        animationSpec = motion.fastSpatial(),
        label = "pickerArtworkCorner",
    )
    Box(
        Modifier
            .size(ArtworkSize)
            .graphicsLayer {
                shape = RoundedCornerShape(corner.value.coerceAtLeast(0.dp))
                clip = true
            },
    ) {
        ArtworkImage(
            model = model,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            shape = RectangleShape,
        )
    }
}

@Composable
private fun AddedMark() {
    Icon(
        Icons.Rounded.CheckCircle,
        contentDescription = null,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PickerLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        LoadingIndicator(Modifier.semantics { contentDescription = "Loading your library" })
    }
}

@Composable
private fun NoMatches(query: String) {
    InamiEmptyState(
        message = "Nothing matches “${query.trim()}”",
        icon = Icons.Rounded.SearchOff,
        hint = "Check the spelling or try fewer words.",
    )
}

private fun songCount(count: Int): String = if (count == 1) "1 song" else "$count songs"

private fun savedText(event: SongPickerEvent.Saved): String = when {
    !event.songsOnly -> "Added ${event.added} to ${event.targetName}"
    event.added < event.requested -> "Added ${event.added} of ${event.requested} songs to ${event.targetName}"
    else -> "Added ${songCount(event.added)} to ${event.targetName}"
}
