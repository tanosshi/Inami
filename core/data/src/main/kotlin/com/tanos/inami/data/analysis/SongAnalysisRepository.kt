package com.tanos.inami.data.analysis

import android.os.SystemClock
import android.util.LruCache
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.database.AudioIndexVersion
import com.tanos.inami.database.SmartShuffleDao
import com.tanos.inami.database.SongAnalysisRow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

class SongAnalysis(
    val songId: Long,
    val durationMs: Long,
    val bpm: Double,
    val tempoConfidence: Double,
    val impact: Double,
    val brightness: Double?,
    val density: Double?,
    val loudnessDbfs: Double?,
    val intro: FloatArray?,
    val outro: FloatArray?,
    val beatAnchorsMs: LongArray,
    val isCurrent: Boolean,
) {
    val outroStartMs: Long get() = (durationMs - AudioIndexProbe.OUTRO_EDGE_MS).coerceAtLeast(0L)

    val hasReliableBeat: Boolean get() = bpm > 0.0 && tempoConfidence >= RELIABLE_BEAT_CONFIDENCE && beatAnchorsMs.isNotEmpty()

    private companion object {
        const val RELIABLE_BEAT_CONFIDENCE = 0.3
    }
}

/**
 * The audio index as playback reads it. Lookups are cached so crossfade, normalization and haptics can ask on every
 * transition without touching the database; a song that is not measured yet is asked again after a short while,
 * since the index may reach it any moment.
 */
@Singleton
class SongAnalysisRepository @Inject constructor(
    private val dao: SmartShuffleDao,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private class Entry(val analysis: SongAnalysis?, val loadedAtMs: Long)

    private val cache = LruCache<Long, Entry>(CACHE_SIZE)

    /** The cached analysis only; never touches the database, so it is safe on any thread. */
    fun cached(songId: Long): SongAnalysis? = cache.get(songId)?.analysis

    suspend fun analysis(songId: Long): SongAnalysis? {
        fresh(songId)?.let { return it.analysis }
        prefetch(listOf(songId))
        return cache.get(songId)?.analysis
    }

    suspend fun prefetch(songIds: Collection<Long>) {
        val missing = songIds.filter { it > 0L && fresh(it) == null }.distinct()
        if (missing.isEmpty()) return
        val rows = withContext(ioDispatcher) {
            runCatching { missing.chunked(QUERY_CHUNK).flatMap { dao.analysisRows(it) } }.getOrNull()
        } ?: return
        val now = SystemClock.elapsedRealtime()
        val found = rows.associateBy { it.songId }
        missing.forEach { id -> cache.put(id, Entry(found[id]?.toAnalysis(), now)) }
    }

    fun invalidate(songId: Long) {
        cache.remove(songId)
    }

    private fun fresh(songId: Long): Entry? {
        val entry = cache.get(songId) ?: return null
        if (entry.analysis == null && SystemClock.elapsedRealtime() - entry.loadedAtMs > MISS_TTL_MS) return null
        return entry
    }

    private fun SongAnalysisRow.toAnalysis(): SongAnalysis? {
        val impact = impact ?: return null
        return SongAnalysis(
            songId = songId,
            durationMs = durationMs,
            bpm = bpm,
            tempoConfidence = confidence,
            impact = impact,
            brightness = brightness,
            density = density,
            loudnessDbfs = loudness,
            intro = introLevels?.let(SongLevels::decode),
            outro = outroLevels?.let(SongLevels::decode),
            beatAnchorsMs = SongBeats.decode(beatAnchors),
            isCurrent = analysisVersion >= AudioIndexVersion.CURRENT,
        )
    }

    private companion object {
        const val CACHE_SIZE = 128
        const val QUERY_CHUNK = 500
        const val MISS_TTL_MS = 30_000L
    }
}
