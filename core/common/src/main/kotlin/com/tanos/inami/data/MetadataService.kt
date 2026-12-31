package com.tanos.inami.data

import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.CommunityCommentsFetchResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

interface MetadataService : AutoCloseable {
    val state: StateFlow<EnrichmentStatus>
    val enrichmentRun: Flow<EnrichmentRunSnapshot?> get() = flowOf(null)

    /** Songs on the phone that have info to write into their files. */
    fun observeFileSongIds(): Flow<List<Long>> = flowOf(emptyList())
    /** Totals for [kinds], and one count for each kind with a source. Null [kinds] stands for all of those. */
    fun observeSongInfoCounts(kinds: Set<CustomProviderCategory>? = null): Flow<SongInfoCounts> = flowOf(SongInfoCounts())

    /** Songs that show no cover, whether or not a source for covers is chosen. */
    suspend fun songsWithoutCover(): Int = 0

    fun observeSongInfoMisses(limit: Int = 50): Flow<List<SongInfoMiss>> = flowOf(emptyList())

    val metadataFileApplyState: StateFlow<MetadataFileApplyState> get() = MutableStateFlow(MetadataFileApplyState())

    /** Fills in what is missing; null [kinds] stands for every kind with a source. */
    fun enrich(kinds: Set<CustomProviderCategory>? = null)

    /** Goes on with the last run. */
    fun retry()
    fun cancel()
    fun endEnrichment() {}
    fun applyToFiles(request: FileWriteRequest) {}
    fun putOldFileInfoBack() {}
    fun deleteOldFileInfo() {}

    fun skipSong(songId: Long) {}

    /** The rest of the run no longer waits for sources that are busy. */
    fun skipBusySources() {}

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
    
    /** Goes on after Android allowed the files that [MetadataFileApplyPhase.PermissionDenied] asked for. */
    fun continueFileApply() {}
    fun dismissCompletedFileApply() {}
    fun finishUnfinishedFiles() {}
    fun dismissUnfinishedFiles() {}

    /** Ends the file queue. Files that are written stay written, the rest are left alone. */
    fun stopFileApply() {}
}
