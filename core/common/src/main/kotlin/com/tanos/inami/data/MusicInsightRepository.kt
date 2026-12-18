package com.tanos.inami.data

import com.tanos.inami.model.InsightRange
import com.tanos.inami.model.ListeningInsight
import kotlinx.coroutines.flow.Flow

interface MusicInsightRepository {
    /** Emits whenever a listen is recorded, so an open screen can refresh. */
    fun observeChanges(): Flow<Long>

    suspend fun insight(range: InsightRange): ListeningInsight

    /** Library song ids ranked by plays in [range], for saving as a playlist. Streamed and deleted songs are left out. */
    suspend fun topLibrarySongIds(range: InsightRange, limit: Int): List<Long>
}
