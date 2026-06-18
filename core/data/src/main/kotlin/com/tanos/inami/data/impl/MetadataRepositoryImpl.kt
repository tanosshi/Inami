package com.tanos.inami.data.impl

import android.content.Context
import coil3.ImageLoader
import coil3.request.ImageRequest
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.LyricsExportSummary
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.internal.LrcParser
import com.tanos.inami.data.internal.MusicBrainzRateLimiter
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.data.scan.LocalLyricsWriter
import com.tanos.inami.data.scan.LyricsWriteOutcome
import com.tanos.inami.data.metadata.BatchMetadataWorker
import com.tanos.inami.data.metadata.MetadataDiff
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.SongComment
import com.tanos.inami.data.metadata.diffFrom
import com.tanos.inami.data.metadata.toEntity
import com.tanos.inami.data.metadata.toResult
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private val songDao: com.tanos.inami.database.SongDao,
    private val imageLoader: ImageLoader,
    private val localLyricsWriter: LocalLyricsWriter,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : MetadataRepository {

    private val _enrichmentStatus = MutableStateFlow<EnrichmentStatus>(EnrichmentStatus.Idle)
    private var currentEnrichJob: Job? = null

    override suspend fun enrich(
        songId: Long,
        input: MetadataInput,
    ): Pair<MetadataResult, List<MetadataDiff>> = withContext(ioDispatcher) {
        currentEnrichJob = coroutineContext[Job]
        val song = songDao.getById(songId)?.toSong()
        try {
            rateLimiter.awaitSlot()
            val existing = dao.get(songId)
            val result = fetcher.fetch(input) { step ->
                if (song != null) {
                    _enrichmentStatus.value = EnrichmentStatus.Processing(song, step)
                }
            }

            // Lyrics preservation logic
            val existingLocalLyrics = existing?.lyrics
                ?.takeIf { existing.lyricsOrigin == "LOCAL" && it.isNotBlank() }
            val existingLocalIsSynced = LrcParser.parse(existingLocalLyrics) is Lyrics.Synced
            val fetchedIsSynced = LrcParser.parse(result.lyrics) is Lyrics.Synced
            val keepLocalLyrics = existingLocalLyrics != null && (existingLocalIsSynced || !fetchedIsSynced)
            val finalResult = if (keepLocalLyrics) result.copy(lyrics = existing.lyrics) else result

            dao.upsert(
                finalResult.toEntity(
                    songId = songId,
                    lyricsOrigin = if (keepLocalLyrics) "LOCAL" else finalResult.lyrics?.let { "ONLINE" },
                ),
            )
            finalResult.artworkUrl?.let { prefetchArtwork(it) }
            finalResult to finalResult.diffFrom(input)
        } finally {
            _enrichmentStatus.value = EnrichmentStatus.Idle
            currentEnrichJob = null
        }
    }

    override fun observe(songId: Long): Flow<MetadataResult?> =
        dao.observe(songId).map { it?.toResult() }

    override suspend fun isEnriched(songId: Long): Boolean =
        withContext(ioDispatcher) { dao.isEnriched(songId) }

    override suspend fun fetchComments(artist: String, title: String): List<SongComment> =
        withContext(ioDispatcher) {
            runCatching { fetcher.fetchSongComments(artist, title) }.getOrDefault(emptyList())
        }

    override suspend fun fetchArtistComments(name: String): List<SongComment> =
        withContext(ioDispatcher) {
            runCatching { fetcher.fetchArtistComments(name) }.getOrDefault(emptyList())
        }

    override fun triggerEnrichment() {
        BatchMetadataWorker.enqueue(context)
    }

    override fun observeCountNeedingEnrichment(): Flow<Int> =
        dao.observeCountNeedingEnrichment()

    override fun observeSongsNeedingEnrichment(): Flow<List<Song>> =
        dao.observeSongsNeedingEnrichment().map { entities -> entities.map { it.toSong() } }

    override fun observeEnrichedSongs(): Flow<List<Song>> =
        dao.observeEnrichedSongs().map { entities -> entities.map { it.toSong() } }

    override fun observeEnrichmentStatus(): Flow<EnrichmentStatus> =
        _enrichmentStatus.asStateFlow()

    override fun skipCurrent() {
        currentEnrichJob?.cancel()
    }

    override fun stopEnrichment() {
        androidx.work.WorkManager.getInstance(context)
            .cancelUniqueWork(com.tanos.inami.common.InamiConstants.WORK_ENRICHMENT)
        currentEnrichJob?.cancel()
        _enrichmentStatus.value = EnrichmentStatus.Idle
    }

    override fun restartEnrichment() {
        androidx.work.WorkManager.getInstance(context).cancelUniqueWork(com.tanos.inami.common.InamiConstants.WORK_ENRICHMENT)
        BatchMetadataWorker.enqueue(context)
    }

    override suspend fun exportCachedSyncedLyrics(): LyricsExportSummary = withContext(ioDispatcher) {
        val synced = dao.cachedLyricsForExport().filter { row ->
            LrcParser.parse(row.lyrics) is Lyrics.Synced
        }
        var exported = 0
        var skipped = 0
        var failed = 0
        synced.forEach { row ->
            when (
                localLyricsWriter.write(
                    sourceUri = row.mediaUri,
                    displayName = row.displayName,
                    isSafSourced = row.isSafSourced,
                    lyrics = row.lyrics,
                )
            ) {
                LyricsWriteOutcome.Success -> exported++
                is LyricsWriteOutcome.Skipped -> skipped++
                is LyricsWriteOutcome.Failed -> failed++
            }
        }
        LyricsExportSummary(
            syncedFound = synced.size,
            exported = exported,
            skipped = skipped,
            failed = failed,
        )
    }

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

}
