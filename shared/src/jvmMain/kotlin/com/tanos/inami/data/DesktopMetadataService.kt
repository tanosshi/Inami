package com.tanos.inami.data

import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.toResult
import com.tanos.inami.data.metadata.decodeComments
import com.tanos.inami.data.metadata.encodeComments
import com.tanos.inami.data.metadata.MetadataSourceAttempt
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.activeTranslationProviders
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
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
    private val libraryMetadataApplier: com.tanos.inami.data.metadata.LibraryMetadataApplier,
    private val metadataCacheDao: MetadataCacheDao,
    private val settings: Flow<AppSettings>,
    private val libraryState: StateFlow<LibraryManagementState>,
    private val backupDirectory: Path,
    private val client: OkHttpClient,
    private val scope: CoroutineScope,
    private val json: Json,
    private val artistSearchService: ArtistSearchService? = null,
) : MetadataService, PlayerCommentsRepository {
    private val fetcher = MetadataFetcher(
        client = client,
        lastFmApiKey = { System.getenv("INAMI_LASTFM_API_KEY") ?: "" },
        artistSearchService = artistSearchService,
    )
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
            val cached = metadataCacheDao.get(song.id)
            if (!force && cached?.commentsJson?.isNotBlank() == true) {
                if (settings.autoTranslateComments && cached.translatedCommentsJson.isNullOrBlank()) {
                    runCatching {
                        translateAndSaveComments(song.id, cached.commentsJson.decodeComments(), settings)
                    }
                }
                return@launch
            }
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
                
                fetcher.fetchSongCommentsIncremental(
                    artist = entity.artist,
                    title = entity.title,
                    sourceUrl = entity.mediaUri,
                    enabledOptions = options,
                ).collect { result ->
                    val previous = metadataCacheDao.get(song.id) ?: MetadataCacheEntity(songId = song.id, enriched = false)
                    val existingComments = previous.commentsJson.decodeComments()
                    
                    val mergedComments = (existingComments + result.comments)
                        .distinctBy { it.user.lowercase() to it.text.lowercase().trim() }
                        .sortedByDescending { it.date }
                    
                    metadataCacheDao.upsert(
                        previous.copy(
                            commentsJson = mergedComments.encodeComments(),
                            sources = (previous.sources.split(',').filter { it.isNotBlank() } + result.attempts.filter { it.worked }.map { it.service })
                                .distinct().joinToString(","),
                            fetchedAtEpochMs = System.currentTimeMillis(),
                        ),
                    )
                }
                if (settings.autoTranslateComments) {
                    val finalCache = metadataCacheDao.get(song.id)
                    val finalComments = finalCache?.commentsJson.decodeComments()
                    if (finalComments.isNotEmpty()) {
                        translateAndSaveComments(song.id, finalComments, settings)
                    }
                }
            }.onFailure { error -> commentsErrors.value += song.id to (error.message ?: "Comments failed") }
            commentsLoading.value -= song.id
        }
    }

    private suspend fun translateAndSaveComments(songId: Long, comments: List<EnrichedComment>, settings: AppSettings) {
        if (comments.isEmpty()) return
        val providers = settings.activeTranslationProviders().filterNot { it == TranslationProvider.MUSIXMATCH }
        if (providers.isEmpty()) return
        val target = settings.translationTargetLanguage.ifBlank { "en" }
        val translated = comments.chunked(COMMENT_TRANSLATION_BATCH_SIZE).flatMap { batch ->
            val translatedLines = fetcher.translateLyrics(
                lines = batch.map { it.text },
                targetLang = target,
                sourceLangHint = null,
                providers = providers,
                track = null,
            )?.lines
            applyCommentTranslations(batch, translatedLines)
        }
        if (translated.map { it.text.trim() } != comments.map { it.text.trim() }) {
            metadataCacheDao.updateCommentTranslation(
                songId,
                json.encodeToString(translated),
                target,
            )
        }
    }

    private fun applyCommentTranslations(
        comments: List<EnrichedComment>,
        translatedLines: List<String>?,
    ): List<EnrichedComment> {
        if (translatedLines == null || translatedLines.size != comments.size) return comments
        return comments.mapIndexed { index, comment ->
            val translated = translatedLines[index].trim()
            if (translated.isBlank() || translated == comment.text.trim()) {
                comment
            } else {
                comment.copy(text = translated)
            }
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
                    all.filter { song -> song.mediaUri.isOnlineMediaUri() }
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
                        saveResult(song, result, settings)
                        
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

    private suspend fun saveResult(song: SongEntity, result: MetadataResult, settings: AppSettings) {
        val previous = metadataCacheDao.get(song.id) ?: MetadataCacheEntity(songId = song.id, enriched = false)
        val commentsChanged = if (result.comments.isNotEmpty()) {
            result.comments != previous.commentsJson.decodeComments()
        } else false
        metadataCacheDao.upsert(
            com.tanos.inami.data.metadata.mergeEnrichedMetadata(song.id, previous, result),
        )
        libraryMetadataApplier.apply(song.id, result)
        if (commentsChanged && settings.autoTranslateComments && result.comments.isNotEmpty()) {
            runCatching {
                translateAndSaveComments(song.id, result.comments, settings)
            }
        }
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
                    val song = checkNotNull(songDao.getById(row.songId)) { "Track not found" }
                    val metadata = checkNotNull(metadataCacheDao.get(row.songId)).toResult()
                    stateMutable.value = EnrichmentStatus.Processing(song.toSong(), "Applying metadata...", index, rows.size)
                    if (song.mediaUri.isOnlineMediaUri()) {
                        libraryMetadataApplier.apply(song.id, metadata)
                        successful++
                        return@runCatching
                    }
                    val request = enrichedTagEditRequest(song.toSong(), metadata, null)
                    val source = uriToPath(row.mediaUri)
                    check(source.isRegularFile()) { "Audio file is missing" }
                    val backup = uniqueBackup(source)
                    Files.copy(source, backup, StandardCopyOption.COPY_ATTRIBUTES)
                    try {
                        val audio = AudioFileIO.read(source.toFile())
                        val tag = audio.tagOrCreateAndSetDefault
                        request.newTitle?.let { tag.setField(FieldKey.TITLE, it) }
                        request.newArtist?.let { tag.setField(FieldKey.ARTIST, it) }
                        request.newAlbum?.let { tag.setField(FieldKey.ALBUM, it) }
                        request.newGenre?.let { tag.setField(FieldKey.GENRE, it) }
                        request.newLyrics?.let { tag.setField(FieldKey.LYRICS, it) }
                        request.newYear?.let { tag.setField(FieldKey.YEAR, it.toString()) }
                        request.newTrackNumber?.let { tag.setField(FieldKey.TRACK, it.toString()) }
                        metadata.artworkUrl?.takeIf(String::isNotBlank)?.let { url ->
                            val artwork = readArtwork(url)
                            tag.deleteArtworkField()
                            tag.setField(artwork)
                        }
                        AudioFileIO.write(audio)
                        check(source.isRegularFile() && Files.size(source) > 0L) { "Tag writer produced an empty file" }
                        libraryMetadataApplier.apply(song.id, metadata)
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
            failures.forEach { addLog("Metadata applier", false, it) }
            stateMutable.value = EnrichmentStatus.Completed(successful, failures.size)
            refreshInspector()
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

    private fun readArtwork(url: String): org.jaudiotagger.tag.images.Artwork {
        if (!url.isOnlineMediaUri()) {
            return org.jaudiotagger.tag.images.ArtworkFactory.createArtworkFromFile(uriToPath(url).toFile())
        }
        val request = okhttp3.Request.Builder().url(url).build()
        return client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "Artwork download failed: HTTP ${response.code}" }
            val body = checkNotNull(response.body) { "Artwork download was empty" }
            val maximumBytes = 8 * 1024 * 1024
            val bytes = body.byteStream().readNBytes(maximumBytes + 1)
            check(bytes.isNotEmpty() && bytes.size <= maximumBytes) { "Artwork must be between 1 byte and 8 MB" }
            val suffix = if (body.contentType()?.subtype == "png") ".png" else ".jpg"
            val temporary = Files.createTempFile(backupDirectory, "artwork-", suffix)
            try {
                Files.write(temporary, bytes)
                org.jaudiotagger.tag.images.ArtworkFactory.createArtworkFromFile(temporary.toFile())
            } finally {
                Files.deleteIfExists(temporary)
            }
        }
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

    override suspend fun fetchComments(
        songId: Long?,
        artist: String,
        title: String,
        sourceUrl: String?,
    ): List<EnrichedComment> = withContext(Dispatchers.IO) {
        val options = settings.first().metadataEnricherOptions intersect COMMENT_OPTIONS
        if (options.isEmpty()) return@withContext emptyList()
        
        var latestResult = emptyList<EnrichedComment>()
        fetcher.fetchSongCommentsIncremental(artist, title, sourceUrl, options).collect { result ->
            latestResult = result.comments
        }
        latestResult
    }


    override fun fetchCommentsIncremental(
        artist: String,
        title: String,
        sourceUrl: String?,
        enabledOptions: Set<MetadataEnricherOption>?,
    ): Flow<CommunityCommentsFetchResult> {
        val options = enabledOptions ?: runCatching { 
            kotlinx.coroutines.runBlocking { settings.first().metadataEnricherOptions } 
        }.getOrDefault(emptySet())
        val filtered = options intersect COMMENT_OPTIONS
        if (filtered.isEmpty()) return flowOf()
        return fetcher.fetchSongCommentsIncremental(artist, title, sourceUrl, filtered)
    }

    private companion object {
        val COMMENT_OPTIONS = setOf(
            MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC,
            MetadataEnricherOption.COMMENTS_SOUNDCLOUD,
            MetadataEnricherOption.COMMENTS_LAST_FM,
        )
        const val COMMENT_TRANSLATION_BATCH_SIZE = 20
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
    source = if (mediaUri.isOnlineMediaUri()) SongSource.STREAM else SongSource.LOCAL,
    streamSourceUrl = mediaUri.takeIf(String::isOnlineMediaUri),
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
