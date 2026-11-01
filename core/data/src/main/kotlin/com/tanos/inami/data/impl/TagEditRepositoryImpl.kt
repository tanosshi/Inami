package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.TagEditRepository
import com.tanos.inami.data.TagEditRequest
import com.tanos.inami.data.TagWriteResult
import com.tanos.inami.data.isOnlineMediaUri
import com.tanos.inami.data.metadata.LibraryMetadataApplier
import com.tanos.inami.data.metadata.MetadataResult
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
import com.tanos.inami.database.SongEntity
import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class TagEditRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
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
            if (request.userEdit && request.newGenre != null) genreDao.clearLinksForSong(row.id)
            metadataCacheDao.upsert(
                com.tanos.inami.data.metadata.mergeEnrichedMetadata(row.id, previous, metadata.toResult())
                    .copy(enriched = previous.enriched),
            )
            LibraryMetadataApplier(songDao, artistDao, albumDao, genreDao, genreCurator::tag)
                .apply(row.id, metadata.toResult().copy(artworkUrl = null, artistImageUrl = null), request.newTrackNumber)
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
                if (request.userEdit) {
                    applyUserEdit(row, request)
                    return@withContext TagWriteResult.Success
                }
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

    // Goes through the applier so a changed artist or album relinks the song; typed genres skip the curator.
    private suspend fun applyUserEdit(row: SongEntity, request: TagEditRequest) {
        val genres = request.newGenre
            ?.split(',', ';')
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
        if (!genres.isNullOrEmpty()) genreDao.clearLinksForSong(row.id)
        val cover = request.newArtworkPath?.let { persistEditedCover(row.id, it) }
        LibraryMetadataApplier(songDao, artistDao, albumDao, genreDao).apply(
            songId = row.id,
            result = MetadataResult(
                title = request.newTitle,
                artist = request.newArtist,
                album = request.newAlbum,
                artworkUrl = cover,
                lyrics = null,
                releaseDate = request.newYear?.takeIf { it > 0 }?.toString(),
                genres = genres.orEmpty(),
                artistMbid = null,
                artistCountry = null,
                sources = emptyList(),
                notes = emptyList(),
            ),
            trackNumber = request.newTrackNumber,
        )
    }

    // A fresh name per edit so image caches never serve the previous cover.
    private fun persistEditedCover(songId: Long, sourcePath: String): String? = runCatching {
        val source = File(sourcePath).takeIf(File::isFile) ?: return null
        val dir = File(context.filesDir, EDITED_COVERS_DIR).apply { mkdirs() }
        dir.listFiles { file -> file.name.startsWith("$songId-") }?.forEach(File::delete)
        val target = File(dir, "$songId-${System.currentTimeMillis()}.img")
        source.copyTo(target, overwrite = true)
        Uri.fromFile(target).toString()
    }.getOrNull()

    private companion object {
        const val EDITED_COVERS_DIR = "edited-covers"
    }
}
