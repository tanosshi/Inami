package com.tanos.inami.data.metadata

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.database.MetadataCacheDao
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
        val result = fetcher.fetch(input)
        dao.upsert(result.toEntity(songId))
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
