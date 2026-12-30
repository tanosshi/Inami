package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Query
import com.tanos.inami.model.LAST_ONLINE_SONG_ID

/** Read-mostly queries behind Storage Sense: library footprint and every listening signal per song. */
@Dao
interface StorageSenseDao {

    @Query(
        """SELECT COALESCE(NULLIF(mimeType, ''), 'unknown') AS mimeType, COUNT(*) AS songs,
            COALESCE(SUM(sizeBytes), 0) AS bytes, COALESCE(SUM(durationMs), 0) AS durationMs,
            SUM(CASE WHEN sampleRate > 48000 THEN 1 ELSE 0 END) AS hiResSongs, MAX(sampleRate) AS maxSampleRate
        FROM songs
        WHERE isDeleted = 0 AND duplicateOfId IS NULL AND mediaUri NOT LIKE 'inami-stream:%'
        GROUP BY 1 ORDER BY bytes DESC""",
    )
    suspend fun libraryFormats(): List<LibraryFormatRow>

    @Query("SELECT COUNT(*) FROM songs WHERE isDeleted = 0 AND mediaUri LIKE 'inami-stream:%'")
    suspend fun onlineSongCount(): Int

    @Query(
        "SELECT COUNT(*) FROM songs WHERE isDeleted = 0 AND isUnavailable = 1 AND mediaUri NOT LIKE 'inami-stream:%'",
    )
    suspend fun unavailableSongCount(): Int

    @Query(
        "SELECT id, mediaUri, sizeBytes FROM songs WHERE isDeleted = 1 AND dateDeletedSec IS NOT NULL " +
            "AND mediaUri NOT LIKE 'inami-stream:%'",
    )
    suspend fun recycledFiles(): List<SongFileRow>

    @Query(
        """SELECT id, mediaUri, sizeBytes FROM songs
        WHERE isDeleted = 0 AND duplicateOfId IS NULL AND mediaUri NOT LIKE 'inami-stream:%'""",
    )
    suspend fun libraryFiles(): List<SongFileRow>

    @Query("SELECT COUNT(*) FROM telemetry_events")
    suspend fun telemetryEventCount(): Int

    @Query("SELECT COUNT(*) FROM telemetry_counters")
    suspend fun telemetryCounterCount(): Int

    @Query("SELECT COUNT(*) FROM stream_url_cache WHERE expiresAtMillis <= :nowMillis")
    suspend fun expiredStreamLinkCount(nowMillis: Long): Int

    @Query("SELECT username FROM lastfm_history_imports")
    suspend fun lastFmHistoryUsers(): List<String>

    /** Accounts whose history download never finished: paused, failed, partial or still running. */
    @Query("SELECT COUNT(*) FROM lastfm_history_imports WHERE completedAtEpochMs IS NULL")
    suspend fun incompleteLastFmImports(): Int

