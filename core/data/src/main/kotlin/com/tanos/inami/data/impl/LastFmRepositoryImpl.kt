package com.tanos.inami.data.impl

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.AuthRequest
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.SettingsRepository
import android.content.Context
import android.os.SystemClock
import com.tanos.inami.data.internal.LastFmArtworkResolver
import com.tanos.inami.data.internal.LastFmCatalogSource
import com.tanos.inami.data.internal.CoverTarget
import com.tanos.inami.data.internal.coverTarget
import com.tanos.inami.data.internal.missingCovers
import com.tanos.inami.data.internal.photoTarget
import com.tanos.inami.data.internal.withPhotos
import com.tanos.inami.data.internal.withRecentCovers
import com.tanos.inami.data.internal.withCovers
import com.tanos.inami.data.internal.LastFmProfileCacheStore
import com.tanos.inami.data.metadata.sources.LastFmProfilePictureSource
import com.tanos.inami.data.internal.LastFmSnapshotStore
import com.tanos.inami.data.scrobble.ScrobbleQueueFlush
import com.tanos.inami.data.scrobble.ScrobbleSendOutcome
import com.tanos.inami.data.scrobble.ScrobbleSyncWorker
import com.tanos.inami.model.LastFmAlbumInfo
import com.tanos.inami.model.withoutReleaseSuffix
import com.tanos.inami.model.LastFmArtistInfo
import com.tanos.inami.model.LastFmHomeFeed
import com.tanos.inami.model.LastFmPeriod
import com.tanos.inami.model.LastFmSimilarArtist
import com.tanos.inami.model.LastFmSimilarTrack
import com.tanos.inami.model.LastFmTrackInfo
import com.tanos.inami.model.RecommendationSeed
import com.tanos.inami.network.lastfm.LASTFM_PRO_REQUIRED
import com.tanos.inami.network.lastfm.LastFmApiException
import com.tanos.inami.network.lastFmLong
import dagger.hilt.android.qualifiers.ApplicationContext
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.data.internal.PendingScrobble
import com.tanos.inami.network.LastFmScrobbleResponse
import com.tanos.inami.model.LastFmAlbumPlayCount
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmKeySlot
import com.tanos.inami.model.LastFmProfile
import com.tanos.inami.model.LastFmRecommendationMode
import com.tanos.inami.model.LastFmSignalBundle
import com.tanos.inami.model.LastFmTagTaste
import com.tanos.inami.model.LastFmTasteArtist
import com.tanos.inami.model.LastFmTasteProfile
import com.tanos.inami.model.LastFmTasteTag
import com.tanos.inami.model.LastFmTasteTrack
import com.tanos.inami.model.LastFmTrackIdentity
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.LastFmVerification
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.Scrobble
import com.tanos.inami.network.LastFmApi
import com.tanos.inami.network.LastFmImageDto
import com.tanos.inami.network.lastfm.LastFmDebugLog
import com.tanos.inami.network.lastfm.MutableLastFmConfigProvider
import java.time.LocalDate
import java.time.ZoneId
import java.util.Optional
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl

// Sections (top-level declarations, file order — search the name):
//   LastFmRepositoryImpl
//   LastFmProfileSections
//   mergeLastFmProfileState()

