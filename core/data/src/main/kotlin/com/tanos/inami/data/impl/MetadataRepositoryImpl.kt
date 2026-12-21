package com.tanos.inami.data.impl

import com.tanos.inami.common.LocalBackend
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import coil3.ImageLoader
import coil3.request.ImageRequest
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.deviceLanguageCode
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.EnrichmentCategoryProgress
import com.tanos.inami.data.EnrichmentRunCodec
import com.tanos.inami.data.EnrichmentRunSnapshot
import com.tanos.inami.data.EnrichmentRunState
import com.tanos.inami.data.newEnrichmentRun
import com.tanos.inami.data.EnrichmentLogEntry
import com.tanos.inami.data.LyricsExportSummary
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MetadataInspectorSummary
import com.tanos.inami.data.SkipEnrichmentException
import com.tanos.inami.data.internal.LrcParser
import com.tanos.inami.data.internal.applyCommentTranslations
import com.tanos.inami.data.internal.commentTranslationLines
import com.tanos.inami.data.internal.resolveTargetLanguage
import com.tanos.inami.data.metadata.MusicBrainzRateLimiter
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.data.scan.LocalLyricsWriter
import com.tanos.inami.data.scan.LyricsExportFile
import com.tanos.inami.data.scan.LyricsWriteOutcome
import com.tanos.inami.data.metadata.BatchMetadataWorker
import com.tanos.inami.data.metadata.MetadataDiff
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.CommentProvider
import com.tanos.inami.data.CommunityCommentsFetchResult
import com.tanos.inami.data.metadata.CommentsFetchException
import com.tanos.inami.data.metadata.decodeComments
import com.tanos.inami.data.metadata.diffFrom
import com.tanos.inami.data.metadata.encodeComments
import com.tanos.inami.data.metadata.toEntity
import com.tanos.inami.data.metadata.toResult
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataInspectorSummaryEntity
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.ProviderCommentsDao
import com.tanos.inami.database.ProviderCommentsEntity
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.metadata.fetchers.CommunityCommentsFetcher
import kotlinx.coroutines.CoroutineScope
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.Song
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.activeTranslationProviders
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import javax.inject.Inject
import javax.inject.Singleton
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject

