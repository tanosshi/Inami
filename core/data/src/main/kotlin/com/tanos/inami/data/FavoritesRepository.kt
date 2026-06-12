package com.tanos.inami.data

import kotlinx.coroutines.flow.Flow

interface FavoritesRepository {
    fun observeFavorites(): Flow<Set<Long>>

    suspend fun setFavorite(songId: Long, favorite: Boolean)

    suspend fun isFavorite(songId: Long): Boolean
}
