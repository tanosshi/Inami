package com.tanos.inami.data.impl

import com.tanos.inami.data.SmartShuffleExtendRequest
import com.tanos.inami.data.SmartShuffleFallbackRequest
import com.tanos.inami.data.SmartShuffleFallbackResult
import com.tanos.inami.data.SmartShufflePlan
import com.tanos.inami.data.SmartShufflePlanExtension
import com.tanos.inami.data.SmartShufflePlanRequest
import com.tanos.inami.data.SmartShuffleReason
import com.tanos.inami.data.SmartShuffleRepository
import com.tanos.inami.data.SmartShuffleTransitionEvent
import com.tanos.inami.data.internal.SmartShufflePlanner
import com.tanos.inami.data.internal.SmartShuffleSignalCandidate
import com.tanos.inami.data.internal.SmartShuffleSignalStore
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SmartShuffleRepositoryImpl @Inject constructor(
    private val signalStore: SmartShuffleSignalStore,
) : SmartShuffleRepository {
    override suspend fun createPlan(request: SmartShufflePlanRequest): SmartShufflePlan {
        val current = request.queue.firstOrNull { it.queueIndex == request.currentQueueIndex }
            ?: throw IllegalArgumentException("Current queue index is missing")
        val signals = loadSignals(current, request.seed)
        val transitions = current.localSongId?.let { signalStore.transitionsFrom(it) }.orEmpty()
        return SmartShufflePlanner.plan(
            request = request,
            signalsBySongId = signals,
            transitionsFromSeed = transitions,
            generatedAtEpochMs = System.currentTimeMillis(),
        )
    }

    override suspend fun extendPlan(request: SmartShuffleExtendRequest): SmartShufflePlanExtension {
        val plan = createPlan(request.request)
        return SmartShufflePlanExtension(
            orderedQueueIndices = plan.orderedQueueIndices,
            smartPrefixLength = plan.smartPrefixLength,
            reasonsByQueueIndex = plan.reasonsByQueueIndex,
            generatedAtEpochMs = plan.generatedAtEpochMs,
            queueGeneration = plan.queueGeneration,
            stableQueueId = plan.stableQueueId,
        )
    }

    override suspend fun selectLocalFallback(
        request: SmartShuffleFallbackRequest,
    ): SmartShuffleFallbackResult {
        val startedAt = System.nanoTime()
        val candidates = signalStore.candidates(request.primarySeed, request.seed)
        val excluded = buildSet {
            addAll(request.nearbyLocalSongIds)
            addAll(request.rejectedLocalSongIds)
            addAll(request.recentHistory.mapNotNull { it.localSongId })
            request.primarySeed.localSongId?.let(::add)
        }
        val filtered = candidates.filterNot { it.songId in excluded }
        val transitions = request.primarySeed.localSongId?.let { signalStore.transitionsFrom(it) }.orEmpty()
        val selected = SmartShufflePlanner.selectFallback(
            seed = request.primarySeed,
            candidates = filtered,
            transitions = transitions,
            recentHistory = request.recentHistory,
            randomSeed = request.seed,
            nowEpochMs = System.currentTimeMillis(),
        ) ?: return SmartShuffleFallbackResult.NoPlayableLocalSong
        return SmartShuffleFallbackResult.Found(
            localSongId = selected.songId,
            reason = selected.primaryFallbackReason(request.primarySeed),
            selectionTimeMs = (System.nanoTime() - startedAt) / 1_000_000,
        )
    }

    override suspend fun recordTransition(event: SmartShuffleTransitionEvent) {
        signalStore.recordTransition(event)
    }

    private suspend fun loadSignals(
        current: com.tanos.inami.data.SmartShuffleQueueItem,
        seed: Long,
    ): Map<Long, SmartShuffleSignalCandidate> {
        val candidates = signalStore.candidates(current, seed)
        val result = candidates.associateByTo(linkedMapOf(), SmartShuffleSignalCandidate::songId)
        current.localSongId?.let { songId ->
            signalStore.candidate(songId)?.let { result[songId] = it }
        }
        return result
    }

    private fun SmartShuffleSignalCandidate.primaryFallbackReason(
        seed: com.tanos.inami.data.SmartShuffleQueueItem,
    ): SmartShuffleReason = when {
        genreIds.isNotEmpty() && seed.genres.isNotEmpty() -> SmartShuffleReason.GENRE
        artist != null && seed.artists.any { it.equals(artist, ignoreCase = true) } -> SmartShuffleReason.ARTIST
        album != null && album.equals(seed.album, ignoreCase = true) -> SmartShuffleReason.ALBUM
        playCount == 0 -> SmartShuffleReason.DISCOVERY
        else -> SmartShuffleReason.RECENCY_FALLBACK
    }
}
