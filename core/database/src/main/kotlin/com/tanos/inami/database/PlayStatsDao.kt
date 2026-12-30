package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.tanos.inami.model.LAST_ONLINE_SONG_ID
import kotlinx.coroutines.flow.Flow

/**
 * Completed plays folded per song first, so all-time aggregates join a few thousand song rows instead of every
 * play event (3-4x faster with 80k plays).
 */
private const val COMPLETED_PLAYS_PER_SONG =
    "SELECT songId, COUNT(*) AS plays, MAX(playedAtSec) AS lastPlayedSec FROM play_events WHERE completed = 1 GROUP BY songId"

private const val RECAP_YEAR = "CAST(strftime('%Y', :playedAtSec, 'unixepoch', 'localtime') AS INTEGER)"
private const val RECAP_TITLE = "COALESCE(:title, (SELECT title FROM songs WHERE songs.id = :songId), '')"
private const val RECAP_ARTIST = "COALESCE(:artist, (SELECT artist FROM songs WHERE songs.id = :songId), '')"
private const val RECAP_TRACK_KEY = "lower(trim($RECAP_ARTIST)) || char(31) || lower(trim($RECAP_TITLE))"

private const val RECAP_SLOT_SQL =
    "INSERT OR IGNORE INTO recap_song_stats (" +
        "year, trackKey, songId, title, artist, album, durationMs, starts, plays, skips, earlySkips, msPlayed, " +
        "firstPlayedSec, lastPlayedSec, sourceUrl" +
        ") VALUES (" +
        "$RECAP_YEAR, $RECAP_TRACK_KEY, :songId, $RECAP_TITLE, $RECAP_ARTIST, " +
        "COALESCE(:album, (SELECT album FROM songs WHERE songs.id = :songId)), " +
        "CASE WHEN :durationMs > 0 THEN :durationMs " +
        "ELSE COALESCE((SELECT durationMs FROM songs WHERE songs.id = :songId), 0) END, " +
        "0, 0, 0, 0, 0, :playedAtSec, :playedAtSec, :sourceUrl" +
        ")"

private const val RECAP_ADD_SQL =
    "UPDATE recap_song_stats SET " +
        "songId = CASE WHEN :songId > $LAST_ONLINE_SONG_ID THEN :songId ELSE songId END, " +
        "title = CASE WHEN $RECAP_TITLE <> '' THEN $RECAP_TITLE ELSE title END, " +
        "artist = CASE WHEN $RECAP_ARTIST <> '' THEN $RECAP_ARTIST ELSE artist END, " +
        "album = COALESCE(:album, (SELECT album FROM songs WHERE songs.id = :songId), album), " +
        "durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END, " +
        "starts = starts + 1, plays = plays + :plays, skips = skips + :skips, " +
        "earlySkips = earlySkips + :earlySkips, msPlayed = msPlayed + :msPlayed, " +
        "firstPlayedSec = MIN(firstPlayedSec, :playedAtSec), " +
        "lastPlayedSec = MAX(lastPlayedSec, :playedAtSec), " +
        "sourceUrl = COALESCE(:sourceUrl, sourceUrl) " +
        "WHERE year = $RECAP_YEAR AND trackKey = $RECAP_TRACK_KEY"

@Dao
interface PlayStatsDao {
    @Query("SELECT COALESCE(MAX(id),0) AS maxId,COUNT(*) AS eventCount FROM play_events")
    suspend fun remoteEventState(): RemoteHostEventState

    @Query("SELECT * FROM play_events WHERE id > :afterId ORDER BY id LIMIT :limit")
    suspend fun remoteEventsAfter(afterId: Long, limit: Int): List<PlayEventEntity>

    @Query("""SELECT p.* FROM play_events p JOIN songs s ON s.id=p.songId AND s.isDeleted=0
        WHERE p.playedAtSec < :beforeTime OR (p.playedAtSec=:beforeTime AND p.id < :beforeId)
        ORDER BY p.playedAtSec DESC,p.id DESC LIMIT :limit""")
    suspend fun remoteHistory(beforeTime: Long, beforeId: Long, limit: Int): List<PlayEventEntity>

