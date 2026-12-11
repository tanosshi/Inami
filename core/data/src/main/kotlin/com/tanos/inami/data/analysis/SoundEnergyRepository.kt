package com.tanos.inami.data.analysis

import android.os.SystemClock
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.SmartShuffleDao
import com.tanos.inami.database.SongSignalRow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class ListenerEnergy(val energy: Double, val measuredShare: Double)

/**
 * Library-relative sound energy for every analysed song, and the listener's energy profile built from it: the energy of
 * the songs they really play, weighted by how often. Rebuilt at most every few minutes; the library scale is a single
 * query over the analysed songs.
 */
@Singleton
class SoundEnergyRepository @Inject constructor(
    private val smartShuffleDao: SmartShuffleDao,
    private val playStatsDao: PlayStatsDao,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    class Snapshot(
        val scale: SoundEnergyScale,
        private val energyBySongId: Map<Long, Double>,
        val signalsBySongId: Map<Long, SongSignalRow>,
    ) {
        fun energyOf(songId: Long): Double? = energyBySongId[songId]
    }

    private val lock = Mutex()
    @Volatile private var snapshot: Snapshot? = null
    @Volatile private var builtAtMs = 0L

    suspend fun snapshot(): Snapshot = lock.withLock {
        snapshot?.takeIf { SystemClock.elapsedRealtime() - builtAtMs < SNAPSHOT_TTL_MS }?.let { return it }
        val rows = withContext(ioDispatcher) { runCatching { smartShuffleDao.librarySignals() }.getOrDefault(emptyList()) }
        val scale = SoundEnergyScale(rows)
        val built = Snapshot(
            scale = scale,
            energyBySongId = rows.mapNotNull { row -> scale.energy(row)?.let { row.songId to it } }.toMap(),
            signalsBySongId = rows.associateBy { it.songId },
        )
        snapshot = built
        builtAtMs = SystemClock.elapsedRealtime()
        built
    }

    suspend fun listenerEnergy(): ListenerEnergy? {
        val current = snapshot()
        if (current.scale.songCount < MIN_LIBRARY_SONGS) return null
        val sinceSec = System.currentTimeMillis() / 1_000 - PROFILE_WINDOW_SEC
        val plays = withContext(ioDispatcher) {
            runCatching { playStatsDao.topSongsInRange(sinceSec, null, PROFILE_SONGS).first() }.getOrDefault(emptyList())
        }
        val total = plays.sumOf { it.playCount }
        if (total == 0) return null
        var measuredPlays = 0
        var weighted = 0.0
        plays.forEach { row ->
            val energy = current.energyOf(row.songId) ?: return@forEach
            measuredPlays += row.playCount
            weighted += energy * row.playCount
        }
        if (measuredPlays < MIN_MEASURED_PLAYS) return null
        return ListenerEnergy(energy = weighted / measuredPlays, measuredShare = measuredPlays.toDouble() / total)
    }

    fun invalidate() {
        builtAtMs = 0L
    }

    private companion object {
        const val SNAPSHOT_TTL_MS = 10 * 60_000L
        const val PROFILE_WINDOW_SEC = 60L * 24 * 3_600
        const val PROFILE_SONGS = 500
        const val MIN_LIBRARY_SONGS = 20
        const val MIN_MEASURED_PLAYS = 10
    }
}
