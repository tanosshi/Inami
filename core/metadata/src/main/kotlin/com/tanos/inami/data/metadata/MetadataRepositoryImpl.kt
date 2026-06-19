package com.tanos.inami.data.metadata

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.model.Lyrics
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MetadataRepositoryImpl @Inject constructor(
    private val fetcher: MetadataFetcher,
    private val dao: MetadataCacheDao,
    private val rateLimiter: MusicBrainzRateLimiter,
    private val artwork: ArtworkRepository,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun enrich(
        songId: Long,
        input: MetadataInput,
    ): Pair<MetadataResult, List<MetadataDiff>> = withContext(ioDispatcher) {
        rateLimiter.awaitSlot()
        val existing = dao.get(songId)
        val fetched = fetcher.fetch(input, existing?.toResult())
        val existingLocalLyrics = existing?.lyrics
            ?.takeIf { existing.lyricsOrigin == "LOCAL" && it.isNotBlank() }
        val existingLocalIsSynced = LrcParser.parse(existingLocalLyrics) is Lyrics.Synced
        val fetchedIsSynced = LrcParser.parse(fetched.lyrics) is Lyrics.Synced
        val keepLocalLyrics = existingLocalLyrics != null && (existingLocalIsSynced || !fetchedIsSynced)
        val result = if (keepLocalLyrics) fetched.copy(lyrics = existing.lyrics) else fetched
        dao.upsert(
            result.toEntity(
                songId = songId,
                lyricsOrigin = if (keepLocalLyrics) "LOCAL" else result.lyrics?.let { "ONLINE" },
            ),
        )
        result.artworkUrl?.let { url -> runCatching { artwork.cachedArtworkUri(url) } }
        result to result.diffFrom(input)
    }

    fun observe(songId: Long): Flow<MetadataResult?> =
        dao.observe(songId).map { entity -> entity?.toResult() }

    /** Cached-first one-shot read; null when the track has never been enriched. */
    suspend fun cached(songId: Long): MetadataResult? = withContext(ioDispatcher) {
        dao.get(songId)?.toResult()
    }

    suspend fun isEnriched(songId: Long): Boolean = withContext(ioDispatcher) {
        dao.isEnriched(songId)
    }

    suspend fun cachedArtworkUri(artworkUrl: String): String? =
        artwork.cachedArtworkUri(artworkUrl)
}
