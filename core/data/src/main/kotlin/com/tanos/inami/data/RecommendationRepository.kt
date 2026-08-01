package com.tanos.inami.data

import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.EnergyScore
import com.tanos.inami.model.RecCandidate
import com.tanos.inami.model.RadioPage
import com.tanos.inami.model.RecommendationAnalysis
import com.tanos.inami.model.RecommendationSeed
import com.tanos.inami.model.SongRadioState
import com.tanos.inami.model.TagWeight
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface RecommendationRepository {
    val songRadioState: StateFlow<SongRadioState>

    suspend fun startSongRadio(seed: RecommendationSeed, limit: Int = 25): RadioPage?

    suspend fun continueSongRadio(limit: Int = 25): RadioPage?

    suspend fun retrySongRadio(limit: Int = 25): RadioPage?

    suspend fun analyzeSongRadio(input: String, limit: Int = 25): RecommendationAnalysis

    fun recordSongRadioSkip(remoteId: String)

    fun clearSongRadio()

    fun observeRecommendations(limit: Int = 50): Flow<List<RecCandidate>>

    fun observeTagCloud(): Flow<List<TagWeight>>

    fun observeEnergyScore(): Flow<EnergyScore>

    fun evaluateBored(
        skipsInRow: Int,
        idleMs: Long,
        sameTrackRepeats: Int,
        pausedMs: Long,
    ): BoredSignal
}
