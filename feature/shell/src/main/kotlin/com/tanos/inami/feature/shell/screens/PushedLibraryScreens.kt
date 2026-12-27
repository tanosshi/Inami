package com.tanos.inami.feature.shell.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.app.backendSupports
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.feature.library.browse.LibraryEntityType
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.TrackSelectionController
import com.tanos.inami.feature.library.browse.hasActiveSortOrFilter
import com.tanos.inami.feature.library.browse.rememberTrackSelectionController
import com.tanos.inami.feature.library.hub.LibraryHubScreen
import com.tanos.inami.feature.library.hub.LibraryShelf
import com.tanos.inami.feature.library.playlist.PlaylistsLayoutAction
import com.tanos.inami.feature.shell.LibraryHandoffViewModel
import com.tanos.inami.feature.shell.nav.AlbumDetail
import com.tanos.inami.feature.shell.nav.Albums
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.Artists
import com.tanos.inami.feature.shell.nav.Downloads
import com.tanos.inami.feature.shell.nav.FavouritesDetail
import com.tanos.inami.feature.shell.nav.FolderPicker
import com.tanos.inami.feature.shell.nav.Folders
import com.tanos.inami.feature.shell.nav.GenresDetail
import com.tanos.inami.feature.shell.nav.MusicInsight
import com.tanos.inami.feature.shell.nav.Playlists
import com.tanos.inami.feature.shell.nav.RecentlyAdded
import com.tanos.inami.feature.shell.nav.RecentlyPlayed
import com.tanos.inami.feature.shell.nav.SongProperties
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.nav.routeMeta
import com.tanos.inami.feature.shell.shells.LibrarySortFilterHost
import com.tanos.inami.feature.shell.shells.SortFilterAction
import com.tanos.inami.feature.shell.shells.TrackSelectionTopBar

/** The page a row of the Library tab opens on top of it. */
internal fun LibraryShelf.toNavKey(): NavKey = when (this) {
    LibraryShelf.FAVOURITES -> FavouritesDetail
    LibraryShelf.PLAYLISTS -> Playlists
    LibraryShelf.ALBUMS -> Albums
    LibraryShelf.ARTISTS -> Artists
    LibraryShelf.TRACKS -> Tracks
    LibraryShelf.GENRES -> GenresDetail
    LibraryShelf.FOLDERS -> Folders
    LibraryShelf.RECENTLY_ADDED -> RecentlyAdded
    LibraryShelf.DOWNLOADS -> Downloads
    LibraryShelf.INSIGHTS -> MusicInsight
}

@Composable
internal fun LibraryScreen(
    onOpenPage: (NavKey) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    val policy = LocalBackendUiPolicy.current
    LibraryHubScreen(
        shelves = LibraryShelf.entries.filterTo(LinkedHashSet()) { backendSupports(it.toNavKey(), policy) },
        onOpen = { onOpenPage(it.toNavKey()) },
        onPlaySongs = { songs, songId -> handoff.playPlaylist(songs, songId) },
        onOpenHistory = { onOpenPage(RecentlyPlayed) }.takeIf { backendSupports(RecentlyPlayed, policy) },
        onChooseFolders = { onOpenPage(FolderPicker) }.takeIf { policy.localFiles },
        onOpenArtist = { onOpenPage(ArtistDetail(it.toString())) },
        onOpenAlbum = { onOpenPage(AlbumDetail(it.toString())) },
        onOpenProperties = { onOpenPage(SongProperties(it)) },
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

/**
 * A page that is also a tab, opened from the Library tab. The tab row's bar isn't there, so this brings its own with
 * the way back, sorting and the selection of songs. [content] gets the room below that bar.
 */
@Composable
internal fun PushedLibraryPage(
    route: NavKey,
    onNavigateUp: () -> Unit,
    onFixHabitData: () -> Unit,
    contentPadding: PaddingValues,
    viewModel: LibraryViewModel = hiltViewModel(),
    content: @Composable (Modifier, PaddingValues, TrackSelectionController) -> Unit,
) {
    val motion = InamiMotion.current
    val entityType = when (route) {
        Tracks -> LibraryEntityType.TRACKS
        Albums -> LibraryEntityType.ALBUMS
        Artists -> LibraryEntityType.ARTISTS
        Playlists -> LibraryEntityType.PLAYLISTS
        else -> null
    }
    val selection = rememberTrackSelectionController()
    var showSortFilter by rememberSaveable { mutableStateOf(false) }
    val sortFilter by (if (route == Playlists) viewModel.playlistSortFilterState else viewModel.sortFilterState)
        .collectAsStateWithLifecycle()
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AnimatedContent(
                targetState = selection.isActive,
                transitionSpec = motion.crossfade(),
                label = "pushedLibraryBar",
            ) { selecting ->
                if (selecting) {
                    TrackSelectionTopBar(selection)
                } else {
                    InamiTopBar(
                        title = routeMeta(route).label,
                        onNavigateUp = onNavigateUp,
                        actions = {
                            PlaylistsLayoutAction(visible = route == Playlists)
                            if (entityType != null) {
                                SortFilterAction(active = sortFilter.hasActiveSortOrFilter()) { showSortFilter = true }
                            }
                        },
                    )
                }
            }
        },
    ) { innerPadding ->
        content(
            Modifier.padding(top = innerPadding.calculateTopPadding()).fillMaxSize(),
            PaddingValues(bottom = contentPadding.calculateBottomPadding()),
            selection,
        )
    }
    if (showSortFilter && entityType != null) {
        LibrarySortFilterHost(
            entityType = entityType,
            viewModel = viewModel,
            onFixHabitData = onFixHabitData,
            onDismiss = { showSortFilter = false },
        )
    }
}
