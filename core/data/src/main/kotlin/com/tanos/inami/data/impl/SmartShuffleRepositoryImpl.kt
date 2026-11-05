package com.tanos.inami.data.impl

import com.tanos.inami.data.ListeningHabitsRepository
import com.tanos.inami.data.ListeningMoment
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SmartShuffleExtendRequest
import com.tanos.inami.data.SmartShuffleFallbackRequest
import com.tanos.inami.data.SmartShuffleFallbackResult
import com.tanos.inami.data.SmartShufflePlan
import com.tanos.inami.data.SmartShufflePlanExtension
import com.tanos.inami.data.SmartShufflePlanRequest
import com.tanos.inami.data.SmartShuffleReason
import com.tanos.inami.data.SmartShuffleRepository
import com.tanos.inami.data.SmartShuffleTransitionEvent
import com.tanos.inami.data.internal.SmartShuffleHabits
import com.tanos.inami.data.internal.SmartShufflePlanner
import com.tanos.inami.data.internal.SmartShuffleSignalCandidate
import com.tanos.inami.data.internal.SmartShuffleSignalStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

@Singleton
internal class SmartShuffleRepositoryImpl @Inject constructor(
    private val signalStore: SmartShuffleSignalStore,
    private val habitsRepository: ListeningHabitsRepository,
    private val settingsRepository: SettingsRepository,
) : SmartShuffleRepository {
    override suspend fun createPlan(request: SmartShufflePlanRequest): SmartShufflePlan {
        val current = request.queue.firstOrNull { it.queueIndex == request.currentQueueIndex }
            ?: throw IllegalArgumentException("Current queue index is missing")
        val signals = loadSignals(current, request.seed)
        val relatedSongIds = signals.keys.toSet()
        enrichQueueSignals(request, signals)
        val transitions = current.localSongId?.let { signalStore.transitionsFrom(it) }.orEmpty()
        val queueSongIds = request.queue.asSequence()
            .filter { it.isPlayable && !it.isUnavailable }
            .mapNotNull { it.localSongId }
            .take(MAX_HABIT_SONGS)
            .toList()
        return SmartShufflePlanner.plan(
            request = request,
            signalsBySongId = signals,
            transitionsFromSeed = transitions,
            generatedAtEpochMs = System.currentTimeMillis(),
            habits = loadHabits(queueSongIds + signals.keys),
            relatedSongIds = relatedSongIds,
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
        // A stand-in must play at once; online library songs still need a stream.
        val filtered = candidates.filterNot { it.songId in excluded || com.tanos.inami.common.LibraryStreams.isLibraryId(it.songId) }
        val transitions = request.primarySeed.localSongId?.let { signalStore.transitionsFrom(it) }.orEmpty()
        val selected = SmartShufflePlanner.selectFallback(
            seed = request.primarySeed,
            candidates = filtered,
            transitions = transitions,
            recentHistory = request.recentHistory,
            randomSeed = request.seed,
            nowEpochMs = System.currentTimeMillis(),
            habits = loadHabits(filtered.map { it.songId }),
            seedSignals = request.primarySeed.localSongId?.let { signalStore.candidate(it) },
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

    private suspend fun loadHabits(songIds: Collection<Long>): SmartShuffleHabits {
        if (songIds.isEmpty()) return SmartShuffleHabits.NONE
        return try {
            val skipAware = settingsRepository.observeSettings().first().listeningHabits.skipAwareRanking
            val affinity = habitsRepository.songAffinity(songIds, ListeningMoment.now(), skipAware)
            val strongest = affinity.values.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
            val skipRates = if (skipAware) {
                habitsRepository.skipStats(songIds)
                    .filterValues { it.plays + it.earlySkips >= MIN_PLAYS_FOR_SKIP_RATE }
                    .mapValues { it.value.skipRate }
            } else {
                emptyMap()
            }
            SmartShuffleHabits(
                timeAffinity = affinity.mapValues { (it.value / strongest).coerceIn(0.0, 1.0) },
                skipRates = skipRates,
                skipAware = skipAware,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            SmartShuffleHabits.NONE
        }
    }

    /**
     * Album and playlist queues are mostly songs the related-candidate search never returns, so
     * load their own signals too (genres, loudness, playlists) instead of planning them blind.
     */
    private suspend fun enrichQueueSignals(
        request: SmartShufflePlanRequest,
        signals: MutableMap<Long, SmartShuffleSignalCandidate>,
    ) {
        val missing = request.queue.asSequence()
            .filter { it.isPlayable && !it.isUnavailable }
            .mapNotNull { it.localSongId }
            .filterNot(signals::containsKey)
            .distinct()
            .take(MAX_ENRICHED_QUEUE_SONGS + 1)
            .toList()
        if (missing.isEmpty() || missing.size > MAX_ENRICHED_QUEUE_SONGS) return
        try {
            signalStore.candidatesFor(missing).forEach { signals[it.songId] = it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }

    private suspend fun loadSignals(
        current: com.tanos.inami.data.SmartShuffleQueueItem,
        seed: Long,
    ): MutableMap<Long, SmartShuffleSignalCandidate> {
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

    private companion object {
        const val MAX_HABIT_SONGS = 2_000
        const val MIN_PLAYS_FOR_SKIP_RATE = 3
        const val MAX_ENRICHED_QUEUE_SONGS = 600
    }
}
