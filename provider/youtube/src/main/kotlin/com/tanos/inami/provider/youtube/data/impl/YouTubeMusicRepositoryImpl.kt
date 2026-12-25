package com.tanos.inami.provider.youtube.data.impl

import com.tanos.inami.common.movesTo
import com.tanos.inami.common.ListMove
import com.tanos.inami.common.reorderedLike
import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebStorage
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.data.*
import com.tanos.inami.model.ArtistDiscography
import com.tanos.inami.model.ArtistRelease
import com.tanos.inami.model.RadioPage
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.RecommendationFailure
import com.tanos.inami.model.RecommendationProviderResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeRecommendationMode
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpResult


@Singleton
internal class YouTubeMusicRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    okHttpClient: OkHttpClient,
    private val ytDlpEngine: YtDlpEngine,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : YouTubeMusicRepository {
    private val client = okHttpClient.newBuilder()
        .followRedirects(true)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()
    private val preferences = YouTubeMusicAuthPreferences.create(context)
    private val _connection = MutableStateFlow<YouTubeMusicConnection>(
        if (savedCookies().isNullOrBlank()) {
            YouTubeMusicConnection.Disconnected
        } else {
            cachedLibrary()?.let {
                YouTubeMusicConnection.Connected(
                    library = it,
                    lastSuccessfulUpdateMillis = cachedLibraryUpdatedAt(),
                )
            } ?: YouTubeMusicConnection.Loading
        },
    )
    override val connection: StateFlow<YouTubeMusicConnection> = _connection.asStateFlow()
    @Volatile private var lastDiagnostics: List<RequestDiagnostic> = emptyList()

    // Public catalog pages are read signed out, so browsing an artist never touches the linked account.
    private val artistCatalog = ArtistCatalog(File(context.cacheDir, "artist_catalog")) { endpoint, payload ->
        postInnertube(cookies = "", endpoint = endpoint, payload = payload, transport = "innertube_artist_catalog")
    }
    private val radioCache = object : LinkedHashMap<String, CachedRadioPage>(RADIO_CACHE_CAP, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, CachedRadioPage>): Boolean =
            size > RADIO_CACHE_CAP
    }
    private val trackArtistCache = object : LinkedHashMap<String, String>(TRACK_ARTIST_CACHE_CAP, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, String>): Boolean =
            size > TRACK_ARTIST_CACHE_CAP
    }

    init {
        if (!savedCookies().isNullOrBlank()) {
        }
    }

    override suspend fun connect(cookieText: String): Result<YouTubeMusicLibrary> = withContext(ioDispatcher) {
        runCatchingCancellable {
            val normalized = normalizeCookies(cookieText)
            require(normalized.isNotBlank()) { "No YouTube Music cookies were found in that file." }
            require(authCookieValue(normalized) != null) {
                "The file is missing __Secure-3PAPISID. Export all cookies for music.youtube.com while signed in."
            }
            preferences.edit()
                .putString(COOKIES_KEY, normalized)
                .putString(AUTH_USER_KEY, extractAuthUser(cookieText))
                .apply()
            val cached = cachedLibrary()
            _connection.value = cached?.let {
                YouTubeMusicConnection.Connected(
                    library = it,
                    isRefreshing = true,
                    lastSuccessfulUpdateMillis = cachedLibraryUpdatedAt(),
                )
            } ?: YouTubeMusicConnection.Loading
            Log.d(TAG, "connect: fetching library after storing cookies")
            fetchLibrary(normalized).requireCompleteLibrary().also { library ->
                cacheLibrary(library)
                Log.d(TAG, "connect: loaded ${library.playlists.size} playlists")
                _connection.value = YouTubeMusicConnection.Connected(
                    library = library,
                    lastSuccessfulUpdateMillis = cachedLibraryUpdatedAt(),
                )
                forgetBrowserLogin()
            }
        }.onFailure { error ->
            preferences.edit().remove(COOKIES_KEY).remove(AUTH_USER_KEY).apply()
            val message = if (isYouTubeMusicAuthenticationFailure(error)) {
                "That YouTube Music session is invalid or expired. Reconnect with fresh cookies."
            } else {
                ProviderDiagnostics.redact(error.message ?: "Could not link YouTube Music")
            }
            Log.w(TAG, "connect: failed: ${error.logSummary()}")
            _connection.value = YouTubeMusicConnection.Error(message)
        }
    }

    override suspend fun refreshLibrary(): Result<YouTubeMusicLibrary> = withContext(ioDispatcher) {
        val cookies = savedCookies()
            ?: return@withContext Result.failure(IllegalStateException("YouTube Music is not linked."))
        val cached = cachedLibrary()
        val nowMs = System.currentTimeMillis()
        val cachedAtMs = cachedLibraryUpdatedAt()
        if (
            _connection.value is YouTubeMusicConnection.Connected &&
            cached != null &&
            isYouTubeMusicLibraryCacheFresh(cachedAtMs, nowMs)
        ) {
            _connection.value = YouTubeMusicConnection.Connected(
                library = cached,
                lastSuccessfulUpdateMillis = cachedAtMs,
            )
            return@withContext Result.success(cached)
        }

        _connection.value = cached?.let {
            YouTubeMusicConnection.Connected(
                library = it,
                isRefreshing = true,
                lastSuccessfulUpdateMillis = cachedAtMs,
            )
        } ?: YouTubeMusicConnection.Loading
        Log.d(TAG, "refreshLibrary: fetching library")
        runCatchingCancellable { fetchLibrary(cookies).requireCompleteLibrary() }
            .onSuccess {
                cacheLibrary(it)
                Log.d(TAG, "refreshLibrary: loaded ${it.playlists.size} playlists")
                _connection.value = YouTubeMusicConnection.Connected(
                    library = it,
                    lastSuccessfulUpdateMillis = cachedLibraryUpdatedAt(),
                )
            }
            .onFailure { error ->
                Log.w(TAG, "refreshLibrary: failed: ${error.logSummary()}")
                val message = if (isYouTubeMusicAuthenticationFailure(error)) {
                    "Your YouTube Music session expired. Reconnect with fresh cookies."
                } else {
                    ProviderDiagnostics.redact(
                        error.message ?: "Could not refresh YouTube Music playlists",
                    )
                }
                _connection.value = cached?.let {
                    YouTubeMusicConnection.Connected(
                        library = it,
                        refreshError = message,
                        lastSuccessfulUpdateMillis = cachedAtMs,
                    )
                } ?: YouTubeMusicConnection.Error(message)
            }
    }

    override suspend fun playlistMetadata(playlistId: String): Result<YouTubeMusicPlaylist> =
        withContext(ioDispatcher) {
            val cookies = savedCookies().orEmpty()
            val id = playlistId.removePrefix("VL")
            runCatchingCancellable {
                YouTubeMusicParser.parsePlaylistMetadata(
                    root = fetchBrowse(cookies, "VL$id", "innertube_playlist_metadata"),
                    playlistId = id,
                ) ?: error("Could not load this YouTube Music playlist's metadata.")
            }
        }

    override suspend fun playlistTracks(
        playlistId: String,
        preferCache: Boolean,
    ): Result<List<RemoteTrack>> = loadPlaylistTracks(playlistId, preferCache, allowStale = true)

    override suspend fun currentPlaylistTracks(playlistId: String): Result<List<RemoteTrack>> =
        loadPlaylistTracks(playlistId, preferCache = false, allowStale = false)

    private suspend fun loadPlaylistTracks(
        playlistId: String,
        preferCache: Boolean,
        allowStale: Boolean,
    ): Result<List<RemoteTrack>> =
        withContext(ioDispatcher) {
            val cookies = savedCookies().orEmpty()
            val id = playlistId.removePrefix("VL")
            val cachedBefore = cachedPlaylistTracks(id)
            if (preferCache && cachedBefore != null) {
                Log.d(TAG, "playlistTracks: cache hit ${cachedBefore.size} tracks for playlist=$playlistId")
                return@withContext Result.success(cachedBefore)
            }
            Log.d(TAG, "playlistTracks: fetching playlist=$playlistId")
            runCatchingCancellable {
                var listedEmpty = false
                val apiAttempt = runCatchingCancellable {
                    fetchPlaylistTrackPages(
                        firstPage = {
                            fetchBrowse(cookies, "VL$id", "innertube_playlist").also {
                                listedEmpty = YouTubeMusicParser.parsePlaylistMetadata(it, id)?.trackCount == 0
                            }
                        },
                        nextPage = { token ->
                            postInnertube(
                                cookies = cookies,
                                endpoint = "browse",
                                payload = buildContinuationBody(token),
                                transport = "innertube_playlist_continuation",
                            )
                        },
                    ).withMissingArtists()
                }
                apiAttempt.getOrNull()?.takeIf { it.isNotEmpty() }?.let {
                    Log.d(TAG, "playlistTracks: innertube loaded ${it.size} tracks for playlist=$playlistId")
                    cachePlaylistTracks(id, it)
                    return@runCatchingCancellable it
                }
                if (listedEmpty) return@runCatchingCancellable emptyList()

                when (
                    val flat = ytDlpEngine.getFlatPlaylist(
                        sourceUrl = "$BASE_URL/playlist?list=$id",
                        cookieHeader = cookies,
                    )
                ) {
                    is YtDlpResult.Ok -> {
                        val tracks = flat.value.map { entry ->
                            RemoteTrack(
                                sourceId = entry.id,
                                sourceUrl = "$BASE_URL/watch?v=${entry.id}",
                                title = entry.title,
                                artist = entry.artist,
                                album = entry.album,
                                durationMs = entry.durationSec?.times(1_000L) ?: 0L,
                                thumbnailUrl = entry.thumbnailUrl,
                                backend = StreamSource.NEWPIPE,
                            )
                        }.distinctBy { it.sourceId }.withMissingArtists()
                        if (tracks.isNotEmpty()) {
                            Log.d(TAG, "playlistTracks: yt-dlp loaded ${tracks.size} tracks for playlist=$playlistId")
                            cachePlaylistTracks(id, tracks)
                            return@runCatchingCancellable tracks
                        }
                    }
                    is YtDlpResult.Err -> Unit
                }

                val htmlAttempt = runCatchingCancellable {
                    val html = get("$BASE_URL/playlist?list=$id", cookies)
                    val data = YouTubeMusicParser.extractInitialData(html)
                        ?: error("playlist HTML did not contain ytInitialData")
                    var complete = true
                    val tracks = fetchPlaylistTrackPages(
                        firstPage = { data },
                        nextPage = { token ->
                            try {
                                postInnertube(
                                    cookies = cookies,
                                    endpoint = "browse",
                                    payload = buildContinuationBody(token),
                                    transport = "innertube_playlist_html_continuation",
                                )
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Throwable) {
                                complete = false
                                null
                            }
                        },
                    ).withMissingArtists()
                    tracks to complete
                }
                htmlAttempt.getOrNull()?.let { (tracks, complete) ->
                    // A sync would take the songs missing from half a list for removed ones.
                    if (tracks.isNotEmpty() && (complete || allowStale)) {
                        Log.d(TAG, "playlistTracks: html loaded ${tracks.size} tracks for playlist=$playlistId")
                        if (complete) cachePlaylistTracks(id, tracks)
                        return@runCatchingCancellable tracks
                    }
                }

                error(
                    "Could not load playlist tracks. " +
                        "API: ${apiAttempt.exceptionOrNull()?.message ?: "no tracks returned"}. " +
                        "HTML fallback: ${htmlAttempt.exceptionOrNull()?.message ?: "no tracks returned"}.",
                )
            }.preserveCachedValue(if (allowStale) cachedBefore ?: cachedPlaylistTracks(id, allowStale = true) else null) { error, cached ->
                Log.w(TAG, "playlistTracks: refresh failed; keeping ${cached.size} cached tracks", error)
            }
        }

    override suspend fun listeningHistory(preferCache: Boolean): Result<List<RemoteTrack>> =
        withContext(ioDispatcher) {
            val cookies = savedCookies() ?: return@withContext Result.success(emptyList())
            if (preferCache) cachedPlaylistTracks(HISTORY_CACHE_ID)?.let { return@withContext Result.success(it) }
            runCatchingCancellable {
                YouTubeMusicParser.parseTracks(fetchBrowse(cookies, HISTORY_BROWSE_ID, "innertube_history"))
                    .withMissingArtists()
                    .also { if (it.isNotEmpty()) cachePlaylistTracks(HISTORY_CACHE_ID, it) }
            }.recoverCatching { error ->
                cachedPlaylistTracks(HISTORY_CACHE_ID, allowStale = true) ?: throw error
            }
        }

    override suspend fun warmPlaylistTracksCache() = withContext(ioDispatcher) {
        if (savedCookies() == null) return@withContext
        val playlists = cachedLibrary()?.playlists ?: return@withContext
        playlists.forEach { playlist ->
            val id = playlist.id.removePrefix("VL")
            if (cachedPlaylistTracks(id) != null) return@forEach
            runCatchingCancellable { playlistTracks(playlist.id, preferCache = false) }
            delay(WARM_CACHE_DELAY_MS)
        }
    }

    override suspend fun onStreamingEngineState(enabled: Boolean) = withContext(ioDispatcher) {
        if (enabled) {
            preferences.edit().remove(STREAMING_DISABLED_SINCE_KEY).apply()
            return@withContext
        }
        val nowSec = System.currentTimeMillis() / 1_000L
        val disabledSince = preferences.getLong(STREAMING_DISABLED_SINCE_KEY, 0L)
        if (disabledSince == 0L) {
            preferences.edit().putLong(STREAMING_DISABLED_SINCE_KEY, nowSec).apply()
            return@withContext
        }
        if (nowSec - disabledSince < STREAMING_DISABLED_PURGE_SEC) return@withContext
        val editor = preferences.edit()
        preferences.all.keys
            .filter {
                it.startsWith(TRACKS_CACHE_KEY_PREFIX) ||
                    it.startsWith(LIBRARY_CACHE_KEY_PREFIX) ||
                    it.startsWith(LIBRARY_CACHE_UPDATED_AT_KEY_PREFIX) ||
                    it == LEGACY_LIBRARY_CACHE_KEY ||
                    it == LEGACY_LIBRARY_CACHE_UPDATED_AT_KEY
            }
            .forEach { editor.remove(it) }
        editor.apply()
        Log.d(TAG, "onStreamingEngineState: purged playlist caches after ${nowSec - disabledSince}s disabled")
    }

    private fun cachedPlaylistTracks(id: String, allowStale: Boolean = false): List<RemoteTrack>? {
        val encoded = preferences.getString(TRACKS_CACHE_KEY_PREFIX + id, null) ?: return null
        val cached = runCatchingCancellable {
            ytmJson.decodeFromString(CachedPlaylistTracks.serializer(), encoded)
        }.getOrNull() ?: return null
        val ageSec = System.currentTimeMillis() / 1_000L - cached.savedAtSec
        if (!cached.complete || cached.tracks.isEmpty()) return null
        if (!allowStale && ageSec > TRACKS_CACHE_TTL_SEC) return null
        return cached.tracks.map { track ->
            RemoteTrack(
                sourceId = track.id,
                sourceUrl = "$BASE_URL/watch?v=${track.id}",
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs,
                thumbnailUrl = YouTubeMusicParser.upscaleThumbnailUrl(track.thumbnailUrl),
                backend = StreamSource.NEWPIPE,
            )
        }
    }

    private fun cachePlaylistTracks(id: String, tracks: List<RemoteTrack>) {
        runCatchingCancellable {
            val cached = CachedPlaylistTracks(
                savedAtSec = System.currentTimeMillis() / 1_000L,
                tracks = tracks.map { track ->
                    CachedPlaylistTrack(
                        id = track.sourceId,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        durationMs = track.durationMs,
                        thumbnailUrl = track.thumbnailUrl,
                    )
                },
                complete = true,
            )
            preferences.edit()
                .putString(
                    TRACKS_CACHE_KEY_PREFIX + id,
                    ytmJson.encodeToString(CachedPlaylistTracks.serializer(), cached),
                )
                .apply()
        }
    }

    override suspend fun trackArtist(videoId: String): String? = withContext(ioDispatcher) {
        if (videoId.isBlank()) return@withContext null
        synchronized(trackArtistCache) { trackArtistCache[videoId] }
            ?.let { return@withContext it.ifBlank { null } }
        val artist = runCatchingCancellable { lookupTrack(videoId)?.artist }.getOrElse { error ->
            Log.w(TAG, "trackArtist: lookup failed for $videoId", error)
            return@withContext null
        }
        synchronized(trackArtistCache) { trackArtistCache[videoId] = artist.orEmpty() }
        artist
    }

    override suspend fun trackInfo(videoId: String): RemoteTrack? = withContext(ioDispatcher) {
        if (videoId.isBlank()) return@withContext null
        runCatchingCancellable { lookupTrack(videoId) }.getOrElse { error ->
            Log.w(TAG, "trackInfo: lookup failed for $videoId", error)
            null
        }?.also { track -> track.artist?.let { synchronized(trackArtistCache) { trackArtistCache[videoId] = it } } }
    }

    private suspend fun lookupTrack(videoId: String): RemoteTrack? {
        val root = postInnertube(savedCookies().orEmpty(), "next", buildTrackLookupBody(videoId), "innertube_track_lookup")
        return YouTubeMusicParser.parseTracks(root).firstOrNull { it.sourceId == videoId }
    }

    private suspend fun List<RemoteTrack>.withMissingArtists(): List<RemoteTrack> {
        val missing = asSequence()
            .filter { it.artist.isNullOrBlank() }
            .map { it.sourceId }
            .distinct()
            .take(MAX_ARTIST_LOOKUPS)
            .toList()
        if (missing.isEmpty()) return this
        val found = ConcurrentHashMap<String, String>()
        withTimeoutOrNull(ARTIST_LOOKUP_BUDGET_MS) {
            val gate = Semaphore(ARTIST_LOOKUP_PARALLELISM)
            coroutineScope {
                missing.forEach { id ->
                    launch { gate.withPermit { trackArtist(id)?.let { found[id] = it } } }
                }
            }
        }
        Log.d(TAG, "withMissingArtists: filled ${found.size}/${missing.size} missing artists")
        if (found.isEmpty()) return this
        return map { track ->
            if (!track.artist.isNullOrBlank()) track
            else found[track.sourceId]?.let { track.copy(artist = it) } ?: track
        }
    }

    override suspend fun searchTracks(query: String, videos: Boolean): Result<List<RemoteTrack>> = withContext(ioDispatcher) {
        runCatchingCancellable {
            val cookies = savedCookies() ?: error("YouTube Music is not linked.")
            val root = postInnertube(cookies, "search", buildSearchBody(query, videos), "innertube_search")
            YouTubeMusicParser.parseTracks(root).also { tracks ->
                Log.i(TAG, "searchTracks: videos=$videos found ${tracks.size}, first ${tracks.take(3).map { it.sourceId }}")
            }
        }
    }

    override suspend fun artistDiscography(artistName: String): Result<ArtistDiscography?> = withContext(ioDispatcher) {
        runCatchingCancellable { artistCatalog.discography(artistName) }
            .onFailure { Log.w(TAG, "artistDiscography: failed: ${it.logSummary()}") }
    }

    override suspend fun releaseTracks(release: ArtistRelease): Result<List<RemoteTrack>> = withContext(ioDispatcher) {
        runCatchingCancellable { artistCatalog.releaseTracks(release) }
            .onFailure { Log.w(TAG, "releaseTracks: ${release.id} failed: ${it.logSummary()}") }
    }

    override suspend fun artistSongs(discography: ArtistDiscography): Result<List<RemoteTrack>> = withContext(ioDispatcher) {
        runCatchingCancellable { artistCatalog.songs(discography) }
            .onFailure { Log.w(TAG, "artistSongs: failed: ${it.logSummary()}") }
    }

    override suspend fun startRadio(
        seedVideoId: String,
        limit: Int,
        fresh: Boolean,
    ): RecommendationProviderResult = withContext(ioDispatcher) {
        require(seedVideoId.matches(YOUTUBE_VIDEO_ID)) { "Invalid YouTube video ID." }
        val cookies = savedCookies().orEmpty()
        val requestedMode = if (cookies.isBlank()) {
            YouTubeRecommendationMode.ANONYMOUS
        } else {
            YouTubeRecommendationMode.AUTHENTICATED
        }
        if (!fresh) {
            cachedRadioPage(seedVideoId, requestedMode)?.let {
                return@withContext RecommendationProviderResult.Success(it, requestCount = 0)
            }
        }
        val primary = requestRadio(
            payload = buildRadioBody(seedVideoId),
            cookies = cookies,
            mode = requestedMode,
            playlistId = radioPlaylistId(seedVideoId),
            limit = limit,
            transport = "innertube_song_radio",
        )
        if (primary is RecommendationProviderResult.Success) {
            cacheRadioPage(seedVideoId, primary.page)
        }
        if (
            requestedMode == YouTubeRecommendationMode.AUTHENTICATED &&
            primary is RecommendationProviderResult.Failure &&
            primary.reason == RecommendationFailure.AUTHENTICATION_EXPIRED
        ) {
            return@withContext when (
                val anonymous = requestRadio(
                    payload = buildRadioBody(seedVideoId),
                    cookies = "",
                    mode = YouTubeRecommendationMode.ANONYMOUS,
                    playlistId = radioPlaylistId(seedVideoId),
                    limit = limit,
                    transport = "innertube_song_radio_anonymous_fallback",
                )
            ) {
                is RecommendationProviderResult.Success -> {
                    cacheRadioPage(seedVideoId, anonymous.page)
                    RecommendationProviderResult.Success(
                        page = anonymous.page.copy(accountReconnectRequired = true),
                        requestCount = primary.requestCount + anonymous.requestCount,
                    )
                }
                is RecommendationProviderResult.Failure -> anonymous.copy(
                    requestCount = primary.requestCount + anonymous.requestCount,
                )
            }
        }
        primary
    }

    @Synchronized
    private fun cachedRadioPage(seedVideoId: String, mode: YouTubeRecommendationMode): RadioPage? {
        val key = "$seedVideoId:${mode.name}:en"
        val cached = radioCache[key] ?: return null
        if (System.currentTimeMillis() - cached.savedAtMs > RADIO_CACHE_TTL_MS) {
            radioCache.remove(key)
            return null
        }
        return cached.page
    }

    @Synchronized
    private fun cacheRadioPage(seedVideoId: String, page: RadioPage) {
        radioCache["$seedVideoId:${page.youtubeMode.name}:en"] = CachedRadioPage(
            savedAtMs = System.currentTimeMillis(),
            page = page,
        )
    }

    override suspend fun continueRadio(
        continuation: String,
        mode: YouTubeRecommendationMode,
        limit: Int,
    ): RecommendationProviderResult = withContext(ioDispatcher) {
        if (continuation.isBlank()) {
            return@withContext RecommendationProviderResult.Failure(RecommendationFailure.EMPTY)
        }
        val cookies = when (mode) {
            YouTubeRecommendationMode.AUTHENTICATED -> savedCookies()
                ?: return@withContext RecommendationProviderResult.Failure(
                    RecommendationFailure.AUTHENTICATION_EXPIRED,
                )
            YouTubeRecommendationMode.ANONYMOUS -> ""
            YouTubeRecommendationMode.UNAVAILABLE -> return@withContext RecommendationProviderResult.Failure(
                RecommendationFailure.UNAVAILABLE,
            )
        }
        requestRadio(
            payload = buildContinuationBody(continuation),
            cookies = cookies,
            mode = mode,
            playlistId = null,
            limit = limit,
            transport = "innertube_song_radio_continuation",
        )
    }

    private suspend fun requestRadio(
        payload: JsonObject,
        cookies: String,
        mode: YouTubeRecommendationMode,
        playlistId: String?,
        limit: Int,
        transport: String,
    ): RecommendationProviderResult = try {
        val page = YouTubeMusicParser.parseRadioPage(
            root = postInnertube(cookies, "next", payload, transport),
            mode = mode,
            requestedPlaylistId = playlistId,
            limit = limit.coerceIn(1, MAX_RADIO_PAGE_SIZE),
        )
        if (page.candidates.isEmpty()) {
            RecommendationProviderResult.Failure(RecommendationFailure.EMPTY)
        } else {
            RecommendationProviderResult.Success(page)
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        RecommendationProviderResult.Failure(
            error.toRecommendationFailure(authenticated = mode == YouTubeRecommendationMode.AUTHENTICATED),
            youtubeMode = mode,
        )
    }

    override suspend fun searchPlaylists(
        query: String,
        limit: Int,
    ): Result<List<YouTubeMusicPlaylist>> = withContext(ioDispatcher) {
        if (query.isBlank() || limit <= 0) return@withContext Result.success(emptyList())
        try {
            val root = postInnertube(
                cookies = savedCookies().orEmpty(),
                endpoint = "search",
                payload = buildPlaylistSearchBody(query.trim()),
                transport = "innertube_playlist_search",
            )
            Result.success(YouTubeMusicParser.parsePlaylists(root).take(limit))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override suspend fun addToPlaylist(
        remotePlaylistId: String,
        trackIds: List<String>,
    ): Result<Map<String, String>> = withContext(ioDispatcher) {
        runCatchingCancellable {
            if (trackIds.isEmpty()) return@runCatchingCancellable emptyMap()
            val cookies = savedCookies() ?: error("YouTube Music is not linked.")
            val playlistId = remotePlaylistId.removePrefix("VL")
            val root = postInnertube(
                cookies,
                "browse/edit_playlist",
                buildEditPlaylistAddBody(playlistId, trackIds.distinct()),
                "innertube_playlist_add",
            )
            val status = root.findFirstString("status")
            requirePlaylistEditAccepted(root)
            expirePlaylistTracksCache(playlistId)
            parseSetVideoIds(root).also {
                Log.i(TAG, "addToPlaylist: playlist=$playlistId sent=${trackIds.distinct().size} confirmed=${it.size} status=$status")
            }
        }
    }

    override suspend fun removeFromPlaylist(
        remotePlaylistId: String,
        trackIds: Set<String>,
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatchingCancellable {
            if (trackIds.isEmpty()) return@runCatchingCancellable
            val cookies = savedCookies() ?: error("YouTube Music is not linked.")
            val playlistId = remotePlaylistId.removePrefix("VL")
            val entries = playlistEntries(cookies, playlistId)
            val targets = entries.filter { it.videoId in trackIds }
            Log.i(
                TAG,
                "removeFromPlaylist: playlist=$playlistId asked=${trackIds.size} found=${targets.size} of ${entries.size} entries",
            )
            if (targets.isNotEmpty()) {
                val root = postInnertube(
                    cookies,
                    "browse/edit_playlist",
                    buildEditPlaylistRemoveBody(playlistId, targets),
                    "innertube_playlist_remove",
                )
                requirePlaylistEditAccepted(root)
            }
            expirePlaylistTracksCache(playlistId)
        }
    }

    override suspend fun reorderPlaylist(
        remotePlaylistId: String,
        trackIds: List<String>,
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatchingCancellable {
            val cookies = savedCookies() ?: error("YouTube Music is not linked.")
            val playlistId = remotePlaylistId.removePrefix("VL")
            val moves = planPlaylistMoves(playlistEntries(cookies, playlistId).toList(), trackIds)
            Log.i(TAG, "reorderPlaylist: playlist=$playlistId songs=${trackIds.size} moves=${moves.size}")
            moves.chunked(MAX_PLAYLIST_EDITS).forEach { batch ->
                requirePlaylistEditAccepted(
                    postInnertube(cookies, "browse/edit_playlist", buildEditPlaylistMoveBody(playlistId, batch), "innertube_playlist_move"),
                )
            }
            expirePlaylistTracksCache(playlistId)
        }
    }

    override suspend fun renamePlaylist(remotePlaylistId: String, title: String): Result<Unit> = withContext(ioDispatcher) {
        runCatchingCancellable {
            val cookies = savedCookies() ?: error("YouTube Music is not linked.")
            val playlistId = remotePlaylistId.removePrefix("VL")
            val name = title.trim().take(MAX_PLAYLIST_TITLE).ifBlank { throw UserFacingException("The playlist needs a name.") }
            requirePlaylistEditAccepted(
                postInnertube(cookies, "browse/edit_playlist", buildEditPlaylistNameBody(playlistId, name), "innertube_playlist_rename"),
            )
            Log.i(TAG, "renamePlaylist: renamed playlist=$playlistId")
            updateCachedLibrary { playlists ->
                playlists.map { if (it.id.removePrefix("VL") == playlistId) it.copy(title = name) else it }
            }
        }
    }

    /** Entries are edited by their own id inside the playlist, which only a fresh listing knows. */
    private suspend fun playlistEntries(cookies: String, playlistId: String): Set<PlaylistEntryId> {
        val entries = LinkedHashSet<PlaylistEntryId>()
        fetchPlaylistTrackPages(
            firstPage = {
                fetchBrowse(cookies, "VL$playlistId", "innertube_playlist").also { entries += parsePlaylistEntryIds(it) }
            },
            nextPage = { token ->
                postInnertube(
                    cookies = cookies,
                    endpoint = "browse",
                    payload = buildContinuationBody(token),
                    transport = "innertube_playlist_continuation",
                ).also { entries += parsePlaylistEntryIds(it) }
            },
        )
        return entries
    }

    private fun requirePlaylistEditAccepted(root: JsonElement) {
        if (root.findFirstString("status") == "STATUS_FAILED") {
            throw UserFacingException("YouTube Music didn't accept the change. You can only edit your own playlists.")
        }
    }

    /** Keeps the list as an offline fallback, but the next load asks again. */
    private fun expirePlaylistTracksCache(id: String) {
        val encoded = preferences.getString(TRACKS_CACHE_KEY_PREFIX + id, null) ?: return
        val cached = runCatching { ytmJson.decodeFromString(CachedPlaylistTracks.serializer(), encoded) }.getOrNull() ?: return
        preferences.edit()
            .putString(
                TRACKS_CACHE_KEY_PREFIX + id,
                ytmJson.encodeToString(CachedPlaylistTracks.serializer(), cached.copy(savedAtSec = 0L)),
            )
            .apply()
    }

    override suspend fun deletePlaylist(remotePlaylistId: String): Result<Unit> = withContext(ioDispatcher) {
        runCatchingCancellable {
            val cookies = savedCookies() ?: error("YouTube Music is not linked.")
            postInnertube(
                cookies = cookies,
                endpoint = "playlist/delete",
                payload = buildDeletePlaylistBody(remotePlaylistId.removePrefix("VL")),
                transport = "innertube_playlist_delete",
            )
            Log.i(TAG, "deletePlaylist: deleted playlist=$remotePlaylistId")
            updateCachedLibrary { playlists ->
                playlists.filterNot { it.id.removePrefix("VL") == remotePlaylistId.removePrefix("VL") }
            }
        }.onFailure { Log.w(TAG, "deletePlaylist: playlist=$remotePlaylistId failed: ${it.logSummary()}") }
    }

    override suspend fun createPlaylist(title: String): Result<YouTubeMusicPlaylist> = withContext(ioDispatcher) {
        runCatchingCancellable {
            val cookies = savedCookies() ?: throw UserFacingException("Connect YouTube Music first.")
            val name = title.trim().take(MAX_PLAYLIST_TITLE).ifBlank { "Inami playlist" }
            val root = postInnertube(
                cookies = cookies,
                endpoint = "playlist/create",
                payload = buildCreatePlaylistBody(name),
                transport = "innertube_playlist_create",
            )
            val id = root.findFirstString("playlistId")?.takeIf(String::isNotBlank)
                ?: throw UserFacingException("YouTube Music didn't create the playlist.")
            Log.i(TAG, "createPlaylist: created playlist=$id")
            YouTubeMusicPlaylist(id = id.removePrefix("VL"), title = name, trackCount = 0).also { created ->
                updateCachedLibrary { playlists ->
                    playlists.filter { it.isLikedSongs } + created + playlists.filterNot { it.isLikedSongs }
                }
            }
        }.onFailure { Log.w(TAG, "createPlaylist: failed: ${it.logSummary()}") }
    }

    /** The account's own list lags behind an edit, and a refresh would return the cached copy, so the edit goes in here. */
    private fun updateCachedLibrary(change: (List<YouTubeMusicPlaylist>) -> List<YouTubeMusicPlaylist>) {
        val library = cachedLibrary() ?: return
        val updated = library.copy(playlists = change(library.playlists))
        cacheLibrary(updated)
        _connection.value = YouTubeMusicConnection.Connected(
            library = updated,
            lastSuccessfulUpdateMillis = cachedLibraryUpdatedAt(),
        )
    }

    private suspend fun postInnertube(
        cookies: String,
        endpoint: String,
        payload: JsonObject,
        transport: String,
    ): JsonElement {
        val authorization = authCookieValue(cookies)?.let { buildSapisidAuthorization(it) }
        val body = buildJsonObject {
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", webRemixVersion())
                    put("hl", "en")
                })
                put("user", buildJsonObject {})
            })
            payload.forEach { (key, value) -> put(key, value) }
        }.toString().toRequestBody(JSON_MEDIA_TYPE)
        val url = "$BASE_URL/youtubei/v1/$endpoint?alt=json&key=$YOUTUBE_MUSIC_INNERTUBE_API_KEY"
        val request = Request.Builder()
            .url(url)
            .post(body)
            .header("Origin", BASE_URL)
            .header("X-Origin", BASE_URL)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Content-Type", "application/json")
            .apply {
                if (cookies.isNotBlank()) header("Cookie", cookies)
                if (authorization != null) {
                    header("Authorization", authorization)
                    header("X-Goog-AuthUser", savedAuthUser())
                }
            }
            .build()
        return client.newCall(request).awaitResponse().use { response ->
            persistRotatedCookies(cookies, response.headers("Set-Cookie"))
            val responseText = response.body?.string().orEmpty()
            val parsed = runCatchingCancellable { ytmJson.parseToJsonElement(responseText) }.getOrNull()
            recordDiagnostic(
                RequestDiagnostic(
                    transport = transport,
                    requestUrl = url.substringBefore("&key=") + "&key=<redacted>",
                    statusCode = response.code,
                    responseUrl = response.request.url.toString().replace(YOUTUBE_MUSIC_INNERTUBE_API_KEY, "<redacted>"),
                    contentType = response.header("Content-Type").orEmpty(),
                    responseBytes = responseText.toByteArray().size,
                    jsonFound = parsed != null,
                    playlistRenderers = 0,
                    topLevelKeys = (parsed as? JsonObject)?.keys?.sorted().orEmpty(),
                    error = if (response.isSuccessful) null else parsed?.findFirstString("message")
                        ?: "HTTP ${response.code}",
                ),
            )
            if (!response.isSuccessful) {
                failRequest(
                    response.code,
                    parsed?.findFirstString("message") ?: "YouTube Music returned HTTP ${response.code}",
                    authenticated = cookies.isNotBlank(),
                )
            }
            parsed ?: error("YouTube Music returned a non-JSON response")
        }
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                continuation.resume(response) { _, value, _ -> value.close() }
            }
        })
    }

    private fun failRequest(statusCode: Int, message: String, authenticated: Boolean): Nothing {
        if (authenticated && (statusCode == 401 || statusCode == 403)) {
            _connection.value = YouTubeMusicConnection.Error(
                "Your YouTube Music session expired. Reconnect with fresh cookies.",
            )
        }
        error(ProviderDiagnostics.redact(message))
    }

    override suspend fun exportSession(): String? = withContext(ioDispatcher) { savedCookies() }

    override suspend fun disconnect() = withContext(ioDispatcher) {
        val accountKey = currentAccountKey()
        val editor = preferences.edit()
            .remove(COOKIES_KEY)
            .remove(AUTH_USER_KEY)
        if (accountKey != null) {
            editor
                .remove(libraryCacheKey(accountKey))
                .remove(libraryCacheUpdatedAtKey(accountKey))
        }
        preferences.all.keys
            .filter { it.startsWith(TRACKS_CACHE_KEY_PREFIX) }
            .forEach { editor.remove(it) }
        editor.apply()
        synchronized(radioCache) { radioCache.clear() }
        _connection.value = YouTubeMusicConnection.Disconnected
        forgetBrowserLogin()
    }

    /** The session lives encrypted in Inami; the sign-in browser would keep a readable copy. A failed sign-in keeps it for the retry. */
    private fun forgetBrowserLogin() {
        runCatching {
            CookieManager.getInstance().run {
                removeAllCookies(null)
                flush()
            }
            WebStorage.getInstance().deleteAllData()
        }.onFailure { Log.w(TAG, "clearing the sign-in browser failed", it) }
    }

    override suspend fun diagnosticReport(): String = withContext(ioDispatcher) {
        val cookies = savedCookies().orEmpty()
        val names = cookiePairs(cookies).map { it.first }.distinct().sorted()
        buildJsonObject {
            put("generatedAt", Instant.now().toString())
            put("safeToShare", true)
            put("notice", "Cookie values and authorization hashes are intentionally omitted.")
            put("linked", cookies.isNotBlank())
            put("authUser", savedAuthUser())
            put("hasRequiredAuthCookie", authCookieValue(cookies) != null)
            put("cookieNames", buildJsonArray { names.forEach { add(JsonPrimitive(it)) } })
            put("requestAttempts", buildJsonArray {
                lastDiagnostics.forEach { diagnostic ->
                    add(buildJsonObject {
                        put("transport", diagnostic.transport)
                        put("requestUrl", diagnostic.requestUrl)
                        put("statusCode", diagnostic.statusCode)
                        put("responseUrl", diagnostic.responseUrl)
                        put("contentType", diagnostic.contentType)
                        put("responseBytes", diagnostic.responseBytes)
                        put("jsonFound", diagnostic.jsonFound)
                        put("playlistRenderers", diagnostic.playlistRenderers)
                        put(
                            "topLevelKeys",
                            buildJsonArray { diagnostic.topLevelKeys.forEach { add(JsonPrimitive(it)) } },
                        )
                        put("error", diagnostic.error)
                    })
                }
            })
        }.toString()
    }

    private suspend fun fetchLibrary(cookies: String): YouTubeMusicLibrary {
        lastDiagnostics = emptyList()
        val apiResult = runCatchingCancellable { fetchLibraryBrowse(cookies) }
        val data = apiResult.getOrElse { apiError ->
            val htmlResult = runCatchingCancellable { fetchLibraryHtml(cookies) }
            htmlResult.getOrElse { htmlError ->
                error(
                    "Could not load the YouTube Music account library. " +
                        "API: ${apiError.message}. HTML fallback: ${htmlError.message}",
                )
            }
        }
        val remote = YouTubeMusicParser.parsePlaylists(data)
        val likedRemote = remote.firstOrNull { it.id.removePrefix("VL") == LIKED_PLAYLIST_ID }
        val liked = YouTubeMusicPlaylist(
            id = LIKED_PLAYLIST_ID,
            title = "Liked songs",
            trackCount = likedRemote?.trackCount,
            thumbnailUrl = likedRemote?.thumbnailUrl,
            isLikedSongs = true,
        )
        return YouTubeMusicLibrary(
            playlists = listOf(liked) + remote.filterNot {
                it.id.isBlank() || it.id.removePrefix("VL") == LIKED_PLAYLIST_ID
            },
        )
    }

    private suspend fun fetchLibraryBrowse(cookies: String): JsonElement {
        return fetchBrowse(cookies, "FEmusic_liked_playlists", "innertube_browse")
    }

    private suspend fun fetchBrowse(
        cookies: String,
        browseId: String,
        transport: String,
    ): JsonElement {
        val authorization = authCookieValue(cookies)?.let { buildSapisidAuthorization(it) }
        val body = buildJsonObject {
            put("browseId", browseId)
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", webRemixVersion())
                    put("hl", "en")
                })
                put("user", buildJsonObject {})
            })
        }.toString().toRequestBody(JSON_MEDIA_TYPE)
        val url = "$BASE_URL/youtubei/v1/browse?alt=json&key=$YOUTUBE_MUSIC_INNERTUBE_API_KEY"
        val request = Request.Builder()
            .url(url)
            .post(body)
            .header("Origin", BASE_URL)
            .header("X-Origin", BASE_URL)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Content-Type", "application/json")
            .apply {
                if (cookies.isNotBlank()) header("Cookie", cookies)
                if (authorization != null) {
                    header("Authorization", authorization)
                    header("X-Goog-AuthUser", savedAuthUser())
                }
            }
            .build()
        return client.newCall(request).awaitResponse().use { response ->
            persistRotatedCookies(cookies, response.headers("Set-Cookie"))
            val responseText = response.body?.string().orEmpty()
            val parsed = runCatchingCancellable { ytmJson.parseToJsonElement(responseText) }.getOrNull()
            val diagnostic = RequestDiagnostic(
                transport = transport,
                requestUrl = url.substringBefore("&key=") + "&key=<redacted>",
                statusCode = response.code,
                responseUrl = response.request.url.toString().replace(YOUTUBE_MUSIC_INNERTUBE_API_KEY, "<redacted>"),
                contentType = response.header("Content-Type").orEmpty(),
                responseBytes = responseText.toByteArray().size,
                jsonFound = parsed != null,
                playlistRenderers = parsed?.let { YouTubeMusicParser.countObjects(it, "musicTwoRowItemRenderer") } ?: 0,
                topLevelKeys = (parsed as? JsonObject)?.keys?.sorted().orEmpty(),
                error = if (response.isSuccessful) null else parsed?.findFirstString("message")
                    ?: "HTTP ${response.code}",
            )
            recordDiagnostic(diagnostic)
            if (!response.isSuccessful) {
                failRequest(
                    response.code,
                    diagnostic.error ?: "YouTube Music returned HTTP ${response.code}",
                    authenticated = cookies.isNotBlank(),
                )
            }
            parsed ?: error("YouTube Music returned non-JSON account data")
        }
    }

    private suspend fun fetchLibraryHtml(cookies: String): JsonElement {
        val url = "$BASE_URL/library/playlists"
        val request = Request.Builder()
            .url(url)
            .header("Cookie", cookies)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        return client.newCall(request).awaitResponse().use { response ->
            val html = response.body?.string().orEmpty()
            val parsed = YouTubeMusicParser.extractInitialData(html)
            val diagnostic = RequestDiagnostic(
                transport = "html_fallback",
                requestUrl = url,
                statusCode = response.code,
                responseUrl = response.request.url.toString(),
                contentType = response.header("Content-Type").orEmpty(),
                responseBytes = html.toByteArray().size,
                jsonFound = parsed != null,
                playlistRenderers = parsed?.let { YouTubeMusicParser.countObjects(it, "musicTwoRowItemRenderer") } ?: 0,
                topLevelKeys = (parsed as? JsonObject)?.keys?.sorted().orEmpty(),
                error = when {
                    !response.isSuccessful -> "HTTP ${response.code}"
                    parsed == null -> "ytInitialData was not embedded in the HTML response"
                    else -> null
                },
            )
            recordDiagnostic(diagnostic)
            if (!response.isSuccessful) {
                failRequest(
                    response.code,
                    "YouTube Music returned HTTP ${response.code}",
                    authenticated = cookies.isNotBlank(),
                )
            }
            parsed ?: error("ytInitialData was not embedded in the HTML response")
        }
    }

    private suspend fun get(url: String, cookies: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Cookie", cookies)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        return client.newCall(request).awaitResponse().use { response ->
            persistRotatedCookies(cookies, response.headers("Set-Cookie"))
            if (!response.isSuccessful) {
                failRequest(
                    response.code,
                    "YouTube Music returned HTTP ${response.code}.",
                    authenticated = cookies.isNotBlank(),
                )
            }
            response.body?.string() ?: error("YouTube Music returned an empty response.")
        }
    }

    private fun persistRotatedCookies(requestCookies: String, setCookieHeaders: List<String>) {
        if (setCookieHeaders.isEmpty()) return
        runCatchingCancellable {
            val merged = mergeSetCookies(requestCookies, setCookieHeaders)
            if (merged != requestCookies && authCookieValue(merged) != null) {
                preferences.edit().putString(COOKIES_KEY, merged).apply()
            }
        }
    }

    private fun savedCookies(): String? = preferences.getString(COOKIES_KEY, null)
    private fun savedAuthUser(): String = preferences.getString(AUTH_USER_KEY, "0") ?: "0"

    private fun currentAccountKey(): String? {
        val cookies = savedCookies()?.takeIf { it.isNotBlank() } ?: return null
        return youtubeMusicAccountKey(cookies, savedAuthUser())
    }

    private fun libraryCacheKey(accountKey: String): String = LIBRARY_CACHE_KEY_PREFIX + accountKey

    private fun libraryCacheUpdatedAtKey(accountKey: String): String =
        LIBRARY_CACHE_UPDATED_AT_KEY_PREFIX + accountKey

    private fun cachedLibraryUpdatedAt(): Long {
        val accountKey = currentAccountKey() ?: return 0L
        migrateLegacyLibraryCache(accountKey)
        return preferences.getLong(libraryCacheUpdatedAtKey(accountKey), 0L)
    }

    private fun cachedLibrary(): YouTubeMusicLibrary? {
        val accountKey = currentAccountKey() ?: return null
        migrateLegacyLibraryCache(accountKey)
        val encoded = preferences.getString(libraryCacheKey(accountKey), null) ?: return null
        return runCatchingCancellable {
            val root = ytmJson.parseToJsonElement(encoded).jsonObject
            YouTubeMusicLibrary(
                playlists = root["playlists"]?.jsonArray.orEmpty().mapNotNull { item ->
                    val obj = item.jsonObject
                    val id = obj.string("id")
                    val title = obj.string("title")
                    if (id.isBlank() || title.isBlank()) return@mapNotNull null
                    YouTubeMusicPlaylist(
                        id = id,
                        title = title,
                        trackCount = obj.string("trackCount").toIntOrNull(),
                        thumbnailUrl = obj.string("thumbnailUrl").ifBlank { null },
                        isLikedSongs = obj.string("isLikedSongs").toBooleanStrictOrNull() ?: false,
                    )
                },
            )
        }.getOrNull()
    }

    private fun migrateLegacyLibraryCache(accountKey: String) {
        if (preferences.contains(libraryCacheKey(accountKey))) return
        val encoded = preferences.getString(LEGACY_LIBRARY_CACHE_KEY, null) ?: return
        preferences.edit()
            .putString(libraryCacheKey(accountKey), encoded)
            .putLong(
                libraryCacheUpdatedAtKey(accountKey),
                preferences.getLong(LEGACY_LIBRARY_CACHE_UPDATED_AT_KEY, 0L),
            )
            .remove(LEGACY_LIBRARY_CACHE_KEY)
            .remove(LEGACY_LIBRARY_CACHE_UPDATED_AT_KEY)
            .apply()
    }

    private fun cacheLibrary(library: YouTubeMusicLibrary) {
        val accountKey = currentAccountKey() ?: return
        val encoded = buildJsonObject {
            put("playlists", buildJsonArray {
                library.playlists.forEach { playlist ->
                    add(buildJsonObject {
                        put("id", playlist.id)
                        put("title", playlist.title)
                        put("trackCount", playlist.trackCount?.toString().orEmpty())
                        put("thumbnailUrl", playlist.thumbnailUrl.orEmpty())
                        put("isLikedSongs", playlist.isLikedSongs.toString())
                    })
                }
            })
        }.toString()
        val editor = preferences.edit()
            .putLong(libraryCacheUpdatedAtKey(accountKey), System.currentTimeMillis())
        if (cachedLibrary() != library) {
            editor.putString(libraryCacheKey(accountKey), encoded)
        }
        editor.apply()
    }

    @Synchronized
    private fun recordDiagnostic(diagnostic: RequestDiagnostic) {
        lastDiagnostics = (lastDiagnostics + diagnostic).takeLast(MAX_DIAGNOSTICS)
    }

    private companion object {
        const val BASE_URL = "https://music.youtube.com"
        const val LIKED_PLAYLIST_ID = "LM"
        const val HISTORY_BROWSE_ID = "FEmusic_history"
        const val HISTORY_CACHE_ID = "history"
        const val COOKIES_KEY = "cookies"
        const val AUTH_USER_KEY = "auth_user"
        const val LIBRARY_CACHE_KEY_PREFIX = "library_cache_v2_"
        const val LIBRARY_CACHE_UPDATED_AT_KEY_PREFIX = "library_cache_updated_at_v2_"
        const val LEGACY_LIBRARY_CACHE_KEY = "library_cache_v1"
        const val LEGACY_LIBRARY_CACHE_UPDATED_AT_KEY = "library_cache_updated_at_ms"
        const val TRACKS_CACHE_KEY_PREFIX = "playlist_tracks_v1_"
        const val TRACKS_CACHE_TTL_SEC = 6 * 60 * 60L
        const val WARM_CACHE_DELAY_MS = 2_000L
        const val STREAMING_DISABLED_SINCE_KEY = "streaming_disabled_since_sec"
        const val STREAMING_DISABLED_PURGE_SEC = 12 * 60 * 60L
        const val MAX_DIAGNOSTICS = 40
        const val MAX_RADIO_PAGE_SIZE = 50
        const val RADIO_CACHE_CAP = 8
        const val RADIO_CACHE_TTL_MS = 20 * 60 * 1_000L
        const val TRACK_ARTIST_CACHE_CAP = 512
        const val MAX_ARTIST_LOOKUPS = 60
        const val ARTIST_LOOKUP_PARALLELISM = 4
        const val ARTIST_LOOKUP_BUDGET_MS = 8_000L
        const val TAG = "YouTubeMusicRepo"
        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

private data class RequestDiagnostic(
    val transport: String = "none",
    val requestUrl: String = "",
    val statusCode: Int = 0,
    val responseUrl: String = "",
    val contentType: String = "",
    val responseBytes: Int = 0,
    val jsonFound: Boolean = false,
    val playlistRenderers: Int = 0,
    val topLevelKeys: List<String> = emptyList(),
    val error: String? = null,
)

private data class CachedRadioPage(
    val savedAtMs: Long,
    val page: RadioPage,
)

internal fun youtubeMusicAccountKey(cookieText: String, authUser: String): String {
    val authCookie = requireNotNull(authCookieValue(cookieText)) {
        "YouTube Music account key requires an authenticated cookie."
    }
    return MessageDigest.getInstance("SHA-256")
        .digest("${authUser.trim()}:$authCookie".toByteArray())
        .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        .take(24)
}

internal fun YouTubeMusicLibrary.requireCompleteLibrary(): YouTubeMusicLibrary {
    require(playlists.isNotEmpty()) { "YouTube Music returned an incomplete empty playlist list." }
    require(playlists.all { it.id.isNotBlank() && it.title.isNotBlank() }) {
        "YouTube Music returned an incomplete playlist entry."
    }
    require(playlists.map { it.id }.distinct().size == playlists.size) {
        "YouTube Music returned duplicate playlist identifiers."
    }
    return this
}

internal fun isYouTubeMusicLibraryCacheFresh(cachedAtMs: Long, nowMs: Long): Boolean =
    cachedAtMs > 0L &&
        nowMs >= cachedAtMs &&
        nowMs - cachedAtMs < 3 * 60 * 1_000L

private fun Throwable.logSummary(): String =
    "${javaClass.simpleName}(${ProviderDiagnostics.redact(message.orEmpty())})"

internal fun isYouTubeMusicAuthenticationFailure(error: Throwable): Boolean {
    val message = generateSequence(error) { it.cause }
        .mapNotNull(Throwable::message)
        .joinToString(" ")
        .lowercase()
    return listOf(
        "http 401",
        "http 403",
        "unauthorized",
        "forbidden",
        "login required",
        "sign in",
        "session expired",
    ).any(message::contains)
}

fun normalizeCookies(input: String): String {
    val trimmed = input.trim()
    if (trimmed.isBlank()) return ""
    val withoutPrefix = trimmed.removePrefix("Cookie:").trim()
    if ('\t' !in withoutPrefix && '=' in withoutPrefix && '\n' !in withoutPrefix) {
        return withoutPrefix.trimEnd(';')
    }
    if (withoutPrefix.startsWith("[") || withoutPrefix.startsWith("{")) {
        val root = runCatchingCancellable { ytmJson.parseToJsonElement(withoutPrefix) }.getOrNull()
        if (root != null) {
            with(YouTubeMusicParser) {
                (root as? JsonObject)?.entries?.firstOrNull { it.key.equals("cookie", ignoreCase = true) }
                    ?.value?.stringValue()?.takeIf(String::isNotBlank)?.let { return it.trimEnd(';') }
                val cookies = mutableListOf<Pair<String, String>>()
                root.walkObjects { obj ->
                    val name = obj["name"]?.stringValue()
                    val value = obj["value"]?.stringValue()
                    val domain = obj["domain"]?.stringValue().orEmpty()
                    if (name != null && value != null && (domain.isBlank() || "youtube.com" in domain)) {
                        cookies += name to value
                    }
                }
                if (cookies.isNotEmpty()) return cookies.distinctBy { it.first }.joinToString("; ") { "${it.first}=${it.second}" }
            }
        }
    }
    return withoutPrefix.lineSequence()
        .map(String::trim)
        .filter { it.isNotBlank() && (!it.startsWith("#") || it.startsWith("#HttpOnly_")) }
        .mapNotNull { line ->
            val actualLine = line.removePrefix("#HttpOnly_").trimStart()
            val columns = actualLine.split('\t')
            if (columns.size >= 7 && "youtube.com" in columns[0]) {
                columns[5] to columns[6]
            } else {
                actualLine.takeIf { '=' in it }?.substringBefore(';')?.let { cookie ->
                    cookie.substringBefore('=').trim() to cookie.substringAfter('=').trim()
                }
            }
        }
        .distinctBy { it.first }
        .joinToString("; ") { "${it.first}=${it.second}" }
}

fun extractAuthUser(input: String): String {
    val trimmed = input.trim()
    if (trimmed.startsWith("{")) {
        val root = runCatchingCancellable { ytmJson.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
        with(YouTubeMusicParser) {
            root?.entries?.firstOrNull { it.key.equals("x-goog-authuser", ignoreCase = true) }
                ?.value?.stringValue()?.takeIf(String::isNotBlank)?.let { return it }
        }
    }
    return trimmed.lineSequence()
        .map(String::trim)
        .firstOrNull { it.startsWith("x-goog-authuser:", ignoreCase = true) }
        ?.substringAfter(':')?.trim()?.takeIf(String::isNotBlank)
        ?: "0"
}

private const val MAX_PLAYLIST_TITLE = 150

/** The "params" value picks one kind of result: the catalogue's songs, or videos. */
internal fun buildSearchBody(query: String, videos: Boolean = false): JsonObject = buildJsonObject {
    put("query", query)
    put("params", if (videos) "EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D" else "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D")
}

internal fun buildTrackLookupBody(videoId: String): JsonObject = buildJsonObject {
    put("videoId", videoId)
}

internal fun radioPlaylistId(videoId: String): String = "RDAMVM$videoId"

internal fun buildRadioBody(videoId: String): JsonObject = buildJsonObject {
    put("videoId", videoId)
    put("playlistId", radioPlaylistId(videoId))
    put("params", "wAEB")
}

internal fun buildContinuationBody(continuation: String): JsonObject = buildJsonObject {
    put("continuation", continuation)
}

internal fun buildPlaylistSearchBody(query: String): JsonObject = buildJsonObject {
    put("query", query)
    put("params", "EgWKAQIoAWoKEAkQChAFEAMQBA%3D%3D")
}

internal fun buildCreatePlaylistBody(title: String): JsonObject = buildJsonObject {
    put("title", title)
    put("privacyStatus", "PRIVATE")
}

internal fun buildDeletePlaylistBody(playlistId: String): JsonObject = buildJsonObject {
    put("playlistId", playlistId)
}

internal fun buildEditPlaylistAddBody(playlistId: String, trackIds: List<String>): JsonObject = buildJsonObject {
    put("playlistId", playlistId)
    put("actions", buildJsonArray {
        trackIds.forEach { videoId ->
            add(buildJsonObject {
                put("action", "ACTION_ADD_VIDEO")
                put("addedVideoId", videoId)
                put("dedupeOption", "DEDUPE_OPTION_SKIP")
            })
        }
    })
}

internal fun buildEditPlaylistRemoveBody(
    playlistId: String,
    entries: List<PlaylistEntryId>,
): JsonObject = buildJsonObject {
    put("playlistId", playlistId)
    put("actions", buildJsonArray {
        entries.forEach { (videoId, setVideoId) ->
            add(buildJsonObject {
                put("action", "ACTION_REMOVE_VIDEO")
                put("removedVideoId", videoId)
                put("setVideoId", setVideoId)
            })
        }
    })
}

internal data class PlaylistEntryId(val videoId: String, val setVideoId: String)

/** Moves [entry] right in front of [before], or to the end of the playlist. */
internal fun buildEditPlaylistMoveBody(playlistId: String, moves: List<ListMove<PlaylistEntryId>>): JsonObject = buildJsonObject {
    put("playlistId", playlistId)
    put("actions", buildJsonArray {
        moves.forEach { (entry, before) ->
            add(buildJsonObject {
                put("action", "ACTION_MOVE_VIDEO_BEFORE")
                put("setVideoId", entry.setVideoId)
                before?.let { put("movedSetVideoIdSuccessor", it.setVideoId) }
            })
        }
    })
}

internal fun buildEditPlaylistNameBody(playlistId: String, name: String): JsonObject = buildJsonObject {
    put("playlistId", playlistId)
    put("actions", buildJsonArray {
        add(buildJsonObject {
            put("action", "ACTION_SET_PLAYLIST_NAME")
            put("playlistName", name)
        })
    })
}

/** The moves that bring [entries] into the order of [trackIds], in the order they have to be made. */
internal fun planPlaylistMoves(entries: List<PlaylistEntryId>, trackIds: List<String>): List<ListMove<PlaylistEntryId>> {
    val firstEntry = HashMap<String, PlaylistEntryId>()
    entries.forEach { firstEntry.putIfAbsent(it.videoId, it) }
    return entries.movesTo(entries.reorderedLike(trackIds.mapNotNull(firstEntry::get)))
}

internal fun parsePlaylistEntryIds(root: JsonElement): Set<PlaylistEntryId> {
    val entries = LinkedHashSet<PlaylistEntryId>()
    with(YouTubeMusicParser) {
        root.walkObjects { obj ->
            val setVideoId = (obj["playlistSetVideoId"] ?: obj["setVideoId"])?.stringValue()
            val videoId = (obj["videoId"] ?: obj["removedVideoId"])?.stringValue()
            if (setVideoId != null && videoId != null) entries += PlaylistEntryId(videoId, setVideoId)
        }
    }
    return entries
}

internal suspend fun fetchPlaylistTrackPages(
    firstPage: suspend () -> JsonElement,
    nextPage: suspend (String) -> JsonElement?,
): List<RemoteTrack> {
    val tracks = LinkedHashMap<String, RemoteTrack>()
    val seenTokens = HashSet<String>()
    var root: JsonElement? = firstPage()
    var continuationPages = 0
    while (continuationPages < MAX_PLAYLIST_CONTINUATION_PAGES) {
        val page = root ?: break
        YouTubeMusicParser.parseTracks(page).forEach { track ->
            if (track.sourceId !in tracks) tracks[track.sourceId] = track
        }
        val token = page.findPlaylistContinuationToken()
            ?.takeIf { it.isNotBlank() && seenTokens.add(it) }
            ?: break
        root = nextPage(token) ?: break
        continuationPages++
    }
    return tracks.values.toList()
}

private const val MAX_PLAYLIST_CONTINUATION_PAGES = 100
private const val MAX_PLAYLIST_EDITS = 50

internal fun parseSetVideoIds(root: JsonElement): Map<String, String> {
    val map = LinkedHashMap<String, String>()
    with(YouTubeMusicParser) {
        root.walkObjects { obj ->
            val setVideoId = obj["setVideoId"]?.stringValue()
            val videoId = obj["videoId"]?.stringValue()
            if (setVideoId != null && videoId != null) map[videoId] = setVideoId
        }
    }
    return map
}

@Serializable
private data class CachedPlaylistTracks(
    val savedAtSec: Long,
    val tracks: List<CachedPlaylistTrack>,
    val complete: Boolean = false,
)

@Serializable
private data class CachedPlaylistTrack(
    val id: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0L,
    val thumbnailUrl: String? = null,
)

fun mergeSetCookies(existing: String, setCookieHeaders: List<String>): String {
    if (setCookieHeaders.isEmpty()) return existing
    val jar = LinkedHashMap<String, String>()
    cookiePairs(existing).forEach { (name, value) -> jar[name] = value }
    setCookieHeaders.forEach { header ->
        val pair = header.substringBefore(';')
        val name = pair.substringBefore('=').trim()
        if (name.isEmpty() || !pair.contains('=')) return@forEach
        val value = pair.substringAfter('=').trim()
        val attributes = header.substringAfter(';', "").lowercase()
        val deleted = value.isEmpty() ||
            attributes.contains("max-age=0") ||
            attributes.contains("expires=thu, 01 jan 1970")
        if (deleted) jar.remove(name) else jar[name] = value
    }
    return jar.entries.joinToString("; ") { (name, value) -> "$name=$value" }
}

fun buildSapisidAuthorization(
    sapisid: String,
    nowEpochSec: Long = System.currentTimeMillis() / 1_000L,
): String {
    val input = "$nowEpochSec $sapisid https://music.youtube.com"
    val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    return "SAPISIDHASH ${nowEpochSec}_$digest"
}

private fun cookiePairs(header: String): List<Pair<String, String>> =
    header.split(';').mapNotNull { part ->
        val name = part.substringBefore('=', "").trim()
        val value = part.substringAfter('=', "").trim()
        if (name.isBlank() || value.isBlank()) null else name to value
    }

private fun authCookieValue(header: String): String? {
    val cookies = cookiePairs(header).associate { it.first to it.second }
    return cookies["__Secure-3PAPISID"] ?: cookies["SAPISID"]
}

internal fun webRemixVersion(): String =
    "1.${LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE)}.01.00"

private fun Throwable.toRecommendationFailure(authenticated: Boolean): RecommendationFailure {
    if (authenticated && isYouTubeMusicAuthenticationFailure(this)) {
        return RecommendationFailure.AUTHENTICATION_EXPIRED
    }
    if (generateSequence(this) { it.cause }.any { it is UnknownHostException || it is ConnectException }) {
        return RecommendationFailure.OFFLINE
    }
    if (generateSequence(this) { it.cause }.any { it is SocketTimeoutException }) {
        return RecommendationFailure.TIMEOUT
    }
    val detail = generateSequence(this) { it.cause }
        .mapNotNull(Throwable::message)
        .joinToString(" ")
        .lowercase()
    return when {
        "429" in detail || "rate limit" in detail -> RecommendationFailure.RATE_LIMITED
        "json" in detail || "parse" in detail || "renderer" in detail -> RecommendationFailure.PARSE_CHANGED
        else -> RecommendationFailure.UNAVAILABLE
    }
}

internal inline fun <T> Result<T>.preserveCachedValue(
    cached: T?,
    onPreserved: (Throwable, T) -> Unit = { _, _ -> },
): Result<T> {
    if (isSuccess || cached == null) return this
    val error = exceptionOrNull() ?: return this
    if (error is CancellationException) throw error
    onPreserved(error, cached)
    return Result.success(cached)
}

private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (cancel: CancellationException) {
    throw cancel
} catch (error: Throwable) {
    Result.failure(error)
}

private fun JsonObject.string(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

private val ytmJson = Json { ignoreUnknownKeys = true }
private val YOUTUBE_VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
internal const val YOUTUBE_MUSIC_INNERTUBE_API_KEY = "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
