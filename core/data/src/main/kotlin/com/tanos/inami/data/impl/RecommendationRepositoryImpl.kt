package com.tanos.inami.data.impl

import android.util.Log
import com.tanos.inami.model.visibleTextOrNull
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.settledSearch
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.data.internal.BoredDetector
import com.tanos.inami.data.internal.DailyScoreCalculator
import com.tanos.inami.data.internal.GenreRecommender
import com.tanos.inami.data.internal.TagCloudBuilder
import com.tanos.inami.data.internal.genreList
import com.tanos.inami.data.internal.mainArtistKey
import com.tanos.inami.data.internal.lastFmScoreAdjustment
import com.tanos.inami.data.internal.LastFmSignalIndex
import com.tanos.inami.data.internal.interleave
import com.tanos.inami.data.internal.normalizeIdentity
import com.tanos.inami.common.TrackMatching
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.tanos.inami.data.internal.prepareRadioCandidates
import com.tanos.inami.data.internal.prepareRadioCandidatesWithDiagnostics
import com.tanos.inami.data.internal.rerankRadioCandidates
import com.tanos.inami.data.internal.trackIdentityKey
import com.tanos.inami.data.internal.youtubeVideoId
import com.tanos.inami.data.internal.toModel
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.data.internal.withLibraryStream
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.EnergyScore
import com.tanos.inami.model.LastFmRecommendationMode
import com.tanos.inami.model.LastFmSignalBundle
import com.tanos.inami.model.RadioPage
import com.tanos.inami.model.RecCandidate
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RecommendationAnalysis
import com.tanos.inami.model.RecommendationAnalysisItem
import com.tanos.inami.model.RecommendationContentType
import com.tanos.inami.model.RecommendationFailure
import com.tanos.inami.model.RecommendationPlayability
import com.tanos.inami.model.RecommendationProviderHealth
import com.tanos.inami.model.RecommendationProviderError
import com.tanos.inami.model.RecommendationProviderResult
import com.tanos.inami.model.RecommendationSeed
import com.tanos.inami.model.RecommendationSession
import com.tanos.inami.model.RecommendationSource
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongRadioState
import com.tanos.inami.model.TagWeight
import com.tanos.inami.model.YouTubeRecommendationMode
import com.tanos.inami.network.RelatedTracksSource
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import dagger.Lazy
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class RecommendationRepositoryImpl @Inject constructor(
    private val songDao: SongDao,
    private val metadataCacheDao: MetadataCacheDao,
    private val playStatsDao: PlayStatsDao,
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val streamingRepository: StreamingRepository,
    relatedTracksSource: Optional<RelatedTracksSource>,
    private val lastFmRepository: Lazy<LastFmRepository>,
    private val settingsRepository: SettingsRepository,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) : RecommendationRepository {
    private val relatedTracks = relatedTracksSource.getOrNull()

    private val _songRadioState = MutableStateFlow<SongRadioState>(SongRadioState.Idle)
    override val songRadioState: StateFlow<SongRadioState> = _songRadioState.asStateFlow()
    private val radioRequestMutex = Mutex()
    private val radioGeneration = AtomicLong(0L)

    override suspend fun startSongRadio(seed: RecommendationSeed, limit: Int, requireAutoplay: Boolean): RadioPage? {
        if (requireAutoplay && !settingsRepository.observeSettings().first().autoplaySimilarSongs) {
            clearSongRadio()
            return null
        }
        val generation = radioGeneration.incrementAndGet()
        _songRadioState.value = SongRadioState.Building(seed)
        return radioRequestMutex.withLock {
            if (generation != radioGeneration.get()) return@withLock null
            val seedVideoId = seed.videoId ?: youtubeVideoId(seed.sourceUrl) ?: musicSearchVideoId(seed)
            val primary = seedVideoId?.let {
                youtubeMusicRepository.startRadio(it, limit.coerceIn(1, MAX_RADIO_PAGE_SIZE))
            } ?: RecommendationProviderResult.Failure(RecommendationFailure.UNAVAILABLE)
            if (generation != radioGeneration.get()) return@withLock null

            val primaryPage = (primary as? RecommendationProviderResult.Success)?.page
            val primaryCandidates = primaryPage?.let { page ->
                prepareRadioCandidates(
                    seed = seed.copy(videoId = seedVideoId),
                    candidates = page.candidates,
                    alreadyEmitted = setOfNotNull(seedVideoId),
                    skipped = emptySet(),
                    recentArtists = listOf(seed.artist),
                )
            }.orEmpty()
            if (primaryPage != null && primaryCandidates.isNotEmpty()) {
                val (refined, lastFmMode) = refineWithLastFm(primaryCandidates, seed, setOfNotNull(seedVideoId))
                return@withLock publishInitialPage(
                    seed = seed.copy(videoId = seedVideoId),
                    page = primaryPage.copy(candidates = refined),
                    health = RecommendationProviderHealth(
                        reconnectRequired = primaryPage.accountReconnectRequired,
                    ),
                    lastFmMode = lastFmMode,
                    generation = generation,
                )
            }

            val primaryFailure = (primary as? RecommendationProviderResult.Failure)?.reason
                ?: RecommendationFailure.EMPTY
            val fallback = loadNewPipeFallback(seed.copy(videoId = seedVideoId), limit)
            if (generation != radioGeneration.get()) return@withLock null
            if (fallback != null && fallback.candidates.isNotEmpty()) {
                val (refined, lastFmMode) = refineWithLastFm(fallback.candidates, seed, setOfNotNull(seedVideoId))
                return@withLock publishInitialPage(
                    seed = seed.copy(videoId = seedVideoId),
                    page = fallback.copy(candidates = refined),
                    health = RecommendationProviderHealth(
                        youtubeFailure = primaryFailure,
                        fallbackUsed = true,
                        reconnectRequired = primaryFailure == RecommendationFailure.AUTHENTICATION_EXPIRED,
                    ),
                    lastFmMode = lastFmMode,
                    generation = generation,
                )
            }

            Log.w(
                TAG,
                "Song Radio failed for '${seed.artist} - ${seed.title}': youtube=$primaryFailure " +
                    "videoId=$seedVideoId fallbackUrl=${seed.sourceUrl != null} fallbackHits=${fallback?.candidates?.size}",
            )
            _songRadioState.value = SongRadioState.Failed(
                seed = seed,
                message = "Couldn’t build Song Radio",
                canRetry = primaryFailure != RecommendationFailure.PARSE_CHANGED,
            )
            null
        }
    }

    override suspend fun continueSongRadio(limit: Int, requireAutoplay: Boolean): RadioPage? = radioRequestMutex.withLock {
        if (requireAutoplay && !settingsRepository.observeSettings().first().autoplaySimilarSongs) {
            clearSongRadio()
            return@withLock null
        }
        val ready = when (val state = _songRadioState.value) {
            is SongRadioState.Ready -> state
            is SongRadioState.WaitingForConnection -> SongRadioState.Ready(
                session = state.session,
                source = RecommendationSource.YOUTUBE_MUSIC,
            )
            else -> return@withLock null
        }
        val continuation = ready.session.continuation ?: return@withLock null
        if (ready.source != RecommendationSource.YOUTUBE_MUSIC) return@withLock null
        return@withLock when (
            val result = youtubeMusicRepository.continueRadio(
                continuation = continuation,
                mode = ready.session.youtubeMode,
                limit = limit.coerceIn(1, MAX_RADIO_PAGE_SIZE),
            )
        ) {
            is RecommendationProviderResult.Success -> {
                val candidates = prepareRadioCandidates(
                    seed = ready.session.seed,
                    candidates = result.page.candidates,
                    alreadyEmitted = ready.session.queuedRemoteIds,
                    skipped = ready.session.skippedTrackKeys,
                    recentArtists = ready.session.recentArtistKeys,
                )
                val (refined, lastFmMode) = refineWithLastFm(candidates, ready.session.seed, ready.session.queuedRemoteIds, ready.session.emittedTrackKeys)
                val updated = ready.session.append(refined, result.page).copy(lastFmMode = lastFmMode)
                _songRadioState.value = SongRadioState.Ready(updated, result.page.source)
                result.page.copy(candidates = refined)
            }
            is RecommendationProviderResult.Failure -> {
                val updated = ready.session.copy(
                    providerHealth = ready.session.providerHealth.copy(youtubeFailure = result.reason),
                )
                _songRadioState.value = if (result.reason == RecommendationFailure.OFFLINE) {
                    SongRadioState.WaitingForConnection(updated)
                } else {
                    SongRadioState.Ready(updated, ready.source)
                }
                null
            }
        }
    }

    override suspend fun retrySongRadio(limit: Int, requireAutoplay: Boolean): RadioPage? {
        if (requireAutoplay && !settingsRepository.observeSettings().first().autoplaySimilarSongs) {
            clearSongRadio()
            return null
        }
        val seed = when (val state = _songRadioState.value) {
            is SongRadioState.Failed -> state.seed
            is SongRadioState.WaitingForConnection -> state.session.seed
            else -> return null
        }
        return startSongRadio(seed, limit, requireAutoplay)
    }

    override fun recordSongRadioSkip(remoteId: String) {
        if (remoteId.isBlank()) return
        _songRadioState.value = when (val state = _songRadioState.value) {
            is SongRadioState.Ready -> state.copy(
                session = state.session.copy(
                    skippedTrackKeys = (state.session.skippedTrackKeys + remoteId)
                        .toList().takeLast(MAX_RADIO_SESSION_IDENTITIES).toSet(),
                ),
            )
            is SongRadioState.WaitingForConnection -> state.copy(
                session = state.session.copy(
                    skippedTrackKeys = (state.session.skippedTrackKeys + remoteId)
                        .toList().takeLast(MAX_RADIO_SESSION_IDENTITIES).toSet(),
                ),
            )
            else -> state
        }
    }

    override fun clearSongRadio() {
        radioGeneration.incrementAndGet()
        _songRadioState.value = SongRadioState.Idle
    }

    override suspend fun relatedTracks(seed: RecommendationSeed, limit: Int): RecommendationProviderResult {
        val seedVideoId = seed.videoId ?: youtubeVideoId(seed.sourceUrl) ?: musicSearchVideoId(seed)
        val resolved = seed.copy(videoId = seedVideoId)
        val primary = seedVideoId?.let {
            youtubeMusicRepository.startRadio(it, limit.coerceIn(1, MAX_RADIO_PAGE_SIZE))
        } ?: RecommendationProviderResult.Failure(RecommendationFailure.UNAVAILABLE, requestCount = 0)
        if (primary is RecommendationProviderResult.Success) {
            val candidates = prepareRadioCandidates(
                seed = resolved,
                candidates = primary.page.candidates,
                alreadyEmitted = setOfNotNull(seedVideoId),
                skipped = emptySet(),
                recentArtists = emptyList(),
            )
            if (candidates.isNotEmpty()) return primary.copy(page = primary.page.copy(candidates = candidates))
        }
        val fallback = loadNewPipeFallback(resolved, limit)
        if (fallback != null && fallback.candidates.isNotEmpty()) return RecommendationProviderResult.Success(fallback)
        return primary as? RecommendationProviderResult.Failure
            ?: RecommendationProviderResult.Failure(RecommendationFailure.EMPTY)
    }

    override suspend fun analyzeSongRadio(input: String, limit: Int): RecommendationAnalysis {
        val normalizedInput = input.trim()
        require(normalizedInput.isNotBlank()) { "Enter a song name or YouTube URL." }
        val startedAt = System.nanoTime()
        val parsedVideoId = youtubeVideoId(normalizedInput)
        var requestCount = 0
        var seed = if (parsedVideoId != null) {
            RecommendationSeed(
                videoId = parsedVideoId,
                title = "YouTube video $parsedVideoId",
                artist = "Unknown artist",
                sourceUrl = "https://www.youtube.com/watch?v=$parsedVideoId",
            )
        } else {
            requestCount++
            resolveAnalysisSeed(normalizedInput)
        }
        val resolvedFromSearch = parsedVideoId == null
        val providerErrors = mutableListOf<RecommendationProviderError>()
        val rejectedItems = mutableListOf<com.tanos.inami.model.RecommendationRejectedItem>()
        var youtubeMode = YouTubeRecommendationMode.UNAVAILABLE
        var selectedPage: RadioPage? = null
        var selectedCandidates = emptyList<RecommendationCandidate>()

        val primary = seed.videoId?.let {
            youtubeMusicRepository.startRadio(it, limit.coerceIn(1, MAX_RADIO_PAGE_SIZE))
        } ?: RecommendationProviderResult.Failure(
            reason = RecommendationFailure.UNAVAILABLE,
            requestCount = 0,
        )
        requestCount += when (primary) {
            is RecommendationProviderResult.Success -> primary.requestCount
            is RecommendationProviderResult.Failure -> primary.requestCount
        }
        when (primary) {
            is RecommendationProviderResult.Success -> {
                youtubeMode = primary.page.youtubeMode
                primary.page.candidates.firstOrNull { it.remoteId == seed.videoId }?.let { parsedSeed ->
                    seed = seed.copy(
                        title = parsedSeed.title,
                        artist = parsedSeed.artists.firstOrNull().orEmpty().ifBlank { seed.artist },
                        album = parsedSeed.album,
                    )
                }
                val prepared = prepareRadioCandidatesWithDiagnostics(
                    seed = seed,
                    candidates = primary.page.candidates,
                    alreadyEmitted = setOfNotNull(seed.videoId),
                    skipped = emptySet(),
                    recentArtists = listOf(seed.artist),
                )
                rejectedItems += prepared.rejectedItems
                if (prepared.candidates.isNotEmpty()) {
                    selectedPage = primary.page
                    selectedCandidates = prepared.candidates
                } else {
                    providerErrors += RecommendationProviderError(
                        RecommendationSource.YOUTUBE_MUSIC,
                        RecommendationFailure.EMPTY,
                    )
                }
            }
            is RecommendationProviderResult.Failure -> {
                youtubeMode = primary.youtubeMode
                providerErrors += RecommendationProviderError(
                    RecommendationSource.YOUTUBE_MUSIC,
                    primary.reason,
                )
            }
        }

        if (selectedCandidates.isEmpty()) {
            val fallbackUrl = seed.sourceUrl
                ?: seed.videoId?.let { "https://www.youtube.com/watch?v=$it" }
            val related = relatedTracks
            if (fallbackUrl != null && related != null) {
                requestCount++
                try {
                    val raw = related.related(
                        fallbackUrl,
                        limit.coerceIn(1, MAX_RADIO_PAGE_SIZE),
                    ).mapIndexed { index, track -> track.toRecommendationCandidate(index) }
                    val prepared = prepareRadioCandidatesWithDiagnostics(
                        seed = seed,
                        candidates = raw,
                        alreadyEmitted = setOfNotNull(seed.videoId),
                        skipped = emptySet(),
                        recentArtists = listOf(seed.artist),
                    )
                    rejectedItems += prepared.rejectedItems
                    if (prepared.candidates.isNotEmpty()) {
                        selectedCandidates = prepared.candidates
                        selectedPage = RadioPage(
                            candidates = prepared.candidates,
                            providerPlaylistId = null,
                            continuation = null,
                            youtubeMode = YouTubeRecommendationMode.UNAVAILABLE,
                            source = RecommendationSource.NEWPIPE_RELATED,
                        )
                    } else {
                        providerErrors += RecommendationProviderError(
                            RecommendationSource.NEWPIPE_RELATED,
                            RecommendationFailure.EMPTY,
                        )
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    providerErrors += RecommendationProviderError(
                        RecommendationSource.NEWPIPE_RELATED,
                        error.toAnalysisFailure(),
                    )
                }
            }
        }

        var signals = LastFmSignalBundle()
        if (
            selectedCandidates.isNotEmpty() &&
            settingsRepository.observeSettings().first().lastFmRecommendationImprovementEnabled
        ) {
            try {
                signals = lastFmRepository.get().recommendationSignals(seed)
                selectedCandidates = rerankRadioCandidates(selectedCandidates, signals)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                providerErrors += RecommendationProviderError(
                    RecommendationSource.LAST_FM,
                    RecommendationFailure.UNAVAILABLE,
                )
            }
        }

        return RecommendationAnalysis(
            input = if (parsedVideoId != null) seed.sourceUrl.orEmpty() else normalizedInput,
            seed = seed,
            seedResolvedFromSearch = resolvedFromSearch,
            mode = selectedPage?.source,
            youtubeMode = youtubeMode,
            lastFmMode = signals.mode,
            lastFmRefinementUsed = signals.mode != LastFmRecommendationMode.NONE,
            newPipeFallbackUsed = selectedPage?.source == RecommendationSource.NEWPIPE_RELATED,
            results = selectedCandidates.mapIndexed { index, candidate ->
                RecommendationAnalysisItem(
                    title = candidate.title,
                    artist = candidate.artists.joinToString().ifBlank { "Unknown artist" },
                    videoId = candidate.remoteId,
                    providerRank = candidate.providerRank + 1,
                    finalRank = index + 1,
                    scoreAdjustment = lastFmScoreAdjustment(candidate, signals),
                )
            },
            rejectedItems = rejectedItems,
            providerErrors = providerErrors.distinct(),
            requestCount = requestCount,
            totalAnalysisTimeMs = (System.nanoTime() - startedAt) / 1_000_000L,
        )
    }

    private suspend fun resolveAnalysisSeed(query: String): RecommendationSeed {
        val result = streamingRepository.search(query, ANALYSIS_SEARCH_LIMIT)
            .first { it !is InamiResult.Loading }
        val tracks = (result as? InamiResult.Success<List<RemoteTrack>>)?.data.orEmpty()
        val selected = tracks.firstOrNull { track ->
            track.youtubeInfo?.videoId != null || youtubeVideoId(track.sourceId) != null ||
                youtubeVideoId(track.sourceUrl) != null
        } ?: error("No YouTube song matched that name.")
        val videoId = selected.youtubeInfo?.videoId
            ?: youtubeVideoId(selected.sourceId)
            ?: youtubeVideoId(selected.sourceUrl)
            ?: error("Selected search result has no YouTube video ID.")
        return RecommendationSeed(
            videoId = videoId,
            title = selected.title,
            artist = selected.artist?.visibleTextOrNull() ?: "Unknown artist",
            album = selected.album,
            sourceUrl = selected.sourceUrl,
        )
    }

    /** A seed the stream search could not place: YouTube Music's own search, when an account is linked. */
    private suspend fun musicSearchVideoId(seed: RecommendationSeed): String? =
        youtubeMusicRepository.searchTrack("${seed.artist} ${seed.title}").getOrNull()
            ?.let { track -> track.youtubeInfo?.videoId ?: youtubeVideoId(track.sourceUrl) }

    private suspend fun loadNewPipeFallback(seed: RecommendationSeed, limit: Int): RadioPage? {
        val seedUrl = seed.sourceUrl
            ?: seed.videoId?.let { "https://www.youtube.com/watch?v=$it" }
            ?: return null
        return try {
            val raw = (relatedTracks ?: return null).related(seedUrl, limit.coerceIn(1, MAX_RADIO_PAGE_SIZE))
                .mapIndexed { index, track -> track.toRecommendationCandidate(index) }
            val candidates = prepareRadioCandidates(
                seed = seed,
                candidates = raw,
                alreadyEmitted = setOfNotNull(seed.videoId),
                skipped = emptySet(),
                recentArtists = listOf(seed.artist),
            )
            RadioPage(
                candidates = candidates,
                providerPlaylistId = null,
                continuation = null,
                youtubeMode = YouTubeRecommendationMode.UNAVAILABLE,
                source = RecommendationSource.NEWPIPE_RELATED,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Log.w(TAG, "NewPipe related fallback failed", error)
            null
        }
    }

    private fun publishInitialPage(
        seed: RecommendationSeed,
        page: RadioPage,
        health: RecommendationProviderHealth,
        lastFmMode: LastFmRecommendationMode,
        generation: Long,
    ): RadioPage? {
        if (generation != radioGeneration.get()) return null
        val now = System.currentTimeMillis()
        val session = RecommendationSession(
            id = UUID.randomUUID().toString(),
            seed = seed,
            youtubeMode = page.youtubeMode,
            lastFmMode = lastFmMode,
            providerPlaylistId = page.providerPlaylistId,
            continuation = page.continuation,
            queuedRemoteIds = page.candidates.mapTo(mutableSetOf(), RecommendationCandidate::remoteId) +
                setOfNotNull(seed.videoId),
            emittedTrackKeys = page.candidates.mapTo(mutableSetOf(), RecommendationCandidate::trackIdentityKey),
            recentArtistKeys = (listOf(seed.artist) + page.candidates.map(RecommendationCandidate::mainArtistKey))
                .takeLast(5),
            skippedTrackKeys = emptySet(),
            dislikedTrackKeys = emptySet(),
            providerHealth = health,
            createdAtMs = now,
            lastExtendedAtMs = now,
        )
        _songRadioState.value = SongRadioState.Ready(session, page.source)
        return page
    }

    private suspend fun refineWithLastFm(
        candidates: List<RecommendationCandidate>,
        seed: RecommendationSeed,
        emittedIds: Set<String>,
        emittedKeys: Set<String> = emptySet(),
    ): Pair<List<RecommendationCandidate>, LastFmRecommendationMode> {
        val settings = settingsRepository.observeSettings().first()
        if (!settings.lastFmRecommendationImprovementEnabled || settings.networking.isOffline) {
            return candidates to LastFmRecommendationMode.NONE
        }
        return try {
            val signals = lastFmRepository.get().recommendationSignals(seed)
            if (signals.mode == LastFmRecommendationMode.NONE) return candidates to signals.mode
            val reranked = rerankRadioCandidates(candidates, signals)
            val taken = buildSet {
                addAll(emittedKeys)
                reranked.forEach { add(it.trackIdentityKey()) }
                add(RecommendationCandidate(remoteId = "", title = seed.title, artists = listOf(seed.artist), source = RecommendationSource.LAST_FM, providerRank = 0).trackIdentityKey())
            }
            val injected = resolveLastFmSuggestions(signals, taken, emittedIds + reranked.map { it.remoteId })
            interleave(reranked, injected) to signals.mode
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            candidates to LastFmRecommendationMode.NONE
        }
    }

    private suspend fun resolveLastFmSuggestions(
        signals: LastFmSignalBundle,
        takenKeys: Set<String>,
        takenIds: Set<String>,
    ): List<RecommendationCandidate> = coroutineScope {
        val index = LastFmSignalIndex(signals)
        val picks = signals.similarTracks.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .filter { identity ->
                val probe = RecommendationCandidate(remoteId = "", title = identity.title, artists = listOf(identity.artist), source = RecommendationSource.LAST_FM, providerRank = 0)
                probe.trackIdentityKey() !in takenKeys && !index.isRecent(probe)
            }
            .distinctBy { normalizeIdentity(it.artist) }
            .take(MAX_LAST_FM_INJECTIONS * 2)
        picks.map { identity ->
            async {
                runCatching {
                    val hits = streamingRepository.settledSearch("${identity.artist} ${identity.title}", limit = 8)
                    TrackMatching.best(
                        targetTitle = identity.title,
                        targetArtist = identity.artist,
                        targetDurationMs = 0L,
                        candidates = hits,
                        title = { it.title },
                        artist = { it.artist },
                        durationMs = { it.durationMs },
                        minimum = 0.6f,
                    )
                }.getOrNull()
            }
        }.awaitAll()
            .filterNotNull()
            .filter { it.sourceId !in takenIds }
            .distinctBy { it.sourceId }
            .take(MAX_LAST_FM_INJECTIONS)
            .mapIndexed { position, track -> track.toRecommendationCandidate(position).copy(source = RecommendationSource.LAST_FM) }
    }

    private fun RecommendationSession.append(
        candidates: List<RecommendationCandidate>,
        page: RadioPage,
    ): RecommendationSession = copy(
        providerPlaylistId = page.providerPlaylistId ?: providerPlaylistId,
        continuation = page.continuation,
        queuedRemoteIds = (queuedRemoteIds + candidates.map(RecommendationCandidate::remoteId))
            .toList().takeLast(MAX_RADIO_SESSION_IDENTITIES).toSet(),
        emittedTrackKeys = (emittedTrackKeys + candidates.map(RecommendationCandidate::trackIdentityKey))
            .toList().takeLast(MAX_RADIO_SESSION_IDENTITIES).toSet(),
        recentArtistKeys = (recentArtistKeys + candidates.map(RecommendationCandidate::mainArtistKey)).takeLast(5),
        lastExtendedAtMs = System.currentTimeMillis(),
        providerHealth = providerHealth.copy(youtubeFailure = null),
    )

    private fun RemoteTrack.toRecommendationCandidate(index: Int): RecommendationCandidate =
        RecommendationCandidate(
            remoteId = sourceId,
            title = title,
            artists = listOfNotNull(artist?.takeIf(String::isNotBlank)),
            album = album,
            durationMs = durationMs.takeIf { it > 0L },
            artworkUrl = thumbnailUrl,
            sourceUrl = sourceUrl,
            source = RecommendationSource.NEWPIPE_RELATED,
            providerRank = index,
            contentType = RecommendationContentType.UNKNOWN,
            playability = RecommendationPlayability.UNKNOWN,
        )

    override fun observeRecommendations(limit: Int): Flow<List<RecCandidate>> =
        combine(
            songDao.observeRecommendationsCandidates(MAX_LOCAL_RECOMMENDATION_CANDIDATES),
            playStatsDao.genreHistogram(),
            playStatsDao.topArtists(limit = 30),
        ) { songRows, histogram, topArtists ->
            val topGenres = histogram.sortedByDescending { it.playCount }.map { it.tag }
            val coPlayedArtists = topArtists.map { it.name }.toSet()

            val candidates = songRows.map { row ->
                val genres = metadataCacheDao.get(row.id)?.genreList().orEmpty()
                Song(
                    id = row.id,
                    title = row.title,
                    artist = row.artist,
                    album = row.album,
                    durationMs = row.durationMs,
                    artworkUri = row.artworkUri,
                    sourceUri = row.mediaUri,
                    year = row.year,
                    trackNumber = row.trackNumber,
                    sizeBytes = row.sizeBytes,
                    dateAddedSec = row.dateAddedSec,
                    genres = genres
                ).withLibraryStream()
            }
            val playCountByTrack = candidates.associate { it.id to playStatsDao.playCount(it.id) }

            GenreRecommender.rank(
                candidates = candidates,
                topGenres = topGenres,
                coPlayedArtists = coPlayedArtists,
                playCountByTrack = playCountByTrack,
                limit = limit,
            )
        }.flowOn(defaultDispatcher)

    override fun observeTagCloud(): Flow<List<TagWeight>> =
        playStatsDao.genreHistogram().map { rows -> TagCloudBuilder.build(rows.map { it.toModel() }) }

    override fun observeEnergyScore(): Flow<EnergyScore> =
        playStatsDao.genreHistogram().map { rows ->
            DailyScoreCalculator.calculate(histogram = rows.map { it.toModel() }, skipRate = 0f)
        }

    override fun evaluateBored(
        skipsInRow: Int,
        idleMs: Long,
        sameTrackRepeats: Int,
        pausedMs: Long,
    ): BoredSignal = BoredDetector.evaluate(skipsInRow, idleMs, sameTrackRepeats, pausedMs)

    private companion object {
        const val TAG = "InamiSongRadio"
        const val ANALYSIS_SEARCH_LIMIT = 10
        const val MAX_RADIO_PAGE_SIZE = 50
        const val MAX_LAST_FM_INJECTIONS = 3
        const val MAX_LOCAL_RECOMMENDATION_CANDIDATES = 1_000
        const val MAX_RADIO_SESSION_IDENTITIES = 500
    }
}

private fun Throwable.toAnalysisFailure(): RecommendationFailure = when {
    generateSequence(this) { it.cause }.any { it is UnknownHostException || it is ConnectException } ->
        RecommendationFailure.OFFLINE
    generateSequence(this) { it.cause }.any { it is SocketTimeoutException } ->
        RecommendationFailure.TIMEOUT
    else -> RecommendationFailure.UNAVAILABLE
}
