package com.tanos.inami.provider.youtube.data.impl

import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.common.isOtherVersionOf
import com.tanos.inami.common.lengthFits
import com.tanos.inami.common.unescapeHtml
import com.tanos.inami.data.AiMusicBlockedException
import com.tanos.inami.data.AiMusicBlocklist
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.OnlineLookup
import com.tanos.inami.data.OwnNetwork
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SongSearchUnavailableException
import com.tanos.inami.data.SoulseekPeerStreamHandle
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.SoulseekStreamEngine
import com.tanos.inami.data.SourceHealthGate
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.data.findRecording
import com.tanos.inami.data.uploadOfOtherLength
import com.tanos.inami.data.isAiMusicBlock
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.data.internal.SoulseekNameOrientation
import com.tanos.inami.data.internal.SoulseekTrackInfo
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.database.SpotifySongMatchDao
import com.tanos.inami.model.AiMusicFilter
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.ResolveError
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome
import com.tanos.inami.model.StreamFailure
import com.tanos.inami.model.StreamFailuresException
import com.tanos.inami.model.StreamFallbackSource
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.StreamingFallbackSettings
import com.tanos.inami.model.spotifyUri
import com.tanos.inami.model.streamFailures
import com.tanos.inami.model.uploaderArtistOrNull
import com.tanos.inami.model.visibleTextOrNull
import com.tanos.inami.model.withSpeedTagsFrom
import com.tanos.inami.network.ArtistSearchService
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.network.StreamPick
import com.tanos.inami.network.health.ProviderCircuitOpenException
import com.tanos.inami.network.resolver.ResolveException
import com.tanos.inami.network.streamItagOf
import com.tanos.inami.network.streamUrlParam
import com.tanos.inami.network.youtubeVideoIdOf
import com.tanos.inami.provider.youtube.data.internal.AlbumCatalogLookup
import com.tanos.inami.provider.youtube.data.internal.HedgedTask
import com.tanos.inami.provider.youtube.data.internal.ItunesLookup
import com.tanos.inami.provider.youtube.data.internal.ReleasedSong
import com.tanos.inami.provider.youtube.data.internal.LaneRefusals
import com.tanos.inami.provider.youtube.data.internal.ResolveLane
import com.tanos.inami.provider.youtube.data.internal.ResolveLaneHealth
import com.tanos.inami.provider.youtube.data.internal.SearchMetadataResolver
import com.tanos.inami.provider.youtube.data.internal.SearchNaming
import com.tanos.inami.provider.youtube.data.internal.SearchPipeline
import com.tanos.inami.provider.youtube.data.internal.SearchTrace
import com.tanos.inami.provider.youtube.data.internal.SharedCalls
import com.tanos.inami.provider.youtube.data.internal.SponsorSegmentCache
import com.tanos.inami.provider.youtube.data.internal.SpotifySongs
import com.tanos.inami.provider.youtube.data.internal.StreamFallbackGate
import com.tanos.inami.provider.youtube.data.internal.StreamUrlCache
import com.tanos.inami.provider.youtube.data.internal.actNamedIn
import com.tanos.inami.provider.youtube.data.internal.firstByPriority
import com.tanos.inami.provider.youtube.data.internal.raceHedged
import com.tanos.inami.provider.youtube.data.internal.racePrimaryWithFallbacks
import com.tanos.inami.provider.youtube.data.internal.FoundUpload
import com.tanos.inami.provider.youtube.data.internal.FoundUploads
import com.tanos.inami.provider.youtube.data.internal.rankStandIns
import com.tanos.inami.provider.youtube.data.internal.rankStandInsDetailed
import com.tanos.inami.provider.youtube.data.internal.standInQuery
import com.tanos.inami.provider.youtube.network.invidious.InvidiousClient
import com.tanos.inami.provider.youtube.network.newpipe.YouTubeDirectClient
import com.tanos.inami.provider.youtube.network.potoken.PoTokenMinter
import com.tanos.inami.provider.youtube.network.recovery.YouTubeHealth
import com.tanos.inami.provider.youtube.network.resolver.isRetryableResolverFailure
import dagger.Lazy
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull


