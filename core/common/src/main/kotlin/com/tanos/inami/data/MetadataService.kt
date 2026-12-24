package com.tanos.inami.data

import com.tanos.inami.model.CustomProviderCategory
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

    val higherQualityCandidates: StateFlow<List<Song>>
    val inspectorItems: StateFlow<List<MetadataInspectorItem>>
    
    fun observeSongsNeedingEnrichment(limit: Int = 12): Flow<List<Song>> = flowOf(emptyList())
    fun observeEnrichedSongs(limit: Int = 12): Flow<List<Song>> = flowOf(emptyList())
    /** Totals for [kinds], and one count for each kind with a source. Null [kinds] stands for all of those. */
    fun observeSongInfoCounts(kinds: Set<CustomProviderCategory>? = null): Flow<SongInfoCounts> = flowOf(SongInfoCounts())
    fun observeSongInfoMisses(limit: Int = 50): Flow<List<SongInfoMiss>> = flowOf(emptyList())

    val metadataFileApplyState: StateFlow<MetadataFileApplyState> get() = MutableStateFlow(MetadataFileApplyState())

    /** Fills in what is missing; null [kinds] stands for every kind with a source. */
    fun enrich(kinds: Set<CustomProviderCategory>? = null)

    /** Goes on with the last run. */
    fun retry()
    fun cancel()
    fun endEnrichment() {}
    fun applyToFiles()

    fun skipSong(songId: Long) {}

    /** Looks everything up again, also what is already there. */
    fun enrichEverything(kinds: Set<CustomProviderCategory>? = null) {}
    fun dismissEnrichmentRun() {}

    /** Tries the songs again that were looked up without a result. */
    fun retryMisses() {}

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

    /** Ends the file queue. Files that are written stay written, the rest are left alone. */
    fun stopFileApply() {}
}

data class MetadataInspectorItem(
    val song: Song,
    val details: Map<String, String>,
)
