package com.tanos.inami.data

import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.MetadataSourceAttempt
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.network.ArtistSearchService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import java.util.UUID
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile

class DesktopMetadataService(
    private val songDao: SongDao,
    private val metadataCacheDao: MetadataCacheDao,
    private val settings: Flow<AppSettings>,
    private val libraryState: StateFlow<LibraryManagementState>,
    private val backupDirectory: Path,
    private val artistSearchService: ArtistSearchService? = null,
) : MetadataService, PlayerCommentsRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val fetcher = MetadataFetcher(
        client = client,
        lastFmApiKey = { System.getenv("INAMI_LASTFM_API_KEY") ?: "" },
        artistSearchService = artistSearchService,
    )
    private val json = Json { ignoreUnknownKeys = true }
    private val stateMutable = MutableStateFlow<EnrichmentStatus>(EnrichmentStatus.Idle)
    private val candidatesMutable = MutableStateFlow<List<Song>>(emptyList())
    private val inspectorMutable = MutableStateFlow<List<MetadataInspectorItem>>(emptyList())
    private val enrichmentRunMutable = MutableStateFlow<EnrichmentRunSnapshot?>(null)
    private val enrichmentLogsMutable = MutableStateFlow<List<EnrichmentLogEntry>>(emptyList())
    private val enrichmentRetriesMutable = MutableStateFlow<Map<Long, List<String>>>(emptyMap())
    private val commentsLoading = MutableStateFlow<Set<Long>>(emptySet())
    private val commentsErrors = MutableStateFlow<Map<Long, String>>(emptyMap())
    private var job: Job? = null
    private var lastRequest: Pair<AppSettings, Set<MetadataEnricherOption>>? = null

    override val state: StateFlow<EnrichmentStatus> = stateMutable.asStateFlow()
    override val higherQualityCandidates: StateFlow<List<Song>> = candidatesMutable.asStateFlow()
    override val inspectorItems: StateFlow<List<MetadataInspectorItem>> = inspectorMutable.asStateFlow()
    override val enrichmentRun: Flow<EnrichmentRunSnapshot?> = enrichmentRunMutable.asStateFlow()
    override val enrichmentLogs: Flow<List<EnrichmentLogEntry>> = enrichmentLogsMutable.asStateFlow()
    override val enrichmentRetries: Flow<Map<Long, List<String>>> = enrichmentRetriesMutable.asStateFlow()

    override fun observe(songId: Long): Flow<SongComments> = combine(
        metadataCacheDao.observe(songId),
        commentsLoading,
        commentsErrors,
    ) { cache, loading, errors ->
        SongComments(
            comments = cache?.commentsJson.decodeComments(),
            translatedComments = cache?.translatedCommentsJson.decodeComments(),
            translatedLanguage = cache?.translatedCommentsLang,
            loading = songId in loading,
            error = errors[songId],
        )
    }

    override fun refresh(song: Song, settings: AppSettings, force: Boolean) {
        if (settings.networking.offlineMode) {
            commentsErrors.value += song.id to "Offline mode blocks comment fetching"
            return
        }
        val options = settings.metadataEnricherOptions intersect COMMENT_OPTIONS
        if (options.isEmpty()) {
            commentsErrors.value += song.id to "Enable at least one comment provider in Metadata"
            return
        }
        scope.launch {
            if (!force && metadataCacheDao.get(song.id)?.commentsJson?.isNotBlank() == true) return@launch
            commentsLoading.value += song.id
            commentsErrors.value -= song.id
            runCatching {
                val entity = songDao.getById(song.id) ?: SongEntity(
                    id = song.id,
                    mediaUri = song.streamSourceUrl ?: song.sourceUri,
                    displayName = song.title,
                    title = song.title,
                    artist = song.artist,
                    album = song.album,
                    durationMs = song.durationMs,
                    artworkUri = song.artworkUri,
                    mimeType = song.mimeType.orEmpty(),
                )
                val result = fetcher.fetch(
                    input = MetadataInput(
                        title = entity.title,
                        artist = entity.artist,
                        album = entity.album,
                        durationMs = entity.durationMs,
                        sourceUrl = entity.mediaUri,
                    ),
                    options = options,
                )
                val previous = metadataCacheDao.get(song.id) ?: MetadataCacheEntity(songId = song.id, enriched = false)
                metadataCacheDao.upsert(
                    previous.copy(
                        commentsJson = json.encodeToString(result.comments),
                        sources = (previous.sources.split(',').filter { it.isNotBlank() } + result.sources)
                            .distinct().joinToString(","),
                        fetchedAtEpochMs = System.currentTimeMillis(),
                    ),
                )
            }.onFailure { error -> commentsErrors.value += song.id to (error.message ?: "Comments failed") }
            commentsLoading.value -= song.id
        }
    }

    init {
        backupDirectory.createDirectories()
        scope.launch {
            combine(settings, libraryState) { current, library -> current to library.phase }
                .distinctUntilChanged()
                .collectLatest { (current, phase) ->
                    if (current.networking.offlineMode) {
                        if (job?.isActive == true) {
                            job?.cancel()
                            stateMutable.value = EnrichmentStatus.Failed("Offline mode stopped metadata enrichment")
                        }
                    } else if (current.autoEnrichEnabled && phase == LibraryScanPhase.COMPLETE) {
                        enrich(current)
                    }
                }
        }
    }

    override fun enrich(settings: AppSettings, categories: Set<MetadataEnricherOption>) {
        if (job?.isActive == true) return
        if (settings.networking.offlineMode) {
            stateMutable.value = EnrichmentStatus.Failed("Offline mode blocks metadata enrichment")
            return
        }
        if (categories.isEmpty()) {
            stateMutable.value = EnrichmentStatus.Failed("Choose at least one metadata provider")
            return
        }
        lastRequest = settings to categories
        val runId = UUID.randomUUID().toString()
        val requestedNames = categories.map { it.name.lowercase() }.toSet()
        
        job = scope.launch {
            val outcome = runCatching {
                val all = songDao.getAllActive().filterNot(SongEntity::isUnavailable)
                val eligible = if (settings.autoEnrichOnlineOnly) {
                    val root = settings.downloadTreeUri?.let { runCatching { Paths.get(it).toAbsolutePath().normalize() }.getOrNull() }
                    check(root != null) { "Choose a download folder before using online-only enrichment" }
                    all.filter { song -> song.filePath()?.startsWith(root) == true }
                } else all
                
                var snapshot = newEnrichmentRun(runId, requestedNames, eligible.size, enrichmentRunMutable.value, System.currentTimeMillis())
                enrichmentRunMutable.value = snapshot
                
                var success = 0
                var failed = 0
                eligible.forEachIndexed { _, song ->
                    stateMutable.value = EnrichmentStatus.Processing(song.toSong(), "Fetching metadata...", success, eligible.size, runId)
                    runCatching {
                        val result = fetcher.fetch(
                            input = MetadataInput(
                                title = song.title,
                                artist = song.artist,
                                album = song.album,
                                durationMs = song.durationMs,
                                sourceUrl = song.mediaUri,
                            ),
                            options = categories,
                            customProviders = settings.customMetadataProviders,
                            onProgress = { step ->
                                stateMutable.value = EnrichmentStatus.Processing(song.toSong(), step, success, eligible.size, runId)
                            }
                        )
                        saveResult(song, result)
                        
                        result.sourceAttempts.forEach { attempt ->
                            addLog(attempt.service, attempt.worked, attempt.detail)
                        }
                    }
                        .onSuccess { 
                            success++
                            snapshot = snapshot.copy(completedSongs = success)
                            enrichmentRunMutable.value = snapshot
                        }
                        .onFailure { 
                            if (it is CancellationException) throw it 
                            failed++
                            snapshot = snapshot.copy(failedSongs = failed)
                            enrichmentRunMutable.value = snapshot
                            addLog("Enricher", false, "Failed ${song.title}: ${it.message}")
                        }
                }
                EnrichmentStatus.Completed(success, failed, runId)
            }
            stateMutable.value = outcome.getOrElse { error ->
                if (error is CancellationException) EnrichmentStatus.Idle
                else EnrichmentStatus.Failed(error.message ?: "Metadata enrichment failed")
            }
            enrichmentRunMutable.value = enrichmentRunMutable.value?.copy(
                state = if (stateMutable.value is EnrichmentStatus.Completed) EnrichmentRunState.COMPLETED else EnrichmentRunState.FAILED
            )
            refreshInspector()
        }
    }

    private fun addLog(service: String, worked: Boolean, detail: String) {
        val entry = EnrichmentLogEntry(System.currentTimeMillis(), "[$service] $detail", !worked)
        enrichmentLogsMutable.value = (enrichmentLogsMutable.value + entry).takeLast(100)
    }

    private suspend fun saveResult(song: SongEntity, result: MetadataResult) {
        val previous = metadataCacheDao.get(song.id) ?: MetadataCacheEntity(songId = song.id, enriched = false)
        metadataCacheDao.upsert(
            previous.copy(
                title = result.title ?: previous.title,
                artist = result.artist ?: previous.artist,
                album = result.album ?: previous.album,
                artworkUrl = result.artworkUrl ?: previous.artworkUrl,
                lyrics = result.lyrics ?: previous.lyrics,
                releaseDate = result.releaseDate ?: previous.releaseDate,
                genres = result.genres.joinToString(", ").takeIf { it.isNotBlank() } ?: previous.genres,
                artistImageUrl = result.artistImageUrl ?: previous.artistImageUrl,
                artistImageSource = result.artistImageSource ?: previous.artistImageSource,
                commentsJson = if (result.comments.isNotEmpty()) json.encodeToString(result.comments) else previous.commentsJson,
                sources = (previous.sources.split(',').filter { it.isNotBlank() } + result.sources)
                    .distinct().joinToString(","),
                fetchedAtEpochMs = System.currentTimeMillis(),
                enriched = true,
            ),
        )
        if (result.missingFields.isNotEmpty()) {
            enrichmentRetriesMutable.value += song.id to result.missingFields
        } else {
            enrichmentRetriesMutable.value -= song.id
        }
    }

    override fun retry() {
        lastRequest?.let { enrich(it.first, it.second) }
    }

    override fun cancel() {
        job?.cancel()
        stateMutable.value = EnrichmentStatus.Idle
        fetcher.cancelActiveRequests()
    }

    override fun applyToFiles() {
        if (job?.isActive == true) return
        job = scope.launch {
            val rows = metadataCacheDao.allForBackup().filter { it.enriched }
            var successful = 0
            val failures = mutableListOf<String>()
            rows.forEachIndexed { index, row ->
                runCatching {
                    val source = uriToPath(row.mediaUri)
                    check(source.isRegularFile()) { "Audio file is missing" }
                    val backup = uniqueBackup(source)
                    Files.copy(source, backup, StandardCopyOption.COPY_ATTRIBUTES)
                    try {
                        val audio = AudioFileIO.read(source.toFile())
                        val tag = audio.tagOrCreateAndSetDefault
                        row.title?.takeIf { it.isNotBlank() }?.let { tag.setField(FieldKey.TITLE, it) }
                        row.artist?.takeIf { it.isNotBlank() }?.let { tag.setField(FieldKey.ARTIST, it) }
                        row.album?.takeIf { it.isNotBlank() }?.let { tag.setField(FieldKey.ALBUM, it) }
                        row.genres.takeIf { it.isNotBlank() }?.let { tag.setField(FieldKey.GENRE, it) }
                        row.lyrics?.takeIf { it.isNotBlank() }?.let { tag.setField(FieldKey.LYRICS, it) }
                        row.releaseDate?.take(4)?.toIntOrNull()?.let { tag.setField(FieldKey.YEAR, it.toString()) }
                        AudioFileIO.write(audio)
                        check(source.isRegularFile() && Files.size(source) > 0L) { "Tag writer produced an empty file" }
                        successful++
                    } catch (error: Throwable) {
                        Files.copy(backup, source, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES)
                        throw error
                    }
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    failures += "${row.mediaUri.substringAfterLast('/').substringAfterLast('\\')}: ${error.message ?: "write failed"}"
                }
            }
            stateMutable.value = EnrichmentStatus.Completed(successful, failures.size)
        }
    }

    override fun scanHigherQuality() {
        scope.launch {
            candidatesMutable.value = songDao.getAllActive().map(SongEntity::toSong).filter(Song::needsHigherQuality)
        }
    }

    override fun refreshInspector() {
        scope.launch {
            inspectorMutable.value = songDao.getAllActive().map { song ->
                val cache = metadataCacheDao.get(song.id)
                MetadataInspectorItem(
                    song.toSong(),
                    buildMap {
                        cache?.title?.let { put("Title", it) }
                        cache?.artist?.let { put("Artist", it) }
                        cache?.album?.let { put("Album", it) }
                        cache?.releaseDate?.let { put("Release date", it) }
                        cache?.genres?.takeIf { it.isNotBlank() }?.let { put("Genres", it) }
                        cache?.sources?.takeIf { it.isNotBlank() }?.let { put("Sources", it) }
                        cache?.lyricsOrigin?.let { put("Lyrics origin", it) }
                    },
                )
            }
        }
    }

    override fun skipCurrent() {
        job?.cancel()
    }

    override fun restartEnrichment() {
        retry()
    }

    override suspend fun resetEnrichmentQueue() {
        metadataCacheDao.clear()
        enrichmentRetriesMutable.value = emptyMap()
        enrichmentLogsMutable.value = emptyList()
    }

    override fun dismissEnrichmentRun() {
        stateMutable.value = EnrichmentStatus.Idle
        enrichmentRunMutable.value = enrichmentRunMutable.value?.copy(state = EnrichmentRunState.DISMISSED)
    }

    override fun retryFailedEnrichment() {
        retry()
    }

    private fun uniqueBackup(source: Path): Path {
        val directory = backupDirectory.resolve(System.currentTimeMillis().toString()).also(Path::createDirectories)
        var target = directory.resolve(source.fileName.toString())
        var index = 2
        while (target.exists()) target = directory.resolve("${source.fileName}.$index").also { index++ }
        return target
    }

    override fun close() {
        job?.cancel()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
        scope.cancel()
    }

    internal suspend fun fetchOnlineLyrics(title: String, artist: String, album: String, options: Set<MetadataEnricherOption>): Pair<String, String>? = withContext(Dispatchers.IO) {
        val detailed = fetcher.fetchLyrics(artist, title, enabledOptions = options)
        detailed?.lyrics?.let { it to (detailed.attempts.firstOrNull { it.matched }?.source ?: "Unknown") }
    }

    override fun observeSongsNeedingEnrichment(limit: Int): Flow<List<Song>> = metadataCacheDao.observeSongsNeedingEnrichment(limit)
        .map { it.map(SongEntity::toSong) }
        
    override fun observeEnrichedSongs(limit: Int): Flow<List<Song>> = metadataCacheDao.observeEnrichedSongs(limit)
        .map { it.map(SongEntity::toSong) }
        
    override fun observeCountNeedingEnrichment(): Flow<Int> = metadataCacheDao.observeCountNeedingEnrichment()
    override fun observeCountEnrichedSongs(): Flow<Int> = metadataCacheDao.observeCountEnrichedSongs()

    override fun observeSongsById(ids: Set<Long>): Flow<List<Song>> = metadataCacheDao.observeSongsById(ids)
        .map { it.map(SongEntity::toSong) }

    private companion object {
        val COMMENT_OPTIONS = setOf(
            MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC,
            MetadataEnricherOption.COMMENTS_SOUNDCLOUD,
            MetadataEnricherOption.COMMENTS_LAST_FM,
        )
    }
}

