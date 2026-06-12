package com.tanos.inami.data.impl

import android.content.Context
import coil3.ImageLoader
import coil3.request.ImageRequest
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.internal.MusicBrainzRateLimiter
import com.tanos.inami.data.metadata.MetadataDiff
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.diffFrom
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class MetadataRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fetcher: MetadataFetcher,
    private val rateLimiter: MusicBrainzRateLimiter,
    private val dao: MetadataCacheDao,
    private val imageLoader: ImageLoader,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : MetadataRepository {

    override suspend fun enrich(
        songId: Long,
        input: MetadataInput,
    ): Pair<MetadataResult, List<MetadataDiff>> = withContext(ioDispatcher) {
        rateLimiter.awaitSlot()
        val result = fetcher.fetch(input)
        dao.upsert(result.toEntity(songId))
        result.artworkUrl?.let { prefetchArtwork(it) }
        result to result.diffFrom(input)
    }

    override fun observe(songId: Long): Flow<MetadataResult?> =
        dao.observe(songId).map { it?.toResult() }

    override suspend fun isEnriched(songId: Long): Boolean =
        withContext(ioDispatcher) { dao.isEnriched(songId) }

    override suspend fun cachedArtworkUri(artworkUrl: String): String? = withContext(ioDispatcher) {
        val key = artworkUrl
        imageLoader.diskCache?.openSnapshot(key)?.use { snapshot ->
            return@withContext snapshot.data.toString()
        }
        prefetchArtwork(artworkUrl)
        imageLoader.diskCache?.openSnapshot(key)?.use { snapshot -> snapshot.data.toString() }
    }

    private suspend fun prefetchArtwork(url: String) {
        runCatching {
            val request = ImageRequest.Builder(context)
                .data(url)
                .diskCacheKey(url)
                .build()
            imageLoader.execute(request)
        }
    }

    private fun MetadataResult.toEntity(songId: Long): MetadataCacheEntity = MetadataCacheEntity(
        songId = songId,
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        lyrics = lyrics,
        releaseDate = releaseDate,
        genres = genres.joinToString(","),
        artistMbid = artistMbid,
        artistCountry = artistCountry,
        sources = sources.joinToString(","),
        fetchedAtEpochMs = System.currentTimeMillis(),
        enriched = true,
    )

    private fun MetadataCacheEntity.toResult(): MetadataResult = MetadataResult(
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        lyrics = lyrics,
        releaseDate = releaseDate,
        genres = genres.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        artistMbid = artistMbid,
        artistCountry = artistCountry,
        sources = sources.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        notes = emptyList(),
    )
}