@Singleton
internal class MetadataRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fetcher: MetadataFetcher,
    private val rateLimiter: MusicBrainzRateLimiter,
    private val dao: MetadataCacheDao,
    private val genreDao: GenreDao,
    private val genreCurator: com.tanos.inami.data.GenreCurator,
    private val providerCommentsDao: ProviderCommentsDao,
    private val songDao: com.tanos.inami.database.SongDao,
    private val artistDao: com.tanos.inami.database.ArtistDao,
    private val albumDao: com.tanos.inami.database.AlbumDao,
    private val imageLoader: ImageLoader,
    private val fetchedImages: com.tanos.inami.data.metadata.FetchedImageStore,
    private val localLyricsWriter: LocalLyricsWriter,
    private val settingsRepository: com.tanos.inami.data.SettingsRepository,
    @param:LocalBackend private val lyricsRepository: LyricsRepository,
    private val lyricsIndexController: LyricsIndexController,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope appScope: CoroutineScope,
) : MetadataRepository {

    private data class CommentRequestKey(
        val songId: Long?,
        val artist: String,
        val title: String,
        val sourceUrl: String?,
        val options: Set<MetadataEnricherOption>,
        val customProviders: List<CustomMetadataProvider>,
        val targetLanguage: String?,
    )

    private val commentFetches = CommentFetchCoalescer<CommentRequestKey>(appScope, ioDispatcher)

    override fun metadataInspectorSummaries(): Flow<PagingData<MetadataInspectorSummary>> =
        Pager(
            config = PagingConfig(
                pageSize = INSPECTOR_PAGE_SIZE,
                initialLoadSize = INSPECTOR_PAGE_SIZE * 2,
                prefetchDistance = INSPECTOR_PREFETCH_DISTANCE,
                enablePlaceholders = true,
            ),
            pagingSourceFactory = dao::inspectorPagingSource,
        ).flow.map { paging -> paging.map(MetadataInspectorSummaryEntity::toInspectorSummary) }

    override suspend fun cachedMetadata(songId: Long): MetadataResult? =
        withContext(ioDispatcher) { dao.get(songId)?.toResult() }

    private val _enrichmentStatus = MutableStateFlow<EnrichmentStatus>(EnrichmentStatus.Idle)
    private val _enrichmentRun = MutableStateFlow<EnrichmentRunSnapshot?>(null)
    private val _enrichmentLogs = MutableStateFlow<List<EnrichmentLogEntry>>(emptyList())
    private val _enrichmentRetries = MutableStateFlow<Map<Long, List<String>>>(emptyMap())
    private val diagnosticsPrefs = context.getSharedPreferences(DIAGNOSTICS_PREFS, Context.MODE_PRIVATE)
    private var currentEnrichJob: Job? = null
    private val skipRequested = AtomicBoolean(false)
    private var activeEnrichmentCategories: Set<CustomProviderCategory>? = null

    init {
        restoreEnrichmentDiagnostics()
    }

    override suspend fun enrich(
        songId: Long,
        input: MetadataInput,
        batchCompleted: Int,
        batchTotal: Int,
        options: Set<MetadataEnricherOption>,
        customProviderCategories: Set<CustomProviderCategory>?,
        onProgress: (Song, String) -> Unit,
    ): Pair<MetadataResult, List<MetadataDiff>> =
        enrichSong(songId, input, batchCompleted, batchTotal, options, customProviderCategories, onProgress, tracked = true)

    override suspend fun enrichQuietly(
        songId: Long,
        input: MetadataInput,
        options: Set<MetadataEnricherOption>,
        customProviderCategories: Set<CustomProviderCategory>?,
    ) {
        enrichSong(songId, input, 0, 0, options, customProviderCategories, { _, _ -> }, tracked = false)
    }

    /** Untracked runs (other features' background work) stay out of the enrichment status, stop and skip. */
    private suspend fun enrichSong(
        songId: Long,
        input: MetadataInput,
        batchCompleted: Int,
        batchTotal: Int,
        options: Set<MetadataEnricherOption>,
        customProviderCategories: Set<CustomProviderCategory>?,
        onProgress: (Song, String) -> Unit,
        tracked: Boolean,
    ): Pair<MetadataResult, List<MetadataDiff>> = withContext(ioDispatcher) {
        if (tracked) {
            skipRequested.set(false)
            currentEnrichJob = coroutineContext[Job]
        }
        val song = songDao.getById(songId)?.toSong()
        try {
            if (MetadataEnricherOption.TAGS_MUSICBRAINZ in options ||
                MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA in options
            ) {
                rateLimiter.awaitSlot()
            }
            val existing = dao.get(songId)
            val existingResult = existing?.toResult()?.copy(
                commentGroups = providerCommentGroups(providerCommentsDao.getForSong(songId)),
            )
            val appSettings = settingsRepository.observeSettings().first()
            val customProviders = appSettings.customMetadataProviders
                .filter { customProviderCategories == null || it.category in customProviderCategories }
            val reportProgress: (String) -> Unit = { step ->
                if (tracked && skipRequested.getAndSet(false)) throw SkipEnrichmentException()
                if (tracked && song != null && isActive) {
                    _enrichmentStatus.value = EnrichmentStatus.Processing(
                        song = song,
                        step = step,
                        completed = batchCompleted,
                        total = batchTotal,
                        runId = _enrichmentRun.value?.runId,
                        failedCategories = _enrichmentRun.value?.warningCount ?: 0,
                    )
                    onProgress(song, step)
                }
            }
            val result = fetchMetadataWithPrimaryArtistRetry(
                input = input,
                existing = existingResult,
                onRetry = { retryLabel ->
                    reportProgress("Retrying failed sources with $retryLabel...")
                },
            ) { retryInput, retryExisting ->
                fetcher.fetch(retryInput, retryExisting, options, customProviders, reportProgress)
            }

            val existingLocalLyrics = existing?.lyrics
                ?.takeIf { existing.lyricsOrigin == "LOCAL" && it.isNotBlank() }
            val existingLocalIsSynced = LrcParser.parse(existingLocalLyrics) is Lyrics.Synced
            val fetchedIsSynced = LrcParser.parse(result.lyrics) is Lyrics.Synced
            val keepLocalLyrics = existingLocalLyrics != null && (existingLocalIsSynced || !fetchedIsSynced)
            val finalResult = if (keepLocalLyrics) result.copy(lyrics = existing.lyrics) else result
            val lyricsChanged = finalResult.lyrics != existing?.lyrics

            dao.upsert(
                com.tanos.inami.data.metadata.mergeEnrichedMetadata(songId, existing, finalResult).let { cached ->
                    if (keepLocalLyrics) cached.copy(lyricsOrigin = "LOCAL") else cached
                },
            )
            if (lyricsChanged && !finalResult.lyrics.isNullOrBlank()) {
                runCatching { lyricsIndexController.onLyricsChanged(songId) }
            }
            val localCover = fetchedImages.keep(finalResult.artworkUrl)
            applyEnrichedLibraryMetadata(
                songId,
                finalResult.copy(artworkUrl = localCover, artistImageUrl = fetchedImages.keep(finalResult.artistImageUrl)),
            )
            persistProviderComments(songId, finalResult.commentGroups)
            persistEnrichmentTranslations(songId, input, finalResult, appSettings)
            attachFetchedArtwork(songId, localCover)
            finalResult to finalResult.diffFrom(input)
        } finally {
            if (tracked) {
                if (currentCoroutineContext().isActive) {
                    _enrichmentStatus.value = EnrichmentStatus.Idle
                }
                currentEnrichJob = null
            }
        }
    }

    private suspend fun applyEnrichedLibraryMetadata(songId: Long, result: MetadataResult) {
        com.tanos.inami.data.metadata.LibraryMetadataApplier(songDao, artistDao, albumDao, genreDao, genreCurator::tag)
            .apply(songId, result, keepExistingArtwork = true)
    }

    // Grids bind songs/albums.artworkUri, not the metadata cache: copy fetched covers onto rows without art.
    private suspend fun attachFetchedArtwork(songId: Long, artworkUrl: String?) {
        if (artworkUrl.isNullOrBlank()) return
        val row = songDao.getById(songId) ?: return
        // An online library song starts with its upload's thumbnail, a stand-in the real cover replaces.
        val standIn = row.artworkUri.takeIf { com.tanos.inami.common.LibraryStreams.isStream(row.mediaUri) }
        if (row.artworkUri.isNullOrBlank() || standIn != null) {
            songDao.update(row.copy(artworkUri = artworkUrl))
        }
        val albumId = row.albumId ?: return
        val album = albumDao.observeById(albumId).first() ?: return
        if (album.artworkUri.isNullOrBlank() || (standIn != null && album.artworkUri == standIn)) {
            albumDao.updateArtwork(albumId, artworkUrl)
        }
    }

    override fun observe(songId: Long): Flow<MetadataResult?> =
        dao.observe(songId).map { it?.toResult() }

    override suspend fun isEnriched(songId: Long): Boolean =
        withContext(ioDispatcher) { dao.isEnriched(songId) }

    override suspend fun fetchComments(
        songId: Long?,
        artist: String,
        title: String,
        sourceUrl: String?,
        forceRefresh: Boolean,
        onPartial: (suspend (List<EnrichedComment>) -> Unit)?,
    ): List<EnrichedComment> =
        withContext(ioDispatcher) {
            val settings = settingsRepository.observeSettings().first()
            val commentOptions = settings.metadataEnricherOptions
                .filterTo(mutableSetOf()) { it.name.startsWith("COMMENTS_") }
            val customProviders = settings.customMetadataProviders
                .filter { it.enabled && it.category == CustomProviderCategory.COMMENTS }
            if (commentOptions.isEmpty() && customProviders.isEmpty()) return@withContext emptyList()

            val targetLanguage = resolveTargetLanguage(
                settings.translationTargetLanguage,
                deviceLanguageCode(context),
            )
            if (settings.autoTranslateComments && songId != null) {
                val cachedTranslation = dao.get(songId)
                if (cachedTranslation?.translatedCommentsLang == targetLanguage) {
                    cachedTranslation.translatedCommentsJson?.decodeComments()
                        ?.takeUnless { it.missingYouTubeAvatars() }
                        ?.let { return@withContext it }
                }
            }

            val cached = songId?.let { providerCommentsDao.getForSong(it) }.orEmpty()
            preferredProviderComments(
                rows = cached,
                enabledOptions = commentOptions,
                customEnabled = customProviders.isNotEmpty(),
            )?.let { comments ->
                return@withContext translateCommentsAndPersist(songId, comments, settings, targetLanguage)
            }

            val key = CommentRequestKey(
                songId = songId,
                artist = artist.trim().lowercase(),
                title = title.trim().lowercase(),
                sourceUrl = sourceUrl,
                options = commentOptions,
                customProviders = customProviders,
                targetLanguage = targetLanguage.takeIf { settings.autoTranslateComments },
            )
            // Untranslated partials would flash before the translated list replaces them.
            val partials = onPartial.takeUnless { settings.autoTranslateComments }
            commentFetches.fetch(key, forceRefresh, partials) { publish ->
                fetchCommentsFromNetwork(songId, artist, title, sourceUrl, commentOptions, customProviders, settings, targetLanguage, publish)
            }
        }

    private suspend fun fetchCommentsFromNetwork(
        songId: Long?,
        artist: String,
        title: String,
        sourceUrl: String?,
        commentOptions: Set<MetadataEnricherOption>,
        customProviders: List<CustomMetadataProvider>,
        settings: AppSettings,
        targetLanguage: String,
        publish: (List<EnrichedComment>) -> Unit,
    ): List<EnrichedComment> = coroutineScope {
        val custom = async {
            customProviders
                .flatMap { provider ->
                    fetcher.testCustomProvider(
                        provider,
                        MetadataInput(title = title, artist = artist, album = "", sourceUrl = sourceUrl),
                    ).comments
                }
                .distinctBy { comment ->
                    Triple(comment.user.trim().lowercase(), comment.text.trim().lowercase(), comment.streamPositionMs)
                }
        }
        val result = commentOptions.takeIf { it.isNotEmpty() }?.let {
            fetcher.fetchSongCommentsResult(
                artist,
                title,
                sourceUrl,
                it,
                commentTarget = CommunityCommentsFetcher.FIRST_PAGE_TARGET,
                onProgress = { progress -> publish(progress.comments) },
            )
        }
        val customComments = custom.await()
        if (result?.completed != true && customComments.isEmpty()) {
            throw CommentsFetchException("The selected comment sources returned no comments")
        }
        val groups = if (customComments.isEmpty()) {
            result?.providerComments.orEmpty()
        } else {
            result?.providerComments.orEmpty() + (CommentProvider.CUSTOM to customComments)
        }
        if (songId != null) persistProviderComments(songId, groups)
        val comments = (result?.comments.orEmpty() + customComments).distinctBy { comment ->
            Triple(comment.user.trim().lowercase(), comment.text.trim().lowercase(), comment.streamPositionMs)
        }
        translateCommentsAndPersist(songId, comments, settings, targetLanguage)
    }

    override fun fetchCommentsIncremental(
        artist: String,
        title: String,
        sourceUrl: String?,
        enabledOptions: Set<MetadataEnricherOption>?,
    ): Flow<CommunityCommentsFetchResult> {
        val options = enabledOptions ?: return flowOf()
        return fetcher.fetchSongCommentsIncremental(artist, title, sourceUrl, options)
    }

    override suspend fun fetchMoreComments(
        songId: Long?,
        artist: String,
        title: String,
        sourceUrl: String?,
    ): List<EnrichedComment> = withContext(ioDispatcher) {
        val settings = settingsRepository.observeSettings().first()
        val commentOptions = settings.metadataEnricherOptions
            .filterTo(mutableSetOf()) { it.name.startsWith("COMMENTS_") }
        val result = fetcher.fetchMoreComments(artist, title, sourceUrl, commentOptions)
        if (result.comments.isEmpty()) return@withContext emptyList()

        val deduped = result.comments.distinctBy { comment ->
            Triple(comment.user.trim().lowercase(), comment.text.trim().lowercase(), comment.streamPositionMs)
        }
        if (songId != null && result.providerComments.isNotEmpty()) {
            val groups = providerCommentGroups(providerCommentsDao.getForSong(songId)).toMutableMap()
            result.providerComments.forEach { (provider, comments) ->
                groups[provider] = (groups[provider].orEmpty() + comments).distinctBy { comment ->
                    Triple(comment.user.trim().lowercase(), comment.text.trim().lowercase(), comment.streamPositionMs)
                }
            }
            persistProviderComments(songId, groups)
        }
        val translated = translateCommentsIfEnabled(deduped, settings)
        if (songId != null && settings.autoTranslateComments) {
            val targetLanguage = resolveTargetLanguage(
                settings.translationTargetLanguage,
                deviceLanguageCode(context),
            )
            val cached = dao.get(songId)
            if (cached?.translatedCommentsLang == targetLanguage && cached.translatedCommentsJson != null) {
                val merged = (cached.translatedCommentsJson.decodeComments() + translated)
                    .distinctBy { comment ->
                        Triple(comment.user.trim().lowercase(), comment.text.trim().lowercase(), comment.streamPositionMs)
                    }
                dao.updateCommentTranslation(songId, merged.encodeComments(), targetLanguage)
            }
        }
        translated
    }

    override suspend fun fetchArtistComments(name: String): List<EnrichedComment> =
        withContext(ioDispatcher) {
            val settings = settingsRepository.observeSettings().first()
            translateCommentsIfEnabled(fetcher.fetchArtistComments(name), settings)
        }

    private suspend fun translateCommentsAndPersist(
        songId: Long?,
        comments: List<EnrichedComment>,
        settings: AppSettings,
        targetLanguage: String,
    ): List<EnrichedComment> {
        val translated = translateCommentsIfEnabled(comments, settings)
        if (songId != null && translated.map(EnrichedComment::text) != comments.map(EnrichedComment::text)) {
            dao.updateCommentTranslation(songId, translated.encodeComments(), targetLanguage)
        }
        return translated
    }

    private suspend fun translateCommentsIfEnabled(
        comments: List<EnrichedComment>,
        settings: AppSettings,
    ): List<EnrichedComment> {
        if (!settings.autoTranslateComments || comments.isEmpty()) return comments
        val providers = settings.activeTranslationProviders().filterNot { it == TranslationProvider.MUSIXMATCH }
        if (providers.isEmpty()) return comments
        val targetLanguage = resolveTargetLanguage(
            settings.translationTargetLanguage,
            deviceLanguageCode(context),
        )
        return comments.chunked(COMMENT_TRANSLATION_BATCH_SIZE).flatMap { batch ->
            val translated = fetcher.translateLyrics(
                lines = commentTranslationLines(batch),
                targetLang = targetLanguage,
                sourceLangHint = null,
                providers = providers,
                track = null,
            )?.lines
            applyCommentTranslations(batch, translated)
        }
    }

    private suspend fun persistEnrichmentTranslations(
        songId: Long,
        input: MetadataInput,
        result: MetadataResult,
        settings: AppSettings,
    ) {
        val providers = settings.activeTranslationProviders()
        if (settings.autoSaveTranslations && !result.lyrics.isNullOrBlank() && providers.isNotEmpty()) {
            val startedAt = System.nanoTime()
            lyricsRepository.translate(songId, input.title, input.artist)
            println("InamiMetadataTiming ${input.artist} - ${input.title} translate=${(System.nanoTime() - startedAt) / 1_000_000L}ms")
        }
        if (settings.autoTranslateComments && result.comments.isNotEmpty()) {
            val targetLanguage = resolveTargetLanguage(
                settings.translationTargetLanguage,
                deviceLanguageCode(context),
            )
            translateCommentsAndPersist(songId, result.comments, settings, targetLanguage)
        }
    }

    override fun triggerEnrichment() {
        activeEnrichmentCategories = null
        val runId = BatchMetadataWorker.enqueue(context, manualRun = true)
        _enrichmentStatus.value = EnrichmentStatus.Waiting("Queued", System.currentTimeMillis(), runId)
    }

    private fun EnrichmentRunSnapshot.toRestoredStatus(): EnrichmentStatus = when (state) {
        EnrichmentRunState.RUNNING,
        EnrichmentRunState.WAITING,
        -> EnrichmentStatus.Waiting("Restoring enrichment run", updatedAtMillis, runId)
        EnrichmentRunState.PAUSED -> EnrichmentStatus.Paused("Paused by you", runId)
        EnrichmentRunState.COMPLETED,
        EnrichmentRunState.COMPLETED_WITH_WARNINGS,
        -> EnrichmentStatus.Completed(completedSongs, failedSongs, runId)
        EnrichmentRunState.FAILED -> EnrichmentStatus.Failed(
            message = "Metadata enrichment stopped with failures",
            runId = runId,
            failedCount = failedSongs.coerceAtLeast(warningCount),
        )
        EnrichmentRunState.CANCELLED -> EnrichmentStatus.Paused("Stopped before it finished", runId)
        EnrichmentRunState.SUPERSEDED,
        EnrichmentRunState.DISMISSED,
        -> EnrichmentStatus.Idle
    }

    override suspend fun startCategoryEnrichment(categories: Set<CustomProviderCategory>) =
        withContext(ioDispatcher) {
            if (categories.isEmpty()) return@withContext
            androidx.work.WorkManager.getInstance(context)
                .cancelUniqueWork(com.tanos.inami.common.InamiConstants.WORK_ENRICHMENT)
            currentEnrichJob?.cancel()
            activeEnrichmentCategories = categories
            dao.markAllNeedsEnrichment()
            val runId = BatchMetadataWorker.enqueue(context, manualRun = true, categories = categories)
            _enrichmentStatus.value = EnrichmentStatus.Waiting(
                "Preparing selected categories",
                System.currentTimeMillis(),
                runId,
            )
        }

    private suspend fun persistProviderComments(
        songId: Long,
        groups: Map<CommentProvider, List<EnrichedComment>>,
    ) {
        if (groups.isEmpty()) return
        val fetchedAt = System.currentTimeMillis()
        providerCommentsDao.replaceForSong(
            songId,
            groups.map { (provider, comments) ->
                ProviderCommentsEntity(
                    songId = songId,
                    provider = provider.name,
                    commentsJson = comments.encodeComments() ?: "[]",
                    fetchedAtEpochMs = fetchedAt,
                )
            },
        )
    }

    private fun preferredProviderComments(
        rows: List<ProviderCommentsEntity>,
        enabledOptions: Set<MetadataEnricherOption>,
        customEnabled: Boolean,
    ): List<EnrichedComment>? {
        val groups = providerCommentGroups(rows)
        val enabledProviders = buildList {
            if (MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC in enabledOptions) add(CommentProvider.YOUTUBE)
            if (MetadataEnricherOption.COMMENTS_SOUNDCLOUD in enabledOptions) add(CommentProvider.SOUNDCLOUD)
            if (MetadataEnricherOption.COMMENTS_LAST_FM in enabledOptions) add(CommentProvider.LAST_FM)
            if (customEnabled) add(CommentProvider.CUSTOM)
        }
        return enabledProviders
            .firstNotNullOfOrNull { provider ->
                groups[provider]?.takeIf { it.isNotEmpty() && !it.missingYouTubeAvatars() }
            }
    }

    /** Cached before avatars were read from `author.avatarThumbnailUrl`; refetch once to fill them. */
    private fun List<EnrichedComment>.missingYouTubeAvatars(): Boolean {
        val youtube = filter { it.provider == YOUTUBE_COMMENT_PROVIDER }
        return youtube.isNotEmpty() && youtube.all { it.profile.isBlank() }
    }

    private fun providerCommentGroups(
        rows: List<ProviderCommentsEntity>,
    ): Map<CommentProvider, List<EnrichedComment>> = rows.mapNotNull { row ->
        val provider = runCatching { CommentProvider.valueOf(row.provider) }.getOrNull() ?: return@mapNotNull null
        provider to row.commentsJson.decodeComments()
    }.toMap()

    override fun observeCountNeedingEnrichment(): Flow<Int> =
        dao.observeCountNeedingEnrichment()

    override fun observeCountEnrichedSongs(): Flow<Int> =
        dao.observeCountEnrichedSongs()

    override fun observeSongsNeedingEnrichment(limit: Int): Flow<List<Song>> =
        dao.observeSongsNeedingEnrichment(limit).map { entities -> entities.map { it.toSong() } }

    override fun observeEnrichedSongs(limit: Int): Flow<List<Song>> =
        dao.observeEnrichedSongs(limit).map { entities -> entities.map { it.toSong() } }

    override fun observeSongsById(ids: Set<Long>): Flow<List<Song>> =
        dao.observeSongsById(ids).map { entities -> entities.map { it.toSong() } }

    override fun observeEnrichmentStatus(): Flow<EnrichmentStatus> =
        _enrichmentStatus.asStateFlow()

    override fun observeEnrichmentRun(): Flow<EnrichmentRunSnapshot?> =
        _enrichmentRun.asStateFlow()

    override fun startEnrichmentRun(runId: String, requestedCategories: Set<String>, totalSongs: Int) {
        synchronized(diagnosticsPrefs) {
            val current = _enrichmentRun.value
            val snapshot = if (current?.runId == runId) {
                current.copy(
                    state = EnrichmentRunState.RUNNING,
                    requestedCategories = requestedCategories,
                    totalSongs = totalSongs,
                    updatedAtMillis = System.currentTimeMillis(),
                )
            } else {
                newEnrichmentRun(
                    runId = runId,
                    requestedCategories = requestedCategories,
                    totalSongs = totalSongs,
                    previous = current,
                    nowMillis = System.currentTimeMillis(),
                )
            }
            setEnrichmentRun(snapshot)
        }
    }

    override fun updateEnrichmentCategory(runId: String, progress: EnrichmentCategoryProgress) {
        synchronized(diagnosticsPrefs) {
            val current = _enrichmentRun.value?.takeIf { it.runId == runId } ?: return
            setEnrichmentRun(current.updateCategory(progress))
        }
    }

    override fun finishEnrichmentRun(
        runId: String,
        state: EnrichmentRunState,
        completedSongs: Int,
        failedSongs: Int,
    ) {
        synchronized(diagnosticsPrefs) {
            val current = _enrichmentRun.value?.takeIf { it.runId == runId } ?: return
            // The worker reports CANCELLED as it unwinds; a pause or stop the user already chose wins.
            val userEnded = current.state == EnrichmentRunState.PAUSED || current.state == EnrichmentRunState.DISMISSED
            setEnrichmentRun(
                current.copy(
                    state = if (state == EnrichmentRunState.CANCELLED && userEnded) current.state else state,
                    completedSongs = completedSongs,
                    failedSongs = failedSongs,
                    updatedAtMillis = System.currentTimeMillis(),
                    currentSongId = null,
                    currentSongTitle = null,
                    currentCategory = null,
                ),
            )
        }
    }

    override fun dismissEnrichmentRun() {
        synchronized(diagnosticsPrefs) {
            val current = _enrichmentRun.value ?: return
            setEnrichmentRun(
                current.copy(
                    state = EnrichmentRunState.DISMISSED,
                    updatedAtMillis = System.currentTimeMillis(),
                ),
            )
        }
        _enrichmentStatus.update { status ->
            if (status is EnrichmentStatus.Processing || status is EnrichmentStatus.Waiting) status else EnrichmentStatus.Idle
        }
    }

    override fun skipCurrent() {
        skipRequested.set(true)
        fetcher.cancelActiveRequests()
    }

    override fun stopEnrichment() {
        androidx.work.WorkManager.getInstance(context)
            .cancelUniqueWork(com.tanos.inami.common.InamiConstants.WORK_ENRICHMENT)
        currentEnrichJob?.cancel()
        val current = _enrichmentRun.value
        if (current != null) {
            setEnrichmentRun(current.copy(state = EnrichmentRunState.PAUSED, updatedAtMillis = System.currentTimeMillis()))
        }
        _enrichmentStatus.value = EnrichmentStatus.Paused(runId = current?.runId)
    }

    override fun endEnrichment() {
        androidx.work.WorkManager.getInstance(context)
            .cancelUniqueWork(com.tanos.inami.common.InamiConstants.WORK_ENRICHMENT)
        currentEnrichJob?.cancel()
        activeEnrichmentCategories = null
        synchronized(diagnosticsPrefs) {
            _enrichmentRun.value?.let { current ->
                setEnrichmentRun(
                    current.copy(
                        state = EnrichmentRunState.DISMISSED,
                        updatedAtMillis = System.currentTimeMillis(),
                        currentSongId = null,
                        currentSongTitle = null,
                        currentCategory = null,
                    ),
                )
            }
        }
        _enrichmentStatus.value = EnrichmentStatus.Idle
    }

    override fun restartEnrichment() {
        androidx.work.WorkManager.getInstance(context).cancelUniqueWork(com.tanos.inami.common.InamiConstants.WORK_ENRICHMENT)
        val runId = BatchMetadataWorker.enqueue(
            context,
            manualRun = true,
            categories = activeEnrichmentCategories,
        )
        _enrichmentStatus.value = EnrichmentStatus.Waiting(
            "Restarting queue",
            System.currentTimeMillis(),
            runId,
        )
    }

    override suspend fun resetEnrichmentQueue() = withContext(ioDispatcher) {
        androidx.work.WorkManager.getInstance(context)
            .cancelUniqueWork(com.tanos.inami.common.InamiConstants.WORK_ENRICHMENT)
        currentEnrichJob?.cancel()
        activeEnrichmentCategories = null
        dao.markAllNeedsEnrichment()
        val runId = BatchMetadataWorker.enqueue(context, manualRun = true)
        _enrichmentStatus.value = EnrichmentStatus.Waiting(
            "Restarting queue",
            System.currentTimeMillis(),
            runId,
        )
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
        _enrichmentStatus.value = EnrichmentStatus.Waiting("Retrying failed songs", System.currentTimeMillis())
        BatchMetadataWorker.enqueue(context, manualRun = true)
    }

    override suspend fun exportCachedSyncedLyrics(
        destinationTreeUri: String,
    ): LyricsExportSummary = withContext(ioDispatcher) {
        val synced = dao.cachedLyricsForExport().filter { row ->
            LrcParser.parse(row.lyrics) is Lyrics.Synced
        }
        val namedLyrics = coroutineScope {
            val permits = Semaphore(MAX_PARALLEL_FILE_NAME_QUERIES)
            synced.map { row ->
                async {
                    val sourceFileName = permits.withPermit {
                        sourceFileName(row.mediaUri)
                    } ?: row.displayName
                    row to File(sourceFileName).nameWithoutExtension.ifBlank { "lyrics-${row.songId}" }
                }
            }.awaitAll()
        }
        val files = namedLyrics.map { (row, baseName) ->
            LyricsExportFile(
                fileName = "$baseName.lrc",
                lyrics = row.lyrics,
            )
        }
        val outcomes = localLyricsWriter.writeAll(destinationTreeUri, files)
        LyricsExportSummary(
            syncedFound = synced.size,
            exported = outcomes.count { it is LyricsWriteOutcome.Success },
            skipped = outcomes.count { it is LyricsWriteOutcome.Skipped },
            failed = outcomes.count { it is LyricsWriteOutcome.Failed },
        )
    }

    private fun sourceFileName(mediaUri: String): String? {
        val uri = runCatching { Uri.parse(mediaUri) }.getOrNull() ?: return null
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf(String::isNotBlank) else null
            }
        }.getOrNull()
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
                .size(com.tanos.inami.data.metadata.LIST_ARTWORK_PREFETCH_PX)
                .build()
            imageLoader.execute(request)
        }
    }

    private fun setEnrichmentRun(snapshot: EnrichmentRunSnapshot) {
        _enrichmentRun.value = snapshot
        diagnosticsPrefs.edit()
            .putString(KEY_RUN, EnrichmentRunCodec.encode(snapshot))
            .commit()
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
            EnrichmentRunCodec.decode(diagnosticsPrefs.getString(KEY_RUN, null))?.let { snapshot ->
                _enrichmentRun.value = snapshot
                _enrichmentStatus.value = snapshot.toRestoredStatus()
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
        const val INSPECTOR_PAGE_SIZE = 50
        const val INSPECTOR_PREFETCH_DISTANCE = 15
        const val COMMENT_TRANSLATION_BATCH_SIZE = 20
        const val YOUTUBE_COMMENT_PROVIDER = "YouTube"
        const val MAX_PARALLEL_FILE_NAME_QUERIES = 8
        const val MAX_ENRICHMENT_LOGS = 100
        const val DIAGNOSTICS_PREFS = "enrichment_diagnostics"
        const val KEY_RETRIES = "retries"
        const val KEY_LOGS = "logs"
        const val KEY_RUN = "run"
    }

}

private fun MetadataInspectorSummaryEntity.toInspectorSummary() = MetadataInspectorSummary(
    songId = songId,
    title = title,
    artist = artist,
    album = album,
    hasMetadata = hasMetadata,
    enriched = enriched,
    refreshedAtEpochMs = refreshedAtEpochMs,
    hasArtwork = hasArtwork,
    hasLyrics = hasLyrics,
)
