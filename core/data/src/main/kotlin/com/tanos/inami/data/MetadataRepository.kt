package com.tanos.inami.data

import androidx.paging.PagingData
import com.tanos.inami.data.metadata.MetadataDiff
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.MetadataSourceAttempt
import com.tanos.inami.data.metadata.SongComment
import com.tanos.inami.model.Song
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

sealed interface EnrichmentStatus {
    data object Idle : EnrichmentStatus
    data class Processing(
        val song: Song,
        val step: String,
        val completed: Int = 0,
        val total: Int = 0,
        val runId: String? = null,
        val failedCategories: Int = 0,
    ) : EnrichmentStatus
    data class Paused(
        val reason: String = "Paused by you",
        val runId: String? = null,
    ) : EnrichmentStatus
    data class Waiting(
        val reason: String,
        val resumesAtMillis: Long,
        val runId: String? = null,
    ) : EnrichmentStatus
    data class Failed(
        val message: String,
        val runId: String? = null,
        val failedCount: Int = 0,
    ) : EnrichmentStatus
    data class Completed(
        val enriched: Int,
        val failed: Int,
        val runId: String? = null,
    ) : EnrichmentStatus
}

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

    fun observe(songId: Long): Flow<MetadataResult?>

    suspend fun isEnriched(songId: Long): Boolean

    suspend fun cachedArtworkUri(artworkUrl: String): String?

    suspend fun fetchComments(
        songId: Long?,
        artist: String,
        title: String,
        sourceUrl: String? = null,
    ): List<SongComment>

    suspend fun fetchArtistComments(name: String): List<SongComment>

    fun triggerEnrichment()

    suspend fun startCategoryEnrichment(categories: Set<CustomProviderCategory>)

    fun observeCountNeedingEnrichment(): Flow<Int>

    fun observeSongsNeedingEnrichment(): Flow<List<Song>>

    fun observeEnrichedSongs(): Flow<List<Song>>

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

data class MetadataInspectorSummary(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val hasMetadata: Boolean,
    val enriched: Boolean,
    val refreshedAtEpochMs: Long?,
    val hasArtwork: Boolean,
    val hasLyrics: Boolean,
)

data class LyricsExportSummary(
    val syncedFound: Int,
    val exported: Int,
    val skipped: Int,
    val failed: Int,
)

class SkipEnrichmentException : Exception("Song skipped")

data class EnrichmentLogEntry(
    val timestampMillis: Long,
    val message: String,
    val isError: Boolean,
)
