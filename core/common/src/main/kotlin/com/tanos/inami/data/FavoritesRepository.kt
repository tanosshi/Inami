package com.tanos.inami.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface FavoritesRepository {
    fun observeFavorites(): Flow<Set<Long>>

    suspend fun setFavorite(songId: Long, favorite: Boolean)

    suspend fun setFavorites(songIds: Collection<Long>, favorite: Boolean) {
        songIds.forEach { setFavorite(it, favorite) }
    }

    suspend fun isFavorite(songId: Long): Boolean

    fun observeFavoriteAlbums(): Flow<Set<Long>>

    suspend fun setAlbumFavorite(albumId: Long, favorite: Boolean)

    fun observeFavoritePlaylists(): Flow<Set<Long>>

    suspend fun setPlaylistFavorite(playlistId: Long, favorite: Boolean)

    /** Empty for another device's library, which does not share liked artists. */
    fun observeFavoriteArtists(): Flow<List<FavoriteArtist>> = flowOf(emptyList())

    suspend fun setArtistsFavorite(artists: Collection<FavoriteArtist>, favorite: Boolean) {
        throw UnsupportedOperationException("Liked artists are kept on this phone only")
    }
}
