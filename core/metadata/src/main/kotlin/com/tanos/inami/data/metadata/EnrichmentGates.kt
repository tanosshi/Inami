package com.tanos.inami.data.metadata

import kotlinx.coroutines.flow.Flow
import com.tanos.inami.model.MetadataEnricherOption

interface EnrichmentSettings {
    fun observeAutoEnrichEnabled(): Flow<Boolean>
    fun observeOptions(): Flow<Set<MetadataEnricherOption>>
}

interface EnrichmentSongSource {
    suspend fun songsNeedingEnrichment(limit: Int): List<PendingEnrichment>
}

data class PendingEnrichment(
    val songId: Long,
    val input: MetadataInput,
)
