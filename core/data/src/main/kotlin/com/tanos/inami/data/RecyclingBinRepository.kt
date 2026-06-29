package com.tanos.inami.data

import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow

interface RecyclingBinRepository {
    fun observeRecycled(): Flow<List<Song>>
    suspend fun recycle(songIds: List<Long>)
    suspend fun restore(songIds: List<Long>)
    suspend fun purge(songIds: List<Long>)
    suspend fun emptyExpired(retentionDays: Int): Int
    fun scheduleCleanup()
}
