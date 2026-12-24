package com.tanos.inami.data.metadata

import com.tanos.inami.data.EnrichmentRequest
import com.tanos.inami.model.CustomProviderCategory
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
    /** Every song [request] is about, with the kinds to look up for it. The size is the total of the run. */
    suspend fun plan(
        request: EnrichmentRequest,
        kinds: Set<CustomProviderCategory>,
        onlineOnly: Boolean,
    ): List<PlannedEnrichment>

    /** Null when the song left the library since the plan was made. */
    suspend fun load(planned: PlannedEnrichment): PendingEnrichment?

    /** Drops what is known about songs that no longer exist. */
    suspend fun forgetRemovedSongs() = Unit
}

data class PlannedEnrichment(
    val songId: Long,
    val kinds: Set<CustomProviderCategory>,
)

data class PendingEnrichment(
    val songId: Long,
    val input: MetadataInput,
    val kinds: Set<CustomProviderCategory>,
)
