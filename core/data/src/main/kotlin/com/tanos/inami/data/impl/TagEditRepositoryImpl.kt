package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.TagEditRepository
import com.tanos.inami.data.TagEditRequest
import com.tanos.inami.data.TagWriteResult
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
    private val tagWriter: TagWriter,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : TagEditRepository {

    override suspend fun write(request: TagEditRequest): TagWriteResult = withContext(ioDispatcher) {
        val row = songDao.getById(request.songId)
            ?: return@withContext TagWriteResult.Failed("Track not found")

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