    @Query("""SELECT p.songId FROM play_events p JOIN songs s ON s.id=p.songId AND s.isDeleted=0
        GROUP BY p.songId ORDER BY MAX(p.playedAtSec) DESC LIMIT :limit""")
    suspend fun remoteRecentSongIds(limit: Int): List<Long>

    @Query("""SELECT g.id AS genreId,COUNT(p.id) AS playCount FROM play_events p
        JOIN songs s ON s.id=p.songId AND s.isDeleted=0 JOIN song_genres sg ON sg.songId=s.id
        JOIN genres g ON g.id=sg.genreId WHERE p.completed=1 GROUP BY g.id ORDER BY playCount DESC LIMIT :limit""")
    suspend fun remoteGenreCounts(limit: Int): List<RemoteHostGenreCount>


    @Insert
    suspend fun record(event: PlayEventEntity): Long

    @Insert
    suspend fun recordAll(events: List<PlayEventEntity>): List<Long>

    /**
     * One listen: the history row and its year's recap row move together, so the recap can never be
     * missing a play the history has, or the other way round.
     */
    @Transaction
    suspend fun recordPlay(event: PlayEventEntity) {
        if (event.title != null) {
            record(event)
        } else {
            recordWithDetails(event.songId, event.playedAtSec, event.msPlayed, event.completed)
        }
        insertRecapSlot(
            songId = event.songId,
            playedAtSec = event.playedAtSec,
            title = event.title,
            artist = event.artist,
            album = null,
            durationMs = event.durationMs ?: 0L,
            sourceUrl = event.sourceUrl,
        )
        addRecap(
            songId = event.songId,
            playedAtSec = event.playedAtSec,
            title = event.title,
            artist = event.artist,
            album = null,
            durationMs = event.durationMs ?: 0L,
            sourceUrl = event.sourceUrl,
            plays = if (event.completed) 1 else 0,
            skips = if (event.completed) 0 else 1,
            earlySkips = if (!event.completed && event.msPlayed < RECAP_EARLY_SKIP_MS) 1 else 0,
            msPlayed = event.msPlayed,
        )
    }

    @Query(RECAP_SLOT_SQL)
    suspend fun insertRecapSlot(
        songId: Long,
        playedAtSec: Long,
        title: String?,
        artist: String?,
        album: String?,
        durationMs: Long,
        sourceUrl: String?,
    )

    @Query(RECAP_ADD_SQL)
    suspend fun addRecap(
        songId: Long,
        playedAtSec: Long,
        title: String?,
        artist: String?,
        album: String?,
        durationMs: Long,
        sourceUrl: String?,
        plays: Int,
        skips: Int,
        earlySkips: Int,
        msPlayed: Long,
    )

    /** Records a play with its song's details copied in, so the play keeps describing the song after it is deleted. */
    @Query(
        """
        INSERT INTO play_events (songId, playedAtSec, msPlayed, completed, title, artist, durationMs)
        SELECT :songId, :playedAtSec, :msPlayed, :completed, title, artist, durationMs FROM songs WHERE id = :songId
        """,
    )
    suspend fun recordWithDetails(songId: Long, playedAtSec: Long, msPlayed: Long, completed: Boolean)

    /** Copies song details into plays recorded without them (older plays, restored backups). */
    @Query(FILL_EVENT_DETAILS)
    suspend fun fillMissingEventDetails()

