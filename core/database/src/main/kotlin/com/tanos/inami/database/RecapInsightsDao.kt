package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Query

/**
 * Read-only queries behind the recap's time-based chapters. They run on `play_events`, the untrimmed
 * listen log, and file every play under its local year, day and hour exactly as the recap store does
 * (`'localtime'`), so a 23:30 play on Dec 31 lands in the same year here and in the rankings.
 *
 * Every query takes a UTC window wide enough to contain the local year in any time zone, which keeps the
 * `playedAtSec` index in play, then narrows to the local year with [RECAP_LOCAL_YEAR].
 */
private const val RECAP_LOCAL_YEAR = "strftime('%Y', p.playedAtSec, 'unixepoch', 'localtime')"
private const val RECAP_WINDOW = "p.playedAtSec BETWEEN :fromSec AND :toSec AND $RECAP_LOCAL_YEAR = :year"
private const val RECAP_ARTIST = "COALESCE(p.artist, s.artist)"
private const val RECAP_TITLE = "COALESCE(p.title, s.title)"

/** Starts that count: finished, or heard for at least five seconds. Shorter unfinished starts are accidental taps. */
private const val RECAP_COUNTED = "(p.completed = 1 OR p.msPlayed >= 5000)"

/** The same key `recap_song_stats.trackKey` is written with, built from a history row. */
private const val RECAP_EVENT_KEY =
    "lower(trim(COALESCE(p.artist, s.artist, ''))) || char(31) || lower(trim(COALESCE(p.title, s.title, '')))"

/** Off-library streamed plays use ids at or below this (see `onlineSongId`); SAF library files sit just below zero. */
private const val ONLINE_ID_CEILING = "-1000000000000"

data class RecapBucketRow(val bucket: Int, val msPlayed: Long, val plays: Int)

data class RecapDayRow(val day: String, val msPlayed: Long, val plays: Int)

data class RecapMonthArtistRow(val month: Int, val artist: String, val plays: Int, val msPlayed: Long)

data class RecapMomentRow(val songId: Long, val title: String, val artist: String, val playedAtSec: Long)

data class RecapRepeatRow(val day: String, val songId: Long, val title: String, val artist: String, val plays: Int)

data class RecapSourceRow(val kind: String, val msPlayed: Long)

data class RecapCountedRow(val starts: Int, val plays: Int)

data class RecapPlaySpanRow(val startSec: Long, val msPlayed: Long)

data class RecapNewArtistRow(val name: String, val plays: Int, val msPlayed: Long, val firstPlayedSec: Long)

data class RecapArtworkRow(val name: String, val artist: String, val artworkUri: String, val plays: Int)

data class RecapSongArtworkRow(val id: Long, val artworkUri: String)

data class RecapArtistImageRow(val name: String, val imageUri: String)

@Dao
interface RecapInsightsDao {

    @Query(
        "SELECT CAST(strftime('%H', p.playedAtSec, 'unixepoch', 'localtime') AS INTEGER) AS bucket, " +
            "SUM(p.msPlayed) AS msPlayed, SUM(p.completed) AS plays FROM play_events p " +
            "WHERE $RECAP_WINDOW GROUP BY bucket",
    )
    suspend fun hours(year: String, fromSec: Long, toSec: Long): List<RecapBucketRow>

    @Query(
        "SELECT CAST(strftime('%w', p.playedAtSec, 'unixepoch', 'localtime') AS INTEGER) AS bucket, " +
            "SUM(p.msPlayed) AS msPlayed, SUM(p.completed) AS plays FROM play_events p " +
            "WHERE $RECAP_WINDOW GROUP BY bucket",
    )
    suspend fun weekdays(year: String, fromSec: Long, toSec: Long): List<RecapBucketRow>

    @Query(
        "SELECT strftime('%Y-%m-%d', p.playedAtSec, 'unixepoch', 'localtime') AS day, " +
            "SUM(p.msPlayed) AS msPlayed, SUM(p.completed) AS plays FROM play_events p " +
            "WHERE $RECAP_WINDOW GROUP BY day ORDER BY day",
    )
    suspend fun days(year: String, fromSec: Long, toSec: Long): List<RecapDayRow>

