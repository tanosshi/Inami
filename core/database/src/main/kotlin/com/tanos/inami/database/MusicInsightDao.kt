package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Range queries behind Music Insight. Everything reads `play_events`, the untrimmed listen log, through the
 * `playedAtSec` index, and files plays under local days and hours (`'localtime'`) like the recap does.
 * A listen counts once it finished or ran past the noise floor, so accidental taps never inflate starts.
 */
private const val WINDOW = "p.playedAtSec >= :fromSec AND p.playedAtSec < :toSec"
private const val COUNTED = "(p.completed = 1 OR p.msPlayed >= 5000)"
private const val ARTIST = "COALESCE(p.artist, s.artist)"
private const val TITLE = "COALESCE(p.title, s.title)"
private const val LOCAL = "p.playedAtSec, 'unixepoch', 'localtime'"

data class InsightTotalsRow(
    val msPlayed: Long,
    val plays: Int,
    val starts: Int,
    val songs: Int,
    val artists: Int,
)

data class HistoryExportRow(
    val id: Long,
    val playedAtSec: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val msPlayed: Long,
    val durationMs: Long?,
    val completed: Boolean,
    val sourceUrl: String?,
)

data class InsightDiscoveryRow(val songs: Int, val msPlayed: Long)

data class InsightDayRow(val day: String, val msPlayed: Long, val plays: Int)

data class InsightBucketRow(val bucket: Int, val msPlayed: Long)

data class InsightSongRow(
    val title: String,
    val artist: String,
    val libraryId: Long?,
    val album: String?,
    val artworkUri: String?,
    val plays: Int,
    val msPlayed: Long,
)

data class InsightArtistRow(
    val name: String,
    val artistId: Long?,
    val imageUri: String?,
    val artworkUri: String?,
    val plays: Int,
    val msPlayed: Long,
)

data class InsightAlbumRow(
    val albumId: Long,
    val title: String,
    val artist: String,
    val artworkUri: String?,
    val plays: Int,
    val msPlayed: Long,
)

data class InsightGenreRow(val name: String, val plays: Int, val msPlayed: Long)

@Dao
interface MusicInsightDao {

    @Query("SELECT COALESCE(MAX(id), 0) FROM play_events")
    fun observeLatestEventId(): Flow<Long>

    /** Every listen in the order it was recorded, one page at a time. */
    @Query(
        "SELECT p.id AS id, p.playedAtSec AS playedAtSec, COALESCE(s.title, p.title) AS title, " +
            "COALESCE(s.artist, p.artist) AS artist, s.album AS album, p.msPlayed AS msPlayed, " +
            "COALESCE(s.durationMs, p.durationMs) AS durationMs, p.completed AS completed, p.sourceUrl AS sourceUrl " +
            "FROM play_events p LEFT JOIN songs s ON s.id = p.songId WHERE p.id > :afterId ORDER BY p.id LIMIT :limit",
    )
    suspend fun historyAfter(afterId: Long, limit: Int): List<HistoryExportRow>

    @Query("SELECT MIN(playedAtSec) FROM play_events")
    suspend fun firstPlaySec(): Long?

    @Query(
        "SELECT COALESCE(SUM(p.msPlayed), 0) AS msPlayed, COALESCE(SUM(p.completed), 0) AS plays, " +
            "COALESCE(SUM(CASE WHEN $COUNTED THEN 1 ELSE 0 END), 0) AS starts, " +
            "COUNT(DISTINCT CASE WHEN $COUNTED THEN lower(trim($ARTIST)) || '|' || lower(trim($TITLE)) END) AS songs, " +
            "COUNT(DISTINCT CASE WHEN $COUNTED THEN lower(trim($ARTIST)) END) AS artists " +
            "FROM play_events p LEFT JOIN songs s ON s.id = p.songId WHERE $WINDOW",
    )
    suspend fun totals(fromSec: Long, toSec: Long): InsightTotalsRow

    /** Songs whose first counted listen ever falls inside the window. Probes the songId index once per song. */
    @Query(
        "SELECT COUNT(*) AS songs, COALESCE(SUM(g.ms), 0) AS msPlayed FROM (" +
            "SELECT p.songId AS songId, SUM(p.msPlayed) AS ms FROM play_events p " +
            "WHERE $WINDOW AND $COUNTED GROUP BY p.songId) g " +
            "WHERE NOT EXISTS (SELECT 1 FROM play_events q WHERE q.songId = g.songId " +
            "AND q.playedAtSec < :fromSec AND (q.completed = 1 OR q.msPlayed >= 5000))",
    )
    suspend fun discovery(fromSec: Long, toSec: Long): InsightDiscoveryRow

    @Query(
        "SELECT strftime('%Y-%m-%d', $LOCAL) AS day, SUM(p.msPlayed) AS msPlayed, SUM(p.completed) AS plays " +
            "FROM play_events p WHERE $WINDOW AND $COUNTED GROUP BY day ORDER BY day",
    )
    suspend fun days(fromSec: Long, toSec: Long): List<InsightDayRow>

