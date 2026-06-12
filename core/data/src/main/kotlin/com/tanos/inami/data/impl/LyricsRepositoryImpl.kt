package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.internal.LrcParser
import com.tanos.inami.data.internal.MusicBrainzRateLimiter
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.model.Lyrics
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class LyricsRepositoryImpl @Inject constructor(
    private val dao: MetadataCacheDao,
    private val fetcher: MetadataFetcher,
    private val rateLimiter: MusicBrainzRateLimiter,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : LyricsRepository {

    override fun observeLyrics(songId: Long): Flow<Lyrics> =
        dao.observe(songId).map { LrcParser.parse(it?.lyrics) }

    override suspend fun load(
        songId: Long,
        title: String,
        artist: String,
        album: String,
    ): InamiResult<Lyrics> = withContext(ioDispatcher) {
        runCatching {
            rateLimiter.awaitSlot()
            val result = fetcher.fetch(MetadataInput(title = title, artist = artist, album = album))
            val parsed = LrcParser.parse(result.lyrics)

            val existing = dao.get(songId)
            val merged = (existing ?: MetadataCacheEntity(songId = songId)).copy(
                title = result.title ?: existing?.title ?: title,
                artist = result.artist ?: existing?.artist ?: artist,
                album = result.album ?: existing?.album ?: album,
                lyrics = result.lyrics ?: existing?.lyrics,
                artworkUrl = result.artworkUrl ?: existing?.artworkUrl,
                fetchedAtEpochMs = System.currentTimeMillis(),
                enriched = existing?.enriched ?: false,
            )
            dao.upsert(merged)
            parsed
        }.fold(
            onSuccess = { InamiResult.Success(it) },
            onFailure = { InamiResult.Error(it) },
        )
    }
}
