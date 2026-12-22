package com.tanos.inami.app

import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.shell.nav.*

fun backendSupports(route: NavKey, policy: BackendUiPolicy): Boolean {
    if (!policy.remote) return true
    return when (route) {
        // This phone's own settings and looks, whichever library is on screen.
        Home, Settings, Help, PlayerLook, LyricsAppearance, NotificationStyle, ProgressBarStyles, EqualizerSettings,
        MetadataEnricherSettings, is AccountLogin, StorageSense, DeviceCapabilities, is HeadGestures,
        is SettingsCategoryDetail -> true
        Tracks, Albums, Artists, Genres, GenresDetail, Folders, Favourites, FavouritesDetail, Search, RecentlyAdded,
        is AlbumDetail, is ArtistDetail, is ArtistLocalSongs, is GenreDetail, is SongProperties ->
            policy.capabilities.libraryBrowsing
        Playlists, is PlaylistDetail -> policy.capabilities.playlistBrowsing
        MostPlayed, RecentlyPlayed -> policy.capabilities.history && policy.capabilities.libraryBrowsing
        Lyrics -> policy.capabilities.lyrics
        else -> false
    }
}
