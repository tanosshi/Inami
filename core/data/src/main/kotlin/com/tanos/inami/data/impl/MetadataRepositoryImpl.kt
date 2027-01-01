package com.tanos.inami.data.impl

import android.util.Log
import androidx.core.content.edit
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
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.common.deviceLanguageCode
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.EnrichingSong
import com.tanos.inami.data.EnrichmentCategoryProgress
import com.tanos.inami.data.EnrichmentMode
import com.tanos.inami.data.EnrichmentRequest
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.SongInfoCounts
import com.tanos.inami.data.SongInfoMiss
import com.tanos.inami.data.SongInfoState
import com.tanos.inami.data.EnrichmentRunCodec
import com.tanos.inami.data.EnrichmentRunSnapshot
import com.tanos.inami.data.EnrichmentRunState
import com.tanos.inami.data.internal.LyricsOrigin
import com.tanos.inami.data.internal.hasEditedLyrics
import com.tanos.inami.data.metadata.evenWhenSavingData
import com.tanos.inami.data.newEnrichmentRun
import com.tanos.inami.data.LyricsExportSummary
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MetadataInspectorSummary
import com.tanos.inami.data.SkipEnrichmentException
import com.tanos.inami.data.SongLookup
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
import com.tanos.inami.data.metadata.leavesOutActs
import com.tanos.inami.data.metadata.MetadataNetworkException
import com.tanos.inami.data.metadata.MetadataOverloadedException
import com.tanos.inami.data.metadata.PendingEnrichment
import com.tanos.inami.data.metadata.forgetting
import com.tanos.inami.data.metadata.withoutEdited
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.CommentProvider
import com.tanos.inami.data.CommunityCommentsFetchResult
import com.tanos.inami.data.metadata.CommentsFetchException
import com.tanos.inami.data.metadata.decodeComments
import com.tanos.inami.data.metadata.diffFrom
import com.tanos.inami.data.metadata.encodeComments
import com.tanos.inami.data.metadata.toResult
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.MetadataInspectorSummaryEntity
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.ProviderCommentsDao
import com.tanos.inami.database.ProviderCommentsEntity
import com.tanos.inami.database.SongInfoCode
import com.tanos.inami.database.SongInfoDao
import com.tanos.inami.database.SongInfoStateEntity
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.metadata.fetchers.CommunityCommentsFetcher
import kotlinx.coroutines.CoroutineScope
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.Song
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.network.http.ConnectivityMonitor
import com.tanos.inami.model.EditedField
import com.tanos.inami.model.providerCategory
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.activeTranslationProviders
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import javax.inject.Inject
import javax.inject.Singleton
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.UUID

