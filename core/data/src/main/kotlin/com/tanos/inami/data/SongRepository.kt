package com.tanos.inami.data

import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow

interface SongRepository {
    fun observeSongs(): Flow<List<Song>>
    suspend fun refresh()
}