    /**
     * Songs played often that are not in the library (streamed, deleted or in the recycling bin), per title and
     * artist, not heard since [dormantBeforeSec].
     */
    @Query(
        """
        SELECT MAX(title) AS title, MAX(artist) AS artist, MAX(durationMs) AS durationMs, MAX(sourceUrl) AS sourceUrl,
               SUM(CASE WHEN completed = 1 THEN 1 ELSE 0 END) AS playCount,
               MAX(playedAtSec) AS lastPlayedSec,
               COUNT(DISTINCT playedAtSec / 86400) AS activeDays
        FROM play_events
        WHERE title IS NOT NULL AND songId NOT IN (SELECT id FROM songs WHERE isDeleted = 0)
        GROUP BY lower(artist), lower(title)
        HAVING playCount >= :minPlays AND activeDays >= :minActiveDays AND lastPlayedSec < :dormantBeforeSec
        ORDER BY playCount DESC
        LIMIT :limit
        """,
    )
    suspend fun dormantOffLibrarySongs(minPlays: Int, minActiveDays: Int, dormantBeforeSec: Long, limit: Int): List<OffLibraryPlaysRow>

    /** Like [playsOnDates], for songs not in the library, per title and artist. */
    @Query(
        """
        SELECT MAX(title) AS title, MAX(artist) AS artist, MAX(durationMs) AS durationMs, MAX(sourceUrl) AS sourceUrl,
               COUNT(id) AS playCount, MAX(playedAtSec) AS lastPlayedSec, 0 AS activeDays
        FROM play_events
        WHERE title IS NOT NULL AND songId NOT IN (SELECT id FROM songs WHERE isDeleted = 0)
          AND playedAtSec < :beforeSec
          AND strftime('%m-%d', playedAtSec, 'unixepoch', 'localtime') IN (:monthDays)
        GROUP BY lower(artist), lower(title)
        ORDER BY playCount DESC
        LIMIT :limit
        """,
    )
    suspend fun offLibraryPlaysOnDates(monthDays: List<String>, beforeSec: Long, limit: Int): List<OffLibraryPlaysRow>

    /** Like [ListeningHabitsDao.repeatCandidates], for songs not in the library: plays since and before [recentSinceSec]. */
    @Query(
        """
        SELECT MAX(title) AS title, MAX(artist) AS artist, MAX(durationMs) AS durationMs, MAX(sourceUrl) AS sourceUrl,
               SUM(CASE WHEN playedAtSec >= :recentSinceSec AND completed = 1 THEN 1 ELSE 0 END) AS recentPlays,
               SUM(CASE WHEN playedAtSec < :recentSinceSec AND completed = 1 THEN 1 ELSE 0 END) AS baselinePlays
        FROM play_events
        WHERE title IS NOT NULL AND playedAtSec >= :baselineSinceSec
          AND songId NOT IN (SELECT id FROM songs WHERE isDeleted = 0)
        GROUP BY lower(artist), lower(title)
        HAVING recentPlays >= :minRecentPlays
        """,
    )
    suspend fun offLibraryRepeatCandidates(recentSinceSec: Long, baselineSinceSec: Long, minRecentPlays: Int): List<OffLibraryRepeatRow>

    @Query("SELECT * FROM play_events ORDER BY playedAtSec, id")
    suspend fun allEvents(): List<PlayEventEntity>

    @Query(
        """
        SELECT s.id AS songId, s.title AS title, pc.plays AS playCount,
               pc.lastPlayedSec AS lastPlayedSec
        FROM ($COMPLETED_PLAYS_PER_SONG) pc
        JOIN songs s ON s.id = pc.songId
        WHERE s.isDeleted = 0
        ORDER BY playCount DESC, lastPlayedSec DESC
        LIMIT :limit
        """,
    )
    fun topSongs(limit: Int): Flow<List<SongPlayCountRow>>

    @Query(
        """
        SELECT songId
        FROM play_events
        GROUP BY songId
        ORDER BY MAX(playedAtSec) DESC
        """,
    )
    fun playedSongIds(): Flow<List<Long>>

