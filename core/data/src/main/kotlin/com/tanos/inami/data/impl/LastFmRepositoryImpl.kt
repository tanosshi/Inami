package com.tanos.inami.data.impl

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.AuthRequest
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.model.LastFmAlbumPlayCount
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmProfile
import com.tanos.inami.model.LastFmRecommendationMode
import com.tanos.inami.model.LastFmSignalBundle
import com.tanos.inami.model.LastFmTrackIdentity
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.LastFmVerification
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.Scrobble
import com.tanos.inami.network.LastFmApi
import com.tanos.inami.network.LastFmImageDto
import com.tanos.inami.network.deezer.DeezerArtistSearchService
import com.tanos.inami.network.lastfm.LastFmDebugLog
import com.tanos.inami.network.lastfm.MutableLastFmConfigProvider
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl

@Singleton
internal class LastFmRepositoryImpl @Inject constructor(
    private val api: LastFmApi,
    private val sessionStore: LastFmSessionStore,
    private val configProvider: MutableLastFmConfigProvider,
    private val deezerArtistSearchService: DeezerArtistSearchService,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : LastFmRepository {
    private val profileState = MutableStateFlow(ProfileUiState())
    private val refreshMutex = Mutex()

    @Volatile
    private var pendingProfile: LastFmProfile? = null

    @Volatile
    private var pendingVerification: LastFmVerification? = null

    init {
        LastFmDebugLog.i("repository/init", "LastFmRepository created")
        applicationScope.launch {
            sessionStore.profile.collectLatest { storedProfile ->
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
                while (currentCoroutineContext().isActive) {
                    refreshStoredProfile(storedProfile)
                    delay(PROFILE_REFRESH_INTERVAL_MS)
                }
            }
        }
    }

    override fun observeProfile(): Flow<ProfileUiState> = profileState.asStateFlow()

    override suspend fun recommendationSignals(): LastFmSignalBundle {
        val profile = profileState.value
        if (!profile.isLoggedIn) return LastFmSignalBundle()
        return LastFmSignalBundle(
            mode = LastFmRecommendationMode.CONNECTED_ACCOUNT,
            topArtists = profile.topArtists.mapTo(mutableSetOf()) { it.name },
            topTracks = profile.topTracks.mapTo(mutableSetOf()) {
                LastFmTrackIdentity(title = it.name, artist = it.artist)
            },
            recentTracks = profile.recentTracks.mapTo(mutableSetOf()) {
                LastFmTrackIdentity(title = it.name, artist = it.artist)
            },
        )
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
                "Last.fm API credentials are not configured. Check ~/.gradle/gradle.properties and rebuild the app.",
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
                .addQueryParameter("api_key", config.apiKey)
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

                val profile = fetchProfileState(candidate)
                val verification = LastFmVerification(profile)
                pendingProfile = candidate.copy(avatarUrl = profile.avatarUrl)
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
            val error = IllegalStateException("Last.fm session could not be saved on this device")
            LastFmDebugLog.e("auth/confirm", "Session persistence failed", error)
            return@withContext InamiResult.Error(error)
        }

        pendingProfile = null
        pendingVerification = null
        configProvider.updateSessionKey(profile.sessionKey)
        verification?.let { profileState.value = it.profile }
        LastFmDebugLog.i("auth/confirm", "Last.fm connected successfully as ${profile.username}")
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
                    val refreshed = fetchProfileState(storedProfile)
                    if (sessionStore.profile.value?.sessionKey == storedProfile.sessionKey) {
                        profileState.value = refreshed
                    }
                    LastFmDebugLog.i("profile/refresh", "Manual refresh completed")
                    InamiResult.Success(Unit)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    LastFmDebugLog.e("profile/refresh", "Manual refresh failed", error)
                    InamiResult.Error(error)
                }
            }
        }
    }

    override suspend fun signOut() {
        refreshMutex.withLock {
            LastFmDebugLog.i("auth/signout", "Signing out of Last.fm")
            pendingProfile = null
            pendingVerification = null
            configProvider.updateSessionKey(null)
            sessionStore.clear()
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
                api.updateNowPlaying(scrobble.artist, scrobble.track, scrobble.album)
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
        if (sessionStore.profile.first() == null) {
            LastFmDebugLog.d("scrobble/submit", "Skipped because no Last.fm session is stored")
            return@withContext InamiResult.Success(Unit)
        }
        LastFmDebugLog.d(
            stage = "scrobble/submit",
            message = "Sending artist=${scrobble.artist.take(100)} track=${scrobble.track.take(100)} " +
                    "timestamp=${scrobble.timestampSec}",
        )
        runCatching {
            api.scrobble(scrobble.artist, scrobble.track, scrobble.timestampSec, scrobble.album)
        }.map { Unit }.fold(
            onSuccess = {
                LastFmDebugLog.i("scrobble/submit", "Scrobble accepted")
                InamiResult.Success(Unit)
            },
            onFailure = { error ->
                if (error is CancellationException) throw error
                LastFmDebugLog.e("scrobble/submit", "Scrobble failed; queueing for retry", error)
                sessionStore.queuePending(scrobble)
                InamiResult.Error(error)
            },
        )
    }

    override suspend fun flushPendingScrobbles(): InamiResult<Int> = withContext(ioDispatcher) {
        val pending = sessionStore.pending()
        if (pending.isEmpty()) return@withContext InamiResult.Success(0)
        LastFmDebugLog.i("scrobble/flush", "Flushing ${pending.size} queued scrobbles")
        runCatching {
            var flushed = 0
            val failed = mutableListOf<Scrobble>()
            for (scrobble in pending) {
                val succeeded = runCatching {
                    api.scrobble(
                        scrobble.artist,
                        scrobble.track,
                        scrobble.timestampSec,
                        scrobble.album,
                    )
                }.onFailure {
                    LastFmDebugLog.w(
                        "scrobble/flush",
                        "Queued scrobble failed: ${scrobble.artist.take(60)} - ${scrobble.track.take(60)}",
                        it,
                    )
                }.isSuccess
                if (succeeded) flushed++ else failed += scrobble
            }
            sessionStore.clearPending()
            failed.forEach(sessionStore::queuePending)
            LastFmDebugLog.i("scrobble/flush", "Flush complete: sent=$flushed failed=${failed.size}")
            flushed
        }.fold(
            onSuccess = { InamiResult.Success(it) },
            onFailure = { error ->
                if (error is CancellationException) throw error
                LastFmDebugLog.e("scrobble/flush", "Pending-scrobble flush crashed", error)
                InamiResult.Error(error)
            },
        )
    }

    private suspend fun refreshStoredProfile(profile: LastFmProfile) {
        refreshMutex.withLock {
            withContext(ioDispatcher) {
                try {
                    LastFmDebugLog.d("profile/background", "Background refresh started for ${profile.username}")
                    val refreshed = fetchProfileState(profile)
                    if (sessionStore.profile.value?.sessionKey == profile.sessionKey) {
                        profileState.value = refreshed
                        LastFmDebugLog.d("profile/background", "Background refresh applied")
                    } else {
                        LastFmDebugLog.w("profile/background", "Refresh result ignored because session changed")
                    }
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
                }
            }
        }
    }

    /**
     * Loads each profile section independently. A broken stats endpoint must never invalidate a
     * session that auth.getSession already returned successfully.
     */
    private suspend fun fetchProfileState(profile: LastFmProfile): ProfileUiState = coroutineScope {
        LastFmDebugLog.d("profile/load", "Loading profile sections for ${profile.username}")

        val infoRequest = async { safeApiCall("user.getInfo") { api.getUserInfo(profile.username).user } }
        val recentRequest = async {
            safeApiCall("user.getRecentTracks/recent") {
                api.getRecentTracks(profile.username, limit = RECENT_TRACK_LIMIT).recenttracks
            }
        }
        val todayRequest = async {
            safeApiCall("user.getRecentTracks/today") {
                api.getRecentTracks(
                    user = profile.username,
                    limit = 1,
                    fromSec = startOfTodayEpochSec(),
                ).recenttracks
            }
        }
        val artistsRequest = async {
            safeApiCall("user.getTopArtists") {
                api.getTopArtists(profile.username, limit = TOP_ITEM_LIMIT).topartists
            }
        }
        val tracksRequest = async {
            safeApiCall("user.getTopTracks") {
                api.getTopTracks(profile.username, limit = TOP_ITEM_LIMIT).toptracks
            }
        }
        val albumsRequest = async {
            safeApiCall("user.getTopAlbums") {
                api.getTopAlbums(profile.username, limit = TOP_ITEM_LIMIT).topalbums
            }
        }

        val info = infoRequest.await()
        val recent = recentRequest.await()
        val today = todayRequest.await()
        val artists = artistsRequest.await()
        val tracks = tracksRequest.await()
        val albums = albumsRequest.await()

        val rawTopArtists = artists?.artist.orEmpty().take(TOP_ITEM_LIMIT)
        val repeatedLastFmPlaceholder = findRepeatedArtistPlaceholder(rawTopArtists.map { artist ->
            largestImage(artist.image)
        })

        val resolvedTopArtists = rawTopArtists.map { artist ->
            async {
                val lastFmArtwork = largestImage(artist.image)
                    ?.takeUnless { url ->
                        url == repeatedLastFmPlaceholder || url.isKnownLastFmPlaceholder()
                    }

                val artwork = lastFmArtwork ?: findDeezerArtistArtwork(artist.name)
                LastFmArtistPlayCount(
                    name = artist.name,
                    playCount = artist.playcount?.toLongOrNull() ?: 0L,
                    artworkUrl = artwork,
                )
            }
        }.awaitAll()

        val result = ProfileUiState(
            avatarUrl = info?.let { largestImage(it.image) } ?: profile.avatarUrl,
            username = info?.name?.ifBlank { profile.username } ?: profile.username,
            realName = info?.realname.orEmpty(),
            scrobblesToday = today?.attr?.total?.toIntOrNull() ?: 0,
            totalScrobbles = info?.playcount?.toLongOrNull() ?: 0L,
            artistCount = artists?.attr?.total?.toIntOrNull() ?: 0,
            albumCount = albums?.attr?.total?.toIntOrNull() ?: 0,
            trackCount = tracks?.attr?.total?.toIntOrNull() ?: 0,
            recentTracks = recent?.tracks.orEmpty().take(RECENT_TRACK_LIMIT).map { track ->
                LastFmRecentTrack(
                    name = track.name,
                    artist = track.artist.value(),
                    album = track.album.value().takeIf(String::isNotBlank),
                    artworkUrl = largestImage(track.image),
                    playedAtEpochSec = track.date?.uts?.toLongOrNull(),
                    isNowPlaying = track.attr?.nowplaying.equals("true", ignoreCase = true),
                )
            },
            topArtists = resolvedTopArtists,
            topTracks = tracks?.track.orEmpty().map { track ->
                LastFmTrackPlayCount(
                    name = track.name,
                    artist = track.artist.value(),
                    playCount = track.playcount?.toLongOrNull() ?: 0L,
                    artworkUrl = largestImage(track.image),
                )
            },
            topAlbums = albums?.album.orEmpty().map { album ->
                LastFmAlbumPlayCount(
                    name = album.name,
                    artist = album.artist.value(),
                    playCount = album.playcount?.toLongOrNull() ?: 0L,
                    artworkUrl = largestImage(album.image),
                )
            },
            lastUpdatedEpochMillis = System.currentTimeMillis(),
            isLoggedIn = true,
        )

        LastFmDebugLog.i(
            stage = "profile/load",
            message = "Profile assembled: username=${result.username}, info=${info != null}, recent=${recent != null}, " +
                    "artists=${artists != null}, tracks=${tracks != null}, albums=${albums != null}",
        )
        result
    }

    private suspend fun <T> safeApiCall(name: String, block: suspend () -> T): T? {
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
            null
        }
    }

    private suspend fun findDeezerArtistArtwork(artistName: String): String? {
        if (artistName.isBlank()) return null

        return try {
            val candidates = deezerArtistSearchService.search(
                query = artistName,
                limit = DEEZER_ARTIST_SEARCH_LIMIT,
            )
            val target = artistName.normalizedArtistName()
            val match = candidates.firstOrNull { candidate ->
                candidate.name.normalizedArtistName() == target
            } ?: candidates.firstOrNull()

            if (match?.imageUrl.isNullOrBlank()) {
                LastFmDebugLog.w(
                    stage = "profile/artist-image",
                    message = "No Deezer image found for artist=${artistName.take(100)}",
                )
                null
            } else {
                LastFmDebugLog.d(
                    stage = "profile/artist-image",
                    message = "Using Deezer image for artist=${artistName.take(100)} matched=${match?.name.orEmpty().take(100)}",
                )
                match?.imageUrl
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            LastFmDebugLog.w(
                stage = "profile/artist-image",
                message = "Deezer image lookup failed for artist=${artistName.take(100)}",
                error = error,
            )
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

    private companion object {
        const val PROFILE_REFRESH_INTERVAL_MS = 5 * 60 * 1_000L
        const val RECENT_TRACK_LIMIT = 4
        const val TOP_ITEM_LIMIT = 5
        const val DEEZER_ARTIST_SEARCH_LIMIT = 4
        val LAST_FM_PLACEHOLDER_MARKERS = setOf(
            "2a96cbd8b46e442fc41c2b86b821562f",
            "default_artist",
            "default-artist",
        )
    }
}