private fun SongEntity.filePath(): Path? = runCatching { uriToPath(mediaUri) }.getOrNull()

private fun uriToPath(value: String): Path = when {
    value.startsWith("file:") -> Paths.get(java.net.URI(value))
    else -> Paths.get(value)
}.toAbsolutePath().normalize()

private fun SongEntity.toSong() = Song(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    trackNumber = trackNumber ?: 0,
    year = year ?: 0,
    artworkUri = artworkUri,
    sourceUri = mediaUri,
    source = SongSource.LOCAL,
    trackGainDb = trackGainDb,
    albumGainDb = albumGainDb,
    mimeType = mimeType.takeIf { it.isNotBlank() },
    sizeBytes = sizeBytes,
    bitrate = bitrate,
    sampleRate = sampleRate,
    discNumber = discNumber ?: 0,
    dateAddedSec = dateAddedSec,
)

private fun Song.needsHigherQuality(): Boolean {
    val extension = sourceUri.substringBefore('?').substringAfterLast('.', "").lowercase()
    val lossless = extension in setOf("flac", "wav", "wave", "alac", "aiff", "aif", "ape") ||
        mimeType.orEmpty().contains("flac", true) || (bitrate ?: 0) >= 700_000
    return !lossless
}

private fun String?.decodeComments(): List<EnrichedComment> = this?.takeIf { it.isNotBlank() }?.let { raw ->
    runCatching { Json { ignoreUnknownKeys = true }.decodeFromString<List<EnrichedComment>>(raw) }.getOrDefault(emptyList())
}.orEmpty()