    @Query(
        "SELECT CAST(strftime('%m', p.playedAtSec, 'unixepoch', 'localtime') AS INTEGER) AS month, " +
            "MAX($RECAP_ARTIST) AS artist, SUM(p.completed) AS plays, SUM(p.msPlayed) AS msPlayed " +
            "FROM play_events p LEFT JOIN songs s ON s.id = p.songId " +
            "WHERE $RECAP_WINDOW AND $RECAP_ARTIST IS NOT NULL AND trim($RECAP_ARTIST) <> '' " +
            "GROUP BY month, lower(trim($RECAP_ARTIST))",
    )
    suspend fun monthArtists(year: String, fromSec: Long, toSec: Long): List<RecapMonthArtistRow>

    @Query(
        "SELECT p.songId AS songId, $RECAP_TITLE AS title, $RECAP_ARTIST AS artist, p.playedAtSec AS playedAtSec " +
            "FROM play_events p LEFT JOIN songs s ON s.id = p.songId " +
            "WHERE $RECAP_WINDOW AND $RECAP_TITLE IS NOT NULL AND $RECAP_ARTIST IS NOT NULL " +
            "AND (p.completed = 1 OR p.msPlayed >= 30000) " +
            "ORDER BY p.playedAtSec, p.id LIMIT 1",
    )
    suspend fun firstListen(year: String, fromSec: Long, toSec: Long): RecapMomentRow?

    @Query(
        "SELECT p.songId AS songId, $RECAP_TITLE AS title, $RECAP_ARTIST AS artist, p.playedAtSec AS playedAtSec " +
            "FROM play_events p LEFT JOIN songs s ON s.id = p.songId " +
            "WHERE $RECAP_WINDOW AND $RECAP_TITLE IS NOT NULL AND $RECAP_ARTIST IS NOT NULL " +
            "AND (p.completed = 1 OR p.msPlayed >= 30000) " +
            "ORDER BY p.playedAtSec DESC, p.id DESC LIMIT 1",
    )
    suspend fun lastListen(year: String, fromSec: Long, toSec: Long): RecapMomentRow?

    @Query("SELECT COUNT(*) AS starts, COALESCE(SUM(p.completed), 0) AS plays FROM play_events p WHERE $RECAP_WINDOW AND $RECAP_COUNTED")
    suspend fun countedStarts(year: String, fromSec: Long, toSec: Long): RecapCountedRow

    /** Listening up to and including local day-of-year [throughDay], for comparing a year in progress with the same stretch of the one before. */
    @Query(
        "SELECT COALESCE(SUM(p.msPlayed), 0) FROM play_events p WHERE $RECAP_WINDOW " +
            "AND CAST(strftime('%j', p.playedAtSec, 'unixepoch', 'localtime') AS INTEGER) <= :throughDay",
    )
    suspend fun listenedThrough(year: String, fromSec: Long, toSec: Long, throughDay: Int): Long

    @Query(
        "SELECT strftime('%Y-%m-%d', p.playedAtSec, 'unixepoch', 'localtime') AS day, MAX(p.songId) AS songId, " +
            "MAX($RECAP_TITLE) AS title, MAX($RECAP_ARTIST) AS artist, COUNT(*) AS plays " +
            "FROM play_events p LEFT JOIN songs s ON s.id = p.songId " +
            "WHERE $RECAP_WINDOW AND p.completed = 1 AND $RECAP_TITLE IS NOT NULL AND $RECAP_ARTIST IS NOT NULL " +
            "GROUP BY day, lower(trim($RECAP_ARTIST)), lower(trim($RECAP_TITLE)) " +
            "ORDER BY plays DESC, day LIMIT 1",
    )
    suspend fun mostRepeatedDay(year: String, fromSec: Long, toSec: Long): RecapRepeatRow?

    @Query(
        "SELECT CASE WHEN p.songId <= $ONLINE_ID_CEILING THEN 'stream' " +
            "WHEN s.id IS NULL THEN 'outside' " +
            "WHEN s.mediaUri LIKE 'inami-stream:%' THEN 'stream' " +
            "ELSE 'local' END AS kind, SUM(p.msPlayed) AS msPlayed " +
            "FROM play_events p LEFT JOIN songs s ON s.id = p.songId WHERE $RECAP_WINDOW GROUP BY kind",
    )
    suspend fun sources(year: String, fromSec: Long, toSec: Long): List<RecapSourceRow>

    /** Every play on this phone in an exact window, oldest first, so scrobbles it already made can be matched. */
    @Query(
        "SELECT playedAtSec AS startSec, msPlayed FROM play_events " +
            "WHERE playedAtSec BETWEEN :fromSec AND :toSec ORDER BY playedAtSec",
    )
    suspend fun playSpans(fromSec: Long, toSec: Long): List<RecapPlaySpanRow>

    @Query("SELECT MIN(playedAtSec) FROM play_events")
    suspend fun firstEverPlaySec(): Long?