@Singleton
internal class StreamingRepositoryImpl @Inject constructor(
    private val extractors: Set<@JvmSuppressWildcards StreamExtractor>,
    private val artistSearchService: ArtistSearchService,
    private val settingsRepository: SettingsRepository,
    private val sourceHealth: SourceHealthGate,
    private val soulseekRepository: java.util.Optional<Lazy<SoulseekRepository>>,
    private val soulseekEngine: java.util.Optional<Lazy<SoulseekStreamEngine>>,
    private val itunesLookup: ItunesLookup,
    private val albumCatalogLookup: AlbumCatalogLookup,
    private val metadataFetcher: MetadataFetcher,
    private val searchMetadata: SearchMetadataResolver,
    private val invidiousClient: InvidiousClient,
    private val directClient: YouTubeDirectClient,
    private val youTubeHealth: YouTubeHealth,
    private val poTokenMinter: PoTokenMinter,
    private val urlCache: StreamUrlCache,
    private val sponsorSegments: SponsorSegmentCache,
    @param:LocalBackend private val lyricsRepository: Lazy<LyricsRepository>,
    spotifySongMatches: SpotifySongMatchDao,
    private val aiMusicBlocklist: AiMusicBlocklist,
    private val youtubeMusic: Lazy<YouTubeMusicRepository>,
    private val foundUploads: FoundUploads,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : StreamingRepository {

    private val spotifySongs = SpotifySongs(
        matches = spotifySongMatches,
        scope = applicationScope,
        searchSongs = ::wantedSongs,
        searchVideos = ::wantedVideos,
    )
    private val laneHealth = ResolveLaneHealth()
    private val streamGate = StreamFallbackGate(sourceHealth)
    private val quickResolves = SharedCalls<String, StreamResult>(applicationScope)
    private val ytDlpResolves = SharedCalls<String, StreamResult>(applicationScope)
    private val protectedSoundCloudUrls: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val laneRefusals = LaneRefusals()
    private val lookups = SharedCalls<String, Result<FoundUpload>>(applicationScope)

    private val searchCache = object : LinkedHashMap<String, List<RemoteTrack>>(
        SEARCH_CACHE_CAP,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<RemoteTrack>>): Boolean =
            size > SEARCH_CACHE_CAP
    }

    private suspend fun <T> awaitDetached(timeoutMs: Long, block: suspend () -> T): T {
        val work = applicationScope.async(ioDispatcher) { block() }
        try {
            return withTimeout(timeoutMs) { work.await() }
        } finally {
            if (!work.isCompleted) work.cancel()
        }
    }

    private fun searchCacheKey(
        query: String,
        limit: Int,
        strict: Boolean,
        musicOnly: Boolean,
        sources: Set<StreamSource>,
        aiMusic: Int,
    ): String =
        "${query.trim().lowercase()}#$limit#strict=$strict#musicOnly=$musicOnly#sources=${sources.sortedBy { it.name }}#ai=$aiMusic"

    private fun cachedSearch(key: String): List<RemoteTrack>? = synchronized(searchCache) {
        searchCache[key]
    }

    private fun putSearch(key: String, hits: List<RemoteTrack>) = synchronized(searchCache) {
        searchCache[key] = hits
    }

    override fun invalidateSearch(query: String) {
        val prefix = query.trim().lowercase() + "#"
        synchronized(searchCache) { searchCache.keys.removeAll { it.startsWith(prefix) } }
    }

    private val extractorByBackend: Map<StreamSource, StreamExtractor> by lazy { extractors.associateBy { it.backend } }

    override suspend fun searchSuggestions(query: String): List<String> {
        val trimmed = query.trim()
        if (trimmed.length < MIN_SUGGESTION_QUERY) return emptyList()
        val settings = settingsRepository.observeSettings().first()
        if (!settings.streamingEnabled || settings.networking.isOffline) return emptyList()
        return try {
            kotlinx.coroutines.withTimeoutOrNull(SUGGESTION_TIMEOUT_MS) {
                extractorByBackend[StreamSource.NEWPIPE]?.suggestions(trimmed)
            }.orEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Search suggestions failed", error)
            emptyList()
        }
    }

    override suspend fun searchSongs(query: String, limit: Int): List<RemoteTrack> =
        searchSongsResult(query, limit).getOrDefault(emptyList())

    override suspend fun searchSongsResult(query: String, limit: Int): Result<List<RemoteTrack>> =
        findSongs(query, limit, wanted = false)

    override suspend fun wantedSongs(query: String, limit: Int): Result<List<RemoteTrack>> =
        findSongs(query, limit, wanted = true)

    private suspend fun findSongs(query: String, limit: Int, wanted: Boolean): Result<List<RemoteTrack>> {
        if (query.isBlank()) return Result.success(emptyList())
        val settings = settingsRepository.observeSettings().first()
        if (!settings.streamingEnabled || settings.networking.isOffline) {
            return Result.failure(SongSearchUnavailableException(retryAtMillis = null))
        }
        val extractor = extractorByBackend[StreamSource.NEWPIPE] ?: return Result.success(emptyList())
        return try {
            val found = withTimeoutOrNull(SEARCH_BACKEND_TIMEOUT_MS) { extractor.searchSongs(query, limit) }
                ?: return Result.failure(SongSearchUnavailableException(retryAtMillis = null))
            val aiMusic = aiMusicBlocklist.current()
            if (!wanted) learnExplicitSongs(aiMusic, query)
            Result.success(found.filterNot { aiMusic.leavesOut(it, wanted) }.map { it.withNormalizedDisplay() })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Song search failed for \"$query\": $error")
            val retryAt = (error as? ProviderCircuitOpenException)?.cooldownUntilMillis
            Result.failure(SongSearchUnavailableException(retryAt, error))
        }
    }

    override suspend fun searchVideosResult(query: String, limit: Int): Result<List<RemoteTrack>> =
        findVideos(query, limit, wanted = false)

    override suspend fun wantedVideos(query: String, limit: Int): Result<List<RemoteTrack>> =
        findVideos(query, limit, wanted = true)

    private suspend fun findVideos(query: String, limit: Int, wanted: Boolean): Result<List<RemoteTrack>> {
        if (query.isBlank()) return Result.success(emptyList())
        val settings = settingsRepository.observeSettings().first()
        if (!settings.streamingEnabled || settings.networking.isOffline) {
            return Result.failure(SongSearchUnavailableException(retryAtMillis = null))
        }
        val extractor = extractorByBackend[StreamSource.NEWPIPE] ?: return Result.success(emptyList())
        return try {
            val found = withTimeoutOrNull(SEARCH_BACKEND_TIMEOUT_MS) { extractor.search(query, limit) }
                ?: return Result.failure(SongSearchUnavailableException(retryAtMillis = null))
            val aiMusic = aiMusicBlocklist.current()
            if (!wanted) learnExplicitSongs(aiMusic, query)
            Result.success(SearchPipeline.cleanVideoRows(query, found.filterNot { aiMusic.leavesOut(it, wanted) }).filterNot { aiMusic.leavesOut(it, wanted) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Video search failed for \"$query\": $error")
            val retryAt = (error as? ProviderCircuitOpenException)?.cooldownUntilMillis
            Result.failure(SongSearchUnavailableException(retryAt, error))
        }
    }

    /** Hiding explicit songs is about what gets offered; a song that was already chosen only has to pass the AI lists. */
    private fun AiMusicFilter.leavesOut(track: RemoteTrack, wanted: Boolean): Boolean = if (wanted) blocks(track) else hides(track)

    /** Search rows don't say which songs are explicit, so with those hidden YouTube Music's own answer is asked too. */
    private suspend fun learnExplicitSongs(filter: AiMusicFilter, query: String): Boolean {
        if (!filter.hidesExplicit) return true
        repeat(EXPLICIT_LOOKUP_TRIES) {
            val songs = withTimeoutOrNull(EXPLICIT_LOOKUP_TIMEOUT_MS) { youtubeMusic.get().catalogSongs(query) }
            if (songs?.isSuccess == true) {
                filter.learnExplicit(songs.getOrThrow())
                return true
            }
            Log.w(TAG, "Couldn't ask which songs are explicit: ${songs?.exceptionOrNull() ?: "no answer in time"}")
        }
        return false
    }

    private val searchOrder: List<StreamExtractor> by lazy {
        extractors.filter { it.backend == StreamSource.NEWPIPE || it.backend == StreamSource.SOUNDCLOUD }
    }

    override fun search(query: String, limit: Int): Flow<InamiResult<List<RemoteTrack>>> = searchUploads(query, limit, wanted = false)

    override fun wantedUploads(query: String, limit: Int): Flow<InamiResult<List<RemoteTrack>>> = searchUploads(query, limit, wanted = true)

    private fun searchUploads(query: String, limit: Int, wanted: Boolean): Flow<InamiResult<List<RemoteTrack>>> = channelFlow {
        send(InamiResult.Loading)
        if (query.isBlank()) {
            send(InamiResult.Success(emptyList()))
            return@channelFlow
        }
        val settings = settingsRepository.observeSettings().first()
        val configuredStreamSources = buildSet {
            if (settings.streamingEnabled) add(StreamSource.NEWPIPE)
            if (settings.soundCloudSearchEnabled) add(StreamSource.SOUNDCLOUD)
        }
        if (settings.streamingEnabled && settings.streamingFallbacks.effective().directClientFallback) {
            applicationScope.launch { directClient.warmUp() }
        }
        val configuredSoulseek = settings.soulseekSearchEnabled && soulseekRepository.isPresent
        var enabledStreamSources = configuredStreamSources.filterTo(mutableSetOf()) { source ->
            sourceHealth.status(SEARCH_AREA, source.searchLabel()) != SourceHealthStatus.OFF
        }
        var includeSoulseek = configuredSoulseek &&
            sourceHealth.status(SEARCH_AREA, StreamSource.SOULSEEK.searchLabel()) != SourceHealthStatus.OFF
        if (enabledStreamSources.isEmpty() && !includeSoulseek) {
            enabledStreamSources = configuredStreamSources.toMutableSet()
            includeSoulseek = configuredSoulseek
        }
        // Soulseek files can't stand in for a stream, and its slow answers would only hold up the song.
        if (wanted && enabledStreamSources.isNotEmpty()) includeSoulseek = false
        if (enabledStreamSources.isEmpty() && !includeSoulseek) {
            send(InamiResult.Success(emptyList()))
            return@channelFlow
        }

        val aiMusic = aiMusicBlocklist.current()
        val cacheKey = searchCacheKey(
            query = query,
            limit = limit,
            strict = settings.strictYouTubeSearchEnabled,
            musicOnly = settings.ensureYouTubeMusicResults,
            sources = enabledStreamSources + setOfNotNull(StreamSource.SOULSEEK.takeIf { includeSoulseek }),
            aiMusic = aiMusic.fingerprint,
        ) + if (wanted) "#wanted" else ""
        cachedSearch(cacheKey)?.let { cached ->
            send(InamiResult.Success(cached))
            return@channelFlow
        }

        val resultsMap = ConcurrentHashMap<StreamSource, List<RemoteTrack>>()
        var lastError: Throwable? = null
        val hidAiMusic = AtomicBoolean(false)
        val explicitSongsKnown = AtomicBoolean(false)
        val withCovers = !wanted && settings.improveStreamedAlbumCovers && !settings.networking.isOffline
        val streamCovers = ConcurrentHashMap<String, CoverMatch>()
        val coverRequests: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val coversSincePublish = AtomicBoolean(false)
        val typedSongs = AtomicReference<List<CoverMatch>>(emptyList())
        val searchOutcomes = ConcurrentHashMap<String, SourceOutcome>()
        val emitLock = Mutex()
        // Credits are agreed on first, so catalog lookups ask for "Sidney Gish - Imposter Syndrome" and never for an
        fun rankNamed(): List<RemoteTrack> = SearchPipeline.rank(query, resultsMap.toMap(), streamCovers.toMap(), typedSongs.get())
            .filterNot { aiMusic.leavesOut(it, wanted) }
        suspend fun emitRanked(): List<RemoteTrack> = emitLock.withLock {
            coversSincePublish.set(false)
            val ranked = rankNamed()
            if (ranked.isNotEmpty()) send(InamiResult.Success(ranked))
            ranked
        }

        coroutineScope {
            val coverFlusher = if (withCovers) {
                launch {
                    while (true) {
                        delay(SEARCH_METADATA_FLUSH_MS)
                        if (coversSincePublish.get()) emitRanked()
                    }
                }
            } else {
                null
            }
            coroutineScope {
                if (withCovers && enabledStreamSources.isNotEmpty()) {
                    launch {
                        val songs = searchMetadata.songsFor(query.trim(), settings)
                        if (songs.isNotEmpty()) {
                            typedSongs.set(songs)
                            coversSincePublish.set(true)
                        }
                    }
                }
                // Every source waits for this, or an explicit song shows until the answer is in.
                val explicitSongs = launch { explicitSongsKnown.set(wanted || learnExplicitSongs(aiMusic, query)) }
                if (enabledStreamSources.isNotEmpty()) {
                    val activeExtractors = searchOrder.filter { it.backend in enabledStreamSources }
                    activeExtractors.forEach { extractor ->
                        launch {
                            if (sourceHealth.status(SEARCH_AREA, extractor.backend.searchLabel()) == SourceHealthStatus.SLOWED) {
                                delay(SEARCH_SLOWED_HEAD_START_MS)
                            }
                            val catalogSongs = if (extractor.backend == StreamSource.NEWPIPE && settings.ensureYouTubeMusicResults) {
                                async {
                                    runCatching { awaitDetached(SEARCH_BACKEND_TIMEOUT_MS) { extractor.searchSongs(query, limit) } }
                                        .getOrDefault(emptyList())
                                }
                            } else {
                                null
                            }
                            runCatching {
                                val regular = runCatching { awaitDetached(SEARCH_BACKEND_TIMEOUT_MS) { extractor.search(query, limit) } }
                                val songs = catalogSongs?.await().orEmpty()
                                explicitSongs.join()
                                if (regular.isFailure && songs.isNotEmpty()) songs
                                else SearchPipeline.withCatalogSongs(regular.getOrThrow(), songs)
                            }.onSuccess { hits ->
                                if (SearchTrace.enabled) {
                                    SearchTrace.record("QUERY", query)
                                    hits.forEach {
                                        SearchTrace.record("RAW", extractor.backend, it.title, it.artist, it.durationMs, it.viewCount, it.youtubeInfo?.videoId, it.youtubeInfo?.resultType)
                                    }
                                }
                                val processed = SearchPipeline.cleanProviderRows(
                                    query = query,
                                    rows = hits.filterNot { aiMusic.leavesOut(it, wanted) }.also { if (it.size < hits.size) hidAiMusic.set(true) },
                                    strict = settings.strictYouTubeSearchEnabled,
                                    musicOnly = settings.ensureYouTubeMusicResults,
                                )
                                searchOutcomes[extractor.backend.searchLabel()] =
                                    if (processed.isEmpty()) SourceOutcome.EMPTY else SourceOutcome.USEFUL

                                if (processed.isNotEmpty()) {
                                    resultsMap[extractor.backend] = processed
                                    val pending = if (withCovers) {
                                        SearchPipeline.agreed(resultsMap.toMap()).values.flatten().filter { track ->
                                            val info = track.coverLookupInfo() ?: return@filter false
                                            val key = SearchNaming.keyOf(info) ?: return@filter false
                                            val seconds = track.durationMs.takeIf { it > 0L }?.div(1000)?.toInt()
                                            val known = searchMetadata.peek(info, seconds, settings)
                                                ?.takeIf { it.artworkUrl != null }
                                            if (known != null) streamCovers[key] = known
                                            known == null && coverRequests.add(key)
                                        }
                                    } else {
                                        emptyList()
                                    }
                                    emitRanked()
                                    if (withCovers) {
                                        pending.forEach { track ->
                                            val info = track.coverLookupInfo() ?: return@forEach
                                            val key = SearchNaming.keyOf(info) ?: return@forEach
                                            launch {
                                                val seconds = track.durationMs.takeIf { it > 0L }?.div(1000)?.toInt()
                                                searchMetadata.resolve(info, seconds, settings)
                                                    ?.takeIf { it.artworkUrl != null }
                                                    ?.let { match ->
                                                        streamCovers[key] = match
                                                        coversSincePublish.set(true)
                                                    }
                                            }
                                        }
                                    }
                                }
                            }.onFailure { error ->
                                if (error is CancellationException) throw error
                                searchOutcomes[extractor.backend.searchLabel()] = SourceOutcome.FAILED
                                Log.w(TAG, "${extractor.backend} search failed", error)
                                lastError = error
                            }
                        }
                    }
                }

                if (includeSoulseek) {
                    launch {
                        try {
                            val soulseekSlowed = sourceHealth.status(
                                SEARCH_AREA,
                                StreamSource.SOULSEEK.searchLabel(),
                            ) == SourceHealthStatus.SLOWED
                            delay(SOULSEEK_SEARCH_SETTLE_MS + if (soulseekSlowed) SEARCH_SLOWED_HEAD_START_MS else 0L)
                            explicitSongs.join()
                            val soulseekLimit = limit.coerceAtLeast(SOULSEEK_SEARCH_LIMIT)
                            val verified = ConcurrentHashMap<String, CoverMatch>()
                            val parsed = ConcurrentHashMap<String, SoulseekTrackInfo>()
                            val built = HashMap<String, Triple<RemoteTrack, CoverMatch?, SoulseekTrackInfo>>()
                            val requested = HashSet<String>()
                            val enrichedSincePublish = AtomicBoolean(false)
                            val publishLock = Mutex()
                            var latest = emptyList<SoulseekSearchItem>()
                            fun infoOf(item: SoulseekSearchItem) =
                                parsed.getOrPut(item.stableId()) { SoulseekMatching.parseTrackInfo(item.fileName) }
                            suspend fun publish() = publishLock.withLock {
                                enrichedSincePublish.set(false)
                                val hits = latest.map { item ->
                                    val info = infoOf(item)
                                    val match = SearchNaming.keyOf(info)?.let { key ->
                                        verified[key] ?: searchMetadata.peek(info, item.durationSeconds, settings)
                                            ?.also { known -> verified[key] = known }
                                    }
                                    val cached = built[item.stableId()]
                                    if (cached != null && cached.second === match && cached.third == info) {
                                        cached.first
                                    } else {
                                        item.toRemoteTrack(info, match, withCovers)
                                            .also { built[item.stableId()] = Triple(it, match, info) }
                                    }
                                }
                                if (hits.isEmpty()) {
                                    emptyList()
                                } else {
                                    resultsMap[StreamSource.SOULSEEK] = hits
                                    emitRanked()
                                }
                            }
                            coroutineScope {
                                val flusher = launch {
                                    while (true) {
                                        delay(SEARCH_METADATA_FLUSH_MS)
                                        if (enrichedSincePublish.get()) publish()
                                    }
                                }
                                coroutineScope {
                                    soulseekRepository.get().get().search(query, soulseekLimit).collect { result ->
                                        latest = result.items
                                        SoulseekNameOrientation.parseAll(result.items).forEachIndexed { index, info ->
                                            parsed[result.items[index].stableId()] = info
                                        }
                                        val ranked = publish()
                                        if (settings.networking.isOffline) return@collect
                                        val byRank = ranked.mapNotNull { it.soulseekItem } + result.items
                                        byRank.forEach { item ->
                                            val info = infoOf(item)
                                            val key = SearchNaming.keyOf(info) ?: return@forEach
                                            if (verified.containsKey(key) || !requested.add(key)) return@forEach
                                            launch {
                                                searchMetadata.resolve(info, item.durationSeconds, settings)?.let { match ->
                                                    verified[key] = match
                                                    enrichedSincePublish.set(true)
                                                }
                                            }
                                        }
                                    }
                                }
                                flusher.cancel()
                                if (enrichedSincePublish.get()) publish()
                            }
                            searchOutcomes[StreamSource.SOULSEEK.searchLabel()] =
                                if (latest.isEmpty()) SourceOutcome.EMPTY else SourceOutcome.USEFUL
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            searchOutcomes[StreamSource.SOULSEEK.searchLabel()] = SourceOutcome.FAILED
                            Log.w(TAG, "Soulseek search failed", error)
                            lastError = error
                        }
                    }
                }
            }
            coverFlusher?.cancel()
        }

        if (searchOutcomes.isNotEmpty()) sourceHealth.reportRace(SEARCH_AREA, searchOutcomes)

        if (resultsMap.isEmpty() && hidAiMusic.get()) {
            send(InamiResult.Success(emptyList()))
        } else if (resultsMap.isEmpty()) {
            send(InamiResult.Error(lastError ?: IllegalStateException("All search backends exhausted")))
        } else {
            val final = rankNamed()
            if (SearchTrace.enabled) {
                final.forEachIndexed { i, t -> SearchTrace.record("FINAL", i + 1, t.title, t.artist, t.durationMs, t.backend, t.namedByCatalog) }
            }
            // A failed backend makes the merge partial; caching it would hide that source until a manual refresh.
            // Without the explicit marks the list may hold songs that belong hidden, so the next search asks again.
            if (lastError == null && explicitSongsKnown.get()) putSearch(cacheKey, final)
            send(InamiResult.Success(final))
        }
    }.flowOn(ioDispatcher)

    override suspend fun canonicalizeArtistName(name: String): String? =
        itunesLookup.canonicalArtist(name)

    private fun RemoteTrack.coverLookupInfo(): SoulseekTrackInfo? = SearchNaming.lookupInfo(this)

    override suspend fun withAlbumCover(track: RemoteTrack): RemoteTrack {
        val settings = settingsRepository.observeSettings().first()
        val normalized = track.withNormalizedDisplay()
        if (!settings.improveStreamedAlbumCovers || settings.networking.isOffline) return normalized
        val info = normalized.coverLookupInfo() ?: return normalized
        val seconds = track.durationMs.takeIf { it > 0L }?.div(1000)?.toInt()
        val match = try {
            searchMetadata.peek(info, seconds, settings) ?: searchMetadata.resolve(info, seconds, settings)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Cover lookup failed for ${track.title}", error)
            null
        }
        val artwork = match?.artworkUrl ?: return normalized
        return normalized.namedBy(match).copy(thumbnailUrl = artwork, album = normalized.album ?: match.album)
    }

    private fun RemoteTrack.withStreamCover(covers: Map<String, CoverMatch>): RemoteTrack = SearchNaming.withCover(this, covers)

    private fun RemoteTrack.namedBy(match: CoverMatch): RemoteTrack = SearchNaming.namedBy(this, match)

    private fun RemoteTrack.withNormalizedDisplay(): RemoteTrack = SearchPipeline.normalizedDisplay(this)

    /** Artist and title of an upload; a catalog song keeps its credit, and a dash in its title is part of the name. */
    private fun RemoteTrack.cleanCredit(credit: String): Pair<String, String> =
        if (youtubeInfo?.resultType == "song") {
            credit to withNormalizedDisplay().title
        } else {
            com.tanos.inami.data.internal.SoulseekMatching.normalizeArtistTitle(credit, title)
        }

    override fun normalizeTrackMetadata(track: RemoteTrack): RemoteTrack {
        if (track.namedByCatalog) return track
        val (artist, title) = track.cleanCredit(track.artist.orEmpty())
        return track.copy(
            artist = artist.takeIf { it.isNotBlank() } ?: track.artist,
            title = title.takeIf { it.isNotBlank() } ?: track.title,
        )
    }

    override fun cleanOnlineRows(rows: List<RemoteTrack>, purpose: com.tanos.inami.common.OnlineRowPurpose): List<RemoteTrack> =
        SearchPipeline.cleanOnlineRows(rows, purpose)

    override suspend fun cleanTrackMetadata(track: RemoteTrack): RemoteTrack {
        if (track.namedByCatalog) return track
        val visibleArtist = track.artist?.visibleTextOrNull()
        val (artist, title) = track.cleanCredit(visibleArtist.orEmpty())
        if (artist.isBlank()) {
            return track.copy(artist = visibleArtist, title = title.takeIf { it.isNotBlank() } ?: track.title)
        }
        val options = runCatching { settingsRepository.observeSettings().first().metadataEnricherOptions }
            .getOrDefault(emptySet())
            .ifEmpty { MetadataEnricherOption.entries.toSet() }
        val identity = metadataFetcher.identifyTrack(artist, title, track.durationMs, options)
            ?: com.tanos.inami.data.internal.SoulseekMatching.primaryArtist(artist)
                ?.let { primary -> metadataFetcher.identifyTrack(primary, title, track.durationMs, options) }
        val guests = guestsCreditedOn(artist)
        if (identity == null) {
            val (mainArtist, titled) = creditGuestsOnTitle(artist, title.ifBlank { track.title }, guests)
            return track.copy(artist = mainArtist.ifBlank { track.artist.orEmpty() }, title = titled)
        }
        Log.i(TAG, "\"$artist - $title\" identified by ${identity.source} as \"${identity.artist} - ${identity.title}\"")
        val (identityArtist, creditedTitle) = creditGuestsOnTitle(identity.artist, identity.title, guests)
        val identityTitle = creditedTitle.withSpeedTagsFrom(title)
        return track.copy(
            artist = identityArtist,
            title = identityTitle,
            thumbnailUrl = identity.artworkUrl ?: track.thumbnailUrl,
        )
    }

    private fun creditGuestsOnTitle(artist: String, title: String, knownGuests: String?): Pair<String, String> {
        val guests = guestsCreditedOn(artist) ?: knownGuests
        val mainArtist = artist.replace(GUEST_CREDIT_IN_ARTIST, "").trim()
        val titled = if (guests == null || GUEST_CREDIT_IN_TITLE.containsMatchIn(title)) title else "$title (feat. $guests)"
        return mainArtist to titled
    }

    private fun guestsCreditedOn(artist: String): String? =
        GUEST_CREDIT_IN_ARTIST.find(artist)?.groupValues?.get(1)?.trim()?.takeIf(String::isNotEmpty)

    override suspend fun albumTracks(artist: String, album: String) =
        albumCatalogLookup.albumTracks(artist, album)

    override fun searchArtists(query: String, limit: Int): Flow<InamiResult<List<RemoteArtist>>> = flow {
        emit(InamiResult.Loading)
        if (query.isBlank()) {
            emit(InamiResult.Success(emptyList()))
            return@flow
        }
        val result = runCatching {
            withTimeout(ARTIST_SEARCH_TIMEOUT_MS) { artistSearchService.search(query, limit) }
                .filterNot(aiMusicBlocklist.current()::blocks)
        }
        result.onSuccess { artists ->
            Log.i(TAG, "Artist search returned ${artists.size} results for \"$query\"")
            emit(InamiResult.Success(artists))
        }.onFailure { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Artist search failed for \"$query\"", error)
            emit(InamiResult.Error(error))
        }
    }.flowOn(ioDispatcher)



    override suspend fun resolve(track: RemoteTrack): InamiResult<StreamResult> =
        withPlayable(track) { resolveStream(it, ResolveMode.PLAY) }

    override suspend fun resolveForDownload(track: RemoteTrack, refused: StreamResult?): InamiResult<StreamResult> =
        withContext(ioDispatcher) {
            if (!track.backend.isYouTube() || track.youTubeVideoId() == null) {
                return@withContext InamiResult.Error(IOException("Not a YouTube song"))
            }
            refused?.let {
                refuseLaneThatServed(track, it, System.currentTimeMillis())
                urlCache.invalidate(track.urlKey(light = false))
            }
            val lanes = quickLanesFor(track, settingsRepository.observeSettings().first().streamingFallbacks.effective())
            if (refused != null && lanes.all { laneRefusals.isRefused(track.sourceUrl, it) }) {
                return@withContext InamiResult.Error(IOException("YouTube refused every source"))
            }
            withTimeoutOrNull(RESOLVE_CEILING_MS) { runCatchingResolve { quickResolve(track, lanes, StreamPick(light = false)) } }
                ?: InamiResult.Error(IOException("Stream resolve stopped after ${RESOLVE_CEILING_MS / 1_000} s"))
        }

    override suspend fun playableTrack(track: RemoteTrack): Result<RemoteTrack?> =
        when {
            OnlineLookup.isLookup(track.sourceUrl) -> lookUp(track)
            track.spotifyUri == null -> Result.success(track)
            else -> spotifySongs.recordingOf(track)
        }

    /**
     * The upload of a song queued by name only, still shown under the name it was tapped with. It is searched for once:
     * the player and the similar songs share a running search, and later plays use the upload found then.
     */
    private suspend fun lookUp(track: RemoteTrack, again: Boolean = false): Result<RemoteTrack> {
        val found = foundUploads.get(track.sourceUrl).takeIf { !again }
            ?: lookups.join(track.sourceUrl) { searchFor(track) }.getOrElse { return Result.failure(it) }
        val hit = found.track
        return Result.success(
            hit.copy(
                title = track.title,
                artist = track.artist ?: hit.artist,
                durationMs = sequenceOf(track.durationMs, found.releasedMs, hit.durationMs).firstOrNull { it > 0L } ?: 0L,
                thumbnailUrl = track.thumbnailUrl ?: hit.thumbnailUrl,
            ),
        )
    }

    /** Official song or an upload of its length, then the song on its album's page, then an upload of another length. */
    private suspend fun searchFor(track: RemoteTrack): Result<FoundUpload> {
        val artist = track.artist.orEmpty()
        val name = "$artist ${track.title}".trim()
        val queries = listOf(name, "$name official audio")
        var asked = false
        var released: ReleasedSong? = null
        suspend fun released(): ReleasedSong? {
            if (!asked) released = itunesLookup.releasedSong(track.title, artist)
            asked = true
            return released
        }
        val found = try {
            findRecording(track.title, artist, track.durationMs, queries) { released()?.lengthMs ?: 0L }?.let(::FoundUpload)
                ?: run {
                    val lengthMs = track.durationMs.takeIf { it > 0L } ?: released()?.lengthMs ?: 0L
                    songOnAlbum(track, artist, listOfNotNull(track.album, released()?.album), lengthMs)?.let(::FoundUpload)
                        ?: uploadOfOtherLength(track.title, artist, lengthMs, queries)?.let { FoundUpload(it, lengthMs) }
                }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return Result.failure(error)
        } ?: return Result.failure(UserFacingException("Couldn't find “${track.title}” online."))
        val lengthChecked = track.durationMs > 0L || released != null
        // Without a length to compare, this may be an altered copy: fine to play once, not to keep.
        if ((found.isOfficial || lengthChecked) && !aiMusicBlocklist.current().blocks(found.track)) foundUploads.put(track.sourceUrl, found)
        return Result.success(found)
    }

    private suspend fun songOnAlbum(track: RemoteTrack, artist: String, albums: List<String>, lengthMs: Long): RemoteTrack? =
        albums.filter(String::isNotBlank).distinct().firstNotNullOfOrNull { album ->
            withTimeoutOrNull(ALBUM_SEARCH_WAIT_MS) { youtubeMusic.get().songOnAlbum(track.title, artist, album, lengthMs) }?.getOrNull()
        }

    private suspend fun <T> withPlayable(track: RemoteTrack, resolve: suspend (RemoteTrack) -> InamiResult<T>): InamiResult<T> {
        aiMusicBlock(track)?.let { return it }
        val remembered = OnlineLookup.isLookup(track.sourceUrl) && foundUploads.get(track.sourceUrl) != null
        val playable = playableTrack(track).getOrElse { return InamiResult.Error(it) }
            ?: return InamiResult.Error(UserFacingException("This song isn't on YouTube Music, so it can't play here."))
        val result = resolveInstead(track, playable, resolve)
        if (!remembered || result !is InamiResult.Error || result.throwable.isAiMusicBlock()) return result
        // The upload found earlier may be gone since.
        val other = lookUp(track, again = true).getOrNull()?.takeIf { it.sourceUrl != playable.sourceUrl } ?: return result
        return resolveInstead(track, other, resolve)
    }

    private suspend fun <T> resolveInstead(
        track: RemoteTrack,
        playable: RemoteTrack,
        resolve: suspend (RemoteTrack) -> InamiResult<T>,
    ): InamiResult<T> {
        if (playable.sourceUrl != track.sourceUrl) playable.youTubeVideoId()?.let { youTubeHealth.queued(it, track.sourceUrl) }
        return aiMusicBlock(playable) ?: resolve(playable)
    }

    private suspend fun aiMusicBlock(track: RemoteTrack): InamiResult.Error? =
        if (aiMusicBlocklist.current().blocks(track)) InamiResult.Error(AiMusicBlockedException(track.title)) else null

    /** Queued and playlist songs come without a channel; the stream names it, so the last check happens here. */
    private suspend fun InamiResult<StreamResult>.unlessAiMusic(track: RemoteTrack): InamiResult<StreamResult> {
        val stream = (this as? InamiResult.Success)?.data ?: return this
        val channelId = stream.channelId ?: return this
        val videoId = stream.sourceUrl?.let(::youtubeVideoIdOf) ?: track.youTubeVideoId() ?: track.sourceId
        if (!aiMusicBlocklist.current().blocks(stream.artist?.uploaderArtistOrNull(), listOf(channelId), videoId)) return this
        // The saved address forgets its channel, so it must not outlive this answer.
        listOf(true, false).forEach { light -> urlCache.invalidate(track.urlKey(light)) }
        return InamiResult.Error(AiMusicBlockedException(track.title))
    }

    private suspend fun resolveStream(
        track: RemoteTrack,
        mode: ResolveMode,
        forceRefresh: Boolean = false,
    ): InamiResult<StreamResult> = withContext(ioDispatcher) {
        val startedAtNanos = System.nanoTime()
        // One pass across every source; a blocked or offline device fails in seconds instead of retrying for minutes.
        withTimeoutOrNull(RESOLVE_CEILING_MS) { resolveWithinBudget(track, mode, forceRefresh) }?.unlessAiMusic(track)
            ?: InamiResult.Error(IOException("Stream resolve stopped after ${RESOLVE_CEILING_MS / 1_000} s")).also {
                if (mode == ResolveMode.PLAY && track.backend.isYouTube()) track.youTubeVideoId()?.let(youTubeHealth::songFailed)
            }.also { report(track, mode, forceRefresh, it, startedAtNanos) }
    }

    private fun report(track: RemoteTrack, mode: ResolveMode, again: Boolean, result: InamiResult<StreamResult>, startedAtNanos: Long) {
        val failed = result as? InamiResult.Error
        PerfDiagnostics.event(if (failed != null && mode == ResolveMode.PLAY) "stream_failed" else "stream_result") {
            val ms = (System.nanoTime() - startedAtNanos) / 1_000_000L
            val outcome = when (result) {
                is InamiResult.Success -> "from=${result.data.backend} host=${hostOf(result.data.url)} " +
                    "client=${streamUrlParam(result.data.url, "c")} itag=${streamItagOf(result.data.url)} mime=${PerfDiagnostics.quote(result.data.mimeType)} " +
                    "kbps=${result.data.bitrateKbps} expiresAt=${result.data.expiresAtMillis} standIn=${PerfDiagnostics.quote(result.data.sourceUrl)}"
                is InamiResult.Error -> "error=${PerfDiagnostics.quote(reasonsOf(result.throwable))}"
                else -> ""
            }
            "song=${PerfDiagnostics.quote(track.sourceId)} source=${track.backend} mode=$mode again=$again ms=$ms $outcome"
        }
    }

    private fun hostOf(url: String): String? = runCatching { java.net.URI(url).host }.getOrNull()

    private fun reasonsOf(error: Throwable): String {
        val sources = (error as? StreamFailuresException)?.failures.orEmpty().joinToString(" | ") { it.toString() }
        return generateSequence(error) { it.cause }.take(4).joinToString(" < ") { "${it.javaClass.simpleName}: ${it.message}" } + " $sources"
    }

    private suspend fun resolveWithinBudget(
        track: RemoteTrack,
        mode: ResolveMode,
        forceRefresh: Boolean,
    ): InamiResult<StreamResult> =
        withContext(ioDispatcher) {
            if (track.backend == StreamSource.SOULSEEK) {
                return@withContext InamiResult.Error(
                    UserFacingException("Soulseek results are download-only. Use the download action instead."),
                )
            }
            val settings = settingsRepository.observeSettings().first()
            val providerEnabled = when (track.backend) {
                // SoundCloud stand-ins for YouTube songs must keep playing when the SoundCloud chip is off.
                StreamSource.SOUNDCLOUD ->
                    settings.soundCloudSearchEnabled || settings.streamingFallbacks.effective().soundCloudFallback
                else -> settings.streamingEnabled
            }
            if (!providerEnabled) {
                val provider = if (track.backend == StreamSource.SOUNDCLOUD) "SoundCloud" else "YouTube"
                return@withContext InamiResult.Error(
                    UserFacingException("Turn on $provider in Settings › Accounts & sources to stream."),
                )
            }
            val light = settings.networking.playsSmallStreams
            // The song may have started before the phone left Wi-Fi, so both of its addresses count as refused.
            val refused = if (forceRefresh) {
                listOf(light, !light).mapNotNull { urlCache.invalidateWithAge(track.urlKey(it)) }.maxByOrNull { it.storedAtMillis }
            } else {
                null
            }
            refused?.let { refuseLaneThatServed(track, it.stream, it.storedAtMillis) }
            val pick = StreamPick(itag = refused?.stream?.url?.let(::streamItagOf), light = light)
            if (!forceRefresh) {
                urlCache.get(track.urlKey(light), playForMs = track.durationMs)?.let {
                    PerfDiagnostics.event("stream_cached") { "song=${PerfDiagnostics.quote(track.sourceId)} from=${it.backend} expiresAt=${it.expiresAtMillis}" }
                    Log.i(TAG, "Using cached ${it.backend} stream URL for ${track.sourceId}")
                    return@withContext InamiResult.Success(it)
                }
            }
            val fallbacks = settings.streamingFallbacks.effective()
            val quickLanes = quickLanesFor(track, fallbacks)
            val canFallBack = track.backend == StreamSource.SOUNDCLOUD && settings.streamingEnabled &&
                fallbacks.youTubeFallbackForSoundCloud
            val knownProtected = canFallBack && track.sourceUrl in protectedSoundCloudUrls
            val fallbackFailures: MutableList<StreamFailure> = java.util.Collections.synchronizedList(mutableListOf())
            if (mode == ResolveMode.PREFETCH) {
                if (quickLanes.isEmpty()) return@withContext noEngineError()
                val own = if (knownProtected) null else runCatchingResolve { quickResolve(track, quickLanes, pick) }
                // A SoundCloud song SoundCloud cannot stream is played from YouTube; a play waiting on this prefetch
                // must get that stand-in, not a failure.
                if (own is InamiResult.Success || !canFallBack || track.sourceUrl !in protectedSoundCloudUrls) {
                    return@withContext own ?: noEngineError()
                }
                val standInOutcomes = StreamFallbackGate.newOutcomes()
                val standIn = youTubeStandInFor(
                    track,
                    fallbacks,
                    standInOutcomes,
                    quickOnly = true,
                    failures = fallbackFailures,
                    light = light,
                ).also { streamGate.report(standInOutcomes) }
                    ?: return@withContext own?.let { withFallbackFailures(it, fallbackFailures) }
                        ?: InamiResult.Error(StreamFailuresException(fallbackFailures.toList()))
                urlCache.put(track.urlKey(light), standIn)
                return@withContext InamiResult.Success(standIn)
            }
            var primaryResult: InamiResult<StreamResult> = InamiResult.Error(ResolveException(ResolveError.UnsupportedProtectedStream))
            val soundCloudHeadStart = if (track.backend.isYouTube() && fallbacks.soundCloudFallback) {
                applicationScope.async {
                    delay(STAND_IN_HEAD_START_MS)
                    soundCloudStandInFor(track)
                }
            } else {
                null
            }
            val outcomes = StreamFallbackGate.newOutcomes()
            val stages = fallbackStages(track, fallbacks, canFallBack, outcomes, fallbackFailures, light) {
                soundCloudHeadStart?.await() ?: soundCloudStandInFor(track)
            }
            val outcome = try {
                racePrimaryWithFallbacks(
                    primary = {
                        if (knownProtected) {
                            null
                        } else {
                            resolveWithEngines(track, quickLanes, pick)
                                .also { primaryResult = it }
                                .let { (it as? InamiResult.Success)?.data }
                        }
                    },
                    fallbacks = stages.map { it.second },
                    racedCount = fallbacks.parallelFallbacks,
                    graceMs = FALLBACK_GRACE_MS,
                    onFallbackFailure = { index, error ->
                        Log.w(TAG, "${stages[index].first} fallback failed for ${track.sourceId}", error)
                        PerfDiagnostics.event("stream_fallback") {
                            "song=${PerfDiagnostics.quote(track.sourceId)} name=${PerfDiagnostics.quote(stages[index].first)} error=${PerfDiagnostics.quote(reasonsOf(error))}"
                        }
                        fallbackFailures += StreamFailure(
                            stages[index].first,
                            error.message ?: error.javaClass.simpleName,
                        )
                    },
                )
            } finally {
                soundCloudHeadStart?.cancel()
                streamGate.report(outcomes)
            }
            val primaryError = (primaryResult as? InamiResult.Error)?.throwable
            val primaryProtected = primaryError?.let { error ->
                generateSequence(error) { it.cause }
                    .filterIsInstance<ResolveException>()
                    .any { it.error == ResolveError.UnsupportedProtectedStream }
            } == true
            if (track.backend == StreamSource.SOUNDCLOUD && primaryProtected) {
                protectedSoundCloudUrls += track.sourceUrl
            }
            when {
                outcome == null -> withFallbackFailures(primaryResult, fallbackFailures)
                !outcome.second -> InamiResult.Success(outcome.first)
                else -> {
                    Log.i(TAG, "Playing a fallback for ${track.sourceId}: ${outcome.first.sourceUrl ?: "Invidious"}")
                    // Cached under the song's own URL so replays skip the sources that just failed.
                    urlCache.put(track.urlKey(light), outcome.first)
                    InamiResult.Success(outcome.first)
                }
            }
        }

    /**
     * A 403 on a URL that was just minted means the service refuses that client's URLs for this song (some clients
     * lose access to some videos). The client sits this song out for a while, and its health records the failure.
     * A 403 on a URL that is at or near its expiry is the signature dying, not a refusal: the same lane gets the
     * next URL, otherwise one long SoundCloud set would ban SoundCloud for half an hour. A URL with hours left was
     * refused whatever its age (preloaded URLs sit in the cache for minutes). Refusals on several songs in a row mean
     * the client lost access as a whole, so it sits out every song for a while instead of failing each one in turn.
     */
    private fun refuseLaneThatServed(track: RemoteTrack, stream: StreamResult, storedAtMillis: Long) {
        val client = streamUrlParam(stream.url, "c")?.uppercase()
        val lane = laneRefusals.laneOf(stream.url)
            ?: ResolveLane.DIRECT.takeIf { client != null && directClient.isOnlyAskedHere(client) }
            ?: return
        val now = System.currentTimeMillis()
        val nearExpiry = stream.expiresAtMillis?.let { it <= now + EXPIRY_GRACE_MS } ?: false
        if (nearExpiry) return
        if (stream.expiresAtMillis == null && now - storedAtMillis >= CLIENT_REFUSAL_WINDOW_MS) return
        laneRefusals.refuse(listOfNotNull(track.sourceUrl, stream.sourceUrl), lane)
        if (lane.backend.isYouTube()) track.youTubeVideoId()?.let(youTubeHealth::playbackRefused)
        if (lane == ResolveLane.DIRECT && client != null) directClient.refusedDuringPlayback(client)
        laneHealth.recordFailure(lane)
        poTokenMinter.invalidate(null)
        PerfDiagnostics.event("stream_refused") {
            "song=${PerfDiagnostics.quote(track.sourceId)} engine=${lane.name} client=$client ageMs=${now - storedAtMillis} expiresAt=${stream.expiresAtMillis} error=refused_while_playing"
        }
        Log.i(TAG, "YouTube refused ${lane.name}'s URL for ${track.sourceId}; asking the other clients")
    }

    private fun quickLanesFor(track: RemoteTrack, fallbacks: StreamingFallbackSettings): List<ResolveLane> {
        val lanes = when (track.backend) {
            StreamSource.SOUNDCLOUD -> listOf(ResolveLane.SC_DIRECT, ResolveLane.SC_NEWPIPE)
            StreamSource.NEWPIPE, StreamSource.YT_DLP -> buildList {
                val direct = fallbacks.directClientFallback &&
                    track.youTubeVideoId() != null &&
                    !streamGate.isOff(StreamFallbackSource.ALTERNATE_CLIENT)
                when {
                    !direct -> add(ResolveLane.NEWPIPE)
                    streamGate.headStartMs(StreamFallbackSource.ALTERNATE_CLIENT) > 0L -> {
                        add(ResolveLane.NEWPIPE)
                        add(ResolveLane.DIRECT)
                    }
                    else -> {
                        add(ResolveLane.DIRECT)
                        add(ResolveLane.NEWPIPE)
                    }
                }
            }
            StreamSource.SOULSEEK, StreamSource.SERVER -> emptyList()
        }.filter { lane -> lane == ResolveLane.DIRECT || lane.backend in extractorByBackend }
        val allowed = lanes.filterNot { lane -> laneRefusals.isRefused(track.sourceUrl, lane) }
        return allowed.ifEmpty { lanes }
    }

    private suspend fun resolveWithEngines(
        track: RemoteTrack,
        quickLanes: List<ResolveLane>,
        pick: StreamPick,
    ): InamiResult<StreamResult> {
        val ytDlpUsable = track.backend.isYouTube() && StreamSource.YT_DLP in extractorByBackend &&
            !laneRefusals.isRefused(track.sourceUrl, ResolveLane.YT_DLP)
        val stages = engineStages(
            hasQuick = quickLanes.isNotEmpty(),
            quickRefused = quickLanes.all { laneRefusals.isRefused(track.sourceUrl, it) },
            ytDlpStartAfterMs = if (ytDlpUsable) ytDlpStartAfterMs(quickLanes) else null,
        )
        if (stages.isEmpty()) return noEngineError()
        val (winner, failures) = raceHedged(
            scope = applicationScope,
            tasks = stages,
            run = { stage ->
                when (stage) {
                    EngineStage.QUICK -> quickResolve(track, quickLanes, pick)
                    EngineStage.YT_DLP -> {
                        check(track.sourceUrl !in protectedSoundCloudUrls) { "SoundCloud cannot stream this song" }
                        ytDlpResolves.join(track.urlKey(pick.light)) { runLane(ResolveLane.YT_DLP, track, pick) }
                    }
                }
            },
        )
        val videoId = track.takeIf { it.backend.isYouTube() }?.youTubeVideoId()
        if (winner != null) {
            videoId?.let(youTubeHealth::addressFound)
            return InamiResult.Success(winner)
        }
        val laneFailures = failures.flatMap { (stage, error) ->
            (error as? LaneFailures)?.failures ?: listOf(stage.lane to error)
        }
        videoId?.let(youTubeHealth::songFailed)
        return laneFailureError(laneFailures)
    }

    private fun ytDlpStartAfterMs(quickLanes: List<ResolveLane>): Long = when {
        quickLanes.isEmpty() || quickLanes.all(laneHealth::isOpen) -> 0L
        laneHealth.isOpen(ResolveLane.YT_DLP) -> ONLY_WHEN_OTHERS_FAIL_MS
        else -> laneHealth.scheduleEndMs(laneHealth.schedule(quickLanes))
    }

    private suspend fun quickResolve(track: RemoteTrack, lanes: List<ResolveLane>, pick: StreamPick): StreamResult =
        quickResolves.join(track.urlKey(pick.light)) {
            val (winner, failures) = raceHedged(
                scope = applicationScope,
                tasks = laneHealth.schedule(lanes),
                run = { lane -> runLane(lane, track, pick) },
            )
            winner ?: throw LaneFailures(failures)
        }

    private suspend fun runLane(lane: ResolveLane, track: RemoteTrack, pick: StreamPick): StreamResult {
        val startedAtNanos = System.nanoTime()
        val stream = try {
            withTimeoutOrNull(lane.timeoutMs) { resolveOn(lane, track, pick).requirePlayableUrl() }
                ?: throw IOException("${lane.name} timed out after ${lane.timeoutMs / 1_000} s")
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            // A lane that lost the race is interrupted mid-request; that is not a failure of the lane.
            if (!currentCoroutineContext().isActive) throw CancellationException("${lane.name} lost the race").apply { initCause(error) }
            // A song SoundCloud cannot stream says nothing about SoundCloud's health; it is remembered instead, so the
            // next play goes straight to its YouTube upload.
            val unplayableOnSoundCloud = lane.backend == StreamSource.SOUNDCLOUD && error.isSoundCloudUnplayable()
            if (unplayableOnSoundCloud) protectedSoundCloudUrls += track.sourceUrl
            if (!unplayableOnSoundCloud && !error.isProtectedStreamFailure()) laneHealth.recordFailure(lane)
            if (lane == ResolveLane.DIRECT && !error.isProtectedStreamFailure() &&
                error.isRetryableResolverFailure(ResolveLane.DIRECT.backend)
            ) {
                streamGate.report(StreamFallbackSource.ALTERNATE_CLIENT, SourceOutcome.FAILED)
            }
            if (lane.backend.isYouTube()) track.youTubeVideoId()?.let { youTubeHealth.sourceFailed(it, error) }
            PerfDiagnostics.event("stream_engine") {
                "song=${PerfDiagnostics.quote(track.sourceId)} engine=${lane.name} ms=${(System.nanoTime() - startedAtNanos) / 1_000_000L} error=${PerfDiagnostics.quote(reasonsOf(error))}"
            }
            Log.w(TAG, "${lane.name} failed for ${track.sourceId}", error)
            throw error
        }
        val elapsedMs = (System.nanoTime() - startedAtNanos) / 1_000_000L
        laneHealth.recordSuccess(lane, elapsedMs)
        PerfDiagnostics.event("stream_engine") {
            "song=${PerfDiagnostics.quote(track.sourceId)} engine=${lane.name} ms=$elapsedMs client=${streamUrlParam(stream.url, "c")} host=${hostOf(stream.url)}"
        }
        if (lane == ResolveLane.DIRECT) {
            streamGate.report(StreamFallbackSource.ALTERNATE_CLIENT, SourceOutcome.USEFUL)
        }
        laneRefusals.served(stream.url, lane)
        urlCache.put(track.urlKey(pick.light), stream)
        Log.i(
            TAG,
            "Resolved ${track.sourceId} via ${lane.name} in ${elapsedMs} ms: " +
                "host=${runCatching { java.net.URI(stream.url).host }.getOrNull()} " +
                "mime=${stream.mimeType} delivery=${stream.deliveryMethod} bitrate=${stream.bitrateKbps} " +
                "headers=${stream.httpHeaders.keys} expiresAt=${stream.expiresAtMillis}",
        )
        return stream
    }

    private suspend fun resolveOn(lane: ResolveLane, track: RemoteTrack, pick: StreamPick): StreamResult = when (lane) {
        ResolveLane.DIRECT ->
            directClient.resolve(track.youTubeVideoId() ?: error("No YouTube video ID in ${track.sourceUrl}"), pick)
        // alone, so a hung direct call cannot spend the whole budget.
        ResolveLane.SC_DIRECT -> soundCloudExtractor().resolve(track, pick)
        ResolveLane.SC_NEWPIPE -> soundCloudExtractor().resolveFallback(track)
        else -> (extractorByBackend[lane.backend] ?: error("${lane.name} is not available")).resolve(track, pick)
    }

    private fun soundCloudExtractor(): StreamExtractor =
        extractorByBackend[StreamSource.SOUNDCLOUD] ?: error("SoundCloud is not available")

    /** Small and best formats live apart, so back on Wi-Fi a song isn't stuck with its small one. */
    private fun RemoteTrack.urlKey(light: Boolean): String = if (light) "$sourceUrl#light" else sourceUrl

    private fun RemoteTrack.youTubeVideoId(): String? = youtubeInfo?.videoId ?: youtubeVideoIdOf(sourceUrl)

    private suspend fun runCatchingResolve(block: suspend () -> StreamResult): InamiResult<StreamResult> = try {
        InamiResult.Success(block())
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (failures: LaneFailures) {
        laneFailureError(failures.failures)
    } catch (error: Exception) {
        InamiResult.Error(error)
    }

    private fun laneFailureError(failures: List<Pair<ResolveLane, Throwable>>): InamiResult.Error {
        if (failures.isEmpty()) return noEngineError()
        val report = failures.map { (lane, error) ->
            StreamFailure(lane.label, error.message ?: error.javaClass.simpleName)
        }
        val protectedFailure = failures.firstOrNull { (_, error) -> error.isProtectedStreamFailure() }
        val cause = protectedFailure
            ?.let { ResolveException(ResolveError.UnsupportedProtectedStream, it.second) }
            ?: failures.last().second
        return InamiResult.Error(StreamFailuresException(report, cause))
    }

    /** Adds the failed stand-ins to the primary error so the dialog can name every source that was tried. */
    private fun withFallbackFailures(
        primary: InamiResult<StreamResult>,
        fallbackFailures: List<StreamFailure>,
    ): InamiResult<StreamResult> {
        if (fallbackFailures.isEmpty()) return primary
        val error = (primary as? InamiResult.Error)?.throwable
        val primaryFailures = error?.streamFailures().orEmpty().ifEmpty {
            listOfNotNull(
                error?.let { StreamFailure(it.resolvedSourceLabel(), it.message ?: it.javaClass.simpleName) },
            )
        }
        val merged = (primaryFailures + fallbackFailures).distinctBy { it.source to it.reason }
        return InamiResult.Error(StreamFailuresException(merged, error))
    }

    private fun Throwable.resolvedSourceLabel(): String =
        generateSequence(this) { it.cause }
            .filterIsInstance<ResolveException>()
            .firstOrNull()
            ?.error
            ?.let { if (it == ResolveError.UnsupportedProtectedStream) "SoundCloud" else "Stream" }
            ?: "Stream"

    private fun noEngineError(): InamiResult.Error =
        InamiResult.Error(UserFacingException("No online source is on. Choose one in Settings › Accounts & sources."))

    private fun fallbackStages(
        track: RemoteTrack,
        fallbacks: StreamingFallbackSettings,
        soundCloudToYouTube: Boolean,
        outcomes: MutableMap<String, SourceOutcome>,
        failures: MutableList<StreamFailure>?,
        light: Boolean,
        soundCloudStage: (suspend () -> StreamResult?)? = null,
    ): List<Pair<String, suspend () -> StreamResult?>> = when {
        soundCloudToYouTube -> listOf(
            StreamFallbackSource.YOUTUBE to stage(StreamFallbackSource.YOUTUBE, outcomes) {
                youTubeStandInFor(track, fallbacks, outcomes, failures = failures, light = light)
            },
        )
        track.backend.isYouTube() -> {
            val videoId = track.youtubeInfo?.videoId ?: youtubeVideoIdOf(track.sourceUrl)
            val stages = buildList<Pair<String, suspend () -> StreamResult?>> {
                if (fallbacks.invidiousFallback && videoId != null) {
                    add(
                        StreamFallbackSource.INVIDIOUS to stage(StreamFallbackSource.INVIDIOUS, outcomes) {
                            withTimeout(INVIDIOUS_FALLBACK_TIMEOUT_MS) {
                                invidiousClient.resolve(videoId, fallbacks.invidiousInstances, light).requirePlayableUrl()
                            }
                        },
                    )
                }
                if (fallbacks.soundCloudFallback) {
                    add(
                        StreamFallbackSource.SOUNDCLOUD to stage(StreamFallbackSource.SOUNDCLOUD, outcomes) {
                            soundCloudStage?.invoke() ?: soundCloudStandInFor(track)
                        },
                    )
                }
            }
            val allowed = stages.filterNot { streamGate.isOff(it.first) }.ifEmpty { stages }
            allowed.sortedBy { streamGate.rank(it.first) }
        }
        else -> emptyList()
    }

    private fun stage(
        source: String,
        outcomes: MutableMap<String, SourceOutcome>,
        block: suspend () -> StreamResult?,
    ): suspend () -> StreamResult? = {
        streamGate.stage(source, outcomes, conclusive = { error -> !error.isProtectedStreamFailure() }, block = block)
    }

    /** A SoundCloud song SoundCloud cannot stream (DRM, region): its YouTube upload, or that upload's own fallbacks. */
    private suspend fun youTubeStandInFor(
        track: RemoteTrack,
        fallbacks: StreamingFallbackSettings,
        outcomes: MutableMap<String, SourceOutcome>,
        quickOnly: Boolean = false,
        failures: MutableList<StreamFailure>? = null,
        light: Boolean,
    ): StreamResult? {
        val searchQuery = standInQuery(track) ?: return null
        Log.i(
            TAG,
            "SoundCloud direct resolve failed for ${track.sourceId}, attempting YouTube fallback search for \"$searchQuery\"",
        )
        val youTubeTrack = try {
            withTimeoutOrNull(STAND_IN_SEARCH_TIMEOUT_MS) {
                searchOrder.firstOrNull { it.backend == StreamSource.NEWPIPE }?.search(searchQuery, limit = 5)
                    ?.filterNot { aiMusicBlocklist.current().blocks(it) || it.isOtherVersionOf(track.title) || !it.lengthFits(track.durationMs) }
                    // Many SoundCloud songs credit only their uploader, so without a sure match the top hit has to do.
                    ?.let { hits -> rankStandIns(track, hits).firstOrNull() ?: hits.firstOrNull() }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "YouTube fallback search failed for ${track.sourceId}", error)
            failures?.add(StreamFailure("YouTube", "search failed: ${error.message ?: error.javaClass.simpleName}"))
            null
        }
        if (youTubeTrack == null) {
            Log.w(TAG, "YouTube fallback found no match for ${track.sourceId}")
            failures?.add(StreamFailure("YouTube", "no matching upload found"))
            return null
        }
        val youTubeLanes = quickLanesFor(youTubeTrack, fallbacks)
        val result = if (quickOnly) {
            runCatchingResolve { quickResolve(youTubeTrack, youTubeLanes, StreamPick(light = light)) }
        } else {
            resolveWithEngines(youTubeTrack, youTubeLanes, StreamPick(light = light))
        }
        val resolved = when (result) {
            is InamiResult.Success -> result.data
            is InamiResult.Error -> {
                Log.w(TAG, "YouTube fallback resolve failed for ${track.sourceId}", result.throwable)
                result.throwable.streamFailures().forEach { failure ->
                    failures?.add(StreamFailure("YouTube/${failure.source}", failure.reason))
                }
                if (quickOnly) null else youTubeFallbacks(youTubeTrack, fallbacks, allowSoundCloud = false, outcomes = outcomes, light = light)
            }
            InamiResult.Loading -> null
        } ?: return null
        Log.i(TAG, "Successfully resolved SoundCloud track \"${track.title}\" (${track.sourceId}) via YouTube fallback")
        return resolved.copy(
            sourceUrl = youTubeTrack.sourceUrl,
            title = youTubeTrack.title.ifBlank { resolved.title.orEmpty() }.ifBlank { null },
            artist = youTubeTrack.artist ?: resolved.artist,
        )
    }

    /**
     * Last resorts once every extractor failed on a YouTube song: Invidious relays that exact upload from another
     * address, and SoundCloud may hold the same recording. Both start together; Invidious wins whenever it works.
     */
    private suspend fun youTubeFallbacks(
        track: RemoteTrack,
        fallbacks: StreamingFallbackSettings,
        allowSoundCloud: Boolean,
        outcomes: MutableMap<String, SourceOutcome>,
        light: Boolean,
    ): StreamResult? {
        val videoId = track.youtubeInfo?.videoId ?: youtubeVideoIdOf(track.sourceUrl)
        val stages = buildList<Pair<String, suspend () -> StreamResult?>> {
            if (fallbacks.invidiousFallback && videoId != null) {
                add(
                    StreamFallbackSource.INVIDIOUS to stage(StreamFallbackSource.INVIDIOUS, outcomes) {
                        withTimeout(INVIDIOUS_FALLBACK_TIMEOUT_MS) {
                            invidiousClient.resolve(videoId, fallbacks.invidiousInstances, light).requirePlayableUrl()
                        }
                    },
                )
            }
            if (allowSoundCloud && fallbacks.soundCloudFallback) {
                add(
                    StreamFallbackSource.SOUNDCLOUD to stage(StreamFallbackSource.SOUNDCLOUD, outcomes) {
                        soundCloudStandInFor(track)
                    },
                )
            }
        }
        if (stages.isEmpty()) return null
        val allowed = stages.filterNot { streamGate.isOff(it.first) }.ifEmpty { stages }
        val ordered = allowed.sortedBy { streamGate.rank(it.first) }
        return firstByPriority(ordered.map { it.second }) { index, error ->
            Log.w(TAG, "${ordered[index].first} fallback failed for ${track.sourceId}", error)
        }?.also { Log.i(TAG, "Resolved ${track.sourceId} via ${it.sourceUrl ?: "Invidious"} after every extractor failed") }
    }

    private suspend fun soundCloudStandInFor(track: RemoteTrack): StreamResult? {
        val soundCloud = extractors.firstOrNull { it.backend == StreamSource.SOUNDCLOUD } ?: return null
        val query = standInQuery(track) ?: return null
        return withTimeoutOrNull(SOUNDCLOUD_FALLBACK_TIMEOUT_MS) {
            val ranking = rankStandInsDetailed(track, soundCloud.search(query, STAND_IN_SEARCH_LIMIT))
            ranking.rejections.forEach { rejection ->
                Log.i(
                    TAG,
                    "Stand-in \"${rejection.candidate.title}\" rejected for ${track.sourceId}: ${rejection.reason}",
                )
            }
            val candidates = ranking.candidates
            if (candidates.isEmpty()) Log.i(TAG, "No SoundCloud upload matches ${track.sourceId} closely enough")
            for (candidate in candidates.take(STAND_IN_ATTEMPTS)) {
                val stream = try {
                    soundCloud.resolve(candidate).requirePlayableUrl()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    Log.w(TAG, "SoundCloud stand-in ${candidate.sourceId} failed for ${track.sourceId}", error)
                    continue
                }
                Log.i(TAG, "Playing SoundCloud upload \"${candidate.title}\" in place of ${track.sourceId}")
                return@withTimeoutOrNull stream.copy(sourceUrl = candidate.sourceUrl)
            }
            null
        }
    }

    private fun StreamSource.isYouTube(): Boolean = this == StreamSource.NEWPIPE || this == StreamSource.YT_DLP

    init {
        youTubeHealth.onRepaired = {
            laneHealth.reset()
            laneRefusals.reset()
            streamGate.report(StreamFallbackSource.ALTERNATE_CLIENT, SourceOutcome.USEFUL)
        }
        if (soulseekEngine.isPresent) {
            settingsRepository.observeSettings()
                .map { it.soulseekStreamingActive }
                .distinctUntilChanged()
                .filter { active -> !active }
                .onEach { soulseekEngine.get().get().stopAll() }
                .launchIn(applicationScope)
        }
    }

    override suspend fun resolveToSpec(
        track: RemoteTrack,
        forceRefresh: Boolean,
    ): InamiResult<MediaItemSpec> {
        track.onOwnServer()?.let { return InamiResult.Success(it) }
        aiMusicBlock(track)?.let { return it }
        val engine = peerEngineFor(track) ?: return resolveCatalogToSpec(track, forceRefresh)
        return coroutineScope {
            val catalog = async(start = CoroutineStart.LAZY) { resolveCatalogToSpec(track, forceRefresh) }
            val hedge = launch {
                delay(PEER_SEARCH_WINDOW_MS)
                catalog.start()
            }
            val peer = openPeer(engine, track, ahead = false)
            hedge.cancel()
            if (peer != null) {
                catalog.cancel()
                InamiResult.Success(peer.toSpec(track).also(::preloadLyrics))
            } else {
                catalog.await()
            }
        }
    }

    override suspend fun resolveToSpecForLater(track: RemoteTrack): InamiResult<MediaItemSpec> =
        track.onOwnServer()?.let { InamiResult.Success(it) } ?: resolveCatalogToSpec(track, forceRefresh = false)

    override suspend fun preresolveToSpec(track: RemoteTrack): InamiResult<MediaItemSpec> {
        track.onOwnServer()?.let { return InamiResult.Success(it) }
        aiMusicBlock(track)?.let { return it }
        val engine = peerEngineFor(track) ?: return prefetchToSpec(track)
        val peer = openPeer(engine, track, ahead = true) ?: return prefetchToSpec(track)
        return InamiResult.Success(peer.toSpec(track))
    }

    override fun keepPeerStreams(currentSourceUrl: String?, nextSourceUrl: String?) {
        soulseekEngine.orElse(null)?.get()?.retain(currentSourceUrl, nextSourceUrl)
    }

    override fun peerStreamFailed(sourceUrl: String) {
        soulseekEngine.orElse(null)?.get()?.markUnplayable(sourceUrl)
    }

    private suspend fun peerEngineFor(track: RemoteTrack): SoulseekStreamEngine? {
        if (track.backend == StreamSource.SOULSEEK || track.sourceUrl.isBlank()) return null
        val engine = soulseekEngine.orElse(null)?.get() ?: return null
        val settings = settingsRepository.observeSettings().first()
        if (!settings.streamsFromPeers || settings.networking.isOffline) return null
        return engine
    }

    private suspend fun openPeer(engine: SoulseekStreamEngine, track: RemoteTrack, ahead: Boolean): SoulseekPeerStreamHandle? =
        try {
            engine.open(track, ahead)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Soulseek peer stream for ${track.sourceId} failed to open", error)
            null
        }

    private fun SoulseekPeerStreamHandle.toSpec(track: RemoteTrack): MediaItemSpec = MediaItemSpec(
        id = track.sourceId,
        uri = url,
        title = track.title,
        artist = track.artist?.visibleTextOrNull() ?: "Unknown",
        artworkUri = track.thumbnailUrl,
        source = SongSource.STREAM,
        mimeType = mimeType,
        sourceUrl = track.sourceUrl,
        sourceBackend = track.backend.name,
        metadataPolished = track.namedByCatalog,
    )

    private fun preloadLyrics(spec: MediaItemSpec) {
        val songId = spec.id.toLongOrNull() ?: spec.id.hashCode().toLong()
        applicationScope.launch {
            lyricsRepository.get().load(
                songId = songId,
                title = spec.title,
                artist = spec.artist,
                album = spec.album,
            )
        }
    }

    private suspend fun resolveCatalogToSpec(track: RemoteTrack, forceRefresh: Boolean): InamiResult<MediaItemSpec> =
        resolvePlayableToSpec(track, ResolveMode.PLAY, forceRefresh).also { result ->
            (result as? InamiResult.Success)?.data?.let(::preloadLyrics)
        }

    /** A Spotify song keeps its own id, so the playlist it plays from still finds it. */
    private suspend fun resolvePlayableToSpec(
        track: RemoteTrack,
        mode: ResolveMode,
        forceRefresh: Boolean,
    ): InamiResult<MediaItemSpec> = withPlayable(track) { playable ->
        when (val resolved = resolveWarmingSegments(playable, mode, forceRefresh)) {
            is InamiResult.Success -> InamiResult.Success(
                resolved.data.toSpec(playable, artistFor(playable, resolved.data)).copy(
                    id = track.sourceId,
                    notice = if (OnlineLookup.isLookup(track.sourceUrl)) foundUploads.get(track.sourceUrl)?.notice(track.title) else null,
                ),
            )
            is InamiResult.Error -> resolved
            InamiResult.Loading -> InamiResult.Loading
        }
    }

    override suspend fun prefetchToSpec(track: RemoteTrack): InamiResult<MediaItemSpec> =
        track.onOwnServer()?.let { InamiResult.Success(it) }
            ?: resolvePlayableToSpec(track, ResolveMode.PREFETCH, forceRefresh = false)

    /** A song on the user's own server has nothing to look up: its address is what plays. */
    private fun RemoteTrack.onOwnServer(): MediaItemSpec? = if (!OwnNetwork.isOwn(sourceUrl)) null else MediaItemSpec(
        id = sourceId,
        uri = sourceUrl,
        title = title,
        artist = artist.orEmpty(),
        album = album.orEmpty(),
        artworkUri = thumbnailUrl,
        source = SongSource.STREAM,
        sourceUrl = sourceUrl,
        sourceBackend = StreamSource.SERVER.name,
        durationMs = durationMs,
        metadataPolished = true,
    )

    private suspend fun resolveWarmingSegments(
        track: RemoteTrack,
        mode: ResolveMode,
        forceRefresh: Boolean,
    ): InamiResult<StreamResult> {
        val ownVideoId = track.youTubeVideoId()?.also(sponsorSegments::warm)
        return resolveStream(track, mode, forceRefresh).also { result ->
            (result as? InamiResult.Success)?.data?.sourceUrl
                ?.let(::youtubeVideoIdOf)
                ?.takeIf { it != ownVideoId }
                ?.let(sponsorSegments::warm)
        }
    }

    private suspend fun artistFor(track: RemoteTrack, stream: StreamResult): String? {
        track.artist?.visibleTextOrNull()?.let { return it }
        val playsStandIn = stream.sourceUrl != null && stream.sourceUrl != track.sourceUrl
        val act = stream.title?.takeIf { playsStandIn }?.let { actNamedIn(it, track.title) }
            ?: return stream.artist?.visibleTextOrNull()
        val options = runCatching { settingsRepository.observeSettings().first().metadataEnricherOptions }
            .getOrDefault(emptySet())
            .ifEmpty { MetadataEnricherOption.entries.toSet() }
        val confirmed = runCatching { metadataFetcher.identifyTrack(act, track.title, track.durationMs, options) }.getOrNull()
        return (confirmed?.artist ?: act).also { Log.i(TAG, "${track.sourceId} names nobody; credited to \"$it\" from its stand-in") }
    }

    private fun StreamResult.toSpec(track: RemoteTrack, artistLine: String?): MediaItemSpec = MediaItemSpec(
        id = track.sourceId,
        uri = url,
        title = track.title,
        artist = artistLine ?: "Unknown",
        artworkUri = track.thumbnailUrl,
        source = SongSource.STREAM,
        httpHeaders = httpHeaders,
        mimeType = mimeType,
        deliveryMethod = deliveryMethod,
        sourceUrl = sourceUrl ?: track.sourceUrl,
        sourceBackend = backend.name,
        durationMs = track.durationMs,
        metadataPolished = track.namedByCatalog,
    )

    private fun StreamResult.requirePlayableUrl(): StreamResult {
        val uri = runCatching { java.net.URI(url) }.getOrNull()
        require(
            uri?.host != null &&
                (uri.scheme.equals("http", ignoreCase = true) ||
                    uri.scheme.equals("https", ignoreCase = true)),
        ) {
            "Resolver returned a non-HTTP media URL"
        }
        return this
    }

    private fun Throwable.isSoundCloudUnplayable(): Boolean =
        isProtectedStreamFailure() ||
            generateSequence(this) { it.cause }.any { cause ->
                val message = cause.message.orEmpty()
                message.contains("Could not get any stream", ignoreCase = true) ||
                    message.contains("not streamable", ignoreCase = true) ||
                    message.contains("Go+ track", ignoreCase = true)
            }

    private fun Throwable.isProtectedStreamFailure(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            val message = current.message.orEmpty()
            if (
                message.contains("DRM protected", ignoreCase = true) ||
                message.contains("DRM-protected", ignoreCase = true)
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun SoulseekSearchItem.stableId(): String = "soulseek:$username:$fileName:$sizeBytes"

    private fun SoulseekSearchItem.toRemoteTrack(
        info: SoulseekTrackInfo,
        match: CoverMatch?,
        withCovers: Boolean,
    ): RemoteTrack {
        val stableId = stableId()
        return RemoteTrack(
            sourceId = stableId,
            sourceUrl = stableId,
            title = (match?.title ?: info.title).unescapeHtml(),
            artist = (match?.artist ?: info.artist)?.unescapeHtml(),
            album = match?.album ?: info.album,
            durationMs = durationSeconds?.toLong()?.times(1000) ?: 0L,
            thumbnailUrl = match?.artworkUrl?.takeIf { withCovers },
            backend = StreamSource.SOULSEEK,
            soulseekItem = this,
        )
    }

    private fun StreamSource.searchLabel(): String = when (this) {
        StreamSource.NEWPIPE -> "YouTube"
        StreamSource.SOUNDCLOUD -> "SoundCloud"
        StreamSource.SOULSEEK -> "Soulseek"
        else -> name
    }

    private companion object {
        const val TAG = "StreamingRepository"
        const val PEER_SEARCH_WINDOW_MS = 4_000L
        const val SEARCH_AREA = "search"
        const val SEARCH_SLOWED_HEAD_START_MS = 1_000L
        const val SEARCH_BACKEND_TIMEOUT_MS = 14_000L
        const val EXPLICIT_LOOKUP_TIMEOUT_MS = 6_000L
        const val EXPLICIT_LOOKUP_TRIES = 2
        const val SUGGESTION_TIMEOUT_MS = 3_000L
        const val MIN_SUGGESTION_QUERY = 2
        const val ARTIST_SEARCH_TIMEOUT_MS = 8_000L
        const val SOULSEEK_SEARCH_SETTLE_MS = 300L
        const val SOULSEEK_SEARCH_LIMIT = 50
        const val SEARCH_METADATA_FLUSH_MS = 200L
        const val RESOLVE_CEILING_MS = 16_000L
        const val INVIDIOUS_FALLBACK_TIMEOUT_MS = 3_000L
        const val FALLBACK_GRACE_MS = 2_000L
        const val SOUNDCLOUD_FALLBACK_TIMEOUT_MS = 6_000L
        const val STAND_IN_SEARCH_TIMEOUT_MS = 5_000L
        const val ALBUM_SEARCH_WAIT_MS = 5_000L
        const val STAND_IN_SEARCH_LIMIT = 8
        const val STAND_IN_HEAD_START_MS = 1_500L
        const val STAND_IN_ATTEMPTS = 2
        const val SEARCH_CACHE_CAP = 20
        const val EXPIRY_GRACE_MS = 60_000L
        const val CLIENT_REFUSAL_WINDOW_MS = 10_000L
        val GUEST_CREDIT_IN_ARTIST = Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+(.+)$""", RegexOption.IGNORE_CASE)
        val GUEST_CREDIT_IN_TITLE = Regex("""[(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s""", RegexOption.IGNORE_CASE)
    }
}

private enum class ResolveMode {
    PLAY,

    PREFETCH,
}

internal enum class EngineStage(val lane: ResolveLane) {
    QUICK(ResolveLane.NEWPIPE),
    YT_DLP(ResolveLane.YT_DLP),
}

internal const val ONLY_WHEN_OTHERS_FAIL_MS = Long.MAX_VALUE / 4

/**
 * The quick clients first, yt-dlp when they are slow. Once this song's quick addresses were all refused, asking them
 * again wins the race with another address that stops, so yt-dlp leads and they stay as its fallback.
 * [ytDlpStartAfterMs] is null when yt-dlp can't be used.
 */
internal fun engineStages(hasQuick: Boolean, quickRefused: Boolean, ytDlpStartAfterMs: Long?): List<HedgedTask<EngineStage>> = when {
    ytDlpStartAfterMs == null -> if (hasQuick) listOf(HedgedTask(EngineStage.QUICK, 0L)) else emptyList()
    !hasQuick -> listOf(HedgedTask(EngineStage.YT_DLP, ytDlpStartAfterMs))
    quickRefused -> listOf(HedgedTask(EngineStage.YT_DLP, 0L), HedgedTask(EngineStage.QUICK, ONLY_WHEN_OTHERS_FAIL_MS))
    else -> listOf(HedgedTask(EngineStage.QUICK, 0L), HedgedTask(EngineStage.YT_DLP, ytDlpStartAfterMs))
}

private class LaneFailures(val failures: List<Pair<ResolveLane, Throwable>>) :
    Exception(failures.joinToString(" | ") { (lane, error) -> "${lane.name}: ${error.message}" }, failures.lastOrNull()?.second)

internal fun applyStrictYouTubeSearch(
    query: String,
    tracks: List<RemoteTrack>,
    enabled: Boolean,
): List<RemoteTrack> {
    if (!enabled) return tracks
    val required = searchTokens(query).groupingBy { it }.eachCount()
    if (required.isEmpty()) return tracks
    val strict = strictRows(tracks, required)
    // "Capcom Sound Team 追求 ～追いつめないと": uploads of a native title rarely name the act the same way. When no row
    // holds the typed native words, the title alone decides.
    val native = required.filterKeys { word -> word.any { it.code > 0x02FF } }
    if (native.isEmpty() || native.size == required.size) return strict
    fun holdsNative(track: RemoteTrack) = searchTokens("${track.title} ${track.artist.orEmpty()}").containsAll(native.keys)
    if (strict.any(::holdsNative)) return strict
    val kept = strict.toHashSet()
    return tracks.filter { it in kept || holdsNative(it) }
}

private fun searchTokens(text: String): List<String> = SEARCH_TOKEN_REGEX
    .findAll(com.tanos.inami.model.searchFold(java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC).lowercase()))
    .map { it.value }.toList()

private fun strictRows(tracks: List<RemoteTrack>, required: Map<String, Int>): List<RemoteTrack> {
    val seen = HashMap<StreamSource, Int>()
    return tracks.filter { track ->
        if (track.backend == StreamSource.SOULSEEK) return@filter true
        val index = if (track.backend == StreamSource.SOUNDCLOUD) Int.MAX_VALUE else seen.merge(track.backend, 1, Int::plus)!!
        if (index <= STRICT_SEARCH_FREE_RESULTS) return@filter true
        // YouTube Music's top song answers lyric and description queries ("and im going back to 505") by name.
        if (track.youtubeInfo?.catalogRank == 0) return@filter true
        val text = "${track.title} ${track.artist.orEmpty()}"
        val found = searchTokens(text)
        val read = searchTokens(com.tanos.inami.model.searchReading(text))
        required.all { (token, count) ->
            val hits = listOf(found, read).maxOf { words -> words.count { it == token || com.tanos.inami.model.searchWordsMatch(token, it) } }
            hits >= count || (track.backend == StreamSource.SOUNDCLOUD && hits == 0)
        }
    }
}

internal fun List<RemoteTrack>.filterYouTubeMusicResults(enabled: Boolean): List<RemoteTrack> =
    com.tanos.inami.provider.youtube.data.internal.MusicResultFilter.apply(this, enabled)

private const val STRICT_SEARCH_FREE_RESULTS = 3
private val SEARCH_TOKEN_REGEX = Regex("[\\p{L}\\p{N}]+")

