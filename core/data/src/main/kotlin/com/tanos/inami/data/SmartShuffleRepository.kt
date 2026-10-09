package com.tanos.inami.data

interface SmartShuffleRepository {
    suspend fun createPlan(request: SmartShufflePlanRequest): SmartShufflePlan

    suspend fun extendPlan(request: SmartShuffleExtendRequest): SmartShufflePlanExtension

    suspend fun selectLocalFallback(request: SmartShuffleFallbackRequest): SmartShuffleFallbackResult

    suspend fun recordTransition(event: SmartShuffleTransitionEvent)
}

data class SmartShufflePlanRequest(
    val queue: List<SmartShuffleQueueItem>,
    val currentQueueIndex: Int,
    val playedQueueIndices: List<Int>,
    val pinnedNextIndices: List<Int>,
    val scope: SmartShuffleScope,
    val recentHistory: List<SmartShuffleHistoryItem>,
    val queueGeneration: Long,
    val stableQueueId: String,
    val seed: Long,
)

data class SmartShuffleExtendRequest(
    val request: SmartShufflePlanRequest,
    val currentOrder: IntArray,
    val smartPrefixEndExclusive: Int,
)

data class SmartShuffleFallbackRequest(
    val primarySeed: SmartShuffleQueueItem,
    val secondarySeed: SmartShuffleQueueItem?,
    val recentHistory: List<SmartShuffleHistoryItem>,
    val nearbyLocalSongIds: Set<Long>,
    val rejectedLocalSongIds: Set<Long>,
    val queueGeneration: Long,
    val stableQueueId: String,
    val seed: Long,
)

data class SmartShuffleQueueItem(
    val queueIndex: Int,
    val stableQueueId: String,
    val localSongId: Long?,
    val sourceType: SmartShuffleSourceType,
    val title: String,
    val artists: List<String>,
    val albumArtist: String?,
    val album: String?,
    val genres: Set<String>,
    val year: Int?,
    val durationMs: Long?,
    val folderKey: String?,
    val isPlayable: Boolean,
    val isUnavailable: Boolean,
    val wasManuallyPinned: Boolean,
    /** Approximate integrated loudness in LUFS, from ReplayGain or a sampled estimate. */
    val loudnessLufs: Double? = null,
)

object SmartShuffleLoudness {
    /** ReplayGain 2.0 normalizes to -18 LUFS, so a track's gain is its distance from that. */
    private const val REPLAY_GAIN_REFERENCE_LUFS = -18.0

    fun fromReplayGain(trackGainDb: Double): Double = REPLAY_GAIN_REFERENCE_LUFS - trackGainDb
}

data class SmartShuffleHistoryItem(
    val localSongId: Long?,
    val stableQueueId: String,
    val primaryArtist: String?,
    val album: String?,
    val emittedAtEpochMs: Long,
)

data class SmartShufflePlan(
    val orderedQueueIndices: IntArray,
    val smartPrefixLength: Int,
    val randomSeed: Long,
    val reasonsByQueueIndex: Map<Int, SmartShuffleReason>,
    val generatedAtEpochMs: Long,
    val queueGeneration: Long,
    val stableQueueId: String,
)

data class SmartShufflePlanExtension(
    val orderedQueueIndices: IntArray,
    val smartPrefixLength: Int,
    val reasonsByQueueIndex: Map<Int, SmartShuffleReason>,
    val generatedAtEpochMs: Long,
    val queueGeneration: Long,
    val stableQueueId: String,
)

sealed interface SmartShuffleFallbackResult {
    data class Found(
        val localSongId: Long,
        val reason: SmartShuffleReason,
        val selectionTimeMs: Long,
    ) : SmartShuffleFallbackResult

    data object NoPlayableLocalSong : SmartShuffleFallbackResult
}

data class SmartShuffleTransitionEvent(
    val fromLocalSongId: Long,
    val toLocalSongId: Long,
    val type: SmartShuffleTransitionType,
    val observedAtEpochMs: Long,
)

enum class SmartShuffleScope {
    ALBUM,
    PLAYLIST,
    SELECTION,
    FOLDER,
    ARTIST,
    LIBRARY,
    TRACKS,
    FAVOURITES,
    GENRE,
    SMART_PLAYLIST,
    MIXED_QUEUE,
}

enum class SmartShuffleSourceType {
    LOCAL,
    REMOTE,
}

enum class SmartShuffleReason {
    MANUAL_PIN,
    TRANSITION,
    GENRE,
    PLAYLIST,
    ARTIST,
    ALBUM,
    FOLDER,
    YEAR,
    DURATION,
    AFFINITY,
    TIME_OF_DAY,
    DISCOVERY,
    RECENCY_FALLBACK,
}

enum class SmartShuffleTransitionType {
    COMPLETED,
    MANUAL_QUEUE,
    EARLY_SKIP,
}
