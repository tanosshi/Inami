package com.tanos.inami.data.metadata

import kotlinx.coroutines.flow.Flow
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.CustomMetadataProvider

interface EnrichmentSettings {
    fun observeAutoEnrichEnabled(): Flow<Boolean>
    fun observeAutoEnrichOnlineOnly(): Flow<Boolean>
    fun observeOptions(): Flow<Set<MetadataEnricherOption>>
    fun observeCustomProviders(): Flow<List<CustomMetadataProvider>>
}

interface EnrichmentSongSource {
    suspend fun songsNeedingEnrichment(limit: Int, onlineOnly: Boolean = false): List<PendingEnrichment>

    suspend fun songsNeedingEnrichmentAfter(
        afterSongId: Long,
        limit: Int,
        onlineOnly: Boolean = false,
    ): List<PendingEnrichment> = songsNeedingEnrichment(limit, onlineOnly)
}

data class PendingEnrichment(
    val songId: Long,
    val input: MetadataInput,
)
