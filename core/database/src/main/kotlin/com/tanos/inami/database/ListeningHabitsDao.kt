package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.RoomRawQuery
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ListeningHabitsDao {
    @Query("DELETE FROM lastfm_song_links")
    suspend fun clearLinks()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLinks(links: List<LastFmSongLinkEntity>)

    @Transaction
    suspend fun replaceLinks(links: List<LastFmSongLinkEntity>) {
        clearLinks()
        links.chunked(INSERT_BATCH).forEach { insertLinks(it) }
    }

    @Query("SELECT COUNT(*) FROM lastfm_song_links")
    fun observeLinkCount(): Flow<Int>

    @Query("SELECT COUNT(DISTINCT songId) FROM lastfm_song_links")
    fun observeLinkedSongCount(): Flow<Int>

    @Query("SELECT EXISTS(SELECT 1 FROM lastfm_track_aggregates)")
    fun observeHasLastFmHistory(): Flow<Boolean>

    @Query(
        "SELECT COUNT(*) FROM play_events WHERE completed = 1 OR msPlayed >= ${ListeningHabitsSql.EARLY_SKIP_MS}",
    )
    fun observeQualifyingPlayCount(): Flow<Int>

    @Query("SELECT id, title, artist FROM songs WHERE isDeleted = 0 AND isUnavailable = 0")
    suspend fun songIdentities(): List<SongIdentityRow>

    @Query("SELECT COUNT(*) FROM songs WHERE isDeleted = 0 AND isUnavailable = 0")
    suspend fun songCount(): Int

    @Query("SELECT COALESCE(MAX(id), 0) FROM songs")
    suspend fun maxSongId(): Long

    @Query(
        """
        SELECT trackKey, displayTitle, displayArtist FROM lastfm_track_aggregates
        WHERE username = :username COLLATE NOCASE
        """,
    )
    suspend fun trackIdentities(username: String): List<LastFmTrackIdentityRow>

    @Query("SELECT COUNT(*) FROM lastfm_track_aggregates WHERE username = :username COLLATE NOCASE")
    suspend fun aggregateCount(username: String): Int

    @Query("SELECT * FROM lastfm_song_links WHERE trackKey IN (:trackKeys)")
    suspend fun linksForTracks(trackKeys: List<String>): List<LastFmSongLinkEntity>

    @Query("SELECT * FROM lastfm_song_links WHERE songId IN (:songIds)")
    suspend fun linksForSongs(songIds: List<Long>): List<LastFmSongLinkEntity>

    @RawQuery(observedEntities = [SongEntity::class, PlayEventEntity::class, LastFmSongLinkEntity::class])
    suspend fun songScores(query: RoomRawQuery): List<SongHabitScoreRow>

    @Query(
        """
        SELECT member.playlistId AS playlistId, member.songId AS songId
        FROM playlist_songs member
        JOIN songs song ON song.id = member.songId AND song.isDeleted = 0 AND song.isUnavailable = 0
        """,
    )
    suspend fun playlistMembers(): List<PlaylistMemberRow>

    @Query(
        """
        SELECT p.songId AS songId,
               SUM(CASE WHEN p.playedAtSec >= :recentSinceSec
                         AND (p.completed = 1 OR p.msPlayed >= ${ListeningHabitsSql.EARLY_SKIP_MS}) THEN 1 ELSE 0 END) AS recentPlays,
               SUM(CASE WHEN p.playedAtSec < :recentSinceSec
                         AND (p.completed = 1 OR p.msPlayed >= ${ListeningHabitsSql.EARLY_SKIP_MS}) THEN 1 ELSE 0 END) AS baselinePlays,
               SUM(CASE WHEN p.playedAtSec >= :recentSinceSec
                         AND p.completed = 0 AND p.msPlayed < ${ListeningHabitsSql.EARLY_SKIP_MS} THEN 1 ELSE 0 END) AS recentSkips
        FROM play_events p
        JOIN songs s ON s.id = p.songId AND s.isDeleted = 0 AND s.isUnavailable = 0
        WHERE p.playedAtSec >= :baselineSinceSec
        GROUP BY p.songId
        HAVING recentPlays >= :minRecentPlays
        """,
    )
    suspend fun repeatCandidates(
        recentSinceSec: Long,
        baselineSinceSec: Long,
        minRecentPlays: Int,
    ): List<RepeatCandidateRow>

    @Query(
        """
        SELECT songId,
               SUM(CASE WHEN completed = 1 OR msPlayed >= ${ListeningHabitsSql.EARLY_SKIP_MS} THEN 1 ELSE 0 END) AS plays,
               SUM(CASE WHEN completed = 0 AND msPlayed < ${ListeningHabitsSql.EARLY_SKIP_MS} THEN 1 ELSE 0 END) AS earlySkips
        FROM play_events
        WHERE songId IN (:songIds)
        GROUP BY songId
        """,
    )
    suspend fun skipStats(songIds: List<Long>): List<SkipStatsRow>

    @Query(
        """
        SELECT p.songId AS songId,
               SUM(CASE WHEN p.completed = 1 OR p.msPlayed >= ${ListeningHabitsSql.EARLY_SKIP_MS} THEN 1 ELSE 0 END) AS plays,
               SUM(CASE WHEN p.completed = 0 AND p.msPlayed < ${ListeningHabitsSql.EARLY_SKIP_MS} THEN 1 ELSE 0 END) AS earlySkips
        FROM play_events p
        JOIN songs s ON s.id = p.songId AND s.isDeleted = 0 AND s.isUnavailable = 0
        WHERE p.playedAtSec >= :sinceSec
        GROUP BY p.songId
        HAVING earlySkips >= :minSkips AND earlySkips > plays
        ORDER BY earlySkips - plays DESC, earlySkips DESC, MAX(p.playedAtSec) DESC
        LIMIT :limit
        """,
    )
    suspend fun dislikedCandidates(sinceSec: Long, minSkips: Int, limit: Int): List<SkipStatsRow>
}

private const val INSERT_BATCH = 500
