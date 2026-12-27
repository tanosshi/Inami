package com.tanos.inami.feature.library.hub

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiErrorState
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.library.R
import com.tanos.inami.feature.library.browse.SongActionsSheet
import com.tanos.inami.feature.library.home.HomeEdgePadding
import com.tanos.inami.feature.library.home.HomeSection
import com.tanos.inami.feature.library.home.HomeSongMenu
import com.tanos.inami.feature.library.home.LocalHomeSongMenu
import com.tanos.inami.feature.library.home.RecentlyAddedRow
import com.tanos.inami.feature.library.insight.InsightFormat
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Song

private val CollectionShelves = listOf(
    LibraryShelf.FAVOURITES,
    LibraryShelf.PLAYLISTS,
    LibraryShelf.ALBUMS,
    LibraryShelf.ARTISTS,
    LibraryShelf.TRACKS,
    LibraryShelf.GENRES,
    LibraryShelf.FOLDERS,
)

private val ActivityShelves = LibraryShelf.entries - CollectionShelves.toSet()

/**
 * The Library tab: one row for every page of the library, and what was played last below them.
 *
 * [shelves] leaves out the pages the library on screen doesn't share. [onOpenHistory] and [onChooseFolders] are null
 * where there is no history to show and no folder to choose.
 */
@Composable
fun LibraryHubScreen(
    shelves: Set<LibraryShelf>,
    onOpen: (LibraryShelf) -> Unit,
    onPlaySongs: (List<Song>, Long) -> Unit,
    onOpenHistory: (() -> Unit)?,
    onChooseFolders: (() -> Unit)?,
    onOpenArtist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenProperties: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: LibraryHubViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recent by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val collection = remember(shelves) { CollectionShelves.filter(shelves::contains) }
    val activity = remember(shelves) { ActivityShelves.filter(shelves::contains) }
    var songMenu by remember { mutableStateOf<HomeSongMenu?>(null) }
    val openSongMenu = remember { { menu: HomeSongMenu -> songMenu = menu } }

    CompositionLocalProvider(LocalHomeSongMenu provides openSongMenu) {
        LibraryHubContent(
            collection = collection,
            activity = activity,
            state = state,
            recent = recent,
            onOpen = onOpen,
            onPlaySongs = onPlaySongs,
            onOpenHistory = onOpenHistory,
            onChooseFolders = onChooseFolders,
            onRetry = viewModel::retryRecentlyPlayed,
            contentPadding = contentPadding,
            modifier = modifier,
        )
    }
    songMenu?.let { menu ->
        SongActionsSheet(
            song = menu.song,
            onDismiss = { songMenu = null },
            onOpenArtist = onOpenArtist,
            onOpenAlbum = onOpenAlbum,
            onOpenProperties = onOpenProperties,
            onPlay = menu.play,
        )
    }
}

