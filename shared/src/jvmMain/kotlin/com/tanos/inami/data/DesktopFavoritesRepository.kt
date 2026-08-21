package com.tanos.inami.data

import java.util.prefs.Preferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class DesktopFavoritesRepository(
    private val preferences: Preferences,
) : FavoritesRepository {
    private val songs = MutableStateFlow(preferences.readIds(SONGS_KEY))
    private val albums = MutableStateFlow(preferences.readIds(ALBUMS_KEY))
    private val playlists = MutableStateFlow(preferences.readIds(PLAYLISTS_KEY))

    override fun observeFavorites(): Flow<Set<Long>> = songs

    override suspend fun setFavorite(songId: Long, favorite: Boolean) = songs.updateStored(SONGS_KEY, songId, favorite)

    override suspend fun isFavorite(songId: Long): Boolean = songId in songs.value

    override fun observeFavoriteAlbums(): Flow<Set<Long>> = albums

    override suspend fun setAlbumFavorite(albumId: Long, favorite: Boolean) =
        albums.updateStored(ALBUMS_KEY, albumId, favorite)

    override fun observeFavoritePlaylists(): Flow<Set<Long>> = playlists

    override suspend fun setPlaylistFavorite(playlistId: Long, favorite: Boolean) =
        playlists.updateStored(PLAYLISTS_KEY, playlistId, favorite)

    private fun MutableStateFlow<Set<Long>>.updateStored(key: String, id: Long, enabled: Boolean) {
        val updated = if (enabled) value + id else value - id
        value = updated
        preferences.put(key, updated.sorted().joinToString(","))
        preferences.flush()
    }

    private companion object {
        const val SONGS_KEY = "favoriteSongIds"
        const val ALBUMS_KEY = "favoriteAlbumIds"
        const val PLAYLISTS_KEY = "favoritePlaylistIds"
    }
}

private fun Preferences.readIds(key: String): Set<Long> =
    get(key, "").split(',').mapNotNull(String::toLongOrNull).toSet()
