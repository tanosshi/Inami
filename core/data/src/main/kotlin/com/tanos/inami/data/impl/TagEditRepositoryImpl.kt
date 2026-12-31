package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.OldFileInfoRepository
import com.tanos.inami.data.TagEditRepository
import com.tanos.inami.data.TagEditRequest
import com.tanos.inami.data.TagWriteResult
import com.tanos.inami.data.internal.TagField
import com.tanos.inami.data.internal.hasEditedLyrics
import com.tanos.inami.data.isOnlineMediaUri
import com.tanos.inami.data.metadata.LibraryMetadataApplier
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.toResult
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongInfoDao
import com.tanos.inami.database.SongInfoStateEntity
import com.tanos.inami.data.internal.TagEdit
import com.tanos.inami.data.internal.TagWriteOutcome
import com.tanos.inami.data.internal.TagWriter
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.EditedField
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
    private val songInfoDao: SongInfoDao,
    private val tagWriter: TagWriter,
    private val oldFileInfo: OldFileInfoRepository,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : TagEditRepository {

    override suspend fun write(request: TagEditRequest): TagWriteResult = withContext(ioDispatcher) {
        val row = songDao.getById(request.songId)
            ?: return@withContext TagWriteResult.Failed("Track not found")

        if (row.mediaUri.isOnlineMediaUri()) {
            val stored = metadataCacheDao.get(row.id) ?: MetadataCacheEntity(songId = row.id, enriched = false)
            // This edit replaces an earlier one, so nothing is protected from it.
            val previous = stored.copy(editedFields = "")
            val metadata = previous.copy(
                title = request.newTitle?.takeIf(String::isNotBlank) ?: previous.title ?: row.title,
                artist = request.newArtist?.takeIf(String::isNotBlank) ?: previous.artist ?: row.artist,
                album = request.newAlbum?.takeIf(String::isNotBlank) ?: previous.album ?: row.album,
                genres = request.newGenre ?: previous.genres,
                releaseDate = request.newYear?.takeIf { it > 0 }?.toString() ?: previous.releaseDate,
                lyrics = request.newLyrics?.takeUnless { stored.hasEditedLyrics } ?: previous.lyrics,
            )
            if (request.userEdit && request.newGenre != null) genreDao.clearLinksForSong(row.id)
            metadataCacheDao.upsert(
                com.tanos.inami.data.metadata.mergeEnrichedMetadata(row.id, previous, metadata.toResult())
                    .copy(enriched = previous.enriched, editedFields = stored.editedFieldsWith(request.typedFields)),
            )
            rememberGenres(row.id, metadata.genres)
            LibraryMetadataApplier(songDao, artistDao, albumDao, genreDao, genreCurator::tag)
                .apply(row.id, metadata.toResult().copy(artworkUrl = null, artistImageUrl = null), request.newTrackNumber)
            return@withContext TagWriteResult.Success
        }

        var takeBack: (() -> Unit)? = null
        val outcome = tagWriter.writeTags(
            TagEdit(
                sourceUri = row.mediaUri,
                title = request.newTitle,
                artist = request.newArtist,
                album = request.newAlbum,
                genre = request.newGenre,
                year = request.newYear,
                trackNumber = request.newTrackNumber,
                lyrics = request.newLyrics,
                artworkPath = request.newArtworkPath,
            ),
        ) { held -> if (request.keepOldInfo) takeBack = oldFileInfo.keep(row.mediaUri, row.title, held) }
        if (outcome !is TagWriteOutcome.Success) takeBack?.invoke()

        when (outcome) {
            is TagWriteOutcome.Success -> {
                if (request.userEdit) {
                    oldFileInfo.forget(
                        sourceUri = row.mediaUri,
                        fields = request.typedFields.mapTo(HashSet()) { it.tagField },
                        cover = request.newArtworkPath != null,
                    )
                    applyUserEdit(row, request)
                    return@withContext TagWriteResult.Success
                }
                // Read again: writing a large file takes long enough for the row to change meanwhile.
                val current = songDao.getById(row.id) ?: return@withContext TagWriteResult.Success
                val updated = current.copy(
                    title = request.newTitle?.takeIf { it.isNotBlank() } ?: current.title,
                    artist = request.newArtist?.takeIf { it.isNotBlank() } ?: current.artist,
                    album = request.newAlbum?.takeIf { it.isNotBlank() } ?: current.album,
                    year = request.newYear?.takeIf { it > 0 } ?: current.year,
                    trackNumber = request.newTrackNumber?.takeIf { it > 0 } ?: current.trackNumber,
                )
                if (updated != current) songDao.update(updated)
                TagWriteResult.Success
            }
            is TagWriteOutcome.NeedsSafGrant -> TagWriteResult.NeedsSafGrant(outcome.hint)
            is TagWriteOutcome.Failed -> TagWriteResult.Failed(outcome.reason)
        }
    }

    override suspend fun finishInterrupted() = withContext(ioDispatcher) { tagWriter.finishInterrupted() }

    override suspend fun stopMentioningUnfinished() = withContext(ioDispatcher) { tagWriter.stopMentioning() }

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
        rememberEdit(row, request)
    }

    /** Info lookups go through the cache, so it holds what the person typed and which fields those are. */
    private suspend fun rememberEdit(row: SongEntity, request: TagEditRequest) {
        if (request.typedFields.isEmpty()) return
        val stored = metadataCacheDao.get(row.id) ?: MetadataCacheEntity(songId = row.id, enriched = false)
        fun typed(field: EditedField, value: String?, current: String?) =
            value?.takeIf { field in request.typedFields && it.isNotBlank() } ?: current
        val updated = stored.copy(
            title = typed(EditedField.TITLE, request.newTitle, stored.title),
            artist = typed(EditedField.ARTIST, request.newArtist, stored.artist),
            album = typed(EditedField.ALBUM, request.newAlbum, stored.album),
            genres = typed(EditedField.GENRES, request.newGenre, stored.genres).orEmpty(),
            releaseDate = typed(EditedField.YEAR, request.newYear?.toString(), stored.releaseDate),
            editedFields = stored.editedFieldsWith(request.typedFields),
        )
        metadataCacheDao.upsert(updated)
        rememberGenres(row.id, updated.genres)
    }

    private fun MetadataCacheEntity.editedFieldsWith(typed: Set<EditedField>): String =
        EditedField.encode(EditedField.decode(editedFields) + typed)

    private suspend fun rememberGenres(songId: Long, genres: String) {
        if (genres.isBlank()) return
        songInfoDao.upsert(
            listOf(
                SongInfoStateEntity(
                    songId = songId,
                    kind = CustomProviderCategory.TAGS.name,
                    state = SongInfoStateEntity.FOUND,
                    lastTriedAtEpochMs = System.currentTimeMillis(),
                ),
            ),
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

    private val EditedField.tagField: TagField
        get() = when (this) {
            EditedField.TITLE -> TagField.TITLE
            EditedField.ARTIST -> TagField.ARTIST
            EditedField.ALBUM -> TagField.ALBUM
            EditedField.GENRES -> TagField.GENRE
            EditedField.YEAR -> TagField.YEAR
        }

    private companion object {
        const val EDITED_COVERS_DIR = "edited-covers"
    }
}
