package com.tanos.inami.data

import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class EnrichmentMode {
    /** New songs only, started by the app after a scan. */
    AUTOMATIC,

    /** Whatever was never looked up or got no answer. */
    MISSING,

    /** Whatever was looked up without a result. */
    MISSES,

    /** Every song again, also what is already there. */
    EVERYTHING,
}

/** What a run was asked to do. It is kept with the run, so resuming after a stop or a restart asks for the same. */
@Serializable
data class EnrichmentRequest(
    val mode: EnrichmentMode,
    /** Null stands for every kind that has a source switched on. */
    val kinds: Set<CustomProviderCategory>? = null,
    /** Lookups after this moment belong to this run and are not repeated when it resumes. */
    val askedAtMillis: Long,
)

/** What is known about one kind of info of one song. */
enum class SongInfoState { UNKNOWN, FOUND, NOT_FOUND, FAILED }

data class SongInfoCounts(
    val songs: Int = 0,
    /** Songs a [EnrichmentMode.MISSING] run of the chosen kinds would look up. */
    val missing: Int = 0,
    val missingByKind: Map<CustomProviderCategory, Int> = emptyMap(),
    /** Songs that were looked up and still lack something. */
    val missed: Int = 0,
)

data class SongInfoMiss(
    val song: Song,
    val kinds: Map<CustomProviderCategory, SongInfoState>,
)

@Serializable
enum class EnrichmentCategoryState {
    WAITING,
    RUNNING,
    SUCCESSFUL,
    NO_MATCH,
    SKIPPED,
    FAILED,
    RETRYING,
    CANCELLED,
}

@Serializable
enum class EnrichmentRunState {
    RUNNING,
    WAITING,
    PAUSED,
    COMPLETED,
    COMPLETED_WITH_WARNINGS,
    FAILED,
    CANCELLED,
    SUPERSEDED,
    DISMISSED,
}

@Serializable
data class EnrichmentCategoryProgress(
    val songId: Long,
    val songTitle: String,
    val category: String,
    val state: EnrichmentCategoryState,
    val reason: String? = null,
    val retrySafe: Boolean = false,
    val attempt: Int = 1,
    val updatedAtMillis: Long,
)

@Serializable
data class EnrichmentRunSnapshot(
    val runId: String,
    val state: EnrichmentRunState,
    val requestedCategories: Set<String>,
    val startedAtMillis: Long,
    val updatedAtMillis: Long,
    val currentSongId: Long? = null,
    val currentSongTitle: String? = null,
    val currentCategory: String? = null,
    val completedSongs: Int = 0,
    val failedSongs: Int = 0,
    val totalSongs: Int = 0,
    /** Kinds in progress and the latest warnings; a finished kind without a problem leaves the list. */
    val items: List<EnrichmentCategoryProgress> = emptyList(),
    val supersededRunIds: List<String> = emptyList(),
    val request: EnrichmentRequest? = null,
    /** Warnings that no longer fit in [items]. */
    val olderWarnings: Int = 0,
) {
    val warningCount: Int
        get() = olderWarnings + items.count { it.state in WARNING_STATES }

    val isActive: Boolean
        get() = state in ACTIVE_STATES

    fun updateCategory(progress: EnrichmentCategoryProgress): EnrichmentRunSnapshot = updateCategories(listOf(progress))

    /** All of [progress] belongs to one song. */
    fun updateCategories(progress: List<EnrichmentCategoryProgress>): EnrichmentRunSnapshot {
        val latest = progress.lastOrNull() ?: return this
        val replaced = progress.mapTo(HashSet()) { it.songId to it.category }
        val updated = items.filterNotTo(ArrayList()) { (it.songId to it.category) in replaced }
        progress.filterTo(updated) { it.state == EnrichmentCategoryState.RUNNING || it.state in WARNING_STATES }
        var forgotten = 0
        while (updated.size > MAX_ITEMS) {
            val oldest = updated.indexOfFirst { it.state in WARNING_STATES }
            if (oldest < 0) break
            updated.removeAt(oldest)
            forgotten++
        }
        return copy(
            state = when (latest.state) {
                EnrichmentCategoryState.RETRYING -> EnrichmentRunState.WAITING
                EnrichmentCategoryState.CANCELLED -> EnrichmentRunState.CANCELLED
                else -> EnrichmentRunState.RUNNING
            },
            updatedAtMillis = latest.updatedAtMillis,
            currentSongId = latest.songId,
            currentSongTitle = latest.songTitle,
            currentCategory = latest.category,
            items = updated,
            olderWarnings = olderWarnings + forgotten,
        )
    }
}