    @Query(
        """
        SELECT p.id AS eventId, p.songId AS songId, s.title AS title,
               s.artist AS artist, s.album AS album, s.artworkUri AS artworkUri,
               p.playedAtSec AS playedAtSec
        FROM play_events p
        JOIN songs s ON s.id = p.songId
        WHERE s.isDeleted = 0
          AND (:startSec IS NULL OR p.playedAtSec >= :startSec)
          AND (:endSec IS NULL OR p.playedAtSec < :endSec)
        ORDER BY p.playedAtSec DESC, p.id DESC
        LIMIT :limit
        """
    )
    fun recentPlays(
        startSec: Long?,
        endSec: Long?,
        limit: Int,
    ): Flow<List<RecentPlayRow>>

    @Query(
        """
        SELECT s.id AS songId, s.title AS title, s.artist AS artist,
               s.album AS album, s.artworkUri AS artworkUri,
               COUNT(p.id) AS playCount, MAX(p.playedAtSec) AS lastPlayedSec
        FROM play_events p
        JOIN songs s ON s.id = p.songId
        WHERE p.completed = 1 AND s.isDeleted = 0
          AND (:startSec IS NULL OR p.playedAtSec >= :startSec)
          AND (:endSec IS NULL OR p.playedAtSec < :endSec)
        GROUP BY s.id
        ORDER BY playCount DESC, lastPlayedSec DESC
        LIMIT :limit
        """
    )
    fun topSongsInRange(
        startSec: Long?,
        endSec: Long?,
        limit: Int,
    ): Flow<List<HistorySongPlayCountRow>>

    @Query(
        """
        SELECT a.id AS artistId, a.name AS name, SUM(pc.plays) AS playCount
        FROM ($COMPLETED_PLAYS_PER_SONG) pc
        JOIN songs s ON s.id = pc.songId
        JOIN artists a ON a.id = s.artistId
        WHERE s.isDeleted = 0
        GROUP BY a.id
        ORDER BY playCount DESC
        LIMIT :limit
        """,
    )
    fun topArtists(limit: Int): Flow<List<ArtistPlayCountRow>>

    @Query(
        """
        SELECT a.id AS artistId, a.name AS name, COUNT(p.id) AS playCount
        FROM play_events p
        JOIN songs s ON s.id = p.songId
        JOIN artists a ON a.id = s.artistId
        WHERE p.completed = 1 AND s.isDeleted = 0 AND p.playedAtSec >= :sinceSec
        GROUP BY a.id
        ORDER BY playCount DESC
        LIMIT :limit
        """,
    )
    fun topArtistsSince(sinceSec: Long, limit: Int): Flow<List<ArtistPlayCountRow>>

    @Query("SELECT COALESCE(SUM(msPlayed), 0) FROM play_events")
    fun totalListeningMs(): Flow<Long>

    @Query("SELECT COUNT(*) FROM play_events WHERE completed = 1")
    fun totalPlayCount(): Flow<Long>

    @Query(
        """
        SELECT COUNT(DISTINCT a.id)
        FROM play_events p
        JOIN songs s ON s.id = p.songId
        JOIN artists a ON a.id = s.artistId
        WHERE p.completed = 1 AND s.isDeleted = 0
        """,
    )
    fun playedArtistCount(): Flow<Int>

    @Query(
        """
        SELECT g.name AS tag, SUM(pc.plays) AS playCount
        FROM ($COMPLETED_PLAYS_PER_SONG) pc
        JOIN songs s ON s.id = pc.songId
        JOIN song_genres sg ON sg.songId = s.id
        JOIN genres g ON g.id = sg.genreId
        WHERE s.isDeleted = 0
        GROUP BY g.id
        ORDER BY playCount DESC
        """,
    )
    fun genreHistogram(): Flow<List<GenreCountRow>>

    @Query(
        """
        SELECT g.name AS tag, COUNT(p.id) AS playCount
        FROM play_events p
        JOIN songs s ON s.id = p.songId
        JOIN song_genres sg ON sg.songId = s.id
        JOIN genres g ON g.id = sg.genreId
        WHERE p.completed = 1 AND s.isDeleted = 0 AND p.playedAtSec >= :sinceSec
        GROUP BY g.id
        ORDER BY playCount DESC
        """,
    )
    fun genreHistogramSince(sinceSec: Long): Flow<List<GenreCountRow>>

