package com.tanos.inami.data.impl

import android.util.Log
import com.tanos.inami.data.ListeningHabitsRepository
import com.tanos.inami.data.ListeningMoment
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SmartShuffleFallbackRequest
import com.tanos.inami.data.SmartShuffleHistoryItem
import com.tanos.inami.data.SmartShuffleFallbackResult
import com.tanos.inami.data.SmartShufflePlan
import com.tanos.inami.data.SmartShufflePlanRequest
import com.tanos.inami.data.SmartShuffleReason
import com.tanos.inami.data.SmartShuffleRepository
import com.tanos.inami.data.SmartShuffleTransitionEvent
import com.tanos.inami.data.internal.BoredDetector
import com.tanos.inami.data.analysis.SoundEnergyRepository
import com.tanos.inami.data.internal.DailyScoreCalculator
import com.tanos.inami.data.internal.SmartShuffleHabits
import com.tanos.inami.data.internal.SmartShufflePlanner
import com.tanos.inami.data.internal.SmartShuffleSignalCandidate
import com.tanos.inami.data.internal.SmartShuffleSignalStore
import com.tanos.inami.data.internal.SmartShuffleTaste
import com.tanos.inami.data.internal.normaliseHabitAffinity
import com.tanos.inami.data.internal.toModel
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.model.BoredSignal
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

@Singleton
internal class SmartShuffleRepositoryImpl @Inject constructor(
    private val signalStore: SmartShuffleSignalStore,
    private val habitsRepository: ListeningHabitsRepository,
    private val settingsRepository: SettingsRepository,
    private val playStatsDao: PlayStatsDao,
    private val soundEnergy: SoundEnergyRepository,
) : SmartShuffleRepository {
    override suspend fun createPlan(request: SmartShufflePlanRequest): SmartShufflePlan {
        val current = request.queue.firstOrNull { it.queueIndex == request.currentQueueIndex }
            ?: throw IllegalArgumentException("Current queue index is missing")
        val signals = loadSignals(current, request.seed)
        enrichQueueSignals(request, signals)
        val transitions = current.localSongId?.let { signalStore.transitionsFrom(it) }.orEmpty()
        val queueSongIds = request.queue.asSequence()
            .filter { it.isPlayable && !it.isUnavailable }
            .mapNotNull { it.localSongId }
            .take(MAX_HABIT_SONGS)
            .toList()
        val planned = SmartShufflePlanner.plan(
            request = request,
            signalsBySongId = signals,
            transitionsFromSeed = transitions,
            generatedAtEpochMs = System.currentTimeMillis(),
            habits = loadHabits(queueSongIds + signals.keys),
            taste = tasteProfile(request),
        )
        val plan = if (request.windDown) windDown(planned, request) else planned
        val prefixTitles = plan.orderedQueueIndices.asSequence()
            .take(plan.smartPrefixLength)
            .mapNotNull { request.queue.getOrNull(it)?.title?.trim()?.lowercase() }
            .toSet()
        val repeatedTitles = plan.orderedQueueIndices.asSequence()
            .drop(plan.smartPrefixLength)
            .count { request.queue.getOrNull(it)?.title?.trim()?.lowercase() in prefixTitles }
        Log.i(
            "SmartShuffle",
            "dupes=$repeatedTitles curve=" + plan.orderedQueueIndices.take(24).joinToString(",") { index ->
                val signalsOfSong = request.queue.getOrNull(index)?.localSongId?.let(signals::get)
                val dbfs = signalsOfSong?.loudnessLufs
                val bpm = signalsOfSong?.tempoBpm?.takeIf { it >= 40.0 }
                val step = dbfs?.let { ((it + 26.0) / 6.0).roundToInt().coerceIn(0, 3) } ?: "?"
                "$step/${bpm?.roundToInt() ?: "?"}"
            },
        )
        return plan
    }

    private suspend fun windDown(plan: SmartShufflePlan, request: SmartShufflePlanRequest): SmartShufflePlan {
        val energies = runCatching { soundEnergy.snapshot() }.getOrNull() ?: return plan
        val order = plan.orderedQueueIndices.copyOf()
        val currentPosition = order.indexOf(request.currentQueueIndex)
        if (currentPosition < 0) return plan
        val pinned = request.pinnedNextIndices.toSet()
        val positions = (currentPosition + 1 until minOf(order.size, currentPosition + 1 + WIND_DOWN_SONGS))
            .filter { order[it] !in pinned }
        val songIds = request.queue.associate { it.queueIndex to it.localSongId }
        val calmerLast = positions.map { order[it] }
            .sortedByDescending { index -> songIds[index]?.let(energies::energyOf) ?: UNMEASURED_ENERGY }
        positions.forEachIndexed { slot, position -> order[position] = calmerLast[slot] }
        return plan.copy(orderedQueueIndices = order)
    }

    private suspend fun tasteProfile(request: SmartShufflePlanRequest): SmartShuffleTaste {
        val genreEnergy = try {
            playStatsDao.genreHistogram().first()
                .let { rows -> DailyScoreCalculator.calculate(rows.map { it.toModel() }, skipRate = 0f).energy }
                .takeIf { it > 0 }
                ?.div(100.0)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val energies = runCatching { soundEnergy.snapshot() }.getOrNull()
        val listener = runCatching { soundEnergy.listenerEnergy() }.getOrNull()
        val energy = when {
            listener == null -> genreEnergy
            genreEnergy == null -> listener.energy / 100.0
            else -> listener.energy / 100.0 * listener.measuredShare + genreEnergy * (1.0 - listener.measuredShare)
        }
        return SmartShuffleTaste(
            energy = energy,
            tired = skipBurst(request.recentHistory),
            soundEnergyOf = { songId -> energies?.energyOf(songId)?.div(100.0) },
        )
    }

    private fun skipBurst(history: List<SmartShuffleHistoryItem>): Boolean {
        if (history.size < BoredDetector.MIN_SKIPS) return false
        val window = history.takeLast(SKIP_BURST_SAMPLE)
        val spanMs = (window.last().emittedAtEpochMs - window.first().emittedAtEpochMs).coerceAtLeast(0)
        return BoredDetector.evaluate(window.size, spanMs, rage = false) == BoredSignal.CONSECUTIVE_SKIPS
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
            val skipRates = if (skipAware) {
                habitsRepository.skipStats(songIds)
                    .filterValues { it.plays + it.earlySkips >= MIN_PLAYS_FOR_SKIP_RATE }
                    .mapValues { it.value.skipRate }
            } else {
                emptyMap()
            }
            SmartShuffleHabits(
                timeAffinity = normaliseHabitAffinity(affinity),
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
        const val WIND_DOWN_SONGS = 6
        const val UNMEASURED_ENERGY = 50.0
        const val MIN_PLAYS_FOR_SKIP_RATE = 3
        const val MAX_ENRICHED_QUEUE_SONGS = 600
        const val SKIP_BURST_SAMPLE = 5
    }
}
