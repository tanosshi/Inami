package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.Song
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.CommunityCommentsFetchResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

interface MetadataService : AutoCloseable {
    val state: StateFlow<EnrichmentStatus>
    val enrichmentRun: Flow<EnrichmentRunSnapshot?> get() = flowOf(null)
    val enrichmentLogs: Flow<List<EnrichmentLogEntry>> get() = flowOf(emptyList())
    val enrichmentRetries: Flow<Map<Long, List<String>>> get() = flowOf(emptyMap())
    
    val higherQualityCandidates: StateFlow<List<Song>>
    val inspectorItems: StateFlow<List<MetadataInspectorItem>>
    
    fun observeSongsNeedingEnrichment(limit: Int = 12): Flow<List<Song>> = flowOf(emptyList())
    fun observeEnrichedSongs(limit: Int = 12): Flow<List<Song>> = flowOf(emptyList())
    fun observeCountNeedingEnrichment(): Flow<Int> = flowOf(0)
    fun observeCountEnrichedSongs(): Flow<Int> = flowOf(0)
    
    fun observeSongsById(ids: Set<Long>): Flow<List<Song>> = flowOf(emptyList())
    
    val metadataFileApplyState: StateFlow<MetadataFileApplyState> get() = MutableStateFlow(MetadataFileApplyState())

    fun enrich(settings: AppSettings, categories: Set<MetadataEnricherOption> = settings.metadataEnricherOptions)
    fun retry()
    fun cancel()
    fun endEnrichment() {}
    fun applyToFiles()
    fun scanHigherQuality()
    fun refreshInspector()
    
    fun skipCurrent() {}
    fun restartEnrichment() {}
    suspend fun resetEnrichmentQueue() {}
    fun dismissEnrichmentRun() {}
    fun retryFailedEnrichment() {}

    suspend fun fetchComments(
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
    
    fun grantWriteAccess(treeUri: String) {}
    fun dismissCompletedFileApply() {}
}

data class MetadataInspectorItem(
    val song: Song,
    val details: Map<String, String>,
)