@Singleton
internal class MetadataRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fetcher: MetadataFetcher,
    private val rateLimiter: MusicBrainzRateLimiter,
    private val dao: MetadataCacheDao,
    private val songInfoDao: SongInfoDao,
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
    private val connectivity: ConnectivityMonitor,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope private val appScope: CoroutineScope,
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
    private val impatientRunId = MutableStateFlow<String?>(null)
    private val diagnosticsPrefs = context.getSharedPreferences(DIAGNOSTICS_PREFS, Context.MODE_PRIVATE)

    /** Lookups the person can see and skip, the longest running first. */
    private val activeLookups = CopyOnWriteArrayList<ActiveLookup>()

    @Volatile
    private var runSavedAtMs = 0L

    private class ActiveLookup(val song: Song, val work: Job) {
        @Volatile
        var step = ""

        @Volatile
        var skipped = false
    }

    init {
        restoreEnrichmentDiagnostics()
        appScope.launch(ioDispatcher) {
            settingsRepository.observeSettings().map { it.sourceIds() }.distinctUntilChanged().collect(::onSourcesChanged)
        }
        appScope.launch(ioDispatcher) {
            settingsRepository.observeSettings().map { it.enrichesNewSongs }.distinctUntilChanged().drop(1)
                .collectLatest(::onAutomaticChanged)
        }
    }

    private suspend fun onAutomaticChanged(enabled: Boolean) {
        if (enabled) return enrichNewSongs()
        val run = _enrichmentRun.value ?: return
        if (run.isActive && run.request?.mode == EnrichmentMode.AUTOMATIC) endEnrichment()
    }

    /** What the old sources didn't have, a new one may know. */
    private suspend fun onSourcesChanged(sources: Set<String>) {
        val known = diagnosticsPrefs.getStringSet(KEY_SOURCES, null)
        if (known == sources) return
        if (known != null) {
            (sources - known).mapTo(HashSet()) { it.substringBefore(':') }.forEach { songInfoDao.forgetNotFound(it) }
        }
        diagnosticsPrefs.edit().putStringSet(KEY_SOURCES, sources).apply()
    }

    override suspend fun enrich(
        songId: Long,
        input: MetadataInput,
        options: Set<MetadataEnricherOption>?,
        customProviderCategories: Set<CustomProviderCategory>?,
        refetch: Set<CustomProviderCategory>,
        onProgress: (Song, String) -> Unit,
    ): Pair<MetadataResult, List<MetadataDiff>> = withContext(ioDispatcher) {
        val sources = options ?: settingsRepository.observeSettings().first().metadataEnricherOptions
        val result = singleLookup(songId, onProgress) { report ->
            lookUpSong(songId, input, sources, customProviderCategories, refetch, onStep = report)
        }
        result to result.diffFrom(input)
    }

    override suspend fun lookUp(
        songId: Long,
        input: MetadataInput,
        options: Set<MetadataEnricherOption>?,
        onProgress: (Song, String) -> Unit,
    ): SongLookup = withContext(ioDispatcher) {
        val settings = settingsRepository.observeSettings().first()
        val sources = SourceChoice(settings, options ?: settings.metadataEnricherOptions, customKinds = null)
        singleLookup(songId, onProgress) { report ->
            val found = fetchInfo(songId, input, sources, emptySet(), waitForSources = true, onStep = report)
            val ownLyricsStay = dao.get(songId)?.ownLyricsOver(found.lyrics) != null
            SongLookup(songId, input, if (ownLyricsStay) found.copy(lyrics = null) else found, sources.kinds)
        }
    }

    override suspend fun keep(lookup: SongLookup, kept: MetadataResult) {
        withContext(ioDispatcher) { store(lookup.songId, lookup.result, lookup.kinds, kept, tagsIntoLibrary = false) }
        // Translating asks the internet again, which nobody has to wait for.
        appScope.launch(ioDispatcher) {
            try {
                persistEnrichmentTranslations(lookup.songId, lookup.input, kept, settingsRepository.observeSettings().first())
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(SOURCES_TAG, "translating the saved info failed", error)
            }
        }
    }

    private suspend fun <T> singleLookup(
        songId: Long,
        onProgress: (Song, String) -> Unit,
        block: suspend ((String) -> Unit) -> T,
    ): T = skippable(
        songId = songId,
        onStep = { lookup ->
            // A run owns the shared status; a single lookup only borrows it while no run does.
            if (_enrichmentRun.value?.isActive != true) {
                _enrichmentStatus.value = EnrichmentStatus.Processing(lookup.song, lookup.step)
            }
            onProgress(lookup.song, lookup.step)
        },
        onEnd = {
            _enrichmentStatus.update { status ->
                if (status is EnrichmentStatus.Processing && status.runId == null) EnrichmentStatus.Idle else status
            }
        },
        block = block,
    )

    override suspend fun enrichQuietly(
        songId: Long,
        input: MetadataInput,
        options: Set<MetadataEnricherOption>,
        customProviderCategories: Set<CustomProviderCategory>?,
    ) {
        withContext(ioDispatcher) {
            fetcher.abortOnCancel { lookUpSong(songId, input, options, customProviderCategories, emptySet()) {} }
        }
    }

    override suspend fun enrichForRun(
        item: PendingEnrichment,
        options: Set<MetadataEnricherOption>,
        refetch: Boolean,
        lastTry: Boolean,
        completed: Int,
        total: Int,
    ): Map<CustomProviderCategory, SongInfoState> = withContext(ioDispatcher) {
        val result = skippable(item.songId, onStep = { publishRun(completed, total) }, onEnd = { publishRun(completed, total) }) { report ->
            lookUpSong(
                songId = item.songId,
                input = item.input,
                options = options.filterTo(HashSet()) { it.providerCategory in item.kinds },
                customKinds = item.kinds,
                refetch = if (refetch) item.kinds else emptySet(),
                waitForSources = !lastTry,
                onStep = report,
            )
        }
        logSources(item.songId, result)
        val codes = songInfoDao.codes(item.songId)
        item.kinds.associateWith { codes?.stateOf(it) ?: SongInfoState.UNKNOWN }
    }

    /** Runs [block] so that [skipSong] can end it together with its open requests, and nothing else. */
    private suspend fun <T> skippable(
        songId: Long,
        onStep: (ActiveLookup) -> Unit,
        onEnd: () -> Unit,
        block: suspend ((String) -> Unit) -> T,
    ): T {
        val song = songDao.getById(songId)?.toSong() ?: return block {}
        return coroutineScope {
            var lookup: ActiveLookup? = null
            val work = async(start = CoroutineStart.LAZY) {
                fetcher.abortOnCancel {
                    block { step ->
                        lookup?.let {
                            it.step = step
                            onStep(it)
                        }
                    }
                }
            }
            val active = ActiveLookup(song, work).also { lookup = it }
            activeLookups += active
            try {
                work.await()
            } catch (error: CancellationException) {
                if (active.skipped && currentCoroutineContext().isActive) throw SkipEnrichmentException()
                throw error
            } finally {
                activeLookups -= active
                onEnd()
            }
        }
    }

    private fun publishRun(completed: Int, total: Int) {
        val lookups = activeLookups.toList()
        val first = lookups.firstOrNull() ?: return
        val run = _enrichmentRun.value ?: return
        if (run.state != EnrichmentRunState.RUNNING && run.state != EnrichmentRunState.WAITING) return
        _enrichmentStatus.value = EnrichmentStatus.Processing(
            song = first.song,
            step = first.step,
            completed = completed,
            total = total,
            runId = run.runId,
            failedCategories = run.warningCount,
            active = lookups.map { EnrichingSong(it.song, it.step) },
        )
    }

    /**
     * One song from request to database. Kinds in [refetch] are asked for even if they are already stored. With
     * [waitForSources] a song nobody answered for is left as it was and reported, so the caller can ask again later.
     */
    private suspend fun lookUpSong(
        songId: Long,
        input: MetadataInput,
        options: Set<MetadataEnricherOption>,
        customKinds: Set<CustomProviderCategory>?,
        refetch: Set<CustomProviderCategory>,
        waitForSources: Boolean = false,
        onStep: (String) -> Unit,
    ): MetadataResult {
        val appSettings = settingsRepository.observeSettings().first()
        val sources = SourceChoice(appSettings, options, customKinds)
        val result = try {
            store(songId, fetchInfo(songId, input, sources, refetch, waitForSources, onStep), sources.kinds)
        } catch (error: CancellationException) {
            throw error
        } catch (error: MetadataNetworkException) {
            throw error
        } catch (error: MetadataOverloadedException) {
            throw error
        } catch (error: Exception) {
            val now = System.currentTimeMillis()
            songInfoDao.upsert(
                sources.kinds.map { SongInfoStateEntity(songId, it.name, SongInfoStateEntity.FAILED, now, error.javaClass.simpleName) },
            )
            throw error
        }
        persistEnrichmentTranslations(songId, input, result, appSettings)
        return result
    }

    /** The sources one lookup asks, and the [kinds] of info they are asked for. */
    private class SourceChoice(
        settings: AppSettings,
        val options: Set<MetadataEnricherOption>,
        customKinds: Set<CustomProviderCategory>?,
    ) {
        val customProviders = settings.customMetadataProviders
            .filter { it.enabled && (customKinds == null || it.category in customKinds) }
        val kinds: Set<CustomProviderCategory> =
            options.mapTo(HashSet()) { it.providerCategory }.apply { customProviders.mapTo(this) { it.category } }
    }

    private suspend fun fetchInfo(
        songId: Long,
        input: MetadataInput,
        sources: SourceChoice,
        refetch: Set<CustomProviderCategory>,
        waitForSources: Boolean,
        onStep: (String) -> Unit,
    ): MetadataResult {
        if (MetadataEnricherOption.TAGS_MUSICBRAINZ in sources.options ||
            MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA in sources.options
        ) {
            rateLimiter.awaitSlot()
        }
        val existing = dao.get(songId)
        val storedComments = providerCommentGroups(providerCommentsDao.getForSong(songId))
        val result = fetchMetadataWithPrimaryArtistRetry(
            input = input,
            existing = existing?.toResult()?.copy(commentGroups = storedComments)?.forgetting(refetch),
            onRetry = { retryLabel -> onStep("Looking again as $retryLabel") },
        ) { retryInput, retryExisting ->
            fetcher.fetch(retryInput, retryExisting, sources.options, sources.customProviders, onStep)
        }
        if (waitForSources && result.unanswered.containsAll(sources.kinds)) {
            if (!connectivity.isConnected.value) throw MetadataNetworkException()
            result.busySources.firstOrNull()?.let { throw MetadataOverloadedException(it) }
        }
        return result
    }

    /** Stores what a person kept of [found], or all of it, and returns what the song has now. */
    private suspend fun store(
        songId: Long,
        found: MetadataResult,
        kinds: Set<CustomProviderCategory>,
        kept: MetadataResult = found,
        tagsIntoLibrary: Boolean = true,
    ): MetadataResult {
        val localCover = fetchedImages.keep(kept.artworkUrl)
        val localArtistImage = fetchedImages.keep(kept.artistImageUrl)
        var result = kept
        // What a person picked stays as picked; a run on its own never takes an artist off a song.
        val ownArtist = if (kept === found) songDao.getById(songId)?.artist else null
        val foundArtist = kept.artist
        if (ownArtist != null && foundArtist != null && leavesOutActs(ownArtist, foundArtist)) {
            result = kept.copy(artist = ownArtist)
        }
        // Stopping between these writes would leave a song that counts as looked up without its data.
        val lyricsChanged = withContext(NonCancellable) {
            // Read here and not before the lookup, which takes long enough for the person to edit the song meanwhile.
            val existing = dao.get(songId)
            val ownLyrics = existing?.ownLyricsOver(kept.lyrics)
            if (ownLyrics != null) result = result.copy(lyrics = ownLyrics)
            val merged = com.tanos.inami.data.metadata.mergeEnrichedMetadata(songId, existing, result)
                .let { if (ownLyrics != null) it.copy(lyricsOrigin = existing.lyricsOrigin) else it }
                // Nobody answered, so for the next automatic run this is still a new song.
                .let { if (found.unanswered.containsAll(kinds)) it.copy(enriched = existing?.enriched == true) else it }
            dao.upsert(merged)
            val inLibrary = result.copy(artworkUrl = localCover, artistImageUrl = localArtistImage)
            applyEnrichedLibraryMetadata(
                songId,
                inLibrary.withoutEdited(if (tagsIntoLibrary) EditedField.decode(merged.editedFields) else EditedField.entries.toSet()),
            )
            persistProviderComments(songId, result.commentGroups)
            attachFetchedArtwork(songId, localCover)
            val hasComments = result.commentGroups.values.any { it.isNotEmpty() } ||
                providerCommentsDao.getForSong(songId).any { it.commentsJson.decodeComments().isNotEmpty() }
            // Something the person turned down was still found, so no later run has to look for it again.
            val known = if (kept === found) merged else com.tanos.inami.data.metadata.mergeEnrichedMetadata(songId, existing, found)
            songInfoDao.upsert(songInfoRows(known, hasComments, kinds, found.unanswered, System.currentTimeMillis()))
            merged.lyrics != existing?.lyrics && !merged.lyrics.isNullOrBlank()
        }
        if (lyricsChanged) runCatching { lyricsIndexController.onLyricsChanged(songId) }
        return result
    }

    /** The song's own lyrics, if they are better than [found]: those give way only to synced ones, and only if not synced. */
    private fun MetadataCacheEntity.ownLyricsOver(found: String?): String? {
        if (hasEditedLyrics) return lyrics
        val own = lyrics?.takeIf { lyricsOrigin == LyricsOrigin.LOCAL.name && it.isNotBlank() } ?: return null
        return own.takeIf { LrcParser.parse(own) is Lyrics.Synced || LrcParser.parse(found) !is Lyrics.Synced }
    }

    private suspend fun applyEnrichedLibraryMetadata(songId: Long, result: MetadataResult) {
        com.tanos.inami.data.metadata.LibraryMetadataApplier(songDao, artistDao, albumDao, genreDao, genreCurator::tag)
            .apply(songId, result, keepExistingArtwork = true)
    }

    // Grids bind songs/albums.artworkUri, not the metadata cache: copy fetched covers onto rows without art.
    private suspend fun attachFetchedArtwork(songId: Long, artworkUrl: String?) {
        if (artworkUrl.isNullOrBlank()) return
        val row = songDao.getById(songId) ?: return
        // An online library song starts with its upload's thumbnail, a stand-in the real cover replaces. A song on the
        // user's own server comes with its own cover, which stays.
        val standIn = row.artworkUri.takeIf {
            com.tanos.inami.common.LibraryStreams.isStream(row.mediaUri) && !com.tanos.inami.common.LibraryStreams.isOwn(row.mediaUri)
        }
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
            lyricsRepository.translate(songId, input.title, input.artist)
        }
        if (settings.autoTranslateComments && result.comments.isNotEmpty()) {
            val targetLanguage = resolveTargetLanguage(
                settings.translationTargetLanguage,
                deviceLanguageCode(context),
            )
            translateCommentsAndPersist(songId, result.comments, settings, targetLanguage)
        }
    }

    override fun enrichMissing(kinds: Set<CustomProviderCategory>?) = startRun(EnrichmentMode.MISSING, kinds)

    override fun enrichEverything(kinds: Set<CustomProviderCategory>?) = startRun(EnrichmentMode.EVERYTHING, kinds)

    override fun retryMisses() = startRun(EnrichmentMode.MISSES, null)

    /** What a person asks for replaces a run in progress; whatever that one still had to do is part of the next. */
    private fun startRun(mode: EnrichmentMode, kinds: Set<CustomProviderCategory>?) {
        if (kinds?.isEmpty() == true) return
        val now = System.currentTimeMillis()
        enqueueRun(UUID.randomUUID().toString(), EnrichmentRequest(mode, kinds, now))
    }

    /** The run is on record before its work starts: that can take hours without a connection, or never see this process. */
    private fun enqueueRun(runId: String, request: EnrichmentRequest) {
        val now = System.currentTimeMillis()
        synchronized(diagnosticsPrefs) {
            val current = _enrichmentRun.value
            val run = current?.takeIf { it.runId == runId }
                ?: newEnrichmentRun(runId, emptySet(), 0, previous = current, nowMillis = now, request = request)
            setEnrichmentRun(run.copy(state = EnrichmentRunState.WAITING, updatedAtMillis = now))
        }
        BatchMetadataWorker.enqueue(context, request, runId)
        _enrichmentStatus.value = EnrichmentStatus.Waiting("Getting ready", now, runId)
    }

    override fun resumeEnrichment() {
        val run = _enrichmentRun.value
        val request = run?.request ?: return enrichMissing()
        enqueueRun(run.runId, request)
    }

    override suspend fun enrichNewSongs(catchUp: Boolean) = withContext(ioDispatcher) {
        val settings = settingsRepository.observeSettings().first()
        if (!settings.enrichesNewSongs || settings.sourceKinds().isEmpty()) return@withContext
        // A run the person paused must not come back because a scan finished.
        val last = _enrichmentRun.value
        if (last?.state == EnrichmentRunState.PAUSED || (catchUp && last?.wasStoppedEarly() == true)) return@withContext
        if (!songInfoDao.hasNewSongs()) return@withContext
        BatchMetadataWorker.enqueueAutomatic(context, EnrichmentRequest(EnrichmentMode.AUTOMATIC, askedAtMillis = System.currentTimeMillis()))
    }

    private fun EnrichmentRunSnapshot.wasStoppedEarly(): Boolean = state == EnrichmentRunState.DISMISSED &&
        request?.mode == EnrichmentMode.AUTOMATIC && completedSongs + failedSongs < totalSongs

    private fun EnrichmentRunSnapshot.toRestoredStatus(): EnrichmentStatus = when (state) {
        EnrichmentRunState.RUNNING,
        EnrichmentRunState.WAITING,
        -> EnrichmentStatus.Waiting("Getting ready", updatedAtMillis, runId)
        EnrichmentRunState.PAUSED -> EnrichmentStatus.Paused("Paused by you", runId)
        EnrichmentRunState.COMPLETED,
        EnrichmentRunState.COMPLETED_WITH_WARNINGS,
        -> EnrichmentStatus.Completed(completedSongs, failedSongs, runId)
        EnrichmentRunState.FAILED -> EnrichmentStatus.Failed(
            message = "Stopped because of problems",
            runId = runId,
            failedCount = failedSongs.coerceAtLeast(warningCount),
        )
        EnrichmentRunState.CANCELLED -> EnrichmentStatus.Paused("Stopped before it finished", runId)
        EnrichmentRunState.SUPERSEDED,
        EnrichmentRunState.DISMISSED,
        -> EnrichmentStatus.Idle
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

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> withSourceKinds(query: (Set<CustomProviderCategory>) -> Flow<T>): Flow<T> =
        settingsRepository.observeSettings().map { it.sourceKinds() }.distinctUntilChanged().flatMapLatest { kinds ->
            // A run writes several rows a second, and each write would otherwise repeat these library-wide queries.
            query(kinds).transform { value ->
                emit(value)
                delay(LIBRARY_QUERY_INTERVAL_MS)
            }
        }

    override fun observeSongInfoCounts(kinds: Set<CustomProviderCategory>?): Flow<SongInfoCounts> =
        withSourceKinds { sources ->
            val chosen = if (kinds == null) sources else sources.intersect(kinds)
            songInfoDao.observeGroups().map { it.toCounts(sources, chosen) }
        }.distinctUntilChanged()

    override suspend fun songsWithoutCover(): Int = songInfoDao.countWithoutCover()

    override fun observeSongInfoMisses(limit: Int): Flow<List<SongInfoMiss>> = withSourceKinds { kinds ->
        songInfoDao.observeMisses(
            covers = CustomProviderCategory.COVERS in kinds,
            lyrics = CustomProviderCategory.LYRICS in kinds,
            tags = CustomProviderCategory.TAGS in kinds,
            artistPhotos = CustomProviderCategory.ARTIST_COVERS in kinds,
            comments = CustomProviderCategory.COMMENTS in kinds,
            from = SongInfoCode.NOT_FOUND,
            limit = limit,
        ).map { rows ->
            rows.map { row ->
                SongInfoMiss(
                    song = row.song.toSong(),
                    kinds = kinds.associateWith(row.codes::stateOf)
                        .filterValues { it == SongInfoState.NOT_FOUND || it == SongInfoState.FAILED },
                )
            }
        }
    }.distinctUntilChanged()

    override fun observeFileSongIds(): Flow<List<Long>> = dao.observeFileSongIds().distinctUntilChanged().transform { ids ->
        emit(ids)
        delay(LIBRARY_QUERY_INTERVAL_MS)
    }

    override suspend fun songsForFiles(ids: List<Long>): List<Song> =
        ids.chunked(MAX_QUERY_IDS).flatMap { songDao.getByIds(it) }.map { it.toSong() }

    override fun observeEnrichmentStatus(): Flow<EnrichmentStatus> =
        _enrichmentStatus.asStateFlow()

    override fun observeEnrichmentRun(): Flow<EnrichmentRunSnapshot?> =
        _enrichmentRun.asStateFlow()

    override fun startEnrichmentRun(
        runId: String,
        request: EnrichmentRequest,
        requestedCategories: Set<String>,
        remainingSongs: Int,
    ): Int = synchronized(diagnosticsPrefs) {
        val current = _enrichmentRun.value
        val now = System.currentTimeMillis()
        val snapshot = if (current?.runId == runId) {
            current.copy(
                state = EnrichmentRunState.RUNNING,
                requestedCategories = requestedCategories,
                totalSongs = current.completedSongs + remainingSongs,
                failedSongs = 0,
                updatedAtMillis = now,
                request = request,
            )
        } else {
            newEnrichmentRun(runId, requestedCategories, remainingSongs, previous = current, nowMillis = now, request = request)
        }
        setEnrichmentRun(snapshot)
        snapshot.completedSongs
    }

    override fun updateEnrichmentCategories(runId: String, progress: List<EnrichmentCategoryProgress>) {
        synchronized(diagnosticsPrefs) {
            // A song that is still unwinding must not turn a paused run back on.
            val current = _enrichmentRun.value
                ?.takeIf { it.runId == runId && (it.state == EnrichmentRunState.RUNNING || it.state == EnrichmentRunState.WAITING) }
                ?: return
            setEnrichmentRun(current.updateCategories(progress))
        }
    }

    override fun updateEnrichmentCount(runId: String, completedSongs: Int, failedSongs: Int) {
        synchronized(diagnosticsPrefs) {
            val current = _enrichmentRun.value?.takeIf { it.runId == runId } ?: return
            setEnrichmentRun(current.copy(completedSongs = completedSongs, failedSongs = failedSongs))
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
            // A pause or stop the person chose while the last songs finished wins.
            if (current.state == EnrichmentRunState.PAUSED || current.state == EnrichmentRunState.DISMISSED) return
            setEnrichmentRun(
                current.copy(
                    state = state,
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

    override fun holdEnrichmentRun(runId: String, reason: String, offline: Boolean) {
        val now = System.currentTimeMillis()
        synchronized(diagnosticsPrefs) {
            val current = _enrichmentRun.value
                ?.takeIf { it.runId == runId && (it.state == EnrichmentRunState.RUNNING || it.state == EnrichmentRunState.WAITING) }
                ?: return
            setEnrichmentRun(
                current.copy(
                    state = EnrichmentRunState.WAITING,
                    updatedAtMillis = now,
                    currentSongId = null,
                    currentSongTitle = null,
                    currentCategory = null,
                ),
            )
        }
        val cause = if (offline) EnrichmentStatus.Waiting.Cause.OFFLINE else EnrichmentStatus.Waiting.Cause.STARTING
        _enrichmentStatus.value = EnrichmentStatus.Waiting(reason, now, runId, cause)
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

    override fun skipBusySources() {
        impatientRunId.value = _enrichmentRun.value?.takeIf { it.isActive }?.runId ?: return
    }

    override suspend fun awaitBusySkip(runId: String) {
        impatientRunId.first { it == runId }
    }

    override fun skipSong(songId: Long) {
        activeLookups.filter { it.song.id == songId }.forEach { lookup ->
            lookup.skipped = true
            lookup.work.cancel()
        }
    }

    override fun stopEnrichment() = endRun(EnrichmentRunState.PAUSED, EnrichmentStatus.Paused(runId = _enrichmentRun.value?.runId))

    override fun endEnrichment() = endRun(EnrichmentRunState.DISMISSED, EnrichmentStatus.Idle)

    private fun endRun(state: EnrichmentRunState, status: EnrichmentStatus) {
        synchronized(diagnosticsPrefs) {
            _enrichmentRun.value?.let { current ->
                setEnrichmentRun(
                    current.copy(
                        state = state,
                        updatedAtMillis = System.currentTimeMillis(),
                        currentSongId = null,
                        currentSongTitle = null,
                        currentCategory = null,
                    ),
                )
            }
        }
        androidx.work.WorkManager.getInstance(context).cancelUniqueWork(InamiConstants.WORK_ENRICHMENT)
        _enrichmentStatus.value = status
    }

    override fun updateEnrichmentStatus(status: EnrichmentStatus) {
        _enrichmentStatus.value = status
    }

    /** Ids only: people share their logs, and song titles say a lot about a person. */
    private fun logSources(songId: Long, result: MetadataResult) {
        if (result.sourceAttempts.isEmpty()) return
        val answers = result.sourceAttempts.joinToString { "${it.service}: ${if (it.worked) "found" else it.detail}" }
        Log.i(SOURCES_TAG, ProviderDiagnostics.redact("Song $songId, $answers"))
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
                .evenWhenSavingData()
                .build()
            imageLoader.execute(request)
        }
    }

    private fun setEnrichmentRun(snapshot: EnrichmentRunSnapshot) {
        val previous = _enrichmentRun.value
        _enrichmentRun.value = snapshot
        // Every song changes the snapshot many times; only a change of state has to reach the disk at once.
        val now = System.currentTimeMillis()
        if (previous?.state == snapshot.state && previous.runId == snapshot.runId && now - runSavedAtMs < RUN_SAVE_INTERVAL_MS) return
        runSavedAtMs = now
        diagnosticsPrefs.edit().putString(KEY_RUN, EnrichmentRunCodec.encode(snapshot)).apply()
    }

    private fun restoreEnrichmentDiagnostics() {
        runCatching {
            // The database keeps the misses now, and the sources' answers are in the app log.
            val old = OLD_DIAGNOSTICS.filter(diagnosticsPrefs::contains)
            if (old.isNotEmpty()) diagnosticsPrefs.edit { old.forEach(::remove) }
            EnrichmentRunCodec.decode(diagnosticsPrefs.getString(KEY_RUN, null))?.let { snapshot ->
                _enrichmentRun.value = snapshot
                _enrichmentStatus.value = snapshot.toRestoredStatus()
            }
        }
    }

    private companion object {
        const val INSPECTOR_PAGE_SIZE = 50
        const val INSPECTOR_PREFETCH_DISTANCE = 15
        const val COMMENT_TRANSLATION_BATCH_SIZE = 20
        const val YOUTUBE_COMMENT_PROVIDER = "YouTube"
        const val MAX_PARALLEL_FILE_NAME_QUERIES = 8
        const val DIAGNOSTICS_PREFS = "enrichment_diagnostics"
        val OLD_DIAGNOSTICS = listOf("retries", "logs")
        const val SOURCES_TAG = "SongInfo"
        const val KEY_RUN = "run"
        const val KEY_SOURCES = "known_sources"
        const val RUN_SAVE_INTERVAL_MS = 3_000L
        const val LIBRARY_QUERY_INTERVAL_MS = 1_000L
        const val MAX_QUERY_IDS = 900
    }

}

/** Kinds of info with at least one source switched on. */
internal fun AppSettings.sourceKinds(): Set<CustomProviderCategory> = buildSet {
    metadataEnricherOptions.mapTo(this) { it.providerCategory }
    customMetadataProviders.filter { it.enabled }.mapTo(this) { it.category }
}

private fun AppSettings.sourceIds(): Set<String> = buildSet {
    metadataEnricherOptions.mapTo(this) { "${it.providerCategory.name}:${it.name}" }
    customMetadataProviders.filter { it.enabled }.mapTo(this) { "${it.category.name}:${it.id}" }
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
