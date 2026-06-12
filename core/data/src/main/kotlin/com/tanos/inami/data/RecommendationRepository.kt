package com.tanos.inami.data

import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.EnergyScore
import com.tanos.inami.model.RecCandidate
import com.tanos.inami.model.TagWeight
import kotlinx.coroutines.flow.Flow

interface RecommendationRepository {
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
