package com.tanos.inami.data

import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.EnergyScore
import com.tanos.inami.model.RecCandidate
import com.tanos.inami.model.RadioPage
import com.tanos.inami.model.RecommendationProviderResult
import com.tanos.inami.model.RecommendationAnalysis
import com.tanos.inami.model.RecommendationSeed
import com.tanos.inami.model.SongRadioState
import com.tanos.inami.model.TagWeight
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface RecommendationRepository {
    val songRadioState: StateFlow<SongRadioState>

    /** [requireAutoplay] false: the caller asked for a radio itself, so the autoplay setting does not apply. */
    suspend fun startSongRadio(seed: RecommendationSeed, limit: Int = 25, requireAutoplay: Boolean = true): RadioPage?

    suspend fun continueSongRadio(limit: Int = 25, requireAutoplay: Boolean = true): RadioPage?

    suspend fun retrySongRadio(limit: Int = 25, requireAutoplay: Boolean = true): RadioPage?

    suspend fun analyzeSongRadio(input: String, limit: Int = 25): RecommendationAnalysis

    /**
     * Songs like [seed] without starting or touching Song Radio; for browsing, not for the queue.
     * [excludeIds] are provider ids to leave out, [fresh] asks for songs past what a cached page already holds,
     * and songs the user played recently or skipped repeatedly are dropped either way.
     */
    suspend fun relatedTracks(
        seed: RecommendationSeed,
        limit: Int = 25,
        excludeIds: Set<String> = emptySet(),
        fresh: Boolean = false,
    ): RecommendationProviderResult

    fun recordSongRadioSkip(remoteId: String)

    fun clearSongRadio()

    fun observeRecommendations(limit: Int = 50): Flow<List<RecCandidate>>

    fun observeTagCloud(): Flow<List<TagWeight>>

    fun observeEnergyScore(): Flow<EnergyScore>

    fun evaluateBored(
        skipsInWindow: Int,
        spanMs: Long,
        rage: Boolean,
    ): BoredSignal
}