    @Query("SELECT COUNT(*) FROM play_events WHERE songId = :songId AND completed = 1")
    suspend fun playCount(songId: Long): Int

    @Query("SELECT MAX(playedAtSec) FROM play_events WHERE songId = :songId AND completed = 1")
    suspend fun lastPlayedSec(songId: Long): Long?

    /** Emits whenever a play is recorded; cheap enough to drive recomputation of derived views. */
    @Query("SELECT COALESCE(MAX(id), 0) FROM play_events")
    fun observeLatestEventId(): Flow<Long>

    /** Plays on the given local `MM-dd` dates before [beforeSec], per year and song, newest year first. */
    @Query(
        """
        SELECT p.songId AS songId,
               CAST(strftime('%Y', p.playedAtSec, 'unixepoch', 'localtime') AS INTEGER) AS year,
               COUNT(p.id) AS playCount, MAX(p.playedAtSec) AS lastPlayedSec
        FROM play_events p
        JOIN songs s ON s.id = p.songId AND s.isDeleted = 0
        WHERE p.playedAtSec < :beforeSec
          AND strftime('%m-%d', p.playedAtSec, 'unixepoch', 'localtime') IN (:monthDays)
        GROUP BY year, p.songId
        ORDER BY year DESC, playCount DESC, lastPlayedSec DESC
        """,
    )
    suspend fun playsOnDates(monthDays: List<String>, beforeSec: Long): List<OnThisDayPlayRow>

    /** Songs played often on several days that have not been touched, even skipped, since [dormantBeforeSec]. */
    @Query(
        """
        SELECT p.songId AS songId,
               SUM(CASE WHEN p.completed = 1 THEN 1 ELSE 0 END) AS playCount,
               MAX(p.playedAtSec) AS lastPlayedSec,
               COUNT(DISTINCT p.playedAtSec / 86400) AS activeDays
        FROM play_events p
        JOIN songs s ON s.id = p.songId AND s.isDeleted = 0 AND s.isUnavailable = 0
        GROUP BY p.songId
        HAVING playCount >= :minPlays AND activeDays >= :minActiveDays AND lastPlayedSec < :dormantBeforeSec
        ORDER BY playCount DESC
        LIMIT :limit
        """,
    )
    suspend fun dormantFavourites(minPlays: Int, minActiveDays: Int, dormantBeforeSec: Long, limit: Int): List<DormantSongRow>

    @Query("SELECT DISTINCT songId FROM play_events WHERE songId IN (:songIds) AND playedAtSec >= :sinceSec")
    suspend fun songsPlayedSince(songIds: List<Long>, sinceSec: Long): List<Long>

    @Query(
        """
        SELECT songId, COUNT(id) AS playCount
        FROM play_events
        WHERE completed = 1 AND playedAtSec >= :sinceSec
        GROUP BY songId
        """,
    )
    suspend fun songPlaysSince(sinceSec: Long): List<SongPlaysRow>

    /** One row per song and genre; [SongFacetRow.genre] is null for songs without one. */
    @Query(
        """
        SELECT s.id AS songId, s.artist AS artist, g.name AS genre
        FROM songs s
        LEFT JOIN song_genres sg ON sg.songId = s.id
        LEFT JOIN genres g ON g.id = sg.genreId
        WHERE s.id IN (:songIds)
        """,
    )
    suspend fun songFacets(songIds: List<Long>): List<SongFacetRow>

    /** Every song by these artists that was ever started, skipped or not. */
    @Query(
        """
        SELECT DISTINCT s.title AS title, s.artist AS artist, s.album AS album
        FROM play_events p
        JOIN songs s ON s.id = p.songId
        LEFT JOIN artists a ON a.id = s.artistId
        WHERE a.name COLLATE NOCASE IN (:artists) OR s.artist COLLATE NOCASE IN (:artists)
        """,
    )
    suspend fun playedTracksByArtists(artists: List<String>): List<PlayedTrackRow>

