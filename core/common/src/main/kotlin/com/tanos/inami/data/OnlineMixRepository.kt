package com.tanos.inami.data

import com.tanos.inami.model.OnlineMixKind
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RemoteTrack

interface OnlineMixRepository {
    suspend fun pick(request: OnlineMixRequest): OnlineMixPick?

    /** [candidates] without the songs already in the library. */
    suspend fun notInLibrary(candidates: List<RecommendationCandidate>): List<RecommendationCandidate>
}

data class OnlineMixRequest(
    val seedTitle: String,
    val seedArtist: String,
    val kinds: Set<OnlineMixKind>,
    val excludedKeys: Set<String>,
    /** Normalised titles already in the queue, so a pick never repeats a song that is about to play. */
    val excludedTitles: Set<String> = emptySet(),
    val randomSeed: Long,
    /** Songs played or lined up around the seed, nearest first, so picks follow the session rather than one song. */
    val sessionSeeds: List<OnlineMixSeed> = emptyList(),
)

data class OnlineMixSeed(val title: String, val artist: String)

data class OnlineMixPick(
    val track: RemoteTrack,
    val kind: OnlineMixKind,
    val reason: String,
    val identityKey: String,
)
