package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface SmartShuffleDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTransition(transition: SmartShuffleTransitionEntity): Long

    @Query(
        """
        UPDATE smart_shuffle_transitions
        SET completedTransitions = MIN(1000000, completedTransitions + :completedDelta),
            manualQueueTransitions = MIN(1000000, manualQueueTransitions + :manualDelta),
            earlySkipTransitions = MIN(1000000, earlySkipTransitions + :earlySkipDelta),
            lastObservedAt = MAX(lastObservedAt, :observedAt)
        WHERE fromSongId = :fromSongId AND toSongId = :toSongId
        """,
    )
    suspend fun incrementTransition(
        fromSongId: Long,
        toSongId: Long,
        completedDelta: Int,
        manualDelta: Int,
        earlySkipDelta: Int,
        observedAt: Long,
    )

    @Transaction
    suspend fun recordTransition(
        fromSongId: Long,
        toSongId: Long,
        completedDelta: Int,
        manualDelta: Int,
        earlySkipDelta: Int,
        observedAt: Long,
    ) {
        if (fromSongId == toSongId || completedDelta + manualDelta + earlySkipDelta <= 0) return
        insertTransition(
            SmartShuffleTransitionEntity(
                fromSongId = fromSongId,
                toSongId = toSongId,
                lastObservedAt = observedAt,
            ),
        )
        incrementTransition(
            fromSongId = fromSongId,
            toSongId = toSongId,
            completedDelta = completedDelta.coerceAtLeast(0),
            manualDelta = manualDelta.coerceAtLeast(0),
            earlySkipDelta = earlySkipDelta.coerceAtLeast(0),
            observedAt = observedAt,
        )
    }

    @Query(
        """
        SELECT * FROM smart_shuffle_transitions
        WHERE fromSongId = :fromSongId
        ORDER BY (completedTransitions * 2 + manualQueueTransitions * 3 - earlySkipTransitions) DESC,
                 lastObservedAt DESC
        LIMIT :limit
        """,
    )
    suspend fun transitionsFrom(fromSongId: Long, limit: Int): List<SmartShuffleTransitionEntity>

    @Query(
        """
        SELECT candidate.songId
        FROM song_genres seed
        JOIN song_genres candidate ON candidate.genreId = seed.genreId
        JOIN songs song ON song.id = candidate.songId
        WHERE seed.songId = :songId
          AND candidate.songId != :songId
          AND song.isDeleted = 0
          AND song.isUnavailable = 0
        GROUP BY candidate.songId
        ORDER BY COUNT(*) DESC, candidate.songId
        LIMIT :limit
        """,
    )
    suspend fun candidateIdsBySharedGenres(songId: Long, limit: Int): List<Long>

    @Query(
        """
        SELECT candidate.songId
        FROM playlist_songs seed
        JOIN playlist_songs candidate ON candidate.playlistId = seed.playlistId
        JOIN songs song ON song.id = candidate.songId
        WHERE seed.songId = :songId
          AND candidate.songId != :songId
          AND song.isDeleted = 0
          AND song.isUnavailable = 0
        GROUP BY candidate.songId
        ORDER BY COUNT(DISTINCT candidate.playlistId) DESC, candidate.songId
        LIMIT :limit
        """,
    )
    suspend fun candidateIdsBySharedPlaylists(songId: Long, limit: Int): List<Long>

    @Query(
        """
        SELECT song.id
        FROM songs song
        LEFT JOIN albums album ON album.id = song.albumId
        LEFT JOIN artists albumArtist ON albumArtist.id = album.artistId
        WHERE song.id != :songId
          AND song.isDeleted = 0
          AND song.isUnavailable = 0
          AND (
              (:artist != '' AND song.artist = :artist COLLATE NOCASE)
              OR (:albumArtist != '' AND albumArtist.name = :albumArtist COLLATE NOCASE)
          )
        ORDER BY song.sortTitle, song.id
        LIMIT :limit
        """,
    )
    suspend fun candidateIdsByArtist(
        songId: Long,
        artist: String,
        albumArtist: String,
        limit: Int,
    ): List<Long>

    @Query(
        """
        SELECT song.id
        FROM songs song
        WHERE song.id != :songId
          AND song.isDeleted = 0
          AND song.isUnavailable = 0
          AND (
              (:album != '' AND song.album = :album COLLATE NOCASE)
              OR (:folderPrefix != '' AND song.mediaUri LIKE :folderPrefix || '%')
          )
        ORDER BY song.sortTitle, song.id
        LIMIT :limit
        """,
    )
    suspend fun candidateIdsByAlbumOrFolder(
        songId: Long,
        album: String,
        folderPrefix: String,
        limit: Int,
    ): List<Long>

    @Query(
        """
        SELECT song.id
        FROM songs song
        LEFT JOIN play_events event ON event.songId = song.id
        WHERE song.isDeleted = 0 AND song.isUnavailable = 0
        GROUP BY song.id
        ORDER BY MAX(event.playedAtSec) IS NOT NULL,
                 MAX(event.playedAtSec),
                 SUM(CASE WHEN event.completed = 1 THEN 1 ELSE 0 END),
                 song.id
        LIMIT :limit
        """,
    )
    suspend fun leastRecentlyPlayedCandidateIds(limit: Int): List<Long>

    @Query(
        """
        SELECT id FROM songs
        WHERE isDeleted = 0 AND isUnavailable = 0 AND id >= :pivotSongId
        ORDER BY id
        LIMIT :limit
        """,
    )
    suspend fun candidateIdsAtOrAfter(pivotSongId: Long, limit: Int): List<Long>

    @Query(
        """
        SELECT id FROM songs
        WHERE isDeleted = 0 AND isUnavailable = 0 AND id < :pivotSongId
        ORDER BY id
        LIMIT :limit
        """,
    )
    suspend fun candidateIdsBefore(pivotSongId: Long, limit: Int): List<Long>

    @Query("SELECT COALESCE(MAX(id), 0) FROM songs WHERE isDeleted = 0 AND isUnavailable = 0")
    suspend fun maxPlayableSongId(): Long

    @Query(
        """
        SELECT
            song.id AS songId,
            song.title AS title,
            NULLIF(song.artist, '') AS artist,
            albumArtist.name AS albumArtist,
            NULLIF(song.album, '') AS album,
            song.year AS year,
            song.durationMs AS durationMs,
            song.trackGainDb AS trackGainDb,
            loudness.lufs AS lufs,
            tempo.bpm AS bpm,
            COALESCE(tempo.confidence, 0.0) AS tempoConfidence,
            tempo.impact AS tempoImpact,
            tempo.brightness * ((song.sampleRate / 44100.0) * (song.sampleRate / 44100.0)) AS tempoBrightness,
            tempo.density AS tempoDensity,
            replace(song.mediaUri, song.displayName, '') AS folderKey,
            0 AS isFavourite,
            (SELECT COUNT(*) FROM play_events completed
                WHERE completed.songId = song.id AND completed.completed = 1) AS playCount,
            (SELECT MAX(recent.playedAtSec) * 1000 FROM play_events recent
                WHERE recent.songId = song.id) AS lastPlayedAt,
            (SELECT COUNT(*) FROM play_events skipped
                WHERE skipped.songId = song.id
                  AND skipped.completed = 0
                  AND skipped.msPlayed < 30000) AS earlySkipCount,
            COALESCE((SELECT group_concat(link.genreId, ',') FROM song_genres link
                WHERE link.songId = song.id), '') AS genreIdsCsv,
            COALESCE((SELECT group_concat(genre.name, char(31)) FROM song_genres named
                JOIN genres genre ON genre.id = named.genreId
                WHERE named.songId = song.id), '') AS genreNamesCsv,
            COALESCE((SELECT group_concat(member.playlistId, ',') FROM playlist_songs member
                WHERE member.songId = song.id), '') AS playlistIdsCsv
        FROM songs song
        LEFT JOIN albums album ON album.id = song.albumId
        LEFT JOIN artists albumArtist ON albumArtist.id = album.artistId
        LEFT JOIN song_loudness loudness ON loudness.songId = song.id
        LEFT JOIN song_tempo tempo ON tempo.songId = song.id
        WHERE song.id IN (:songIds)
          AND song.isDeleted = 0
          AND song.isUnavailable = 0
        """,
    )
    suspend fun candidateProjections(songIds: List<Long>): List<SmartShuffleCandidateProjection>

    @Query(
        """
        SELECT song.id AS songId, song.mediaUri AS mediaUri, song.durationMs AS durationMs
        FROM songs song
        LEFT JOIN song_tempo tempo ON tempo.songId = song.id
        WHERE song.isDeleted = 0 AND song.isUnavailable = 0
          AND (song.durationMs >= :minDurationMs OR song.durationMs <= 0)
          AND COALESCE(tempo.analysisAttempts, 0) < :maxAttempts
          AND (
              COALESCE(tempo.analysisVersion, 0) < :version
              OR NOT EXISTS (SELECT 1 FROM song_loudness loudness WHERE loudness.songId = song.id)
          )
        ORDER BY song.id
        LIMIT :limit
        """,
    )
    suspend fun audioIndexTargets(
        version: Int,
        maxAttempts: Int,
        minDurationMs: Long,
        limit: Int,
    ): List<MediaTargetRow>

    /** How many songs still need this pass. Scheduling asks before it queues work, so a settled library never wakes it. */
    @Query(
        """
        SELECT COUNT(*)
        FROM songs song
        LEFT JOIN song_tempo tempo ON tempo.songId = song.id
        WHERE song.isDeleted = 0 AND song.isUnavailable = 0
          AND (song.durationMs >= :minDurationMs OR song.durationMs <= 0)
          AND COALESCE(tempo.analysisAttempts, 0) < :maxAttempts
          AND (
              COALESCE(tempo.analysisVersion, 0) < :version
              OR NOT EXISTS (SELECT 1 FROM song_loudness loudness WHERE loudness.songId = song.id)
          )
        """,
    )
    suspend fun audioIndexPending(version: Int, maxAttempts: Int, minDurationMs: Long): Int

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM songs WHERE isDeleted = 0 AND isUnavailable = 0) AS songs,
            (SELECT COUNT(*) FROM songs song LEFT JOIN song_tempo tempo ON tempo.songId = song.id
                WHERE song.isDeleted = 0 AND song.isUnavailable = 0
                  AND (
                      (COALESCE(tempo.analysisVersion, 0) >= :version
                          AND EXISTS (SELECT 1 FROM song_loudness loudness WHERE loudness.songId = song.id))
                      OR COALESCE(tempo.analysisAttempts, 0) >= :maxAttempts
                      OR (song.durationMs > 0 AND song.durationMs < :minDurationMs)
                  )) AS done,
            (SELECT COUNT(*) FROM songs song LEFT JOIN song_tempo tempo ON tempo.songId = song.id
                WHERE song.isDeleted = 0 AND song.isUnavailable = 0
                  AND (COALESCE(tempo.analysisAttempts, 0) >= :maxAttempts OR (song.durationMs > 0 AND song.durationMs < :minDurationMs))) AS skipped,
            (SELECT COUNT(*) FROM songs song JOIN song_loudness loudness ON loudness.songId = song.id
                WHERE song.isDeleted = 0 AND song.isUnavailable = 0) AS loudness,
            (SELECT COUNT(*) FROM songs song JOIN song_tempo tempo ON tempo.songId = song.id
                WHERE song.isDeleted = 0 AND song.isUnavailable = 0 AND tempo.impact IS NOT NULL) AS tempo,
            (SELECT COUNT(*) FROM songs song JOIN song_tempo tempo ON tempo.songId = song.id
                WHERE song.isDeleted = 0 AND song.isUnavailable = 0 AND tempo.brightness IS NOT NULL) AS brightness,
            (SELECT COUNT(*) FROM songs song JOIN song_tempo tempo ON tempo.songId = song.id
                WHERE song.isDeleted = 0 AND song.isUnavailable = 0 AND tempo.density IS NOT NULL) AS density
        """,
    )
    fun audioIndexProgress(
        version: Int,
        maxAttempts: Int,
        minDurationMs: Long,
    ): Flow<AudioIndexProgress>

    @Query("DELETE FROM song_tempo")
    suspend fun clearTempoIndex()

    @Query("DELETE FROM song_loudness")
    suspend fun clearLoudnessIndex()

    @Query("SELECT * FROM song_tempo WHERE songId IN (:songIds)")
    suspend fun tempoRows(songIds: List<Long>): List<SongTempoEntity>

    @Query("SELECT levels FROM song_tempo WHERE songId = :songId")
    suspend fun levels(songId: Long): ByteArray?

    /** Everything the audio index measured for these songs; a song never measured has no row. */
    @Query(
        """
        SELECT tempo.songId AS songId, tempo.bpm AS bpm, tempo.confidence AS confidence, tempo.impact AS impact,
            tempo.brightness AS brightness, tempo.density AS density, tempo.introLevels AS introLevels,
            tempo.outroLevels AS outroLevels, tempo.beatAnchors AS beatAnchors, tempo.analysisVersion AS analysisVersion,
            loudness.lufs AS loudness, song.durationMs AS durationMs
        FROM song_tempo tempo
        JOIN songs song ON song.id = tempo.songId
        LEFT JOIN song_loudness loudness ON loudness.songId = tempo.songId
        WHERE tempo.songId IN (:songIds) AND tempo.impact IS NOT NULL
        """,
    )
    suspend fun analysisRows(songIds: List<Long>): List<SongAnalysisRow>

    @Query(
        """
        SELECT tempo.songId AS songId, tempo.bpm AS bpm, tempo.confidence AS confidence, tempo.impact AS impact,
            tempo.brightness AS brightness, tempo.density AS density, loudness.lufs AS loudness, song.artist AS artist
        FROM song_tempo tempo
        JOIN songs song ON song.id = tempo.songId
        LEFT JOIN song_loudness loudness ON loudness.songId = tempo.songId
        WHERE song.isDeleted = 0 AND song.isUnavailable = 0 AND song.duplicateOfId IS NULL
          AND tempo.impact IS NOT NULL AND tempo.density IS NOT NULL
        """,
    )
    suspend fun librarySignals(): List<SongSignalRow>

    /** Genre and year of the songs in [librarySignals]. */
    @Query(
        """
        SELECT song.id AS songId, genre.name AS genre, song.year AS year
        FROM song_tempo tempo
        JOIN songs song ON song.id = tempo.songId
        LEFT JOIN song_genres link ON link.songId = song.id
        LEFT JOIN genres genre ON genre.id = link.genreId
        WHERE song.isDeleted = 0 AND song.isUnavailable = 0 AND song.duplicateOfId IS NULL
          AND tempo.impact IS NOT NULL AND tempo.density IS NOT NULL
        """,
    )
    suspend fun librarySignalTags(): List<SongTagRow>

    @Query("SELECT songId, lufs FROM song_loudness WHERE songId IN (:songIds)")
    suspend fun loudnessRows(songIds: List<Long>): List<SongLoudnessRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordLoudness(rows: List<SongLoudnessEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordTempo(rows: List<SongTempoEntity>)

    /** Fills a length the library never learned, from the file itself; a known length is never overwritten. */
    @Query("UPDATE songs SET durationMs = :durationMs WHERE id = :songId AND durationMs <= 0")
    suspend fun fillUnknownDuration(songId: Long, durationMs: Long)

    /** Gives songs that failed under an older analyzer a fresh set of attempts: the new one may read them. */
    @Query("UPDATE song_tempo SET analysisAttempts = 0 WHERE analysisVersion < :version AND analysisAttempts > 0")
    suspend fun clearStaleAnalysisAttempts(version: Int)

    @Query(
        """
        DELETE FROM smart_shuffle_transitions
        WHERE fromSongId = :fromSongId
          AND toSongId NOT IN (
              SELECT toSongId FROM smart_shuffle_transitions
              WHERE fromSongId = :fromSongId
              ORDER BY lastObservedAt DESC
              LIMIT :keepCount
          )
        """,
    )
    suspend fun trimTransitionsFrom(fromSongId: Long, keepCount: Int): Int
}

data class SmartShuffleCandidateProjection(
    val songId: Long,
    val title: String,
    val artist: String?,
    val albumArtist: String?,
    val album: String?,
    val year: Int?,
    val durationMs: Long?,
    val folderKey: String?,
    val isFavourite: Boolean,
    val playCount: Int,
    val lastPlayedAt: Long?,
    val earlySkipCount: Int,
    val genreIdsCsv: String,
    val playlistIdsCsv: String,
    val trackGainDb: Double? = null,
    val lufs: Double? = null,
    val genreNamesCsv: String = "",
    val bpm: Double? = null,
    val tempoConfidence: Double = 0.0,
    val tempoImpact: Double? = null,
    val tempoBrightness: Double? = null,
    val tempoDensity: Double? = null,
)

data class AudioIndexProgress(
    val songs: Int = 0,
    val done: Int = 0,
    val skipped: Int = 0,
    val loudness: Int = 0,
    val tempo: Int = 0,
    val brightness: Int = 0,
    val density: Int = 0,
)

data class SongLoudnessRow(
    val songId: Long,
    val lufs: Double,
)
