package com.tanos.inami.data.metadata

import kotlinx.coroutines.flow.Flow

interface EnrichmentSettings {
    fun observeAutoEnrichEnabled(): Flow<Boolean>
}

interface EnrichmentSongSource {
    suspend fun songsNeedingEnrichment(limit: Int): List<PendingEnrichment>
}

data class PendingEnrichment(
    val songId: Long,
    val input: MetadataInput,
)
