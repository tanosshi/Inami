package com.tanos.inami.data.impl

import com.tanos.inami.data.MusicMercyRepository
import com.tanos.inami.data.MusicMercyResult
import com.tanos.inami.data.MusicMercySelection
import com.tanos.inami.data.history.LastFmHistoryAggregator
import com.tanos.inami.data.history.LastFmSongLinker
import com.tanos.inami.data.history.LastFmTrackIdentity
import com.tanos.inami.data.history.MercyEvaluation
import com.tanos.inami.data.history.MusicMercyScorer
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.LocalTrackActivityRow
import com.tanos.inami.database.MusicMercyFeedbackEntity
import com.tanos.inami.database.MusicMercyStateEntity
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Singleton
internal class MusicMercyRepositoryImpl @Inject constructor(
    private val dao: LastFmHistoryDao,
    private val aggregator: LastFmHistoryAggregator,
    private val linker: LastFmSongLinker,
) : MusicMercyRepository {
    private val json = Json

    override suspend fun dailySelection(username: String, nowEpochSec: Long): MusicMercySelection {
        val epochDay = Math.floorDiv(nowEpochSec, SECONDS_PER_DAY)
        val seed = stableSeed(username, epochDay)
        val existing = dao.mercyState(username, epochDay)
        val calculated = calculate(username, nowEpochSec, seed)
        val results = existing?.let { state ->
            val keys = runCatching { json.decodeFromString<List<String>>(state.selectedTrackKeysJson) }.getOrNull()
            val byKey = calculated.results.associateBy(MusicMercyResult::trackKey)
            keys?.mapNotNull(byKey::get)?.takeIf { it.size == keys.size }
        } ?: selectVaried(calculated.results, seed)
        if (existing == null) {
            dao.upsertMercyState(
                MusicMercyStateEntity(
                    username = username,
                    selectionDayEpochDay = epochDay,
                    selectionSeed = seed,
                    selectedTrackKeysJson = json.encodeToString(results.map(MusicMercyResult::trackKey)),
                    aggregateVersion = LastFmHistoryAggregator.AGGREGATE_VERSION,
                    generatedAtEpochMs = nowEpochSec * 1_000L,
                ),
            )
            markShown(username, results, nowEpochSec)
        }
        return calculated.copy(results = results, seed = seed)
    }

    override suspend fun gamble(username: String, nowEpochSec: Long): MusicMercySelection {
        val seed = System.nanoTime() xor stableSeed(username, nowEpochSec)
        val calculated = calculate(username, nowEpochSec, seed)
        return calculated.copy(results = selectVaried(calculated.results, seed), seed = seed)
    }

    override suspend fun dismiss(username: String, trackKey: String, untilEpochSec: Long) {
        val current = dao.mercyFeedback(username).firstOrNull { it.trackKey == trackKey }
        dao.upsertMercyFeedback(
            MusicMercyFeedbackEntity(
                username = username,
                trackKey = trackKey,
                blocked = current?.blocked ?: false,
                dismissedUntilEpochSec = untilEpochSec,
                lastShownEpochSec = current?.lastShownEpochSec,
                dismissalCount = (current?.dismissalCount ?: 0) + 1,
            ),
        )
    }

    override suspend fun block(username: String, trackKey: String) {
        val current = dao.mercyFeedback(username).firstOrNull { it.trackKey == trackKey }
        dao.upsertMercyFeedback(
            MusicMercyFeedbackEntity(
                username = username,
                trackKey = trackKey,
                blocked = true,
                dismissedUntilEpochSec = current?.dismissedUntilEpochSec,
                lastShownEpochSec = current?.lastShownEpochSec,
                dismissalCount = current?.dismissalCount ?: 0,
            ),
        )
    }

    override suspend fun rebuild(username: String) {
        aggregator.rebuild(username)
    }

    override suspend fun libraryRevivals(nowEpochSec: Long): List<Long> {
        val username = linker.activeAccount() ?: return emptyList()
        return dailySelection(username, nowEpochSec).results
            .filter { !it.localUnavailable }
            .sortedByDescending(MusicMercyResult::confidence)
            .mapNotNull(MusicMercyResult::localSongId)
    }

    private suspend fun calculate(username: String, nowEpochSec: Long, seed: Long): MusicMercySelection {
        val started = System.nanoTime()
        val local = dao.localTrackActivity().associateBy { activity ->
            LastFmTrackIdentity.trackKey(null, activity.artist, activity.title)
        }
        val feedback = dao.mercyFeedback(username).associateBy(MusicMercyFeedbackEntity::trackKey)
        val reasons = linkedMapOf<String, Int>()
        val candidates = dao.aggregates(username).mapNotNull { aggregate ->
            val localMatch = local[LastFmTrackIdentity.trackKey(null, aggregate.displayArtist, aggregate.displayTitle)]
            when (val evaluation = MusicMercyScorer.evaluate(aggregate, localMatch, feedback[aggregate.trackKey], nowEpochSec)) {
                is MercyEvaluation.Eligible -> evaluation.result
                is MercyEvaluation.Rejected -> {
                    reasons.merge(evaluation.reason, 1, Int::plus)
                    null
                }
            }
        }.sortedByDescending(MusicMercyResult::confidence)
        return MusicMercySelection(
            username = username,
            aggregateVersion = LastFmHistoryAggregator.AGGREGATE_VERSION,
            candidateCount = candidates.size,
            seed = seed,
            calculationTimeMs = (System.nanoTime() - started) / 1_000_000L,
            results = candidates,
            filteringReasons = reasons,
        )
    }

    private fun selectVaried(candidates: List<MusicMercyResult>, seed: Long): List<MusicMercyResult> {
        if (candidates.size <= RESULT_COUNT) return candidates
        val random = Random(seed)
        val pool = candidates.take(CANDIDATE_POOL_SIZE.coerceAtLeast(RESULT_COUNT))
            .map { it to (it.confidence + random.nextDouble(0.0, 5.0)) }
            .sortedByDescending { it.second }
            .map(Pair<MusicMercyResult, Double>::first)
        val selected = mutableListOf<MusicMercyResult>()
        val artists = mutableSetOf<String>()
        val sessionDays = mutableSetOf<Long>()
        pool.forEach { candidate ->
            val artistKey = LastFmTrackIdentity.normalize(candidate.artist)
            val sessionDay = Math.floorDiv(candidate.lastPlayedEpochSec, SECONDS_PER_DAY)
            if (selected.size < RESULT_COUNT && artistKey !in artists && sessionDay !in sessionDays) {
                selected += candidate
                artists += artistKey
                sessionDays += sessionDay
            }
        }
        pool.forEach { candidate ->
            if (selected.size < RESULT_COUNT && selected.none { it.trackKey == candidate.trackKey }) selected += candidate
        }
        return selected.take(RESULT_COUNT)
    }

    private suspend fun markShown(username: String, results: List<MusicMercyResult>, nowEpochSec: Long) {
        val existing = dao.mercyFeedback(username).associateBy(MusicMercyFeedbackEntity::trackKey)
        results.forEach { result ->
            val current = existing[result.trackKey]
            dao.upsertMercyFeedback(
                MusicMercyFeedbackEntity(
                    username = username,
                    trackKey = result.trackKey,
                    blocked = current?.blocked ?: false,
                    dismissedUntilEpochSec = current?.dismissedUntilEpochSec,
                    lastShownEpochSec = nowEpochSec,
                    dismissalCount = current?.dismissalCount ?: 0,
                ),
            )
        }
    }

    private fun stableSeed(username: String, value: Long): Long {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${username.trim().lowercase()}\u001f$value".toByteArray(StandardCharsets.UTF_8))
        return ByteBuffer.wrap(digest, 0, Long.SIZE_BYTES).long
    }

    private companion object {
        const val RESULT_COUNT = 6
        const val CANDIDATE_POOL_SIZE = 36
        const val SECONDS_PER_DAY = 86_400L
    }
}
