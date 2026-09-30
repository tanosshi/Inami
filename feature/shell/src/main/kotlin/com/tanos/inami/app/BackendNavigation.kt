package com.tanos.inami.app

import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.shell.nav.*

internal fun backendRoot(route: NavKey, policy: BackendUiPolicy): NavKey {
    val root = when (route) {
        is AlbumDetail -> Albums
        is ArtistDetail, is ArtistLocalSongs, is ArtistOnlineSongs -> Artists
        is GenreDetail -> Genres
        is PlaylistDetail, is PlaylistCrossSync, is OnlinePlaylistDetail, is SmartPlaylistEditor -> Playlists
        is SettingsCategoryDetail -> Settings
        is SongProperties, is TagEditor -> Tracks
        else -> route
    }
    return if (backendSupports(root, policy)) root else Home
}

fun backendSupports(route: NavKey, policy: BackendUiPolicy): Boolean {
    if (!policy.remote) return true
    return when (route) {
        Home, Settings, Help -> true
        Tracks, Albums, Artists, Genres, Folders, Favourites, Search,
        is AlbumDetail, is ArtistDetail, is ArtistLocalSongs, is GenreDetail, is SongProperties ->
            policy.capabilities.libraryBrowsing
        Playlists, is PlaylistDetail -> policy.capabilities.playlistBrowsing
        MostPlayed, RecentlyPlayed -> policy.capabilities.history
        Lyrics -> policy.capabilities.lyrics
        else -> false
    }
}
