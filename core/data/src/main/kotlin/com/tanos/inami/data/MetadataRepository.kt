package com.tanos.inami.data

import androidx.paging.PagingData
import com.tanos.inami.data.metadata.MetadataDiff
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.MetadataSourceAttempt
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.model.Song
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface MetadataRepository {
    fun metadataInspectorSummaries(): Flow<PagingData<MetadataInspectorSummary>> =
        flowOf(PagingData.empty())

    suspend fun cachedMetadata(songId: Long): MetadataResult? = null

    suspend fun enrich(
        songId: Long,
        input: MetadataInput,
        batchCompleted: Int = 0,
        batchTotal: Int = 0,
        options: Set<MetadataEnricherOption> = MetadataEnricherOption.entries.toSet(),
        customProviderCategories: Set<CustomProviderCategory>? = null,
        onProgress: (Song, String) -> Unit = { _, _ -> },
    ): Pair<MetadataResult, List<MetadataDiff>>

    /** Enriches one song outside the enrichment queue: no status updates, and the queue's stop or skip never touch it. */
    suspend fun enrichQuietly(
        songId: Long,
        input: MetadataInput,
        options: Set<MetadataEnricherOption>,
        customProviderCategories: Set<CustomProviderCategory>? = null,
    ) {
        enrich(songId, input, options = options, customProviderCategories = customProviderCategories)
    }

    fun observe(songId: Long): Flow<MetadataResult?>

    suspend fun isEnriched(songId: Long): Boolean

    suspend fun cachedArtworkUri(artworkUrl: String): String?

    suspend fun fetchComments(
        songId: Long?,
        artist: String,
        title: String,
        sourceUrl: String? = null,
        forceRefresh: Boolean = false,
        onPartial: (suspend (List<EnrichedComment>) -> Unit)? = null,
    ): List<EnrichedComment>

    suspend fun fetchMoreComments(
        songId: Long?,
        artist: String,
        title: String,
        sourceUrl: String? = null,
    ): List<EnrichedComment> = emptyList()

    fun fetchCommentsIncremental(
        artist: String,
        title: String,
        sourceUrl: String? = null,
        enabledOptions: Set<MetadataEnricherOption>? = null,
    ): Flow<CommunityCommentsFetchResult> = flowOf()

    suspend fun fetchArtistComments(name: String): List<EnrichedComment>

    fun triggerEnrichment()

    suspend fun startCategoryEnrichment(categories: Set<CustomProviderCategory>)

    fun observeCountNeedingEnrichment(): Flow<Int>

    fun observeCountEnrichedSongs(): Flow<Int>

    fun observeSongsNeedingEnrichment(limit: Int = 12): Flow<List<Song>>

    fun observeEnrichedSongs(limit: Int = 12): Flow<List<Song>>

    fun observeSongsById(ids: Set<Long>): Flow<List<Song>>

    fun observeEnrichmentStatus(): Flow<EnrichmentStatus>

    fun observeEnrichmentRun(): Flow<EnrichmentRunSnapshot?> = flowOf(null)

    fun startEnrichmentRun(runId: String, requestedCategories: Set<String>, totalSongs: Int) = Unit

    fun updateEnrichmentCategory(runId: String, progress: EnrichmentCategoryProgress) = Unit

    fun finishEnrichmentRun(
        runId: String,
        state: EnrichmentRunState,
        completedSongs: Int,
        failedSongs: Int,
    ) = Unit

    fun dismissEnrichmentRun() = Unit

    fun skipCurrent()

    fun stopEnrichment()

    /** Cancels the run outright, unlike [stopEnrichment] which keeps it as paused and resumable. */
    fun endEnrichment()

    fun restartEnrichment()

    suspend fun resetEnrichmentQueue()

    fun updateEnrichmentStatus(status: EnrichmentStatus)

    fun observeEnrichmentLogs(): Flow<List<EnrichmentLogEntry>>

    fun observeEnrichmentRetries(): Flow<Map<Long, List<String>>>

    fun recordEnrichmentDiagnostics(
        songId: Long,
        title: String,
        attempts: List<MetadataSourceAttempt>,
        missingFields: List<String>,
    )

    fun clearEnrichmentDiagnostics()

    suspend fun retryFailedEnrichment()

    suspend fun exportCachedSyncedLyrics(destinationTreeUri: String): LyricsExportSummary
}

data class LyricsExportSummary(
    val syncedFound: Int,
    val exported: Int,
    val skipped: Int,
    val failed: Int,
)

class SkipEnrichmentException : Exception("Song skipped")
