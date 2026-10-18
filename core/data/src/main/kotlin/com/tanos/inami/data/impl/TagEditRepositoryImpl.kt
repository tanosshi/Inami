package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.TagEditRepository
import com.tanos.inami.data.TagEditRequest
import com.tanos.inami.data.TagWriteResult
import com.tanos.inami.data.isOnlineMediaUri
import com.tanos.inami.data.metadata.LibraryMetadataApplier
import com.tanos.inami.data.metadata.toResult
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.data.internal.TagEdit
import com.tanos.inami.data.internal.TagWriteOutcome
import com.tanos.inami.data.internal.TagWriter
import com.tanos.inami.database.SongDao
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class TagEditRepositoryImpl @Inject constructor(
    private val songDao: SongDao,
    private val artistDao: ArtistDao,
    private val albumDao: AlbumDao,
    private val genreDao: GenreDao,
    private val genreCurator: com.tanos.inami.data.GenreCurator,
    private val metadataCacheDao: MetadataCacheDao,
    private val tagWriter: TagWriter,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : TagEditRepository {

    override suspend fun write(request: TagEditRequest): TagWriteResult = withContext(ioDispatcher) {
        val row = songDao.getById(request.songId)
            ?: return@withContext TagWriteResult.Failed("Track not found")

        if (row.mediaUri.isOnlineMediaUri()) {
            val previous = metadataCacheDao.get(row.id) ?: MetadataCacheEntity(songId = row.id, enriched = false)
            val metadata = previous.copy(
                title = request.newTitle?.takeIf(String::isNotBlank) ?: previous.title ?: row.title,
                artist = request.newArtist?.takeIf(String::isNotBlank) ?: previous.artist ?: row.artist,
                album = request.newAlbum?.takeIf(String::isNotBlank) ?: previous.album ?: row.album,
                genres = request.newGenre ?: previous.genres,
                releaseDate = request.newYear?.takeIf { it > 0 }?.toString() ?: previous.releaseDate,
                lyrics = request.newLyrics ?: previous.lyrics,
            )
            metadataCacheDao.upsert(
                com.tanos.inami.data.metadata.mergeEnrichedMetadata(row.id, previous, metadata.toResult())
                    .copy(enriched = previous.enriched),
            )
            LibraryMetadataApplier(songDao, artistDao, albumDao, genreDao, genreCurator::tag)
                .apply(row.id, metadata.toResult(), request.newTrackNumber)
            return@withContext TagWriteResult.Success
        }

        val outcome = tagWriter.writeTags(
            TagEdit(
                sourceUri = row.mediaUri,
                isSafSourced = row.isSafSourced,
                title = request.newTitle,
                artist = request.newArtist,
                album = request.newAlbum,
                genre = request.newGenre,
                year = request.newYear,
                trackNumber = request.newTrackNumber,
                lyrics = request.newLyrics,
                artworkPath = request.newArtworkPath,
            ),
        )

        when (outcome) {
            is TagWriteOutcome.Success -> {
                songDao.update(
                    row.copy(
                        title = request.newTitle?.takeIf { it.isNotBlank() } ?: row.title,
                        artist = request.newArtist?.takeIf { it.isNotBlank() } ?: row.artist,
                        album = request.newAlbum?.takeIf { it.isNotBlank() } ?: row.album,
                        year = request.newYear?.takeIf { it > 0 } ?: row.year,
                        trackNumber = request.newTrackNumber?.takeIf { it > 0 } ?: row.trackNumber,
                    ),
                )
                TagWriteResult.Success
            }
            is TagWriteOutcome.NeedsSafGrant -> TagWriteResult.NeedsSafGrant(outcome.hint)
            is TagWriteOutcome.Failed -> TagWriteResult.Failed(outcome.reason)
        }
    }
}