    @Query("SELECT songId, COUNT(*) AS playCount FROM play_events WHERE completed = 1 AND songId IN (:songIds) GROUP BY songId")
    suspend fun completedPlayCounts(songIds: List<Long>): List<SongPlaysRow>

    @Query(
        """
        SELECT COUNT(*) FROM play_events
        WHERE completed = 1 AND title = :title COLLATE NOCASE AND artist = :artist COLLATE NOCASE
        """,
    )
    suspend fun completedPlaysOf(title: String, artist: String): Int

    /**
     * Per song, how often it was heard and how often it was dropped before [earlySkipMs], since [sinceSec].
     * Titles and artists are copied onto the play, so streamed songs are described like library ones.
     */
    @Query(
        """
        SELECT MAX(title) AS title, MAX(artist) AS artist,
               SUM(CASE WHEN completed = 1 THEN 1 ELSE 0 END) AS playCount,
               SUM(CASE WHEN completed = 0 AND msPlayed < :earlySkipMs THEN 1 ELSE 0 END) AS skipCount,
               MAX(playedAtSec) AS lastPlayedSec
        FROM play_events
        WHERE title IS NOT NULL AND artist IS NOT NULL AND playedAtSec >= :sinceSec
        GROUP BY lower(artist), lower(title)
        ORDER BY lastPlayedSec DESC
        LIMIT :limit
        """,
    )
    suspend fun recentListeningSignals(
        sinceSec: Long,
        earlySkipMs: Long,
        limit: Int,
    ): List<ListeningSignalRow>
}

data class SongPlaysRow(val songId: Long, val playCount: Int)

data class ListeningSignalRow(
    val title: String,
    val artist: String,
    val playCount: Int,
    val skipCount: Int,
    val lastPlayedSec: Long,
)

data class SongFacetRow(val songId: Long, val artist: String, val genre: String?)

data class PlayedTrackRow(val title: String, val artist: String, val album: String)

data class OnThisDayPlayRow(
    val songId: Long,
    val year: Int,
    val playCount: Int,
    val lastPlayedSec: Long,
)

data class OffLibraryPlaysRow(
    val title: String,
    val artist: String?,
    val durationMs: Long?,
    val sourceUrl: String?,
    val playCount: Int,
    val lastPlayedSec: Long,
    val activeDays: Int,
)

data class OffLibraryRepeatRow(
    val title: String,
    val artist: String?,
    val durationMs: Long?,
    val sourceUrl: String?,
    val recentPlays: Int,
    val baselinePlays: Int,
)

internal const val FILL_EVENT_DETAILS = """
    UPDATE play_events SET
        title = (SELECT title FROM songs WHERE songs.id = play_events.songId),
        artist = (SELECT artist FROM songs WHERE songs.id = play_events.songId),
        durationMs = (SELECT durationMs FROM songs WHERE songs.id = play_events.songId)
    WHERE title IS NULL AND songId IN (SELECT id FROM songs)
"""

data class DormantSongRow(
    val songId: Long,
    val playCount: Int,
    val lastPlayedSec: Long,
    val activeDays: Int,
)

data class SongPlayCountRow(
    val songId: Long,
    val title: String,
    val playCount: Int,
    val lastPlayedSec: Long,
)

data class RecentPlayRow(
    val eventId: Long,
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUri: String?,
    val playedAtSec: Long,
)

data class HistorySongPlayCountRow(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUri: String?,
    val playCount: Int,
    val lastPlayedSec: Long,
)

data class ArtistPlayCountRow(
    val artistId: Long,
    val name: String,
    val playCount: Int,
)

data class GenreCountRow(
    val tag: String,
    val playCount: Int,
)

data class GenreStaleRow(
    val tag: String,
    val lastPlayedSec: Long,
    val playCount: Int,
)

data class RemoteHostGenreCount(val genreId: Long, val playCount: Long)

data class RemoteHostEventState(val maxId: Long, val eventCount: Long)
