package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ArtistDao {
    @Query("""SELECT a.id,a.name,a.mbid,a.country,COALESCE(NULLIF(trim(a.imageUri),''),
        (SELECT NULLIF(trim(m.artistImageUrl),'') FROM metadata_cache m JOIN songs ms ON ms.id=m.songId
         WHERE lower(trim(ms.artist))=lower(trim(a.name)) AND NULLIF(trim(m.artistImageUrl),'') IS NOT NULL
         ORDER BY m.fetchedAtEpochMs DESC LIMIT 1),MAX(s.artworkUri)) AS imageUri,
        COUNT(DISTINCT s.albumId) AS albumCount,COUNT(s.id) AS trackCount
        FROM artists a JOIN songs s ON s.artistId=a.id AND s.isDeleted=0
        WHERE a.id > :afterId GROUP BY a.id ORDER BY a.id LIMIT :limit""")
    suspend fun remotePage(afterId: Long, limit: Int): List<ArtistWithCountsRow>

    @Query("""SELECT a.id,a.name,a.mbid,a.country,COALESCE(NULLIF(trim(a.imageUri),''),
        (SELECT NULLIF(trim(m.artistImageUrl),'') FROM metadata_cache m JOIN songs ms ON ms.id=m.songId
         WHERE lower(trim(ms.artist))=lower(trim(a.name)) AND NULLIF(trim(m.artistImageUrl),'') IS NOT NULL
         ORDER BY m.fetchedAtEpochMs DESC LIMIT 1),MAX(s.artworkUri)) AS imageUri,
        COUNT(DISTINCT s.albumId) AS albumCount,COUNT(s.id) AS trackCount
        FROM artists a JOIN songs s ON s.artistId=a.id AND s.isDeleted=0
        WHERE a.id IN (:ids) GROUP BY a.id ORDER BY a.id""")
    suspend fun remoteByIds(ids: List<Long>): List<ArtistWithCountsRow>


    @Query(
        """
        SELECT a.id AS id, a.name AS name, a.mbid AS mbid, a.country AS country,
               COALESCE(
                   NULLIF(trim(a.imageUri), ''),
                   (
                       SELECT NULLIF(trim(m.artistImageUrl), '')
                       FROM metadata_cache m
                       INNER JOIN songs ms ON ms.id = m.songId
                       WHERE lower(trim(ms.artist)) = lower(trim(a.name))
                         AND m.artistImageUrl IS NOT NULL
                         AND trim(m.artistImageUrl) != ''
                       ORDER BY m.fetchedAtEpochMs DESC
                       LIMIT 1
                   ),
                   MAX(CASE WHEN s.artworkUri IS NOT NULL AND trim(s.artworkUri) != '' THEN s.artworkUri END)
               ) AS imageUri,
               COUNT(DISTINCT s.albumId) AS albumCount,
               COUNT(s.id) AS trackCount
        FROM artists a
        INNER JOIN songs s ON s.artistId = a.id AND s.isDeleted = 0 AND s.isUnavailable = 0
        GROUP BY a.id
        ORDER BY a.name COLLATE NOCASE ASC
        """,
    )
    fun observeAll(): Flow<List<ArtistWithCountsRow>>

    @Query(
        """
        SELECT a.id AS id, a.name AS name, a.mbid AS mbid, a.country AS country,
               COALESCE(
                   NULLIF(trim(a.imageUri), ''),
                   (
                       SELECT NULLIF(trim(m.artistImageUrl), '')
                       FROM metadata_cache m
                       INNER JOIN songs ms ON ms.id = m.songId
                       WHERE lower(trim(ms.artist)) = lower(trim(a.name))
                         AND m.artistImageUrl IS NOT NULL
                         AND trim(m.artistImageUrl) != ''
                       ORDER BY m.fetchedAtEpochMs DESC
                       LIMIT 1
                   ),
                   MAX(CASE WHEN s.artworkUri IS NOT NULL AND trim(s.artworkUri) != '' THEN s.artworkUri END)
               ) AS imageUri,
               COUNT(DISTINCT s.albumId) AS albumCount,
               COUNT(s.id) AS trackCount
        FROM artists a
        INNER JOIN songs s ON s.artistId = a.id AND s.isDeleted = 0 AND s.isUnavailable = 0
        WHERE a.id IN (:artistIds)
        GROUP BY a.id
        ORDER BY a.name COLLATE NOCASE ASC
        """,
    )
    fun observeByIds(artistIds: List<Long>): Flow<List<ArtistWithCountsRow>>

    @Query(
        """
        SELECT a.id AS id, a.name AS name, a.mbid AS mbid, a.country AS country,
               COALESCE(
                   NULLIF(trim(a.imageUri), ''),
                   (
                       SELECT NULLIF(trim(m.artistImageUrl), '')
                       FROM metadata_cache m
                       INNER JOIN songs ms ON ms.id = m.songId
                       WHERE lower(trim(ms.artist)) = lower(trim(a.name))
                         AND m.artistImageUrl IS NOT NULL
                         AND trim(m.artistImageUrl) != ''
                       ORDER BY m.fetchedAtEpochMs DESC
                       LIMIT 1
                   ),
                   MAX(CASE WHEN s.artworkUri IS NOT NULL AND trim(s.artworkUri) != '' THEN s.artworkUri END)
               ) AS imageUri,
               COUNT(DISTINCT s.albumId) AS albumCount,
               COUNT(s.id) AS trackCount
        FROM artists a
        INNER JOIN songs s ON s.artistId = a.id AND s.isDeleted = 0 AND s.isUnavailable = 0
        GROUP BY a.id
        ORDER BY trackCount DESC, a.name COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    fun observeMostPopulated(limit: Int): Flow<List<ArtistWithCountsRow>>

    @Query("SELECT * FROM artists WHERE id = :artistId")
    fun observeById(artistId: Long): Flow<ArtistEntity?>

    @Query("SELECT * FROM artists WHERE name = :name")
    suspend fun getByName(name: String): ArtistEntity?

    @Query("SELECT DISTINCT name FROM artists")
    suspend fun allNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(artist: ArtistEntity): Long

    @Update
    suspend fun update(artist: ArtistEntity)

    @Upsert
    suspend fun upsertArtists(artists: List<ArtistEntity>)

    @Transaction
    suspend fun getOrCreate(name: String): Long {
        val id = insert(ArtistEntity(name = name))
        return if (id != -1L) id else getByName(name)?.id ?: error("artist insert/lookup failed: $name")
    }

    @Query("DELETE FROM artists")
    suspend fun clear()
}

@Dao
interface AlbumDao {
    @Query("""SELECT a.id,a.name,a.artistId,COALESCE(ar.name,'') AS artistName,a.year,
        COALESCE(a.artworkUri,MAX(s.artworkUri)) AS artworkUri,COUNT(s.id) AS trackCount
        FROM albums a LEFT JOIN artists ar ON ar.id=a.artistId JOIN songs s ON s.albumId=a.id AND s.isDeleted=0
        WHERE a.id > :afterId GROUP BY a.id ORDER BY a.id LIMIT :limit""")
    suspend fun remotePage(afterId: Long, limit: Int): List<AlbumWithCountsRow>

    @Query("""SELECT a.id,a.name,a.artistId,COALESCE(ar.name,'') AS artistName,a.year,
        COALESCE(a.artworkUri,MAX(s.artworkUri)) AS artworkUri,COUNT(s.id) AS trackCount
        FROM albums a LEFT JOIN artists ar ON ar.id=a.artistId JOIN songs s ON s.albumId=a.id AND s.isDeleted=0
        WHERE a.id IN (:ids) GROUP BY a.id ORDER BY a.id""")
    suspend fun remoteByIds(ids: List<Long>): List<AlbumWithCountsRow>


    @Query(
        """
        SELECT al.id AS id, al.name AS name, al.artistId AS artistId,
               COALESCE(ar.name, '') AS artistName, al.year AS year,
               COALESCE(
                   NULLIF(trim(al.artworkUri), ''),
                   MAX(CASE WHEN s.artworkUri IS NOT NULL AND trim(s.artworkUri) != '' THEN s.artworkUri END)
               ) AS artworkUri,
               COUNT(s.id) AS trackCount
        FROM albums al
        LEFT JOIN artists ar ON ar.id = al.artistId
        INNER JOIN songs s ON s.albumId = al.id AND s.isDeleted = 0 AND s.isUnavailable = 0
        GROUP BY al.id
        ORDER BY al.name COLLATE NOCASE ASC
        """,
    )
    fun observeAll(): Flow<List<AlbumWithCountsRow>>

    @Query(
        """
        SELECT al.id AS id, al.name AS name, al.artistId AS artistId,
               COALESCE(ar.name, '') AS artistName, al.year AS year,
               COALESCE(
                   NULLIF(trim(al.artworkUri), ''),
                   MAX(CASE WHEN s.artworkUri IS NOT NULL AND trim(s.artworkUri) != '' THEN s.artworkUri END)
               ) AS artworkUri,
               COUNT(s.id) AS trackCount
        FROM albums al
        LEFT JOIN artists ar ON ar.id = al.artistId
        INNER JOIN songs s ON s.albumId = al.id AND s.isDeleted = 0 AND s.isUnavailable = 0
        GROUP BY al.id
        ORDER BY MAX(s.dateAddedSec) DESC, al.id DESC
        LIMIT :limit
        """,
    )
    fun observeRecentlyAdded(limit: Int): Flow<List<AlbumWithCountsRow>>

    @Query("SELECT * FROM albums WHERE id = :albumId")
    fun observeById(albumId: Long): Flow<AlbumEntity?>

    @Query("SELECT * FROM albums WHERE name = :name AND (artistId IS :artistId)")
    suspend fun getByNameAndArtist(name: String, artistId: Long?): AlbumEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(album: AlbumEntity): Long

    @Update
    suspend fun update(album: AlbumEntity)

    @Query("UPDATE albums SET artworkUri = :artworkUri WHERE id = :albumId")
    suspend fun updateArtwork(albumId: Long, artworkUri: String)

    @Upsert
    suspend fun upsertAlbums(albums: List<AlbumEntity>)

    @Transaction
    suspend fun getOrCreate(name: String, artistId: Long?, year: Int?, artworkUri: String?): Long {
        val id = insert(AlbumEntity(name = name, artistId = artistId, year = year, artworkUri = artworkUri))
        return if (id != -1L) {
            id
        } else {
            getByNameAndArtist(name, artistId)?.id ?: error("album insert/lookup failed: $name")
        }
    }

    @Query("DELETE FROM albums")
    suspend fun clear()
}

@Dao
interface GenreDao {
    @Query("""SELECT g.id,g.name,COUNT(DISTINCT s.id) AS trackCount FROM genres g
        JOIN song_genres sg ON sg.genreId=g.id JOIN songs s ON s.id=sg.songId AND s.isDeleted=0
        WHERE g.id > :afterId GROUP BY g.id ORDER BY g.id LIMIT :limit""")
    suspend fun remotePage(afterId: Long, limit: Int): List<GenreWithCountRow>

    @Query("""SELECT g.id,g.name,COUNT(DISTINCT s.id) AS trackCount FROM genres g
        JOIN song_genres sg ON sg.genreId=g.id JOIN songs s ON s.id=sg.songId AND s.isDeleted=0
        WHERE g.id IN (:ids) GROUP BY g.id ORDER BY g.id""")
    suspend fun remoteByIds(ids: List<Long>): List<GenreWithCountRow>


    @Query(
        """
        SELECT MIN(g.id) AS id, MIN(g.name) AS name,
               COUNT(DISTINCT sg.songId) AS trackCount
        FROM genres g
        JOIN song_genres sg ON sg.genreId = g.id
        JOIN songs s ON s.id = sg.songId AND s.isDeleted = 0 AND s.isUnavailable = 0
        GROUP BY g.name COLLATE NOCASE
        ORDER BY g.name COLLATE NOCASE ASC
        """,
    )
    fun observeAll(): Flow<List<GenreWithCountRow>>

    @Query("SELECT * FROM genres WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun getByName(name: String): GenreEntity?

    @Query("SELECT * FROM genres ORDER BY id")
    suspend fun allGenres(): List<GenreEntity>

    @Query("INSERT OR IGNORE INTO song_genres (songId, genreId) SELECT songId, :toGenreId FROM song_genres WHERE genreId = :fromGenreId")
    suspend fun copyLinks(fromGenreId: Long, toGenreId: Long)

    @Query("DELETE FROM song_genres WHERE genreId = :genreId")
    suspend fun deleteLinks(genreId: Long)

    @Query("DELETE FROM genres WHERE id = :genreId")
    suspend fun deleteGenre(genreId: Long)

    /** Moves every song of one genre onto another, then drops the first. */
    @Transaction
    suspend fun merge(fromGenreId: Long, toGenreId: Long) {
        copyLinks(fromGenreId, toGenreId)
        deleteLinks(fromGenreId)
        deleteGenre(fromGenreId)
    }

    @Transaction
    suspend fun remove(genreId: Long) {
        deleteLinks(genreId)
        deleteGenre(genreId)
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(genre: GenreEntity): Long

    @Upsert
    suspend fun upsertGenres(genres: List<GenreEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun link(crossRef: SongGenreCrossRef)

    @Query("DELETE FROM song_genres WHERE songId = :songId")
    suspend fun clearLinksForSong(songId: Long)

    @Query(
        """
        SELECT sg.songId AS songId, g.name AS name
        FROM song_genres sg JOIN genres g ON g.id = sg.genreId
        """,
    )
    suspend fun allSongGenres(): List<SongGenreNameRow>

    @Transaction
    suspend fun tag(songId: Long, name: String): Long {
        val normalizedName = name.trim()
        val existingId = getByName(normalizedName)?.id
        val insertedId = existingId ?: insert(GenreEntity(name = normalizedName))
        val genreId = if (insertedId != -1L) {
            insertedId
        } else {
            getByName(normalizedName)?.id ?: error("genre insert/lookup failed: $normalizedName")
        }
        link(SongGenreCrossRef(songId = songId, genreId = genreId))
        return genreId
    }

    @Transaction
    suspend fun tagAll(songId: Long, names: List<String>) {
        names.asSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinctBy(String::lowercase)
            .forEach { tag(songId, it) }
    }

    @Query("DELETE FROM genres")
    suspend fun clear()
}

data class ArtistWithCountsRow(
    val id: Long,
    val name: String,
    val mbid: String?,
    val country: String?,
    val imageUri: String?,
    val albumCount: Int,
    val trackCount: Int,
)

data class AlbumWithCountsRow(
    val id: Long,
    val name: String,
    val artistId: Long?,
    val artistName: String,
    val year: Int?,
    val artworkUri: String?,
    val trackCount: Int,
)

data class GenreWithCountRow(
    val id: Long,
    val name: String,
    val trackCount: Int,
)

data class SongGenreNameRow(
    val songId: Long,
    val name: String,
)