    @Query(
        "SELECT CAST(strftime('%H', $LOCAL) AS INTEGER) AS bucket, SUM(p.msPlayed) AS msPlayed " +
            "FROM play_events p WHERE $WINDOW AND $COUNTED GROUP BY bucket",
    )
    suspend fun hours(fromSec: Long, toSec: Long): List<InsightBucketRow>

    /** Bucket 0 is Sunday, as SQLite's `%w` reports it. */
    @Query(
        "SELECT CAST(strftime('%w', $LOCAL) AS INTEGER) AS bucket, SUM(p.msPlayed) AS msPlayed " +
            "FROM play_events p WHERE $WINDOW AND $COUNTED GROUP BY bucket",
    )
    suspend fun weekdays(fromSec: Long, toSec: Long): List<InsightBucketRow>

    /**
     * Listens that start a session: no counted listen in the 4 h before ended within [gapSec] of this one
     * starting. The lookback keeps each probe on a short slice of the `playedAtSec` index.
     */
    @Query(
        "SELECT COUNT(*) FROM play_events p WHERE $WINDOW AND $COUNTED AND NOT EXISTS (" +
            "SELECT 1 FROM play_events q WHERE q.playedAtSec BETWEEN p.playedAtSec - 14400 AND p.playedAtSec " +
            "AND q.id <> p.id AND (q.playedAtSec < p.playedAtSec OR q.id < p.id) " +
            "AND (q.completed = 1 OR q.msPlayed >= 5000) " +
            "AND q.playedAtSec + q.msPlayed / 1000 + :gapSec >= p.playedAtSec)",
    )
    suspend fun sessions(fromSec: Long, toSec: Long, gapSec: Long): Int

    @Query(
        "SELECT MAX($TITLE) AS title, MAX($ARTIST) AS artist, " +
            "MAX(CASE WHEN s.id IS NOT NULL AND s.isDeleted = 0 THEN s.id END) AS libraryId, " +
            "MAX(s.album) AS album, MAX(s.artworkUri) AS artworkUri, " +
            "SUM(p.completed) AS plays, SUM(p.msPlayed) AS msPlayed " +
            "FROM play_events p LEFT JOIN songs s ON s.id = p.songId " +
            "WHERE $WINDOW AND $COUNTED AND $TITLE IS NOT NULL AND trim($TITLE) <> '' " +
            "GROUP BY lower(trim($ARTIST)), lower(trim($TITLE)) " +
            "ORDER BY plays DESC, msPlayed DESC LIMIT :limit",
    )
    suspend fun topSongs(fromSec: Long, toSec: Long, limit: Int): List<InsightSongRow>

    @Query(
        "SELECT MAX($ARTIST) AS name, MAX(s.artistId) AS artistId, MAX(a.imageUri) AS imageUri, " +
            "MAX(s.artworkUri) AS artworkUri, SUM(p.completed) AS plays, SUM(p.msPlayed) AS msPlayed " +
            "FROM play_events p LEFT JOIN songs s ON s.id = p.songId LEFT JOIN artists a ON a.id = s.artistId " +
            "WHERE $WINDOW AND $COUNTED AND $ARTIST IS NOT NULL AND trim($ARTIST) <> '' " +
            "GROUP BY lower(trim($ARTIST)) ORDER BY plays DESC, msPlayed DESC LIMIT :limit",
    )
    suspend fun topArtists(fromSec: Long, toSec: Long, limit: Int): List<InsightArtistRow>

    @Query(
        "SELECT s.albumId AS albumId, MAX(s.album) AS title, MAX(s.artist) AS artist, " +
            "MAX(s.artworkUri) AS artworkUri, SUM(p.completed) AS plays, SUM(p.msPlayed) AS msPlayed " +
            "FROM play_events p JOIN songs s ON s.id = p.songId " +
            "WHERE $WINDOW AND $COUNTED AND s.isDeleted = 0 AND s.albumId IS NOT NULL AND trim(s.album) <> '' " +
            "GROUP BY s.albumId ORDER BY plays DESC, msPlayed DESC LIMIT :limit",
    )
    suspend fun topAlbums(fromSec: Long, toSec: Long, limit: Int): List<InsightAlbumRow>

    @Query(
        "SELECT g.name AS name, SUM(p.completed) AS plays, SUM(p.msPlayed) AS msPlayed " +
            "FROM play_events p JOIN song_genres sg ON sg.songId = p.songId JOIN genres g ON g.id = sg.genreId " +
            "WHERE $WINDOW AND $COUNTED GROUP BY g.id ORDER BY msPlayed DESC LIMIT :limit",
    )
    suspend fun topGenres(fromSec: Long, toSec: Long, limit: Int): List<InsightGenreRow>
}