@Composable
internal fun LibraryHubContent(
    collection: List<LibraryShelf>,
    activity: List<LibraryShelf>,
    state: LibraryHubState,
    recent: UiState<List<Song>>,
    onOpen: (LibraryShelf) -> Unit,
    onPlaySongs: (List<Song>, Long) -> Unit,
    onOpenHistory: (() -> Unit)?,
    onChooseFolders: (() -> Unit)?,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val direction = LocalLayoutDirection.current
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = MaximumContentWidth).fillMaxSize().testTag("library_hub"),
            contentPadding = PaddingValues(
                start = contentPadding.calculateStartPadding(direction),
                top = contentPadding.calculateTopPadding() + 16.dp,
                end = contentPadding.calculateEndPadding(direction),
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item(key = "title", contentType = "title") {
                Text(
                    stringResource(R.string.library_hub_title),
                    style = MaterialTheme.typography.displaySmallEmphasized,
                    modifier = Modifier
                        .padding(start = HomeEdgePadding, end = HomeEdgePadding, bottom = 20.dp)
                        .semantics { heading() },
                )
            }
            shelfGroup(collection, state, onOpen)
            if (activity.isNotEmpty()) {
                item(key = "groupGap", contentType = "gap") { Spacer(Modifier.height(SegmentedListDefaults.SectionSpacing)) }
                shelfGroup(activity, state, onOpen)
            }
            if (onOpenHistory != null) {
                item(key = "recent", contentType = "recent") {
                    RecentlyPlayed(
                        recent = recent,
                        libraryIsEmpty = state.libraryIsEmpty,
                        onSongClick = onPlaySongs,
                        onOpenHistory = onOpenHistory,
                        onChooseFolders = onChooseFolders,
                        onRetry = onRetry,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.shelfGroup(shelves: List<LibraryShelf>, state: LibraryHubState, onOpen: (LibraryShelf) -> Unit) {
    itemsIndexed(shelves, key = { _, shelf -> shelf.name }, contentType = { _, _ -> "shelf" }) { index, shelf ->
        ShelfRow(
            shelf = shelf,
            index = index,
            count = shelves.size,
            songs = state.counts[shelf],
            activeDownloads = if (shelf == LibraryShelf.DOWNLOADS) state.activeDownloads else 0,
            onClick = { onOpen(shelf) },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShelfRow(shelf: LibraryShelf, index: Int, count: Int, songs: Int?, activeDownloads: Int, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val favourites = shelf == LibraryShelf.FAVOURITES
    val number = when {
        activeDownloads > 0 -> stringResource(R.string.library_hub_active_downloads, activeDownloads)
        songs != null -> InsightFormat.count(songs)
        else -> null
    }
    SegmentedListItem(
        index = index,
        count = count,
        onClick = {
            haptic.quickClick()
            onClick()
        },
        modifier = Modifier
            .padding(horizontal = HomeEdgePadding)
            .padding(bottom = if (index == count - 1) 0.dp else SegmentedListDefaults.Gap)
            .testTag("shelf_" + shelf.name.lowercase()),
        contentPadding = ShelfPadding,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    color = if (favourites) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                    shape = if (favourites) MaterialShapes.Cookie9Sided.toShape() else cardShape(12.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                shelf.icon,
                contentDescription = null,
                tint = if (favourites) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            stringResource(shelf.label),
            style = if (favourites) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        AnimatedVisibility(
            visible = number != null,
            enter = fadeIn(motion.effects()),
            exit = fadeOut(motion.fastEffects()),
        ) {
            Text(
                rememberLastShown(number).orEmpty(),
                style = MaterialTheme.typography.labelLarge.tabularFigures(),
                color = if (activeDownloads > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RecentlyPlayed(
    recent: UiState<List<Song>>,
    libraryIsEmpty: Boolean,
    onSongClick: (List<Song>, Long) -> Unit,
    onOpenHistory: () -> Unit,
    onChooseFolders: (() -> Unit)?,
    onRetry: () -> Unit,
) {
    val stateModifier = Modifier.fillMaxWidth().padding(horizontal = HomeEdgePadding)
    HomeSection(
        title = stringResource(R.string.library_hub_recently_played),
        actionLabel = stringResource(R.string.library_hub_see_all).takeIf { recent is UiState.Content },
        onAction = onOpenHistory,
        modifier = Modifier.padding(top = 28.dp),
    ) {
        when (recent) {
            is UiState.Content -> RecentlyAddedRow(recent.data) { id -> onSongClick(recent.data, id) }
            UiState.Loading -> LoadingTiles()
            UiState.Empty -> if (libraryIsEmpty && onChooseFolders != null) {
                InamiEmptyState(
                    message = stringResource(R.string.library_hub_no_music),
                    hint = stringResource(R.string.library_hub_no_music_hint),
                    icon = Icons.Outlined.LibraryMusic,
                    actionLabel = stringResource(R.string.library_hub_choose_folders),
                    onAction = onChooseFolders,
                    compact = true,
                    modifier = stateModifier,
                )
            } else {
                InamiEmptyState(
                    message = stringResource(R.string.library_hub_nothing_played),
                    hint = stringResource(R.string.library_hub_nothing_played_hint),
                    icon = Icons.Outlined.History,
                    compact = true,
                    modifier = stateModifier,
                )
            }
            is UiState.Error -> InamiErrorState(
                message = stringResource(R.string.library_hub_history_failed),
                actionLabel = stringResource(R.string.library_hub_try_again),
                onAction = onRetry,
                compact = true,
                modifier = stateModifier,
            )
        }
    }
}

/** As big as the tiles that follow, so nothing jumps once they are there. */
@Composable
private fun LoadingTiles() {
    val loading = stringResource(R.string.library_hub_loading_history)
    Row(
        modifier = Modifier.padding(start = HomeEdgePadding, bottom = 44.dp).semantics { contentDescription = loading },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(2) {
            Box(Modifier.size(136.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, InamiArtworkShapes.tile))
        }
    }
}

private val LibraryShelf.icon: ImageVector
    get() = when (this) {
        LibraryShelf.FAVOURITES -> Icons.Filled.Favorite
        LibraryShelf.PLAYLISTS -> Icons.AutoMirrored.Filled.QueueMusic
        LibraryShelf.ALBUMS -> Icons.Filled.Album
        LibraryShelf.ARTISTS -> Icons.Filled.Person
        LibraryShelf.TRACKS -> Icons.Filled.MusicNote
        LibraryShelf.GENRES -> Icons.Filled.Category
        LibraryShelf.FOLDERS -> Icons.Filled.Folder
        LibraryShelf.RECENTLY_ADDED -> Icons.Filled.LibraryAdd
        LibraryShelf.DOWNLOADS -> Icons.Filled.Download
        LibraryShelf.INSIGHTS -> Icons.Filled.Insights
    }

@get:StringRes
private val LibraryShelf.label: Int
    get() = when (this) {
        LibraryShelf.FAVOURITES -> R.string.library_hub_favourites
        LibraryShelf.PLAYLISTS -> R.string.library_hub_playlists
        LibraryShelf.ALBUMS -> R.string.library_hub_albums
        LibraryShelf.ARTISTS -> R.string.library_hub_artists
        LibraryShelf.TRACKS -> R.string.library_hub_tracks
        LibraryShelf.GENRES -> R.string.library_hub_genres
        LibraryShelf.FOLDERS -> R.string.library_hub_folders
        LibraryShelf.RECENTLY_ADDED -> R.string.library_hub_recently_added
        LibraryShelf.DOWNLOADS -> R.string.library_hub_downloads
        LibraryShelf.INSIGHTS -> R.string.library_hub_insights
    }

// 28dp group corner - 16dp padding = the 12dp corner of the icon tiles.
private val ShelfPadding = PaddingValues(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)
private val MaximumContentWidth = 840.dp
