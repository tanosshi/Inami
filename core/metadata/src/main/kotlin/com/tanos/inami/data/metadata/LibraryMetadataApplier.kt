package com.tanos.inami.data.metadata

import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity

/** Applies enrichment to the library on Android and desktop, including online entries. */
class LibraryMetadataApplier(
    private val songDao: SongDao,
    private val artistDao: ArtistDao,
    private val albumDao: AlbumDao,
    private val genreDao: GenreDao,
    private val tagGenres: suspend (songId: Long, genres: List<String>) -> Unit = genreDao::tagAll,
) {
    /** [keepExistingArtwork]: enrichment never replaces a song's own (embedded or local) cover; a tag edit does. */
    suspend fun apply(
        songId: Long,
        result: MetadataResult,
        trackNumber: Int? = null,
        keepExistingArtwork: Boolean = false,
    ): SongEntity? {
        val row = songDao.getById(songId) ?: return null
        val title = result.title?.trim().takeUnless { it.isNullOrEmpty() } ?: row.title
        val artist = result.artist?.trim().takeUnless { it.isNullOrEmpty() } ?: row.artist
        val album = result.album?.trim().takeUnless { it.isNullOrEmpty() } ?: row.album
        val year = result.releaseDate?.take(4)?.toIntOrNull()?.takeIf { it > 0 } ?: row.year
        val fetchedArtwork = result.artworkUrl?.takeIf(String::isNotBlank)
        val artwork = if (keepExistingArtwork && row.artworkUri.isOwnCover()) row.artworkUri else fetchedArtwork ?: row.artworkUri
        val artistId = if (artist == row.artist && row.artistId != null) row.artistId
            else artistDao.getOrCreate(artist)
        artistDao.getByName(artist)?.let { entity ->
            val updated = entity.copy(
                mbid = result.artistMbid?.takeIf(String::isNotBlank) ?: entity.mbid,
                country = result.artistCountry?.takeIf(String::isNotBlank) ?: entity.country,
                imageUri = result.artistImageUrl?.takeIf(String::isNotBlank) ?: entity.imageUri,
            )
            if (updated != entity) artistDao.update(updated)
        }
        val albumId = when {
            album.isBlank() -> null
            album == row.album && artistId == row.artistId && row.albumId != null -> row.albumId
            else -> albumDao.getOrCreate(album, artistId, year, artwork)
        }
        if (albumId != null && fetchedArtwork != null) {
            val current = albumDao.getByNameAndArtist(album, artistId)?.artworkUri
            val replace = current != fetchedArtwork && !(keepExistingArtwork && current.isOwnCover())
            if (replace) albumDao.updateArtwork(albumId, fetchedArtwork)
        }
        val updated = row.copy(
            title = title,
            sortTitle = title,
            artist = artist,
            album = album,
            artistId = artistId,
            albumId = albumId,
            year = year,
            trackNumber = trackNumber?.takeIf { it > 0 } ?: row.trackNumber,
            artworkUri = artwork,
        )
        if (updated != row) songDao.update(updated)
        tagGenres(songId, result.genres)
        return updated
    }

    private fun String?.isOwnCover(): Boolean =
        !isNullOrBlank() && !startsWith("http://", ignoreCase = true) && !startsWith("https://", ignoreCase = true) &&
            !FetchedImageStore.isStoredCopy(this)
}
