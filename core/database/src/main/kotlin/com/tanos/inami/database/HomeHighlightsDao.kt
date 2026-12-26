package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** A listen counts once it finished or ran past the noise floor, as in Music Insight. */
private const val COUNTED = "(p.completed = 1 OR p.msPlayed >= 5000)"
private const val PLAYABLE = "s.isDeleted = 0 AND s.isUnavailable = 0"

data class DaySongRow(val day: String, val songId: Long)

data class SongBpmRow(val songId: Long, val bpm: Double)

data class SongPlayCountTotal(val songId: Long, val plays: Int, val lastPlayedSec: Long)

data class HeavyRotationRow(val songId: Long, val recentPlays: Int, val olderPlays: Int)

/** What Home's optional sections read from the listening history and the library. */
@Dao
interface HomeHighlightsDao {

    /** Library songs heard on each local day, in the order they were first played that day. */
    @Query(
        "SELECT strftime('%Y-%m-%d', p.playedAtSec, 'unixepoch', 'localtime') AS day, p.songId AS songId " +
            "FROM play_events p JOIN songs s ON s.id = p.songId AND $PLAYABLE " +
            "WHERE p.playedAtSec >= :fromSec AND p.playedAtSec < :toSec AND $COUNTED " +
            "GROUP BY day, p.songId ORDER BY MIN(p.playedAtSec)",
    )
    suspend fun songsPerDay(fromSec: Long, toSec: Long): List<DaySongRow>

    @Query(
        "SELECT COUNT(*) FROM songs s WHERE $PLAYABLE AND s.duplicateOfId IS NULL " +
            "AND NOT EXISTS (SELECT 1 FROM play_events p WHERE p.songId = s.id AND $COUNTED)",
    )
    fun observeUnheardCount(): Flow<Int>

    @Query(
        "SELECT s.id FROM songs s WHERE $PLAYABLE AND s.duplicateOfId IS NULL " +
            "AND NOT EXISTS (SELECT 1 FROM play_events p WHERE p.songId = s.id AND $COUNTED) " +
            "ORDER BY s.dateAddedSec DESC, s.id DESC LIMIT :limit",
    )
    suspend fun unheardSongIds(limit: Int): List<Long>

    @Query(
        "SELECT t.songId AS songId, t.bpm AS bpm FROM song_tempo t JOIN songs s ON s.id = t.songId " +
            "WHERE $PLAYABLE AND s.duplicateOfId IS NULL AND t.bpm > 0 AND t.confidence >= :minConfidence",
    )
    fun observeSteadyTempos(minConfidence: Double): Flow<List<SongBpmRow>>

    @Query(
        "SELECT p.songId AS songId, COUNT(*) AS plays, MAX(p.playedAtSec) AS lastPlayedSec " +
            "FROM play_events p JOIN songs s ON s.id = p.songId AND $PLAYABLE " +
            "WHERE p.completed = 1 GROUP BY p.songId HAVING plays >= :minPlays",
    )
    suspend fun playCounts(minPlays: Int): List<SongPlayCountTotal>

    /** Songs finished at least [minRecent] times since [recentSec], with their plays between [yearSec] and [olderSec]. */
    @Query(
        "SELECT p.songId AS songId, SUM(CASE WHEN p.playedAtSec >= :recentSec THEN 1 ELSE 0 END) AS recentPlays, " +
            "SUM(CASE WHEN p.playedAtSec < :olderSec THEN 1 ELSE 0 END) AS olderPlays " +
            "FROM play_events p JOIN songs s ON s.id = p.songId AND $PLAYABLE " +
            "WHERE p.completed = 1 AND p.playedAtSec >= :yearSec GROUP BY p.songId " +
            "HAVING recentPlays >= :minRecent ORDER BY recentPlays DESC, MAX(p.playedAtSec) DESC",
    )
    suspend fun heavyRotation(recentSec: Long, olderSec: Long, yearSec: Long, minRecent: Int): List<HeavyRotationRow>
}
