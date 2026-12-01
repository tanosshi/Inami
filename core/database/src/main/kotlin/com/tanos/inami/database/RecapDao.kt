package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Query
import androidx.room.Transaction

/**
 * One track's totals for one year. This table is the recap's own store: it is never trimmed with the
 * telemetry log, and it keeps describing a track after the song row is gone because title, artist and
 * album are copied in. [trackKey] is the normalised artist+title identity, so a streamed play, its
 * library copy and a re-added file all fold into one row; [songId] is the newest library id seen
 * (negative for streamed-only tracks) and only feeds artwork and genre lookups.
 */
@Entity(
    tableName = "recap_song_stats",
    primaryKeys = ["year", "trackKey"],
    indices = [Index(value = ["year", "plays"]), Index("songId")],
)
data class RecapSongStatEntity(
    val year: Int,
    val trackKey: String,
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long,
    val starts: Int,
    val plays: Int,
    val skips: Int,
    val earlySkips: Int,
    val msPlayed: Long,
    val firstPlayedSec: Long,
    val lastPlayedSec: Long,
    val sourceUrl: String?,
)

data class RecapArtistRow(
    val name: String,
    val playCount: Int,
    val msPlayed: Long,
    val songCount: Int,
)

data class RecapAlbumRow(
    val name: String,
    val artist: String,
    val playCount: Int,
    val msPlayed: Long,
)

data class RecapYearTotalsRow(
    val songCount: Long,
    val artistCount: Long,
    val plays: Long,
    val starts: Long,
    val skips: Long,
    val earlySkips: Long,
    val msPlayed: Long,
    val firstPlayedSec: Long,
    val lastPlayedSec: Long,
)

/** Below this, a dropped track counts as disliked rather than unfinished. Same cut as [ListeningHabitsSql]. */
internal const val RECAP_EARLY_SKIP_MS = 30_000L

private const val RECAP_EARLY_SKIP_SQL = "30000"

internal const val RECAP_TABLE_SQL =
    "CREATE TABLE IF NOT EXISTS `recap_song_stats` (" +
        "`year` INTEGER NOT NULL, `trackKey` TEXT NOT NULL, `songId` INTEGER NOT NULL, " +
        "`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT, `durationMs` INTEGER NOT NULL, " +
        "`starts` INTEGER NOT NULL, `plays` INTEGER NOT NULL, `skips` INTEGER NOT NULL, " +
        "`earlySkips` INTEGER NOT NULL, `msPlayed` INTEGER NOT NULL, `firstPlayedSec` INTEGER NOT NULL, " +
        "`lastPlayedSec` INTEGER NOT NULL, `sourceUrl` TEXT, PRIMARY KEY(`year`, `trackKey`)" +
        ")"

internal const val RECAP_INDEX_PLAYS_SQL =
    "CREATE INDEX IF NOT EXISTS `index_recap_song_stats_year_plays` ON `recap_song_stats` (`year`, `plays`)"

internal const val RECAP_INDEX_SONG_SQL =
    "CREATE INDEX IF NOT EXISTS `index_recap_song_stats_songId` ON `recap_song_stats` (`songId`)"

/**
 * Rebuilds every year from the play history. [play_events] is the raw log; the recap is its yearly
 * fold, so both a first run after the upgrade and a backup restore can recreate it exactly.
 */
internal const val RECAP_REBUILD_SQL =
    "INSERT INTO recap_song_stats (" +
        "year, trackKey, songId, title, artist, album, durationMs, " +
        "starts, plays, skips, earlySkips, msPlayed, firstPlayedSec, lastPlayedSec, sourceUrl" +
        ") " +
        "SELECT year, trackKey, MAX(songId), MAX(title), MAX(artist), MAX(album), COALESCE(MAX(durationMs), 0), " +
        "COUNT(*), " +
        "SUM(CASE WHEN completed = 1 THEN 1 ELSE 0 END), " +
        "SUM(CASE WHEN completed = 0 THEN 1 ELSE 0 END), " +
        "SUM(CASE WHEN completed = 0 AND msPlayed < $RECAP_EARLY_SKIP_SQL THEN 1 ELSE 0 END), " +
        "SUM(msPlayed), MIN(playedAtSec), MAX(playedAtSec), MAX(sourceUrl) " +
        "FROM (" +
        "SELECT CAST(strftime('%Y', p.playedAtSec, 'unixepoch', 'localtime') AS INTEGER) AS year, " +
        "lower(trim(COALESCE(p.artist, s.artist, ''))) || char(31) || " +
        "lower(trim(COALESCE(p.title, s.title, ''))) AS trackKey, " +
        "p.songId AS songId, COALESCE(p.title, s.title) AS title, COALESCE(p.artist, s.artist) AS artist, " +
        "s.album AS album, COALESCE(p.durationMs, s.durationMs) AS durationMs, " +
        "p.completed AS completed, p.msPlayed AS msPlayed, p.playedAtSec AS playedAtSec, p.sourceUrl AS sourceUrl " +
        "FROM play_events p LEFT JOIN songs s ON s.id = p.songId" +
        ") " +
        "WHERE title IS NOT NULL AND artist IS NOT NULL AND trackKey <> char(31) " +
        "GROUP BY year, trackKey"