    /**
     * Every playable local song with its newest sign of life from each source: library plays, streamed plays
     * of the same title and artist, Last.fm scrobbles (linked, name-matched and still-staged, so an unfinished
     * history download counts too) and telemetry counters, plus playlist membership.
     */
    @Query(
        """SELECT s.id, s.title, s.artist, s.album, s.mediaUri, s.artworkUri, s.mimeType, s.sizeBytes,
            s.durationMs, s.dateAddedSec,
            lp.lastPlaySec AS lastLibraryPlaySec, COALESCE(lp.completed, 0) AS completedPlays,
            COALESCE(lp.started, 0) AS startedPlays,
            sp.lastPlaySec AS lastStreamPlaySec,
            fm.lastScrobbleSec AS lastScrobbleSec, COALESCE(fm.scrobbles, 0) AS scrobbles,
            COALESCE(fm.loved, 0) AS lovedOnLastFm,
            fa.lastSec AS lastNamedScrobbleSec, COALESCE(fa.scrobbles, 0) AS namedScrobbles,
            COALESCE(fa.loved, 0) AS namedLoved,
            st.lastSec AS lastStagedScrobbleSec, COALESCE(st.scrobbles, 0) AS stagedScrobbles,
            COALESCE(st.loved, 0) AS stagedLoved,
            tc.lastSeenMs AS lastTelemetryMs, COALESCE(tc.skips, 0) AS telemetrySkips,
            COALESCE(pl.playlists, 0) AS playlistCount
        FROM songs s
        LEFT JOIN (
            SELECT songId, MAX(playedAtSec) AS lastPlaySec, SUM(completed) AS completed, COUNT(*) AS started
            FROM play_events WHERE songId > $LAST_ONLINE_SONG_ID GROUP BY songId
        ) lp ON lp.songId = s.id
        LEFT JOIN (
            SELECT lower(title) AS t, lower(artist) AS a, MAX(playedAtSec) AS lastPlaySec
            FROM play_events WHERE songId < 0 AND title IS NOT NULL AND artist IS NOT NULL
            GROUP BY lower(title), lower(artist)
        ) sp ON sp.t = lower(s.title) AND sp.a = lower(s.artist)
        LEFT JOIN (
            SELECT l.songId AS songId, MAX(g.lastScrobbleEpochSec) AS lastScrobbleSec,
                SUM(g.totalScrobbles) AS scrobbles, MAX(g.lovedEver) AS loved
            FROM lastfm_song_links l
            JOIN lastfm_track_aggregates g ON g.username = l.username AND g.trackKey = l.trackKey
            GROUP BY l.songId
        ) fm ON fm.songId = s.id
        LEFT JOIN (
            SELECT lower(displayTitle) AS t, lower(displayArtist) AS a, MAX(lastScrobbleEpochSec) AS lastSec,
                SUM(totalScrobbles) AS scrobbles, MAX(lovedEver) AS loved
            FROM lastfm_track_aggregates GROUP BY lower(displayTitle), lower(displayArtist)
        ) fa ON fa.t = lower(s.title) AND fa.a = lower(s.artist)
        LEFT JOIN (
            SELECT lower(title) AS t, lower(artist) AS a, MAX(timestampEpochSec) AS lastSec,
                COUNT(*) AS scrobbles, MAX(loved) AS loved
            FROM lastfm_history_staging GROUP BY lower(title), lower(artist)
        ) st ON st.t = lower(s.title) AND st.a = lower(s.artist)
        LEFT JOIN (
            SELECT CAST(substr(`key`, 6) AS INTEGER) AS songId, MAX(lastAtMs) AS lastSeenMs,
                SUM(CASE WHEN category = 'skip15' THEN value ELSE 0 END) AS skips
            FROM telemetry_counters
            WHERE category IN ('fullPlay', 'skip15') AND `key` LIKE 'song:%'
            GROUP BY CAST(substr(`key`, 6) AS INTEGER)
        ) tc ON tc.songId = s.id
        LEFT JOIN (
            SELECT songId, COUNT(DISTINCT playlistId) AS playlists FROM playlist_songs GROUP BY songId
        ) pl ON pl.songId = s.id
        WHERE s.isDeleted = 0 AND s.isUnavailable = 0 AND s.duplicateOfId IS NULL
            AND s.mediaUri NOT LIKE 'inami-stream:%'""",
    )
    suspend fun listeningSignals(): List<SongSignalsRow>
}

data class LibraryFormatRow(
    val mimeType: String,
    val songs: Int,
    val bytes: Long,
    val durationMs: Long,
    val hiResSongs: Int,
    val maxSampleRate: Int?,
)

data class SongFileRow(
    val id: Long,
    val mediaUri: String,
    val sizeBytes: Long,
)

data class SongSignalsRow(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val mediaUri: String,
    val artworkUri: String?,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val dateAddedSec: Long,
    val lastLibraryPlaySec: Long?,
    val completedPlays: Int,
    val startedPlays: Int,
    val lastStreamPlaySec: Long?,
    val lastScrobbleSec: Long?,
    val scrobbles: Long,
    val lovedOnLastFm: Boolean,
    /** Same title and artist in the aggregates, for history not linked to the library (tracking off, other account). */
    val lastNamedScrobbleSec: Long?,
    val namedScrobbles: Long,
    val namedLoved: Boolean,
    /** Scrobbles downloaded into the chunk still being filled; not yet in the aggregates. */
    val lastStagedScrobbleSec: Long?,
    val stagedScrobbles: Long,
    val stagedLoved: Boolean,
    val lastTelemetryMs: Long?,
    val telemetrySkips: Long,
    val playlistCount: Int,
)
