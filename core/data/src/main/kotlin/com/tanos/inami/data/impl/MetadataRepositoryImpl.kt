package com.tanos.inami.data.impl

import android.content.Context
import coil3.ImageLoader
import coil3.request.ImageRequest
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.EnrichmentLogEntry
import com.tanos.inami.data.LyricsExportSummary
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.SkipEnrichmentException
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import javax.inject.Inject
import javax.inject.Singleton
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject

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
    private val _enrichmentLogs = MutableStateFlow<List<EnrichmentLogEntry>>(emptyList())
    private val _enrichmentRetries = MutableStateFlow<Map<Long, List<String>>>(emptyMap())
    private val diagnosticsPrefs = context.getSharedPreferences(DIAGNOSTICS_PREFS, Context.MODE_PRIVATE)
    private var currentEnrichJob: Job? = null
    private val skipRequested = AtomicBoolean(false)

    init {
        restoreEnrichmentDiagnostics()
    }

    override suspend fun enrich(
        songId: Long,
        input: MetadataInput,
        batchCompleted: Int,
        batchTotal: Int,
        onProgress: (Song, String) -> Unit,
    ): Pair<MetadataResult, List<MetadataDiff>> = withContext(ioDispatcher) {
        skipRequested.set(false)
        currentEnrichJob = coroutineContext[Job]
        val song = songDao.getById(songId)?.toSong()
        try {
            rateLimiter.awaitSlot()
            val existing = dao.get(songId)
            val result = fetcher.fetch(input) { step ->
                if (skipRequested.getAndSet(false)) throw SkipEnrichmentException()
                if (song != null) {
                    _enrichmentStatus.value = EnrichmentStatus.Processing(
                        song = song,
                        step = step,
                        completed = batchCompleted,
                        total = batchTotal,
                    )
                    onProgress(song, step)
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
            if (currentCoroutineContext().isActive) {
                _enrichmentStatus.value = EnrichmentStatus.Idle
            }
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
        skipRequested.set(true)
    }

    override fun stopEnrichment() {
        androidx.work.WorkManager.getInstance(context)
            .cancelUniqueWork(com.tanos.inami.common.InamiConstants.WORK_ENRICHMENT)
        currentEnrichJob?.cancel()
        _enrichmentStatus.value = EnrichmentStatus.Paused()
    }

    override fun restartEnrichment() {
        androidx.work.WorkManager.getInstance(context).cancelUniqueWork(com.tanos.inami.common.InamiConstants.WORK_ENRICHMENT)
        BatchMetadataWorker.enqueue(context)
    }

    override fun updateEnrichmentStatus(status: EnrichmentStatus) {
        _enrichmentStatus.value = status
    }

    override fun observeEnrichmentLogs(): Flow<List<EnrichmentLogEntry>> = _enrichmentLogs.asStateFlow()

    override fun observeEnrichmentRetries(): Flow<Map<Long, List<String>>> = _enrichmentRetries.asStateFlow()

    override fun recordEnrichmentDiagnostics(
        songId: Long,
        title: String,
        attempts: List<com.tanos.inami.data.metadata.MetadataSourceAttempt>,
        missingFields: List<String>,
    ) {
        _enrichmentRetries.value = _enrichmentRetries.value.toMutableMap().apply {
            if (missingFields.isEmpty()) remove(songId) else put(songId, missingFields)
        }
        if (attempts.isEmpty()) {
            persistEnrichmentDiagnostics()
            return
        }
        val additions = attempts.map { attempt ->
            EnrichmentLogEntry(
                timestampMillis = System.currentTimeMillis(),
                message = "$title · ${attempt.service}: ${if (attempt.worked) "worked" else attempt.detail}",
                isError = !attempt.worked,
            )
        }
        _enrichmentLogs.value = (_enrichmentLogs.value + additions).takeLast(MAX_ENRICHMENT_LOGS)
        persistEnrichmentDiagnostics()
    }

    override fun clearEnrichmentDiagnostics() {
        _enrichmentLogs.value = emptyList()
        _enrichmentRetries.value = emptyMap()
        persistEnrichmentDiagnostics()
    }

    override suspend fun retryFailedEnrichment() = withContext(ioDispatcher) {
        val songIds = _enrichmentRetries.value.keys.toList()
        if (songIds.isEmpty()) return@withContext
        dao.markNeedsEnrichment(songIds)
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

    private fun restoreEnrichmentDiagnostics() {
        runCatching {
            val retryJson = JSONObject(diagnosticsPrefs.getString(KEY_RETRIES, "{}") ?: "{}")
            _enrichmentRetries.value = buildMap {
                retryJson.keys().forEach { key ->
                    val fields = retryJson.optJSONArray(key) ?: return@forEach
                    put(key.toLong(), List(fields.length()) { index -> fields.optString(index) })
                }
            }
            val logJson = JSONArray(diagnosticsPrefs.getString(KEY_LOGS, "[]") ?: "[]")
            _enrichmentLogs.value = List(logJson.length()) { index ->
                val item = logJson.getJSONObject(index)
                EnrichmentLogEntry(
                    timestampMillis = item.optLong("time"),
                    message = item.optString("message"),
                    isError = item.optBoolean("error"),
                )
            }
        }
    }

    private fun persistEnrichmentDiagnostics() {
        val retries = JSONObject().apply {
            _enrichmentRetries.value.forEach { (songId, fields) ->
                put(songId.toString(), JSONArray(fields))
            }
        }
        val logs = JSONArray().apply {
            _enrichmentLogs.value.forEach { entry ->
                put(JSONObject().apply {
                    put("time", entry.timestampMillis)
                    put("message", entry.message)
                    put("error", entry.isError)
                })
            }
        }
        diagnosticsPrefs.edit()
            .putString(KEY_RETRIES, retries.toString())
            .putString(KEY_LOGS, logs.toString())
            .commit()
    }

    private companion object {
        const val MAX_ENRICHMENT_LOGS = 100
        const val DIAGNOSTICS_PREFS = "enrichment_diagnostics"
        const val KEY_RETRIES = "retries"
        const val KEY_LOGS = "logs"
    }

}
