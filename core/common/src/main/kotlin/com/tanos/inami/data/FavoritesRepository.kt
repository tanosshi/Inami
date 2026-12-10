package com.tanos.inami.data

import kotlinx.coroutines.flow.Flow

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
}