private val WARNING_STATES = setOf(
    EnrichmentCategoryState.NO_MATCH,
    EnrichmentCategoryState.FAILED,
    EnrichmentCategoryState.RETRYING,
)

private val ACTIVE_STATES = setOf(
    EnrichmentRunState.RUNNING,
    EnrichmentRunState.WAITING,
    EnrichmentRunState.PAUSED,
)

object EnrichmentRunCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(snapshot: EnrichmentRunSnapshot): String = json.encodeToString(snapshot)

    fun encodeRequest(request: EnrichmentRequest): String = json.encodeToString(request)

    fun decodeRequest(value: String?): EnrichmentRequest? =
        value?.takeIf(String::isNotBlank)?.let { encoded ->
            runCatching { json.decodeFromString<EnrichmentRequest>(encoded) }.getOrNull()
        }

    fun decode(value: String?): EnrichmentRunSnapshot? =
        value?.takeIf(String::isNotBlank)?.let { encoded ->
            runCatching { json.decodeFromString<EnrichmentRunSnapshot>(encoded) }.getOrNull()
        }
}

fun newEnrichmentRun(
    runId: String,
    requestedCategories: Set<String>,
    totalSongs: Int,
    previous: EnrichmentRunSnapshot?,
    nowMillis: Long,
    request: EnrichmentRequest? = null,
): EnrichmentRunSnapshot {
    val superseded = buildList {
        addAll(previous?.supersededRunIds.orEmpty())
        if (previous?.isActive == true && previous.runId != runId) add(previous.runId)
    }.distinct().takeLast(MAX_SUPERSEDED_RUN_IDS)
    return EnrichmentRunSnapshot(
        runId = runId,
        state = EnrichmentRunState.RUNNING,
        requestedCategories = requestedCategories,
        startedAtMillis = nowMillis,
        updatedAtMillis = nowMillis,
        totalSongs = totalSongs,
        supersededRunIds = superseded,
        request = request,
    )
}

private const val MAX_SUPERSEDED_RUN_IDS = 20
private const val MAX_ITEMS = 60

@Serializable
data class EnrichedComment(
    val provider: String,
    val user: String,
    val text: String,
    val profile: String,
    val date: String = "",
    val streamPositionMs: Long? = null,
)

data class CommentServiceAttempt(
    val service: String,
    val worked: Boolean,
    val detail: String,
    /** False when the service couldn't be reached, so an empty result says nothing about the song. */
    val answered: Boolean = true,
)

data class CommunityCommentsFetchResult(
    val comments: List<EnrichedComment>,
    val completed: Boolean,
    val source: String? = null,
    val attempts: List<CommentServiceAttempt> = emptyList(),
    val providerComments: Map<CommentProvider, List<EnrichedComment>> = emptyMap(),
    val isIncremental: Boolean = false,
    val continuations: Map<CommentProvider, String> = emptyMap(),
)

enum class CommentProvider {
    YOUTUBE,
    SOUNDCLOUD,
    LAST_FM,
    CUSTOM,
}

sealed interface EnrichmentStatus {
    data object Idle : EnrichmentStatus
    data class Processing(
        val song: Song,
        val step: String,
        val completed: Int = 0,
        val total: Int = 0,
        val runId: String? = null,
        val failedCategories: Int = 0,
        /** Every song in progress, the longest running first; a run works on several at once. */
        val active: List<EnrichingSong> = emptyList(),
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

data class EnrichingSong(val song: Song, val step: String)

data class EnrichmentLogEntry(
    val timestampMillis: Long,
    val message: String,
    val isError: Boolean,
)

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

data class MetadataFileApplyState(
    val availableSongs: List<Song> = emptyList(),
    val phase: MetadataFileApplyPhase = MetadataFileApplyPhase.Idle,
)

sealed interface MetadataFileApplyPhase {
    data object Idle : MetadataFileApplyPhase

    data class Applying(
        val currentSong: Song,
        val completed: Int,
        val total: Int,
        val applied: Int,
        val failed: Int,
    ) : MetadataFileApplyPhase

    data class PermissionDenied(
        val currentSong: Song,
        val completed: Int,
        val total: Int,
        val applied: Int,
        val failed: Int,
        val suggestedTreeHint: String?,
    ) : MetadataFileApplyPhase

    data class Completed(
        val applied: Int,
        val failed: Int,
        val total: Int,
    ) : MetadataFileApplyPhase
}
