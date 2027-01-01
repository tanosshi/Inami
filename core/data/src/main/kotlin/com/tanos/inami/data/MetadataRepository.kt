package com.tanos.inami.data

import androidx.paging.PagingData
import com.tanos.inami.data.metadata.MetadataDiff
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.PendingEnrichment
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.model.Song
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface MetadataRepository {
    fun metadataInspectorSummaries(): Flow<PagingData<MetadataInspectorSummary>> =
        flowOf(PagingData.empty())

    suspend fun cachedMetadata(songId: Long): MetadataResult? = null

    /**
     * Looks up one song. Null [options] uses the sources the person switched on. Kinds in [refetch] are looked up
     * again even if they are already stored.
     */
    suspend fun enrich(
        songId: Long,
        input: MetadataInput,
        options: Set<MetadataEnricherOption>? = null,
        customProviderCategories: Set<CustomProviderCategory>? = null,
        refetch: Set<CustomProviderCategory> = emptySet(),
        onProgress: (Song, String) -> Unit = { _, _ -> },
    ): Pair<MetadataResult, List<MetadataDiff>>

    /** Looks up one song like [enrich], but stores nothing. What the person takes over goes to [keep]. */
    suspend fun lookUp(
        songId: Long,
        input: MetadataInput,
        options: Set<MetadataEnricherOption>? = null,
        onProgress: (Song, String) -> Unit = { _, _ -> },
    ): SongLookup

    /**
     * Stores [kept], which is what is left of [lookup] after the person looked it over. Its title, artist, album, year
     * and genres only go into the song info: [TagEditRepository.write] brings those into the library.
     */
    suspend fun keep(lookup: SongLookup, kept: MetadataResult)

    /**
     * One song of a run: only the kinds it asks for, and what became of each. Unless this is the [lastTry], a song
     * nobody answered for throws a `MetadataNetworkException` or `MetadataOverloadedException`.
     */
    suspend fun enrichForRun(
        item: PendingEnrichment,
        options: Set<MetadataEnricherOption>,
        refetch: Boolean,
        lastTry: Boolean,
        completed: Int,
        total: Int,
    ): Map<CustomProviderCategory, SongInfoState> = emptyMap()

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

    /** Fills in what is missing; null [kinds] stands for every kind with a source. */
    fun enrichMissing(kinds: Set<CustomProviderCategory>? = null)

    /** Looks everything up again, also what is already there. What a person typed themselves stays. */
    fun enrichEverything(kinds: Set<CustomProviderCategory>? = null)

    /** Tries the songs again that were looked up without a result. */
    fun retryMisses()

    /**
     * Enriches songs that never were, if that is switched on. [catchUp] means none just arrived, so an automatic run
     * the person stopped halfway stays stopped.
     */
    suspend fun enrichNewSongs(catchUp: Boolean = false)

    /** Totals for [kinds], and one count for each kind with a source. Null [kinds] stands for all of those. */
    fun observeSongInfoCounts(kinds: Set<CustomProviderCategory>? = null): Flow<SongInfoCounts>

    /** Songs that show no cover, whether or not a source for covers is chosen. */
    suspend fun songsWithoutCover(): Int = 0

    fun observeSongInfoMisses(limit: Int = 50): Flow<List<SongInfoMiss>>

    /** Songs on the phone that have info to write into their files, in a fixed order. */
    fun observeFileSongIds(): Flow<List<Long>>

    suspend fun songsForFiles(ids: List<Long>): List<Song>

    fun observeEnrichmentStatus(): Flow<EnrichmentStatus>

    fun observeEnrichmentRun(): Flow<EnrichmentRunSnapshot?> = flowOf(null)

    /** Starts the run, or goes on with it when it is the one that was stopped. Returns the songs it already finished. */
    fun startEnrichmentRun(
        runId: String,
        request: EnrichmentRequest,
        requestedCategories: Set<String>,
        remainingSongs: Int,
    ): Int = 0

    /** All of [progress] belongs to one song. */
    fun updateEnrichmentCategories(runId: String, progress: List<EnrichmentCategoryProgress>) = Unit

    fun updateEnrichmentCount(runId: String, completedSongs: Int, failedSongs: Int) = Unit

    fun finishEnrichmentRun(
        runId: String,
        state: EnrichmentRunState,
        completedSongs: Int,
        failedSongs: Int,
    ) = Unit

    /** The system stopped the run or the connection is gone; it goes on by itself. */
    fun holdEnrichmentRun(runId: String, reason: String, offline: Boolean = false) = Unit

    /** The rest of the run no longer waits for sources that are busy. */
    fun skipBusySources() = Unit

    /** Returns once [skipBusySources] was asked for [runId]. */
    suspend fun awaitBusySkip(runId: String): Unit = awaitCancellation()

    fun dismissEnrichmentRun() = Unit

    /** Ends the lookup of this song only; the others of the run go on. */
    fun skipSong(songId: Long)

    fun stopEnrichment()

    /** Cancels the run outright, unlike [stopEnrichment] which keeps it as paused and resumable. */
    fun endEnrichment()

    /** Goes on with the last run where it stopped. */
    fun resumeEnrichment()

    fun updateEnrichmentStatus(status: EnrichmentStatus)

    suspend fun exportCachedSyncedLyrics(destinationTreeUri: String): LyricsExportSummary
}

/** What a lookup found for one song and hasn't stored. */
class SongLookup(
    val songId: Long,
    val input: MetadataInput,
    val result: MetadataResult,
    /** Everything it asked for, also what no source had. */
    val kinds: Set<CustomProviderCategory>,
) {
    val unanswered: Boolean get() = result.unanswered.containsAll(kinds)
}

data class LyricsExportSummary(
    val syncedFound: Int,
    val exported: Int,
    val skipped: Int,
    val failed: Int,
)

class SkipEnrichmentException : Exception("Song skipped")
