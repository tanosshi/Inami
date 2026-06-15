package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.internal.LrcParser
import com.tanos.inami.data.internal.MusicBrainzRateLimiter
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.scan.LocalLyricsReader
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class LyricsRepositoryImpl @Inject constructor(
    private val dao: MetadataCacheDao,
    private val fetcher: MetadataFetcher,
    private val rateLimiter: MusicBrainzRateLimiter,
    private val settingsRepository: SettingsRepository,
    private val musicRepository: MusicRepository,
    private val localLyricsReader: LocalLyricsReader,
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
            val source = settingsRepository.observeSettings().first().lyricsSource
            val existing = dao.get(songId)
            val cached = existing?.lyrics?.takeIf { it.isNotBlank() }
            if (cached != null) return@runCatching LrcParser.parse(cached)

            val raw = when (source) {
                LyricsSource.PREFER_ONLINE -> fetchOnline(title, artist, album) ?: readLocal(songId)
                LyricsSource.PREFER_LOCAL -> readLocal(songId) ?: fetchOnline(title, artist, album)
                LyricsSource.NONE -> readLocal(songId)
            }

            if (!raw.isNullOrBlank()) persist(songId, existing, title, artist, album, raw)
            LrcParser.parse(raw)
        }.fold(
            onSuccess = { InamiResult.Success(it) },
            onFailure = { InamiResult.Error(it) },
        )
    }

    private suspend fun fetchOnline(title: String, artist: String, album: String): String? =
        runCatching {
            rateLimiter.awaitSlot()
            fetcher.fetch(MetadataInput(title = title, artist = artist, album = album)).lyrics
        }.getOrNull()?.takeIf { it.isNotBlank() }

    private suspend fun readLocal(songId: Long): String? {
        val sourceUri = runCatching { musicRepository.getSong(songId)?.sourceUri }.getOrNull()
        return localLyricsReader.read(sourceUri)?.takeIf { it.isNotBlank() }
    }

    private suspend fun persist(
        songId: Long,
        existing: MetadataCacheEntity?,
        title: String,
        artist: String,
        album: String,
        raw: String,
    ) {
        val merged = (existing ?: MetadataCacheEntity(songId = songId)).copy(
            title = existing?.title ?: title,
            artist = existing?.artist ?: artist,
            album = existing?.album ?: album,
            lyrics = raw,
            fetchedAtEpochMs = System.currentTimeMillis(),
            enriched = existing?.enriched ?: false,
        )
        dao.upsert(merged)
    }
}