@Dao
interface RecapDao {

    @Query("SELECT COUNT(*) FROM recap_song_stats")
    suspend fun count(): Int

    @Query("SELECT DISTINCT year FROM recap_song_stats ORDER BY year DESC")
    suspend fun years(): List<Int>

    @Query(
        "SELECT * FROM recap_song_stats WHERE year = :year " +
            "ORDER BY plays DESC, msPlayed DESC, lastPlayedSec DESC LIMIT :limit",
    )
    suspend fun topSongs(year: Int, limit: Int): List<RecapSongStatEntity>

    /** Dislikes: dropped early, most first. Tracks played a lot rank above one-off taps at equal skips. */
    @Query(
        "SELECT * FROM recap_song_stats WHERE year = :year AND skips > 0 " +
            "ORDER BY earlySkips DESC, skips DESC, starts DESC LIMIT :limit",
    )
    suspend fun mostSkipped(year: Int, limit: Int): List<RecapSongStatEntity>

    @Query(
        "SELECT MAX(artist) AS name, SUM(plays) AS playCount, SUM(msPlayed) AS msPlayed, COUNT(*) AS songCount " +
            "FROM recap_song_stats WHERE year = :year " +
            "GROUP BY lower(trim(artist)) ORDER BY playCount DESC, msPlayed DESC LIMIT :limit",
    )
    suspend fun topArtists(year: Int, limit: Int): List<RecapArtistRow>

    @Query(
        "SELECT MAX(album) AS name, MAX(artist) AS artist, SUM(plays) AS playCount, SUM(msPlayed) AS msPlayed " +
            "FROM recap_song_stats WHERE year = :year AND album IS NOT NULL AND trim(album) <> '' " +
            "GROUP BY lower(trim(album)), lower(trim(artist)) " +
            "ORDER BY playCount DESC, msPlayed DESC LIMIT :limit",
    )
    suspend fun topAlbums(year: Int, limit: Int): List<RecapAlbumRow>

    /** Genres still come from the library tags, so this join only adds tracks that are still present. */
    @Query(
        "SELECT g.name AS tag, SUM(r.plays) AS playCount FROM recap_song_stats r " +
            "JOIN songs s ON s.id = r.songId " +
            "JOIN song_genres sg ON sg.songId = s.id " +
            "JOIN genres g ON g.id = sg.genreId " +
            "WHERE r.year = :year GROUP BY g.id ORDER BY playCount DESC LIMIT :limit",
    )
    suspend fun topGenres(year: Int, limit: Int): List<GenreCountRow>

    @Query(
        "SELECT COUNT(*) AS songCount, COUNT(DISTINCT lower(trim(artist))) AS artistCount, " +
            "COALESCE(SUM(plays), 0) AS plays, COALESCE(SUM(starts), 0) AS starts, " +
            "COALESCE(SUM(skips), 0) AS skips, COALESCE(SUM(earlySkips), 0) AS earlySkips, " +
            "COALESCE(SUM(msPlayed), 0) AS msPlayed, " +
            "COALESCE(MIN(firstPlayedSec), 0) AS firstPlayedSec, COALESCE(MAX(lastPlayedSec), 0) AS lastPlayedSec " +
            "FROM recap_song_stats WHERE year = :year",
    )
    suspend fun totals(year: Int): RecapYearTotalsRow

    @Query("DELETE FROM recap_song_stats")
    suspend fun clear()

    @Query(RECAP_REBUILD_SQL)
    suspend fun insertFromPlayEvents()

    @Transaction
    suspend fun rebuildFromPlayEvents() {
        clear()
        insertFromPlayEvents()
    }
}
