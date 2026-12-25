package com.tanos.inami.model

enum class YouTubeRecommendationMode {
    AUTHENTICATED,
    ANONYMOUS,
    UNAVAILABLE,
}

enum class LastFmRecommendationMode {
    NONE,
    IMPORTED_DATA,
    CONNECTED_ACCOUNT,
    CONNECTED_AND_IMPORTED,

    SIMILARITY_ONLY,
}

enum class RecommendationSource {
    YOUTUBE_MUSIC,
    NEWPIPE_RELATED,
    LAST_FM,
}

enum class RecommendationContentType {
    SONG,
    MUSIC_VIDEO,
    VIDEO,
    LIVE,
    UNKNOWN,
}

enum class RecommendationPlayability {
    PLAYABLE,
    UNPLAYABLE,
    UNKNOWN,
}

enum class RecommendationFailure {
    EMPTY,
    OFFLINE,
    TIMEOUT,
    AUTHENTICATION_EXPIRED,
    RATE_LIMITED,
    PARSE_CHANGED,
    UNAVAILABLE,
}

data class RecommendationSeed(
    val videoId: String?,
    val title: String,
    val artist: String,
    val album: String? = null,
    val sourceUrl: String? = null,
    val localSongId: Long? = null,
)

data class RecommendationCandidate(
    val remoteId: String,
    val title: String,
    val artists: List<String>,
    val album: String? = null,
    val durationMs: Long? = null,
    val artworkUrl: String? = null,
    val sourceUrl: String? = null,
    val source: RecommendationSource,
    val providerRank: Int,
    val providerPlaylistId: String? = null,
    val continuationContext: String? = null,
    val contentType: RecommendationContentType = RecommendationContentType.UNKNOWN,
    val explicit: Boolean? = null,
    val playability: RecommendationPlayability = RecommendationPlayability.UNKNOWN,
    val channelIds: List<String> = emptyList(),
)

data class RadioPage(
    val candidates: List<RecommendationCandidate>,
    val providerPlaylistId: String?,
    val continuation: String?,
    val youtubeMode: YouTubeRecommendationMode,
    val source: RecommendationSource,
    val accountReconnectRequired: Boolean = false,
)

sealed interface RecommendationProviderResult {
    data class Success(
        val page: RadioPage,
        val requestCount: Int = 1,
    ) : RecommendationProviderResult
    data class Failure(
        val reason: RecommendationFailure,
        val retryAfterMs: Long? = null,
        val youtubeMode: YouTubeRecommendationMode = YouTubeRecommendationMode.UNAVAILABLE,
        val requestCount: Int = 1,
    ) : RecommendationProviderResult
}

enum class RecommendationRejectionReason {
    MISSING_DATA,
    UNPLAYABLE,
    SEED_TRACK,
    ALREADY_EMITTED,
    SKIPPED,
    DUPLICATE_VIDEO_ID,
    DUPLICATE_TRACK,
}

data class RecommendationAnalysisItem(
    val title: String,
    val artist: String,
    val videoId: String,
    val providerRank: Int,
    val finalRank: Int,
    val scoreAdjustment: Float,
)

data class RecommendationRejectedItem(
    val title: String,
    val artist: String,
    val videoId: String,
    val providerRank: Int,
    val reason: RecommendationRejectionReason,
)

data class RecommendationProviderError(
    val provider: RecommendationSource,
    val failure: RecommendationFailure,
)

data class RecommendationAnalysis(
    val input: String,
    val seed: RecommendationSeed,
    val seedResolvedFromSearch: Boolean,
    val mode: RecommendationSource?,
    val youtubeMode: YouTubeRecommendationMode,
    val lastFmMode: LastFmRecommendationMode,
    val lastFmRefinementUsed: Boolean,
    val newPipeFallbackUsed: Boolean,
    val results: List<RecommendationAnalysisItem>,
    val rejectedItems: List<RecommendationRejectedItem>,
    val providerErrors: List<RecommendationProviderError>,
    val requestCount: Int,
    val totalAnalysisTimeMs: Long,
)

data class RecommendationProviderHealth(
    val youtubeFailure: RecommendationFailure? = null,
    val fallbackFailure: RecommendationFailure? = null,
    val fallbackUsed: Boolean = false,
    val reconnectRequired: Boolean = false,
)

data class LastFmTrackIdentity(
    val title: String,
    val artist: String,
)

data class LastFmSignalBundle(
    val mode: LastFmRecommendationMode = LastFmRecommendationMode.NONE,
    val topArtists: Set<String> = emptySet(),
    val topTracks: Set<LastFmTrackIdentity> = emptySet(),
    val recentTracks: Set<LastFmTrackIdentity> = emptySet(),
    val lovedTracks: Set<LastFmTrackIdentity> = emptySet(),
    val similarTracks: Map<LastFmTrackIdentity, Float> = emptyMap(),
    val similarArtists: Map<String, Float> = emptyMap(),
)

data class RecommendationSession(
    val id: String,
    val seed: RecommendationSeed,
    val youtubeMode: YouTubeRecommendationMode,
    val lastFmMode: LastFmRecommendationMode,
    val providerPlaylistId: String?,
    val continuation: String?,
    val queuedRemoteIds: Set<String>,
    val emittedTrackKeys: Set<String>,
    val recentArtistKeys: List<String>,
    val skippedTrackKeys: Set<String>,
    val dislikedTrackKeys: Set<String>,
    val providerHealth: RecommendationProviderHealth,
    val createdAtMs: Long,
    val lastExtendedAtMs: Long,
)

sealed interface SongRadioState {
    data object Idle : SongRadioState
    data class Building(val seed: RecommendationSeed) : SongRadioState
    data class Ready(
        val session: RecommendationSession,
        val source: RecommendationSource,
    ) : SongRadioState
    data class WaitingForConnection(val session: RecommendationSession) : SongRadioState
    data class Failed(
        val seed: RecommendationSeed,
        val message: String,
        val canRetry: Boolean,
    ) : SongRadioState
}