    @Query("SELECT COALESCE(MIN(firstPlayedSec), 0) FROM recap_song_stats WHERE year < :year")
    suspend fun earliestBefore(year: Int): Long

    @Query(
        "SELECT MAX(r.artist) AS name, SUM(r.plays) AS plays, SUM(r.msPlayed) AS msPlayed, " +
            "MIN(r.firstPlayedSec) AS firstPlayedSec FROM recap_song_stats r WHERE r.year = :year " +
            "AND trim(r.artist) <> '' AND lower(trim(r.artist)) NOT IN " +
            "(SELECT lower(trim(artist)) FROM recap_song_stats WHERE year < :year) " +
            "GROUP BY lower(trim(r.artist)) ORDER BY plays DESC, msPlayed DESC",
    )
    suspend fun newArtists(year: Int): List<RecapNewArtistRow>

    @Query(
        "SELECT COALESCE(SUM(r.msPlayed), 0) FROM recap_song_stats r WHERE r.year = :year AND r.trackKey NOT IN " +
            "(SELECT trackKey FROM recap_song_stats WHERE year < :year)",
    )
    suspend fun newTrackMs(year: Int): Long

    @Query(
        "SELECT * FROM recap_song_stats WHERE year = :year AND lower(trim(artist)) = lower(trim(:artist)) " +
            "ORDER BY plays DESC, msPlayed DESC",
    )
    suspend fun artistSongs(year: Int, artist: String): List<RecapSongStatEntity>

    /** Songs started often but mostly left unfinished, counting only starts past the five-second floor. */
    @Query(
        "SELECT r.year, r.trackKey, r.songId, r.title, r.artist, r.album, r.durationMs, c.counted AS starts, " +
            "c.done AS plays, r.skips, r.earlySkips, r.msPlayed, r.firstPlayedSec, r.lastPlayedSec, r.sourceUrl " +
            "FROM recap_song_stats r JOIN (" +
            "SELECT $RECAP_EVENT_KEY AS k, COUNT(*) AS counted, SUM(p.completed) AS done " +
            "FROM play_events p LEFT JOIN songs s ON s.id = p.songId " +
            "WHERE $RECAP_WINDOW AND $RECAP_COUNTED GROUP BY k" +
            ") c ON c.k = r.trackKey " +
            "WHERE r.year = CAST(:year AS INTEGER) AND c.counted >= :minStarts AND c.done * 2 < c.counted " +
            "ORDER BY c.counted DESC, r.msPlayed DESC LIMIT :limit",
    )
    suspend fun almostMadeIt(year: String, fromSec: Long, toSec: Long, minStarts: Int, limit: Int): List<RecapSongStatEntity>

    @Query(
        "SELECT COUNT(*) FROM recap_song_stats r WHERE r.year = :year AND r.plays > 0 AND r.trackKey NOT IN " +
            "(SELECT trackKey FROM recap_song_stats WHERE year < :year)",
    )
    suspend fun newTrackCount(year: Int): Int

    @Query("SELECT id, artworkUri FROM songs WHERE id IN (:ids) AND artworkUri IS NOT NULL AND artworkUri <> ''")
    suspend fun songArtwork(ids: List<Long>): List<RecapSongArtworkRow>

    @Query(
        "SELECT r.artist AS name, r.artist AS artist, s.artworkUri AS artworkUri, MAX(r.plays) AS plays " +
            "FROM recap_song_stats r JOIN songs s ON s.id = r.songId " +
            "WHERE r.year = :year AND s.artworkUri IS NOT NULL AND s.artworkUri <> '' " +
            "GROUP BY lower(trim(r.artist))",
    )
    suspend fun artistCovers(year: Int): List<RecapArtworkRow>

    @Query(
        "SELECT r.album AS name, r.artist AS artist, s.artworkUri AS artworkUri, MAX(r.plays) AS plays " +
            "FROM recap_song_stats r JOIN songs s ON s.id = r.songId " +
            "WHERE r.year = :year AND r.album IS NOT NULL AND s.artworkUri IS NOT NULL AND s.artworkUri <> '' " +
            "GROUP BY lower(trim(r.album)), lower(trim(r.artist))",
    )
    suspend fun albumCovers(year: Int): List<RecapArtworkRow>

    @Query("SELECT name, imageUri FROM artists WHERE imageUri IS NOT NULL AND imageUri <> '' AND lower(name) IN (:lowerNames)")
    suspend fun artistImages(lowerNames: List<String>): List<RecapArtistImageRow>
}
