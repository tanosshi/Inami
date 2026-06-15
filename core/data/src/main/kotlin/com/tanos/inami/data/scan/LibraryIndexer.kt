package com.tanos.inami.data.scan

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.internal.ReplayGainReader
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.AlbumEntity
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.ArtistEntity
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class LibraryIndexer @Inject constructor(
    private val songDao: SongDao,
    private val artistDao: ArtistDao,
    private val albumDao: AlbumDao,
    private val genreDao: GenreDao,
    private val replayGainReader: ReplayGainReader,
    private val embeddedTagReader: EmbeddedTagReader,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    val scanState = MutableStateFlow<ScanState>(ScanState.Idle)

    suspend fun index(
        items: List<RawScanItem>,
        removeMissing: Boolean = true,
    ): ScanState.Done = withContext(ioDispatcher) {
        val existing = songDao.observeAll().first()
        val existingById = existing.associateBy { it.id }

        var added = 0
        var updated = 0
        val toUpsert = ArrayList<RawScanItem>(items.size)

        items.forEachIndexed { index, raw ->
            scanState.value = ScanState.Scanning(scanned = index + 1, total = items.size)
            val prior = existingById[raw.id]
            val isNew = prior == null
            val isChanged = prior != null && prior.changedBy(raw)
            if (isNew || isChanged) {
                val item = withGains(embeddedTagReader.enrich(raw))
                if (isNew) added++ else updated++
                toUpsert += item
            }
        }

        if (toUpsert.isNotEmpty()) {
            songDao.upsert(toUpsert.map { it.toEntity() })
            indexCatalog(toUpsert)
        }

        val scannedIds = items.mapTo(HashSet()) { it.id }
        val removedIds = if (removeMissing) {
            existing.filter { !it.isDeleted && it.id !in scannedIds }.map { it.id }
        } else {
            emptyList()
        }
        if (removedIds.isNotEmpty()) songDao.softDelete(removedIds)

        val done = ScanState.Done(added = added, updated = updated, removed = removedIds.size)
        scanState.value = done
        done
    }

    private fun withGains(item: RawScanItem): RawScanItem {
        if (item.trackGainDb != null || item.albumGainDb != null) return item
        val gains = replayGainReader.read(item.sourceUri)
        if (gains.isEmpty) return item
        return item.copy(trackGainDb = gains.trackGainDb, albumGainDb = gains.albumGainDb)
    }

    private suspend fun indexCatalog(items: List<RawScanItem>) {
        val artistNames = items.map { it.artist.normalizedOrUnknown(UNKNOWN_ARTIST) }.distinct()
        artistDao.upsertArtists(artistNames.map { ArtistEntity(name = it) })
        val artistIdByName = HashMap<String, Long>(artistNames.size)
        for (name in artistNames) artistDao.getByName(name)?.let { artistIdByName[name] = it.id }

        val albumKeys = items
            .map { it.album.normalizedOrUnknown(UNKNOWN_ALBUM) to it.artist.normalizedOrUnknown(UNKNOWN_ARTIST) }
            .distinct()
        val albumEntities = albumKeys.map { (albumName, artistName) ->
            val artistId = artistIdByName[artistName]
            val track = items.firstOrNull {
                it.album.normalizedOrUnknown(UNKNOWN_ALBUM) == albumName &&
                    it.artist.normalizedOrUnknown(UNKNOWN_ARTIST) == artistName
            }
            AlbumEntity(
                name = albumName,
                artistId = artistId,
                year = track?.year?.takeIf { it > 0 },
                artworkUri = track?.artworkUri,
            )
        }
        albumDao.upsertAlbums(albumEntities)
        val albumIdByKey = HashMap<Pair<String, Long?>, Long>(albumKeys.size)
        for ((albumName, artistName) in albumKeys) {
            val artistId = artistIdByName[artistName]
            albumDao.getByNameAndArtist(albumName, artistId)?.let { albumIdByKey[albumName to artistId] = it.id }
        }

        for (item in items) {
            val artistName = item.artist.normalizedOrUnknown(UNKNOWN_ARTIST)
            val albumName = item.album.normalizedOrUnknown(UNKNOWN_ALBUM)
            val artistId = artistIdByName[artistName]
            val albumId = albumIdByKey[albumName to artistId]

            val row = songDao.getByUri(item.sourceUri) ?: continue
            if (row.artistId != artistId || row.albumId != albumId) {
                songDao.update(row.copy(artistId = artistId, albumId = albumId))
            }

            val genres = item.genre
                ?.split('/', ';', ',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            if (genres.isNotEmpty()) linkGenres(row.id, genres)
        }
    }

    suspend fun linkGenres(songId: Long, genres: List<String>) = withContext(ioDispatcher) {
        genreDao.clearLinksForSong(songId)
        genres.map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { genreDao.tag(songId, it) }
    }

    private fun SongEntity.changedBy(item: RawScanItem): Boolean =
        mediaUri != item.sourceUri ||
            dateModifiedSec != item.dateModifiedSec ||
            sizeBytes != item.sizeBytes ||
            (artist == UNKNOWN_ARTIST && durationMs <= 0L)

    private fun String?.normalizedOrUnknown(fallback: String): String =
        this?.trim()?.takeIf { it.isNotEmpty() } ?: fallback

    private companion object {
        const val UNKNOWN_ARTIST = "Unknown Artist"
        const val UNKNOWN_ALBUM = "Unknown Album"
    }
}