@Singleton
internal class LastFmRepositoryImpl @Inject constructor(
    private val api: LastFmApi,
    private val sessionStore: LastFmSessionStore,
    private val profileCacheStore: LastFmProfileCacheStore,
    private val settingsRepository: SettingsRepository,
    private val configProvider: MutableLastFmConfigProvider,
    private val catalog: LastFmCatalogSource,
    private val artworkResolver: LastFmArtworkResolver,
    private val snapshots: LastFmSnapshotStore,
    private val profilePictures: Optional<LastFmProfilePictureSource>,
    @ApplicationContext private val context: Context,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : LastFmRepository {
    private val profileState = MutableStateFlow(ProfileUiState())
    private val refreshMutex = Mutex()
    private val scrobbleMutex = Mutex()
    private val pendingCount = MutableStateFlow(0)
    private val homeFeed = MutableStateFlow(LastFmHomeFeed())
    private val homeFeedMutex = Mutex()

    @Volatile
    private var homeFeedFetchedAt = 0L

    @Volatile
    private var signalCache: Pair<Long, LastFmSignalBundle>? = null

    @Volatile
    private var tasteCache: TasteSnapshot? = null
    private val periodTasteCache = HashMap<LastFmPeriod, TasteSnapshot>()
    private val tasteMutex = Mutex()
    private var feedCoverJob: Job? = null
    private var profileCoverJob: Job? = null

    @Volatile
    private var pendingProfile: LastFmProfile? = null

    @Volatile
    private var pendingVerification: LastFmVerification? = null

    private val pictureMutex = Mutex()
    private var pictureLookup: PictureLookup? = null
    private val profilePersistLock = Any()

    init {
        LastFmDebugLog.i("repository/init", "LastFmRepository created")
        applicationScope.launch {
            combine(
                sessionStore.profile,
                settingsRepository.observeSettings()
                    .map { it.networking.lastFmTrackingEnabled && !it.networking.isOffline }
                    .distinctUntilChanged(),
            ) { storedProfile, trackingEnabled -> storedProfile to trackingEnabled }
                .collectLatest { (storedProfile, trackingEnabled) ->
                LastFmDebugLog.d(
                    stage = "repository/session",
                    message = "Stored profile flow changed: present=${storedProfile != null}, username=${storedProfile?.username.orEmpty()}",
                )
                if (storedProfile == null) {
                    configProvider.updateSessionKey(null)
                    profileState.value = ProfileUiState()
                    return@collectLatest
                }

                configProvider.updateSessionKey(storedProfile.sessionKey)
                pendingCount.value = runCatching { sessionStore.pendingFor(storedProfile.username).size }.getOrDefault(0)
                profileState.value = profileCacheStore.read(storedProfile.username)?.state
                    ?: ProfileUiState(
                        avatarUrl = storedProfile.avatarUrl,
                        username = storedProfile.username,
                        isLoggedIn = true,
                    )
                if (!trackingEnabled) return@collectLatest
                while (currentCoroutineContext().isActive) {
                    if (refreshStoredProfile(storedProfile).isReadRefused()) showPagePicture(storedProfile, reload = false)
                    delay(PROFILE_REFRESH_INTERVAL_MS)
                }
            }
        }
    }

    override fun observeProfile(): Flow<ProfileUiState> = profileState.asStateFlow()

    override suspend fun recommendationSignals(seed: RecommendationSeed?): LastFmSignalBundle = coroutineScope {
        val username = sessionStore.profile.value?.username?.takeIf { profileState.value.isLoggedIn || it.isNotBlank() }
        if (username == null && !settingsRepository.observeSettings().first().lastFmSourceInstalled) return@coroutineScope LastFmSignalBundle()
        val similarTracksRequest = seed?.let { async { catalog.similarTracks(cleanArtist(it.artist), cleanTitle(it.title, it.artist), SimilarTrackLimit) } }
        val similarArtistsRequest = seed?.let { async { catalog.similarArtists(cleanArtist(it.artist), SimilarArtistLimit) } }
        val taste = username?.let { tasteSignals(it) }
        val similarTracks = similarTracksRequest?.await().orEmpty()
        val similarArtists = similarArtistsRequest?.await().orEmpty()
        val mode = when {
            taste != null -> LastFmRecommendationMode.CONNECTED_ACCOUNT
            similarTracks.isNotEmpty() || similarArtists.isNotEmpty() -> LastFmRecommendationMode.SIMILARITY_ONLY
            else -> LastFmRecommendationMode.NONE
        }
        (taste ?: LastFmSignalBundle()).copy(
            mode = mode,
            similarTracks = similarTracks.associate { LastFmTrackIdentity(it.title, it.artist) to it.match },
            similarArtists = buildMap {
                similarArtists.forEach { put(it.name, it.match) }
                seed?.let { put(cleanArtist(it.artist), 1f) }
            },
        )
    }

    private suspend fun tasteSignals(username: String): LastFmSignalBundle = coroutineScope {
        signalCache?.takeIf { System.currentTimeMillis() - it.first < SignalTtlMs }?.let { return@coroutineScope it.second }
        val allTimeArtists = async { catalog.topArtists(username, LastFmPeriod.OVERALL, 100) }
        val recentArtists = async { catalog.topArtists(username, LastFmPeriod.QUARTER, 50) }
        val allTimeTracks = async { catalog.topTracks(username, LastFmPeriod.OVERALL, 100) }
        val recentTop = async { catalog.topTracks(username, LastFmPeriod.QUARTER, 50) }
        val recent = async { catalog.recentTracks(username, 50) }
        val loved = async { catalog.lovedTracks(username, 200) }
        val bundle = LastFmSignalBundle(
            mode = LastFmRecommendationMode.CONNECTED_ACCOUNT,
            topArtists = (allTimeArtists.await() + recentArtists.await()).mapTo(mutableSetOf()) { it.name },
            topTracks = (allTimeTracks.await() + recentTop.await()).mapTo(mutableSetOf()) {
                LastFmTrackIdentity(title = it.name, artist = it.artist)
            },
            recentTracks = recent.await().mapTo(mutableSetOf()) { LastFmTrackIdentity(title = it.name, artist = it.artist) },
            lovedTracks = loved.await().mapTo(mutableSetOf()) { LastFmTrackIdentity(title = it.name, artist = it.artist) },
        )
        signalCache = System.currentTimeMillis() to bundle
        bundle
    }

    override fun observePendingScrobbleCount(): Flow<Int> = pendingCount.asStateFlow()

    override suspend fun trackInfo(artist: String, title: String): LastFmTrackInfo? = withContext(ioDispatcher) {
        catalog.trackInfo(cleanArtist(artist), cleanTitle(title, artist), sessionStore.profile.value?.username)
    }

    override suspend fun artistInfo(artist: String): LastFmArtistInfo? = withContext(ioDispatcher) {
        val info = catalog.artistInfo(cleanArtist(artist), sessionStore.profile.value?.username) ?: return@withContext null
        if (!info.imageUrl.isNullOrBlank()) return@withContext info
        artworkResolver.resolve(CoverTarget(info.name, null, null, artistPhoto = true))?.let { info.copy(imageUrl = it) } ?: info
    }

    override suspend fun artistTags(artist: String): List<String> = withContext(ioDispatcher) {
        catalog.artistTags(cleanArtist(artist))
    }

    override suspend fun albumInfo(artist: String, album: String): LastFmAlbumInfo? = withContext(ioDispatcher) {
        catalog.albumInfo(cleanArtist(artist), album, sessionStore.profile.value?.username)
    }

    override suspend fun similarTracks(artist: String, title: String, limit: Int): List<LastFmSimilarTrack> =
        withContext(ioDispatcher) { catalog.similarTracks(cleanArtist(artist), cleanTitle(title, artist), limit) }

    override suspend fun similarArtists(artist: String, limit: Int): List<LastFmSimilarArtist> =
        withContext(ioDispatcher) { catalog.similarArtists(cleanArtist(artist), limit) }

    override suspend fun artistTopTracks(artist: String, limit: Int): List<LastFmTrackPlayCount> =
        withContext(ioDispatcher) { catalog.artistTopTracks(cleanArtist(artist), limit) }

    override suspend fun setLoved(artist: String, title: String, loved: Boolean): InamiResult<Unit> = withContext(ioDispatcher) {
        if (sessionStore.profile.value == null) return@withContext InamiResult.Success(Unit)
        val cleanedArtist = cleanArtist(artist)
        val cleanedTitle = cleanTitle(title, artist)
        runCatching {
            if (loved) api.loveTrack(cleanedArtist, cleanedTitle) else api.unloveTrack(cleanedArtist, cleanedTitle)
        }.fold(
            onSuccess = {
                catalog.invalidateTrack(cleanedArtist, cleanedTitle)
                signalCache = null
                LastFmDebugLog.i("love", "${if (loved) "Loved" else "Unloved"} $cleanedArtist - $cleanedTitle")
                InamiResult.Success(Unit)
            },
            onFailure = { error ->
                if (error is CancellationException) throw error
                LastFmDebugLog.w("love", "Could not update loved state", error)
                InamiResult.Error(error)
            },
        )
    }

    override fun observeHomeFeed(): Flow<LastFmHomeFeed> = homeFeed.asStateFlow()

    override suspend fun refreshHomeFeed(force: Boolean) {
        val username = sessionStore.profile.value?.username
        if (username.isNullOrBlank()) {
            homeFeed.value = LastFmHomeFeed()
            return
        }
        if (homeFeed.value.username != username) restoreHomeFeed(username)
        if (!force && homeFeed.value.username == username && System.currentTimeMillis() - homeFeedFetchedAt < HomeFeedTtlMs) return
        homeFeedMutex.withLock {
            if (force) catalog.invalidateRecent(username)
            val previous = homeFeed.value.takeIf { it.username == username && !it.isEmpty }
            homeFeed.value = (previous ?: LastFmHomeFeed()).copy(username = username, isLoading = true, error = null)
            val feed = withContext(ioDispatcher) { buildHomeFeed(username) }
            if (feed.error != null && previous != null) {
                // Offline or Last.fm is down: keep showing the saved feed instead of blanking Home.
                homeFeed.value = previous.copy(isLoading = false, error = null, pendingScrobbles = pendingCount.value)
                return@withLock
            }
            homeFeedFetchedAt = System.currentTimeMillis()
            homeFeed.value = feed
            if (feed.error == null) snapshots.write(username, SNAPSHOT_HOME_FEED, LastFmHomeFeed.serializer(), feed)
            fillFeedCovers(username)
        }
    }

    private suspend fun restoreHomeFeed(username: String) {
        val saved = snapshots.read(username, SNAPSHOT_HOME_FEED, LastFmHomeFeed.serializer()) ?: return
        homeFeedMutex.withLock {
            if (homeFeed.value.username.equals(username, ignoreCase = true) && !homeFeed.value.isEmpty) return@withLock
            homeFeed.value = saved.value.copy(username = username, isLoading = false, error = null, pendingScrobbles = pendingCount.value)
            homeFeedFetchedAt = saved.savedAtMs
        }
    }

    private fun fillFeedCovers(username: String) {
        feedCoverJob?.cancel()
        val missing = homeFeed.value.missingCovers()
        if (missing.isEmpty()) return
        feedCoverJob = applicationScope.launch(ioDispatcher) {
            artworkResolver.resolveAll(missing) { covers ->
                homeFeed.update { feed -> if (feed.username == username) feed.withCovers(covers) else feed }
            }
            homeFeed.value.takeIf { it.username == username && it.error == null && !it.isLoading }?.let { feed ->
                snapshots.write(username, SNAPSHOT_HOME_FEED, LastFmHomeFeed.serializer(), feed)
            }
        }
    }

    private fun fillProfileCovers(profile: LastFmProfile) {
        profileCoverJob?.cancel()
        val missing = profileState.value.missingCovers()
        if (missing.isEmpty()) return
        profileCoverJob = applicationScope.launch(ioDispatcher) {
            artworkResolver.resolveAll(missing) { covers ->
                refreshMutex.withLock {
                    if (sessionStore.profile.value?.sessionKey != profile.sessionKey) return@withLock
                    val updated = profileState.value.withCovers(covers)
                    profileState.value = updated
                    profileCacheStore.read(profile.username)?.let { cached ->
                        profileCacheStore.write(profile.username, updated, cached.remoteAvatarUrl, cached.localAvatarPath)
                    }
                }
            }
        }
    }

    override suspend fun tasteProfile(period: LastFmPeriod, force: Boolean): LastFmTasteProfile? = withContext(ioDispatcher) {
        val username = sessionStore.profile.value?.username?.takeIf(String::isNotBlank) ?: return@withContext null
        val snapshotKey = "${SNAPSHOT_TASTE}_${period.name}"
        tasteMutex.withLock {
            if (periodTasteCache[period]?.username?.equals(username, ignoreCase = true) != true) {
                snapshots.read(username, snapshotKey, LastFmTasteProfile.serializer())?.let { saved ->
                    periodTasteCache[period] = TasteSnapshot(username, saved.savedAtMs, saved.value)
                }
            }
            val cached = periodTasteCache[period]?.takeIf { it.username.equals(username, ignoreCase = true) }
            cached
                ?.takeIf { !force && System.currentTimeMillis() - it.builtAt < TasteTtlMs }
                ?.let { return@withLock it.profile }
            val profile = runCatching { buildTasteProfile(username, period) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            if (profile == null || profile.isEmpty) return@withLock cached?.profile ?: profile
            periodTasteCache[period] = TasteSnapshot(username, System.currentTimeMillis(), profile)
            snapshots.write(username, snapshotKey, LastFmTasteProfile.serializer(), profile)
            profile
        }
    }

    override suspend fun tasteProfile(force: Boolean): LastFmTasteProfile? = withContext(ioDispatcher) {
        val username = sessionStore.profile.value?.username?.takeIf(String::isNotBlank) ?: return@withContext null
        tasteMutex.withLock {
            if (tasteCache?.username?.equals(username, ignoreCase = true) != true) {
                snapshots.read(username, SNAPSHOT_TASTE, LastFmTasteProfile.serializer())?.let { saved ->
                    tasteCache = TasteSnapshot(username, saved.savedAtMs, saved.value)
                }
            }
            val cached = tasteCache?.takeIf { it.username.equals(username, ignoreCase = true) }
            cached
                ?.takeIf { !force && System.currentTimeMillis() - it.builtAt < TasteTtlMs }
                ?.let { return@withLock it.profile }
            val profile = runCatching { buildTasteProfile(username) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            if (profile == null || profile.isEmpty) return@withLock cached?.profile ?: profile
            tasteCache = TasteSnapshot(username, System.currentTimeMillis(), profile)
            snapshots.write(username, SNAPSHOT_TASTE, LastFmTasteProfile.serializer(), profile)
            profile
        }
    }

    override suspend fun lovedTracks(limit: Int): List<LastFmTrackPlayCount> = withContext(ioDispatcher) {
        val username = connectedUsername() ?: return@withContext emptyList()
        persisted(username, "loved_$limit", trackListSerializer, ChartSnapshotFreshMs) { catalog.lovedTracks(username, limit) }
    }

    override suspend fun topTracks(period: LastFmPeriod, limit: Int): List<LastFmTrackPlayCount> = withContext(ioDispatcher) {
        val username = connectedUsername() ?: return@withContext emptyList()
        persisted(username, "top_${period.name}_$limit", trackListSerializer, ChartSnapshotFreshMs) { catalog.topTracks(username, period, limit) }
    }

    override suspend fun topArtists(period: LastFmPeriod, limit: Int): List<LastFmArtistPlayCount> = withContext(ioDispatcher) {
        val username = connectedUsername() ?: return@withContext emptyList()
        persisted(username, "top_artists_${period.name}_$limit", artistListSerializer, ChartSnapshotFreshMs) {
            catalog.topArtists(username, period, limit)
        }
    }

    override suspend fun recentScrobbles(limit: Int): List<LastFmRecentTrack> = withContext(ioDispatcher) {
        val username = connectedUsername() ?: return@withContext emptyList()
        val pageSize = limit.coerceAtMost(MaxRecentPage)
        persisted(username, "recent_$pageSize", recentListSerializer, RecentSnapshotFreshMs) { catalog.recentTracks(username, pageSize) }
    }

    private suspend fun <T> persisted(
        username: String,
        name: String,
        serializer: kotlinx.serialization.KSerializer<List<T>>,
        freshMs: Long,
        load: suspend () -> List<T>,
    ): List<T> {
        val saved = snapshots.read(username, name, serializer)
        if (saved != null && saved.value.isNotEmpty() && System.currentTimeMillis() - saved.savedAtMs < freshMs) return saved.value
        val live = runCatching { load() }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
        if (live.isNotEmpty()) {
            snapshots.write(username, name, serializer, live)
            return live
        }
        return saved?.value.orEmpty()
    }

    override suspend fun tagTopTracks(tag: String, limit: Int): List<LastFmTrackPlayCount> =
        withContext(ioDispatcher) { catalog.tagTopTracks(tag.trim(), limit) }

    override suspend fun tagTaste(tag: String): LastFmTagTaste = withContext(ioDispatcher) {
        val target = tagMatchKey(tag)
        val profile = tasteProfile() ?: return@withContext LastFmTagTaste()
        if (target.isEmpty() || profile.isEmpty) return@withContext LastFmTagTaste()
        val artistWeights = LinkedHashMap<String, Float>()
        profile.tracks.forEach { artistWeights.merge(it.artist, it.weight, Float::plus) }
        profile.artists.take(TagTasteArtistLimit).forEach { artistWeights.merge(it.name, it.weight, Float::plus) }
        val permits = Semaphore(TagLookupParallelism)
        val matching = coroutineScope {
            artistWeights.keys.map { artist ->
                async {
                    val tags = permits.withPermit { catalog.artistTags(cleanArtist(artist)) }
                    artist.takeIf { tags.any { tagMatchKey(it) == target } }
                }
            }.awaitAll()
        }.filterNotNull().toSet()
        if (matching.isEmpty()) return@withContext LastFmTagTaste()

        val scrobbled = profile.tracks
            .filter { it.artist in matching }
            .map { LastFmTrackPlayCount(name = it.title, artist = it.artist, playCount = it.plays) }
        val seen = scrobbled.mapTo(HashSet()) { identityKey(it.artist, it.name) }
        val scrobbledArtists = scrobbled.mapTo(HashSet()) { it.artist.lowercase() }
        val pickArtists = matching
            .filter { it.lowercase() !in scrobbledArtists }
            .sortedByDescending { artistWeights[it] ?: 0f }
            .take(TagTastePickArtists)
        val picks = coroutineScope {
            pickArtists.map { artist ->
                async { permits.withPermit { catalog.artistTopTracks(cleanArtist(artist), TagTastePicksPerArtist) } }
            }.awaitAll()
        }.flatten().filter { seen.add(identityKey(it.artist, it.name)) }
        LastFmTagTaste(scrobbledTracks = scrobbled, artistPicks = picks)
    }

    override fun coveredTracks(tracks: List<LastFmTrackPlayCount>): Flow<List<LastFmTrackPlayCount>> = flow {
        val missing = tracks.filter { it.artworkUrl.isNullOrBlank() }.map { it.coverTarget() }
        var current = tracks.withCovers(artworkResolver.cached(missing))
        emit(current)
        artworkResolver.resolveAll(missing) { covers ->
            current = current.withCovers(covers)
            emit(current)
        }
    }.flowOn(ioDispatcher)

    override fun coveredRecent(tracks: List<LastFmRecentTrack>): Flow<List<LastFmRecentTrack>> = flow {
        val missing = tracks.filter { it.artworkUrl.isNullOrBlank() }.map { it.coverTarget() }
        var current = tracks.withRecentCovers(artworkResolver.cached(missing))
        emit(current)
        artworkResolver.resolveAll(missing) { covers ->
            current = current.withRecentCovers(covers)
            emit(current)
        }
    }.flowOn(ioDispatcher)

    override fun withArtistPhotos(artists: List<LastFmSimilarArtist>): Flow<List<LastFmSimilarArtist>> = flow {
        val missing = artists.filter { it.imageUrl.isNullOrBlank() }.map { it.photoTarget() }
        var current = artists.withPhotos(artworkResolver.cached(missing))
        emit(current)
        artworkResolver.resolveAll(missing) { photos ->
            current = current.withPhotos(photos)
            emit(current)
        }
    }.flowOn(ioDispatcher)

    private fun connectedUsername(): String? =
        sessionStore.profile.value?.username?.takeIf(String::isNotBlank)

    /** With a [period], only that chart counts; without one, recent listening is blended with all time. */
    private suspend fun buildTasteProfile(username: String, period: LastFmPeriod? = null): LastFmTasteProfile = coroutineScope {
        val recentPeriod = period ?: LastFmPeriod.QUARTER
        val recentTracks = async { catalog.topTracks(username, recentPeriod, TasteTrackLimit) }
        val allTimeTracks = async { if (period == null) catalog.topTracks(username, LastFmPeriod.OVERALL, TasteTrackLimit) else emptyList() }
        val recentArtists = async { catalog.topArtists(username, recentPeriod, TasteArtistLimit) }
        val allTimeArtists = async { if (period == null) catalog.topArtists(username, LastFmPeriod.OVERALL, TasteArtistLimit) else emptyList() }
        val tracks = blendCharts(recentTracks.await(), allTimeTracks.await(), { identityKey(it.artist, it.name) }, { it.playCount })
            .map { (track, plays, weight) -> LastFmTasteTrack(track.name, track.artist, plays, weight) }
        val artists = blendCharts(recentArtists.await(), allTimeArtists.await(), { identityKey(it.name, "") }, { it.playCount })
            .map { (artist, plays, weight) -> LastFmTasteArtist(artist.name, plays, weight) }
        // Last.fm has no "top genres" chart, so genres come from the tags of the artists behind the top artists and
        // top tracks, plus any tags the listener applied themselves.
        val trackArtistWeights = LinkedHashMap<String, Float>()
        tracks.take(TasteTrackTagSources).forEach { track ->
            trackArtistWeights.merge(track.artist, track.weight * TrackTagShare, Float::plus)
        }
        val tagSources = LinkedHashMap<String, Float>()
        artists.take(TasteTagArtists).forEach { tagSources.merge(it.name, it.weight, Float::plus) }
        trackArtistWeights.forEach { (artist, weight) -> tagSources.merge(artist, weight, Float::plus) }
        val userTags = async { catalog.userTopTags(username, UserTagLimit) }
        val permits = Semaphore(TagLookupParallelism)
        val tagged = tagSources.entries.take(TasteTagArtists + TasteTrackTagSources).map { (artist, weight) ->
            async { permits.withPermit { Triple(cleanArtist(artist), weight, catalog.artistTags(cleanArtist(artist))) } }
        }.awaitAll()
        val artistsByTag = HashMap<String, MutableSet<String>>()
        tagged.forEach { (artist, _, tags) ->
            tags.forEach { tag -> artistsByTag.getOrPut(tag.trim().lowercase()) { HashSet() } += artist.lowercase() }
        }
        val tagWeights = LinkedHashMap<String, Pair<String, Float>>()
        fun addTag(raw: String, contribution: Float) {
            val name = raw.trim()
            if (name.isEmpty() || name.lowercase() in IgnoredTags || name.length > MaxTagLength) return
            tagWeights.merge(name.lowercase(), name to contribution) { old, new -> old.first to old.second + new.second }
        }
        tagged.forEach { (_, weight, tags) ->
            tags.forEachIndexed { index, tag -> addTag(tag, weight * (1f - index * TagRankDecay).coerceAtLeast(TagRankFloor)) }
        }
        val personal = userTags.await()
        val personalMax = personal.maxOfOrNull { it.second }?.coerceAtLeast(1L)?.toFloat() ?: 1f
        val strongestDerived = tagWeights.values.maxOfOrNull { it.second } ?: 1f
        personal.forEach { (tag, count) -> addTag(tag, strongestDerived * UserTagShare * count / personalMax) }
        val strongest = tagWeights.values.maxOfOrNull { it.second }?.takeIf { it > 0f } ?: 1f
        LastFmTasteProfile(
            tracks = tracks,
            artists = artists,
            tags = tagWeights.values
                .sortedByDescending { it.second }
                .map { (name, weight) ->
                    val taggedArtists = artistsByTag[name.lowercase()].orEmpty()
                    LastFmTasteTag(
                        name = name,
                        weight = weight / strongest,
                        trackCount = tracks.count { cleanArtist(it.artist).lowercase() in taggedArtists },
                        artistCount = taggedArtists.size,
                    )
                },
        )
    }

    /** Recent listening leads; the all-time chart keeps long-standing favourites in the mix. */
    private fun <T> blendCharts(
        recent: List<T>,
        allTime: List<T>,
        key: (T) -> String,
        plays: (T) -> Long,
    ): List<Triple<T, Long, Float>> {
        val recentMax = recent.maxOfOrNull(plays)?.coerceAtLeast(1L)?.toFloat() ?: 1f
        val allTimeMax = allTime.maxOfOrNull(plays)?.coerceAtLeast(1L)?.toFloat() ?: 1f
        val blended = LinkedHashMap<String, Triple<T, Long, Float>>()
        recent.forEach { item ->
            blended[key(item)] = Triple(item, plays(item), RecentChartWeight * plays(item) / recentMax)
        }
        allTime.forEach { item ->
            val share = AllTimeChartWeight * plays(item) / allTimeMax
            blended.merge(key(item), Triple(item, plays(item), share)) { old, _ ->
                Triple(old.first, maxOf(old.second, plays(item)), old.third + share)
            }
        }
        return blended.values.sortedByDescending { it.third }
    }

    private suspend fun buildHomeFeed(username: String): LastFmHomeFeed = coroutineScope {
        val recent = async { catalog.recentTracks(username, 30) }
        val weeklyArtists = async { catalog.topArtists(username, LastFmPeriod.WEEK, 15) }
        val weeklyTracks = async { catalog.topTracks(username, LastFmPeriod.WEEK, 15) }
        val loved = async { catalog.lovedTracks(username, 20) }
        val recentTracks = recent.await()
        val topTracks = weeklyTracks.await().ifEmpty { catalog.topTracks(username, LastFmPeriod.MONTH, 15) }
        val topArtists = weeklyArtists.await().ifEmpty { catalog.topArtists(username, LastFmPeriod.MONTH, 15) }
        val lovedTracks = loved.await()
        val known = buildSet {
            recentTracks.forEach { add(identityKey(it.artist, it.name)) }
            topTracks.forEach { add(identityKey(it.artist, it.name)) }
            lovedTracks.forEach { add(identityKey(it.artist, it.name)) }
        }
        val seeds = (topTracks.take(3).map { it.artist to it.name } + recentTracks.take(2).map { it.artist to it.name }).distinct()
        val discover = seeds
            .map { (artist, title) -> async { catalog.similarTracks(artist, title, 20) } }
            .flatMap { it.await() }
            .filterNot { identityKey(it.artist, it.title) in known }
            .groupBy { identityKey(it.artist, it.title) }
            .map { (_, matches) -> matches.maxBy { it.match }.copy(match = matches.sumOf { it.match.toDouble() }.toFloat()) }
            .sortedByDescending { it.match }
            .let { ranked ->
                val perArtist = HashMap<String, Int>()
                ranked.filter { track -> perArtist.merge(track.artist.lowercase(), 1, Int::plus)!! <= 2 }
            }
            .take(20)
        val profile = profileState.value
        val failed = recentTracks.isEmpty() && topTracks.isEmpty() && topArtists.isEmpty()
        LastFmHomeFeed(
            username = username,
            nowPlaying = recentTracks.firstOrNull { it.isNowPlaying },
            recentTracks = recentTracks.filterNot { it.isNowPlaying },
            weeklyArtists = topArtists,
            weeklyTracks = topTracks,
            lovedTracks = lovedTracks,
            discover = discover,
            scrobblesToday = profile.scrobblesToday,
            totalScrobbles = profile.totalScrobbles,
            pendingScrobbles = pendingCount.value,
            isLoading = false,
            error = if (failed) "Couldn't reach Last.fm" else null,
        ).let { feed -> feed.withCovers(artworkResolver.cached(feed.missingCovers())) }
    }

    override suspend fun requestAuthToken(): InamiResult<AuthRequest> = withContext(ioDispatcher) {
        val config = configProvider.current()
        LastFmDebugLog.i(
            stage = "auth/token",
            message = "Starting auth.getToken: configured=${config.isConfigured}, " +
                    "apiKey=${LastFmDebugLog.fingerprint(config.apiKey)}",
        )
        if (!config.isConfigured) {
            val error = IllegalStateException(
                "No Last.fm API key is set. Add your own key in Settings › Accounts & sources › Last.fm.",
            )
            LastFmDebugLog.e("auth/token", "Credentials missing", error)
            return@withContext InamiResult.Error(error)
        }

        runCatching {
            val token = api.getToken().token.trim()
            check(token.isNotEmpty()) {
                "Last.fm returned an empty auth token"
            }
            val authorizeUrl = LastFmApi.AUTHORIZE_URL.toHttpUrl()
                .newBuilder()
                // Asked again: starting to sign in may have picked the other key.
                .addQueryParameter("api_key", configProvider.current().apiKey)
                .addQueryParameter("token", token)
                .build()
                .toString()
            val request = AuthRequest(
                token = token,
                authorizeUrl = authorizeUrl,
            )
            LastFmDebugLog.i(
                stage = "auth/token",
                message = "Token received: ${LastFmDebugLog.redacted(token)}; authorization URL prepared",
            )
            request
        }.fold(
            onSuccess = { InamiResult.Success(it) },
            onFailure = { error ->
                if (error is CancellationException) throw error
                LastFmDebugLog.e("auth/token", "Could not obtain Last.fm auth token", error)
                InamiResult.Error(error)
            },
        )
    }

    override suspend fun completeAuth(token: String): InamiResult<LastFmVerification> =
        withContext(ioDispatcher) {
            val storedSession = sessionStore.profile.value?.sessionKey
            LastFmDebugLog.i(
                stage = "auth/session",
                message = "Exchanging approved token for a session: token=${LastFmDebugLog.redacted(token)}",
            )
            runCatching {
                val session = api.getSession(token).session
                check(session.name.isNotBlank()) { "Last.fm returned a blank username" }
                check(session.key.isNotBlank()) { "Last.fm returned a blank session key" }

                LastFmDebugLog.i(
                    stage = "auth/session",
                    message = "Session received for username=${session.name}; key=${LastFmDebugLog.redacted(session.key)}",
                )
                val candidate = LastFmProfile(
                    username = session.name,
                    sessionKey = session.key,
                )
                configProvider.updateSessionKey(candidate.sessionKey)

                // The session is what signs someone in. Without Last.fm Pro on the key nothing about the account can be read.
                val refresh = try {
                    fetchProfileState(candidate)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    LastFmDebugLog.w("auth/session", "Signed in without profile data", error)
                    val known = profileCacheStore.read(candidate.username)?.state ?: ProfileUiState(username = candidate.username)
                    ProfileRefresh(known.copy(isLoggedIn = true), remoteAvatarUrl = null)
                }
                val profile = refresh.state
                val verification = LastFmVerification(profile)
                pendingProfile = candidate.copy(avatarUrl = refresh.remoteAvatarUrl)
                pendingVerification = verification

                LastFmDebugLog.i(
                    stage = "auth/session",
                    message = "Account ready for confirmation: username=${profile.username}, " +
                            "recentTracks=${profile.recentTracks.size}, totalScrobbles=${profile.totalScrobbles}",
                )
                verification
            }.fold(
                onSuccess = { InamiResult.Success(it) },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    pendingProfile = null
                    pendingVerification = null
                    configProvider.updateSessionKey(storedSession)
                    LastFmDebugLog.e("auth/session", "Session exchange or verification failed", error)
                    InamiResult.Error(error)
                },
            )
        }

    override suspend fun pendingAccountPicture(): String? = withContext(ioDispatcher) {
        val pending = pendingProfile ?: return@withContext null
        // A profile that was read and has no picture has none to look for.
        if (pendingVerification?.profile?.lastUpdatedEpochMillis != 0L) return@withContext null
        pagePicture(pending.username, PICTURE_RETRY_MS)
    }

    override suspend fun confirmAuth(): InamiResult<Unit> = withContext(ioDispatcher) {
        LastFmDebugLog.i("auth/confirm", "User confirmed the shown Last.fm account")
        val profile = pendingProfile ?: run {
            val error = IllegalStateException("No Last.fm account is awaiting confirmation")
            LastFmDebugLog.e("auth/confirm", "Missing pending profile", error)
            return@withContext InamiResult.Error(error)
        }
        val verification = pendingVerification

        if (!sessionStore.save(profile)) {
            pendingProfile = null
            pendingVerification = null
            configProvider.updateSessionKey(sessionStore.profile.value?.sessionKey)
            val error = IllegalStateException("Last.fm session couldn't be saved on this device")
            LastFmDebugLog.e("auth/confirm", "Session persistence failed", error)
            return@withContext InamiResult.Error(error)
        }

        pendingProfile = null
        pendingVerification = null
        configProvider.updateSessionKey(profile.sessionKey)
        verification?.let {
            profileState.value = persistProfileRefresh(
                profile = profile,
                refresh = ProfileRefresh(it.profile, profile.avatarUrl),
            )
            fillProfileCovers(profile)
        }
        LastFmDebugLog.i("auth/confirm", "Last.fm connected successfully as ${profile.username}")
        // Connecting an account is asking for scrobbles; turning them on here is what makes it work.
        runCatching { settingsRepository.setScrobblingEnabled(true) }
        signalCache = null
        applicationScope.launch {
            flushPendingScrobbles()
            refreshHomeFeed(force = true)
        }
        InamiResult.Success(Unit)
    }

    override fun cancelAuth() {
        LastFmDebugLog.i("auth/cancel", "Cancelling pending Last.fm authorization")
        pendingProfile = null
        pendingVerification = null
        configProvider.updateSessionKey(sessionStore.profile.value?.sessionKey)
    }

    override suspend fun refreshProfile(): InamiResult<Unit> {
        val storedProfile = sessionStore.profile.first()
            ?: return InamiResult.Success(Unit).also {
                LastFmDebugLog.d("profile/refresh", "Refresh skipped because no session is stored")
            }
        return refreshMutex.withLock {
            withContext(ioDispatcher) {
                try {
                    LastFmDebugLog.d("profile/refresh", "Manual refresh started for ${storedProfile.username}")
                    val refreshed = fetchProfileState(storedProfile, profileState.value)
                    if (sessionStore.profile.value?.sessionKey == storedProfile.sessionKey) {
                        profileState.value = persistProfileRefresh(storedProfile, refreshed)
                        fillProfileCovers(storedProfile)
                    }
                    LastFmDebugLog.i("profile/refresh", "Manual refresh completed")
                    InamiResult.Success(Unit)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    LastFmDebugLog.e("profile/refresh", "Manual refresh failed", error)
                    if (error.isReadRefused()) applicationScope.launch { showPagePicture(storedProfile, reload = true) }
                    InamiResult.Error(error)
                }
            }
        }
    }

    override suspend fun signOut() {
        refreshMutex.withLock {
            LastFmDebugLog.i("auth/signout", "Signing out of Last.fm")
            val storedProfile = sessionStore.profile.value
            pendingProfile = null
            pendingVerification = null
            profileCoverJob?.cancel()
            feedCoverJob?.cancel()
            tasteCache = null
            periodTasteCache.clear()
            catalog.clear()
            configProvider.updateSessionKey(null)
            withContext(ioDispatcher) { configProvider.signInWith(LastFmKeySlot.MAIN) }
            storedProfile?.let {
                profileCacheStore.clear(it.username)
                snapshots.clear(it.username)
            }
            sessionStore.clear()
            pendingCount.value = 0
            profileState.value = ProfileUiState()
        }
    }

    override suspend fun updateNowPlaying(scrobble: Scrobble): InamiResult<Unit> =
        withContext(ioDispatcher) {
            if (sessionStore.profile.first() == null) {
                LastFmDebugLog.d("scrobble/nowPlaying", "Skipped because no Last.fm session is stored")
                return@withContext InamiResult.Success(Unit)
            }
            LastFmDebugLog.d(
                stage = "scrobble/nowPlaying",
                message = "Sending artist=${scrobble.artist.take(100)} track=${scrobble.track.take(100)}",
            )
            runCatching {
                val cleaned = cleanScrobble(scrobble)
                api.updateNowPlaying(cleaned.artist, cleaned.track, cleaned.album, cleaned.durationSec)
            }.map { Unit }.fold(
                onSuccess = {
                    LastFmDebugLog.i("scrobble/nowPlaying", "Now-playing update accepted")
                    InamiResult.Success(Unit)
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    LastFmDebugLog.e("scrobble/nowPlaying", "Now-playing update failed", error)
                    InamiResult.Error(error)
                },
            )
        }

    override suspend fun scrobble(scrobble: Scrobble): InamiResult<Unit> = withContext(ioDispatcher) {
        val profile = sessionStore.profile.first()
        if (profile == null) {
            LastFmDebugLog.d("scrobble/submit", "Skipped because no Last.fm session is stored")
            return@withContext InamiResult.Success(Unit)
        }
        val cleaned = cleanScrobble(scrobble)
        if (isOffline()) {
            LastFmDebugLog.d("scrobble/submit", "Offline mode; queued until back online")
            enqueuePending(cleaned, profile.username)
            return@withContext InamiResult.Success(Unit)
        }
        LastFmDebugLog.d(
            stage = "scrobble/submit",
            message = "Sending artist=${cleaned.artist.take(100)} track=${cleaned.track.take(100)} timestamp=${cleaned.timestampSec}",
        )
        when (val outcome = submit(cleaned)) {
            ScrobbleSendOutcome.Accepted, ScrobbleSendOutcome.Ignored -> {
                sessionStore.profile.value?.username?.let(catalog::invalidateRecent)
                signalCache = null
                if (pendingCount.value > 0) applicationScope.launch { flushPendingScrobbles() }
                applicationScope.launch { refreshHomeFeed(force = true) }
                InamiResult.Success(Unit)
            }
            is ScrobbleSendOutcome.Retry -> {
                enqueuePending(cleaned, profile.username)
                InamiResult.Error(outcome.error)
            }
            is ScrobbleSendOutcome.Rejected -> InamiResult.Error(outcome.error)
        }
    }

    private suspend fun submit(scrobble: Scrobble): ScrobbleSendOutcome = submitCall {
        api.scrobble(
            artist = scrobble.artist,
            track = scrobble.track,
            timestampSec = scrobble.timestampSec,
            album = scrobble.album,
            durationSec = scrobble.durationSec,
            chosenByUser = 1,
        )
    }

    private suspend fun submitBatch(scrobbles: List<Scrobble>): ScrobbleSendOutcome = submitCall {
        api.scrobbleBatch(
            buildMap {
                scrobbles.forEachIndexed { index, scrobble ->
                    put("artist[$index]", scrobble.artist)
                    put("track[$index]", scrobble.track)
                    put("timestamp[$index]", scrobble.timestampSec.toString())
                    put("chosenByUser[$index]", "1")
                    scrobble.album?.let { put("album[$index]", it) }
                    scrobble.durationSec?.let { put("duration[$index]", it.toString()) }
                }
            },
        )
    }

    private suspend fun submitCall(call: suspend () -> LastFmScrobbleResponse): ScrobbleSendOutcome = try {
        val response = call()
        val ignored = response.scrobbles?.attr?.ignored.lastFmLong() ?: 0L
        if (ignored > 0) {
            LastFmDebugLog.w("scrobble/submit", "Last.fm ignored $ignored scrobble(s) (filtered or too old)")
            ScrobbleSendOutcome.Ignored
        } else {
            LastFmDebugLog.i("scrobble/submit", "Scrobble accepted")
            ScrobbleSendOutcome.Accepted
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: LastFmApiException) {
        if (error.code in RetryableApiErrors) {
            LastFmDebugLog.w("scrobble/submit", "Last.fm temporarily refused (${error.code}); queued", error)
            ScrobbleSendOutcome.Retry(error)
        } else {
            LastFmDebugLog.e("scrobble/submit", "Last.fm rejected the scrobble (${error.code}); dropped", error)
            ScrobbleSendOutcome.Rejected(error)
        }
    } catch (error: Throwable) {
        LastFmDebugLog.w("scrobble/submit", "Network failure; queued for retry", error)
        ScrobbleSendOutcome.Retry(error)
    }

    private suspend fun isOffline(): Boolean =
        runCatching { settingsRepository.observeSettings().first().networking.isOffline }.getOrDefault(false)

    private fun oldestAcceptedSec(): Long = System.currentTimeMillis() / 1000L - MaxScrobbleAgeSec

    private fun enqueuePending(scrobble: Scrobble, username: String) {
        pendingCount.value = sessionStore.queuePending(scrobble, username, oldestAcceptedSec())
        scheduleFlush()
    }

    private fun scheduleFlush() {
        runCatching { ScrobbleSyncWorker.enqueue(context) }
            .onFailure { LastFmDebugLog.w("scrobble/queue", "Could not schedule scrobble sync", it) }
    }

    /** Waits while offline; drops what Last.fm would refuse as too old, then sends via [ScrobbleQueueFlush]. */
    override suspend fun flushPendingScrobbles(): InamiResult<Int> = withContext(ioDispatcher) {
        val username = sessionStore.profile.value?.username ?: return@withContext InamiResult.Success(0)
        if (isOffline()) return@withContext InamiResult.Success(0)
        scrobbleMutex.withLock {
            val oldestAccepted = oldestAcceptedSec()
            val (pending, expired) = sessionStore.pendingFor(username)
                .distinctBy(PendingScrobble::key)
                .partition { it.scrobble.timestampSec >= oldestAccepted }
            if (expired.isNotEmpty()) {
                LastFmDebugLog.w("scrobble/flush", "Dropping ${expired.size} queued scrobbles older than Last.fm accepts")
                sessionStore.removePending(expired.map(PendingScrobble::key))
            }
            if (pending.isEmpty()) {
                pendingCount.value = 0
                return@withLock InamiResult.Success(0)
            }
            LastFmDebugLog.i("scrobble/flush", "Flushing ${pending.size} queued scrobbles")
            val (sent, lastError) = ScrobbleQueueFlush(
                sendBatch = ::submitBatch,
                sendOne = ::submit,
                remove = sessionStore::removePending,
                onProgress = { pendingCount.value = sessionStore.pendingFor(username).size },
            ).run(pending)
            val remaining = sessionStore.pendingFor(username).size
            pendingCount.value = remaining
            if (sent > 0) {
                catalog.invalidateRecent(username)
                signalCache = null
                applicationScope.launch { refreshHomeFeed(force = true) }
            }
            if (remaining > 0) scheduleFlush()
            LastFmDebugLog.i("scrobble/flush", "Flush complete: sent=$sent kept=$remaining")
            if (remaining > 0 && sent == 0) {
                InamiResult.Error(lastError ?: IllegalStateException("Scrobbles still pending"))
            } else {
                InamiResult.Success(sent)
            }
        }
    }


    /** Returns why nothing could be read, or null when the refresh worked. */
    private suspend fun refreshStoredProfile(profile: LastFmProfile): Throwable? =
        refreshMutex.withLock {
            withContext(ioDispatcher) {
                try {
                    LastFmDebugLog.d("profile/background", "Background refresh started for ${profile.username}")
                    val refreshed = fetchProfileState(profile, profileState.value)
                    if (sessionStore.profile.value?.sessionKey == profile.sessionKey) {
                        profileState.value = persistProfileRefresh(profile, refreshed)
                        fillProfileCovers(profile)
                        LastFmDebugLog.d("profile/background", "Background refresh applied")
                    } else {
                        LastFmDebugLog.w("profile/background", "Refresh result ignored because session changed")
                    }
                    null
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    LastFmDebugLog.e("profile/background", "Background refresh failed", error)
                    val isCurrentSession = sessionStore.profile.value?.sessionKey == profile.sessionKey
                    if (isCurrentSession &&
                        (!profileState.value.isLoggedIn || profileState.value.username != profile.username)
                    ) {
                        profileState.value = ProfileUiState(
                            avatarUrl = profile.avatarUrl,
                            username = profile.username,
                            isLoggedIn = true,
                        )
                    }
                    error
                }
            }
        }

    private fun Throwable?.isReadRefused(): Boolean = (this as? LastFmApiException)?.code == LASTFM_PRO_REQUIRED

    /** Fills in the picture an API key without Last.fm Pro can't read. [reload] also replaces one that is already known. */
    private suspend fun showPagePicture(profile: LastFmProfile, reload: Boolean) = withContext(ioDispatcher) {
        if (!reload && profileCacheStore.read(profile.username)?.remoteAvatarUrl != null) return@withContext
        val url = pagePicture(profile.username, if (reload) PICTURE_RELOAD_MS else PICTURE_RETRY_MS) ?: return@withContext
        refreshMutex.withLock {
            if (sessionStore.profile.value?.sessionKey != profile.sessionKey) return@withLock
            profileState.value = persistProfileRefresh(profile, ProfileRefresh(profileState.value.copy(avatarUrl = url), url))
        }
    }

    /** One page load at a time; whoever asks meanwhile gets the same answer. */
    private suspend fun pagePicture(username: String, maxAgeMs: Long): String? {
        val source = profilePictures.getOrNull() ?: return null
        return pictureMutex.withLock {
            pictureLookup
                ?.takeIf { it.username == username && SystemClock.elapsedRealtime() - it.atMs < maxAgeMs }
                ?.let { return@withLock it.url }
            val url = try {
                source.pictureUrl(username)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                LastFmDebugLog.w("profile/picture", "Profile page could not be read", error)
                null
            }
            LastFmDebugLog.d("profile/picture", "Read from the profile page: found=${url != null}")
            pictureLookup = PictureLookup(username, url, SystemClock.elapsedRealtime())
            url
        }
    }

    /**
     * Loads each profile section independently. A broken stats endpoint must never invalidate a
     * session that auth.getSession already returned successfully.
     */
    private suspend fun fetchProfileState(
        profile: LastFmProfile,
        baseline: ProfileUiState? = null,
    ): ProfileRefresh = coroutineScope {
        LastFmDebugLog.d("profile/load", "Loading profile sections for ${profile.username}")
        val cached = profileCacheStore.read(profile.username)
        val previous = baseline
            ?.takeIf { it.isLoggedIn && it.username.equals(profile.username, ignoreCase = true) }
            ?: cached?.state
            ?: ProfileUiState(
                avatarUrl = profile.avatarUrl,
                username = profile.username,
                isLoggedIn = true,
            )

        val failure = AtomicReference<Throwable>()
        suspend fun <T> section(name: String, load: suspend () -> T): T? =
            safeApiCall(name, onFailure = { failure.compareAndSet(null, it) }, load)

        val infoRequest = async { section("user.getInfo") { api.getUserInfo(profile.username).user } }
        val recentRequest = async {
            section("user.getRecentTracks/recent") {
                api.getRecentTracks(profile.username, limit = RECENT_TRACK_LIMIT).recenttracks
            }
        }
        val todayRequest = async {
            section("user.getRecentTracks/today") {
                api.getRecentTracks(
                    user = profile.username,
                    limit = 1,
                    fromSec = startOfTodayEpochSec(),
                ).recenttracks
            }
        }
        val artistsRequest = async {
            section("user.getTopArtists") {
                api.getTopArtists(profile.username, limit = TOP_ITEM_LIMIT).topartists
            }
        }
        val tracksRequest = async {
            section("user.getTopTracks") {
                api.getTopTracks(profile.username, limit = TOP_ITEM_LIMIT).toptracks
            }
        }
        val albumsRequest = async {
            section("user.getTopAlbums") {
                api.getTopAlbums(profile.username, limit = TOP_ITEM_LIMIT).topalbums
            }
        }

        val info = infoRequest.await()
        val recent = recentRequest.await()
        val today = todayRequest.await()
        val artists = artistsRequest.await()
        val tracks = tracksRequest.await()
        val albums = albumsRequest.await()
        if (listOf(info, recent, today, artists, tracks, albums).all { it == null }) {
            throw failure.get() ?: IllegalStateException("Every Last.fm profile section failed to refresh.")
        }

        val rawTopArtists = artists?.artist.orEmpty()
        val repeatedLastFmPlaceholder = findRepeatedArtistPlaceholder(rawTopArtists.map { artist ->
            largestImage(artist.image)
        })
        val resolvedTopArtists = if (artists == null) {
            previous.topArtists
        } else {
            rawTopArtists.map { artist ->
                async {
                    val lastFmArtwork = largestImage(artist.image)
                        ?.takeUnless { url ->
                            url == repeatedLastFmPlaceholder || url.isKnownLastFmPlaceholder()
                        }
                    LastFmArtistPlayCount(
                        name = artist.name,
                        playCount = artist.playcount?.toLongOrNull() ?: 0L,
                        artworkUrl = lastFmArtwork,
                    )
                }
            }.awaitAll()
        }

        val remoteAvatarUrl = info?.let { largestImage(it.image) }
            ?: cached?.remoteAvatarUrl
            ?: profile.avatarUrl
        val result = mergeLastFmProfileState(
            previous = previous,
            accountUsername = profile.username,
            refreshedAtMillis = System.currentTimeMillis(),
            sections = LastFmProfileSections(
                avatarUrl = remoteAvatarUrl,
                username = info?.name?.ifBlank { profile.username },
                realName = info?.realname,
                scrobblesToday = today?.attr?.total?.toIntOrNull(),
                totalScrobbles = info?.playcount?.toLongOrNull(),
                artistCount = artists?.attr?.total?.toIntOrNull(),
                albumCount = albums?.attr?.total?.toIntOrNull(),
                trackCount = tracks?.attr?.total?.toIntOrNull(),
                recentTracks = recent?.tracks?.take(RECENT_TRACK_LIMIT)?.map { track ->
                    LastFmRecentTrack(
                        name = track.name,
                        artist = track.artist.value(),
                        album = track.album.value().takeIf(String::isNotBlank),
                        artworkUrl = largestImage(track.image),
                        playedAtEpochSec = track.date?.uts?.toLongOrNull(),
                        isNowPlaying = track.attr?.nowplaying.equals("true", ignoreCase = true),
                    )
                },
                topArtists = resolvedTopArtists.takeIf { artists != null },
                topTracks = tracks?.track?.map { track ->
                    LastFmTrackPlayCount(
                        name = track.name,
                        artist = track.artist.value(),
                        playCount = track.playcount?.toLongOrNull() ?: 0L,
                        artworkUrl = largestImage(track.image),
                    )
                },
                topAlbums = albums?.album?.map { album ->
                    LastFmAlbumPlayCount(
                        name = album.name,
                        artist = album.artist.value(),
                        playCount = album.playcount?.toLongOrNull() ?: 0L,
                        artworkUrl = largestImage(album.image),
                    )
                },
            ),
        )

        LastFmDebugLog.i(
            stage = "profile/load",
            message = "Profile assembled: username=${result.username}, info=${info != null}, recent=${recent != null}, " +
                "artists=${artists != null}, tracks=${tracks != null}, albums=${albums != null}",
        )
        ProfileRefresh(result.withCovers(artworkResolver.cached(result.missingCovers())), remoteAvatarUrl)
    }

    private fun persistProfileRefresh(
        profile: LastFmProfile,
        refresh: ProfileRefresh,
    ): ProfileUiState = synchronized(profilePersistLock) {
        val cached = profileCacheStore.read(profile.username)
        val avatar = profileCacheStore.cacheAvatar(
            username = profile.username,
            remoteAvatarUrl = refresh.remoteAvatarUrl,
            cachedRemoteAvatarUrl = cached?.remoteAvatarUrl,
            cachedLocalAvatarPath = cached?.localAvatarPath,
        )
        profileCacheStore.write(
            username = profile.username,
            state = refresh.state,
            remoteAvatarUrl = avatar.remoteUrl,
            localAvatarPath = avatar.localPath,
        )
        profileCacheStore.read(profile.username)?.state ?: refresh.state
    }

    private suspend fun <T> safeApiCall(name: String, onFailure: (Throwable) -> Unit, block: suspend () -> T): T? {
        val startedNanos = System.nanoTime()
        return try {
            val result = block()
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos)
            LastFmDebugLog.d("profile/api", "$name succeeded in ${elapsedMs}ms")
            result
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos)
            LastFmDebugLog.w("profile/api", "$name failed after ${elapsedMs}ms; using fallback data", error)
            onFailure(error)
            null
        }
    }

    private fun findRepeatedArtistPlaceholder(urls: List<String?>): String? {
        val nonBlank = urls.filterNotNull().filter(String::isNotBlank)
        if (nonBlank.size < 2) return null

        val mostCommon = nonBlank.groupingBy { it }.eachCount().maxByOrNull { it.value }
            ?: return null
        val looksRepeated = mostCommon.value >= 2 && mostCommon.value * 2 >= nonBlank.size
        if (!looksRepeated) return null

        LastFmDebugLog.d(
            stage = "profile/artist-image",
            message = "Ignoring repeated Last.fm artist placeholder used ${mostCommon.value}/${nonBlank.size} times",
        )
        return mostCommon.key
    }

    private fun String.isKnownLastFmPlaceholder(): Boolean {
        val lowercaseUrl = lowercase()
        return LAST_FM_PLACEHOLDER_MARKERS.any(lowercaseUrl::contains)
    }

    private fun String.normalizedArtistName(): String =
        lowercase().filter(Char::isLetterOrDigit)

    private fun largestImage(images: List<LastFmImageDto>): String? =
        images.lastOrNull { it.url.isNotBlank() }?.url

    private fun startOfTodayEpochSec(): Long =
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toEpochSecond()

    private fun tagMatchKey(tag: String): String =
        tag.lowercase().filter(Char::isLetterOrDigit).replace("rnb", "rb")

    private class TasteSnapshot(val username: String, val builtAt: Long, val profile: LastFmTasteProfile)

    private class PictureLookup(val username: String, val url: String?, val atMs: Long)

    private data class ProfileRefresh(
        val state: ProfileUiState,
        val remoteAvatarUrl: String?,
    )

    private fun cleanArtist(artist: String): String = com.tanos.inami.common.TrackMatching.scrobbleArtist(artist)

    private fun cleanTitle(title: String, artist: String?): String =
        com.tanos.inami.common.TrackMatching.scrobbleTitle(title, artist)

    private suspend fun cleanScrobble(scrobble: Scrobble): Scrobble {
        val filter = runCatching { settingsRepository.observeSettings().first().minimalQuickFilterEnabled }.getOrDefault(false)
        val title = cleanTitle(scrobble.track, scrobble.artist)
        return scrobble.copy(
            artist = cleanArtist(scrobble.artist).let { if (filter) it.withoutReleaseSuffix() else it },
            track = if (filter) title.withoutReleaseSuffix() else title,
            album = scrobble.album?.let { if (filter) it.withoutReleaseSuffix() else it }?.takeIf(String::isNotBlank),
        )
    }

    private fun identityKey(artist: String, title: String): String =
        "${artist.lowercase().filter(Char::isLetterOrDigit)}|${title.lowercase().filter(Char::isLetterOrDigit)}"

    private companion object {
        const val SimilarTrackLimit = 100
        const val SimilarArtistLimit = 50
        const val SignalTtlMs = 30 * 60 * 1_000L
        const val HomeFeedTtlMs = 20 * 60 * 1_000L
        const val TasteTtlMs = 4 * 60 * 60 * 1_000L
        const val ChartSnapshotFreshMs = 3 * 60 * 60 * 1_000L
        const val RecentSnapshotFreshMs = 3 * 60 * 1_000L
        const val SNAPSHOT_HOME_FEED = "home_feed"
        const val SNAPSHOT_TASTE = "taste"
        val trackListSerializer = kotlinx.serialization.builtins.ListSerializer(LastFmTrackPlayCount.serializer())
        val artistListSerializer = kotlinx.serialization.builtins.ListSerializer(LastFmArtistPlayCount.serializer())
        val recentListSerializer = kotlinx.serialization.builtins.ListSerializer(LastFmRecentTrack.serializer())
        const val MaxScrobbleAgeSec = 14L * 24 * 60 * 60

        /** Kept in the queue: nothing is wrong with the play itself, so it is sent once the key or the session works. */
        val RetryableApiErrors = setOf(8, 9, 10, 11, 16, 26, 29, LASTFM_PRO_REQUIRED)
        const val PROFILE_REFRESH_INTERVAL_MS = 5 * 60 * 1_000L
        const val PICTURE_RETRY_MS = 30 * 60 * 1_000L
        const val PICTURE_RELOAD_MS = 60 * 1_000L
        const val RECENT_TRACK_LIMIT = 10
        const val TOP_ITEM_LIMIT = 10
        const val TasteTrackLimit = 50
        const val TasteArtistLimit = 40
        const val TasteTagArtists = 20
        const val MaxRecentPage = 200
        const val TasteTrackTagSources = 15
        const val TrackTagShare = 0.6f
        const val UserTagLimit = 30
        const val UserTagShare = 0.8f
        const val MaxTagLength = 32
        val IgnoredTags = setOf(
            "seen live", "favorites", "favourites", "favorite", "favourite", "albums i own", "love", "loved",
            "awesome", "beautiful", "amazing", "cool", "good", "best", "my favorite", "spotify", "youtube",
            "under 2000 listeners", "all", "music", "check out", "to listen",
        )
        const val TagLookupParallelism = 3
        const val TagTasteArtistLimit = 30
        const val TagTastePickArtists = 6
        const val TagTastePicksPerArtist = 3
        const val TagRankDecay = 0.12f
        const val TagRankFloor = 0.3f
        const val RecentChartWeight = 0.65f
        const val AllTimeChartWeight = 0.35f
        val LAST_FM_PLACEHOLDER_MARKERS = setOf(
            "2a96cbd8b46e442fc41c2b86b821562f",
            "default_artist",
            "default-artist",
        )
    }
}

internal data class LastFmProfileSections(
    val avatarUrl: String? = null,
    val username: String? = null,
    val realName: String? = null,
    val scrobblesToday: Int? = null,
    val totalScrobbles: Long? = null,
    val artistCount: Int? = null,
    val albumCount: Int? = null,
    val trackCount: Int? = null,
    val recentTracks: List<LastFmRecentTrack>? = null,
    val topArtists: List<LastFmArtistPlayCount>? = null,
    val topTracks: List<LastFmTrackPlayCount>? = null,
    val topAlbums: List<LastFmAlbumPlayCount>? = null,
)

internal fun mergeLastFmProfileState(
    previous: ProfileUiState,
    accountUsername: String,
    sections: LastFmProfileSections,
    refreshedAtMillis: Long,
): ProfileUiState = ProfileUiState(
    avatarUrl = sections.avatarUrl ?: previous.avatarUrl,
    username = sections.username ?: accountUsername,
    realName = sections.realName ?: previous.realName,
    scrobblesToday = sections.scrobblesToday ?: previous.scrobblesToday,
    totalScrobbles = sections.totalScrobbles ?: previous.totalScrobbles,
    artistCount = sections.artistCount ?: previous.artistCount,
    albumCount = sections.albumCount ?: previous.albumCount,
    trackCount = sections.trackCount ?: previous.trackCount,
    recentTracks = sections.recentTracks ?: previous.recentTracks,
    topArtists = sections.topArtists ?: previous.topArtists,
    topTracks = sections.topTracks ?: previous.topTracks,
    topAlbums = sections.topAlbums ?: previous.topAlbums,
    lastUpdatedEpochMillis = refreshedAtMillis,
    isLoggedIn = true,
)
