package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class FakeSongRow(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val mediaUri: String,
    val artworkUri: String?,
    val durationMs: Long,
)

data class FakeCountsRow(val songs: Int, val albums: Int, val artists: Int, val genres: Int, val plays: Int)

/** Testers-build Performance lab: bulk writes and cleanup for generated songs. Fake rows are found by URI range. */
@Dao
interface PerfLabDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArtists(rows: List<ArtistEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlbums(rows: List<AlbumEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGenres(rows: List<GenreEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongs(rows: List<SongEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongGenres(rows: List<SongGenreCrossRef>)

    @Insert
    suspend fun insertPlayEvents(rows: List<PlayEventEntity>)

    @Insert
    suspend fun insertPlaylist(row: PlaylistEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylistSongs(rows: List<PlaylistSongEntity>)

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM songs WHERE mediaUri >= :low AND mediaUri < :high) AS songs,
            (SELECT COUNT(DISTINCT albumId) FROM songs WHERE mediaUri >= :low AND mediaUri < :high) AS albums,
            (SELECT COUNT(DISTINCT artistId) FROM songs WHERE mediaUri >= :low AND mediaUri < :high) AS artists,
            (SELECT COUNT(DISTINCT genreId) FROM song_genres WHERE songId >= :idBase) AS genres,
            (SELECT COUNT(*) FROM play_events WHERE songId >= :idBase) AS plays
        """,
    )
    fun observeFakeCounts(low: String, high: String, idBase: Long): Flow<FakeCountsRow>

    @Query("SELECT COUNT(*) FROM playlists WHERE id IN (:ids)")
    suspend fun countPlaylists(ids: List<Long>): Int

    @Query("SELECT DISTINCT artworkUri FROM songs WHERE artworkUri >= :low AND artworkUri < :high")
    suspend fun songArtworkIn(low: String, high: String): List<String>

    @Query("SELECT artworkUri FROM albums WHERE artworkUri >= :low AND artworkUri < :high")
    suspend fun albumArtworkIn(low: String, high: String): List<String>

    @Query("SELECT imageUri FROM artists WHERE imageUri >= :low AND imageUri < :high")
    suspend fun artistImagesIn(low: String, high: String): List<String>

    @Query("SELECT MAX(id) FROM songs WHERE id >= :idBase")
    suspend fun maxFakeId(idBase: Long): Long?

    @Query("SELECT id FROM songs WHERE mediaUri >= :low AND mediaUri < :high ORDER BY id DESC LIMIT :limit")
    suspend fun newestFakeIds(low: String, high: String, limit: Int): List<Long>

    @Query(
        "SELECT id, title, artist, album, mediaUri, artworkUri, durationMs FROM songs " +
            "WHERE mediaUri >= :low AND mediaUri < :high AND isDeleted = 0 ORDER BY RANDOM() LIMIT :limit",
    )
    suspend fun randomFakeSongs(low: String, high: String, limit: Int): List<FakeSongRow>

    @Query("DELETE FROM songs WHERE id IN (:ids)")
    suspend fun deleteSongs(ids: List<Long>): Int

    @Query("DELETE FROM play_events WHERE songId IN (:ids)")
    suspend fun deletePlayEvents(ids: List<Long>): Int

    @Query("DELETE FROM albums WHERE id IN (:ids) AND NOT EXISTS (SELECT 1 FROM songs WHERE songs.albumId = albums.id)")
    suspend fun deleteOrphanAlbums(ids: List<Long>): Int

    @Query(
        "DELETE FROM artists WHERE id IN (:ids) AND NOT EXISTS (SELECT 1 FROM songs WHERE songs.artistId = artists.id) " +
            "AND NOT EXISTS (SELECT 1 FROM albums WHERE albums.artistId = artists.id)",
    )
    suspend fun deleteOrphanArtists(ids: List<Long>): Int

    @Query("DELETE FROM genres WHERE id IN (:ids) AND NOT EXISTS (SELECT 1 FROM song_genres WHERE song_genres.genreId = genres.id)")
    suspend fun deleteOrphanGenres(ids: List<Long>): Int

    @Query("DELETE FROM playlists WHERE id = :id AND name = :name")
    suspend fun deletePlaylist(id: Long, name: String): Int

    @Query("DELETE FROM playlists WHERE id = :id AND name = :name AND NOT EXISTS (SELECT 1 FROM playlist_songs WHERE playlistId = :id)")
    suspend fun deletePlaylistIfEmpty(id: Long, name: String): Int
}
