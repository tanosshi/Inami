package com.tanos.inami.data

import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.PlayEventEntity
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.LastFmAlbumPlayCount
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.data.YouTubeMusicParser
import com.tanos.inami.data.stringValue
import com.tanos.inami.platform.FilePicker
import com.tanos.inami.platform.PathRef
import java.awt.Desktop
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.prefs.Preferences
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class DesktopSettingsActionsImpl(
    private val database: InamiDatabase,
    private val settingsStore: AppearanceSettingsStore,
    private val settingsFlow: Flow<AppSettings>,
    private val playlistRepository: PlaylistRepository,
    private val streaming: StreamingService,
    private val libraryManager: LibraryManager,
    private val filePicker: FilePicker,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
    private val json: Json,
    preferences: Preferences,
    private val logPath: Path,
) : DesktopSettingsActions {
    private val credentials = WindowsCredentialStore(preferences.node("secure-accounts"))
    private val profileCache = preferences.node("lastfm-profile-cache")
    private val ytmCache = preferences.node("youtube-music-cache")
    private val cacheDir = logPath.parent.resolve("ytm-cache").also { Files.createDirectories(it) }
    private val action = MutableStateFlow<DesktopActionState?>(null)
    private val youtube = MutableStateFlow<YouTubeMusicConnection>(YouTubeMusicConnection.Disconnected)
    private val lastFm = MutableStateFlow(
        profileCache.get(PROFILE_CACHE, null)?.let { runCatching { json.decodeFromString<ProfileUiState>(it) }.getOrNull() }
            ?: ProfileUiState(),
    )
    private val sync = MutableStateFlow<CrossSyncActionState>(CrossSyncActionState.Idle)
    private var currentJob: Job? = null
    private var pendingLastFmToken: String? = null
    private var primaryAction: (() -> Unit)? = null
    private var trueSongReplacements: List<Pair<Song, RemoteTrack>> = emptyList()

    override val actionState = action.asStateFlow()
    override val youtubeMusicConnection = youtube.asStateFlow()
    override val profile = lastFm.asStateFlow()
    override val crossSyncState = sync.asStateFlow()
    override val playlists: StateFlow<List<Playlist>> = playlistRepository.observePlaylists()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())
    override val crossSyncLinks: StateFlow<List<CrossSyncPlaylistLink>> = playlistRepository.observeCrossSyncLinks()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    init {
        if (credentials.get(YTM_COOKIE)?.isNotBlank() == true) {
            val cached = cachedLibrary()
            if (cached != null) {
                youtube.value = YouTubeMusicConnection.Connected(cached, lastSuccessfulUpdateMillis = ytmCache.getLong(LIBRARY_UPDATED_AT, 0L))
            }
            refreshYouTubeMusic()
        }
        refreshLastFmBackground()
        scope.launch {
            val settings = settingsFlow.first()
            if (settings.crossSyncEnabled && settings.crossSyncTrigger == com.tanos.inami.model.CrossSyncTrigger.ON_LAUNCH) syncNow(settings)
            while (true) {
                delay(30 * 60 * 1_000L)
                val current = settingsFlow.first()
                if (current.crossSyncEnabled && current.crossSyncTrigger == com.tanos.inami.model.CrossSyncTrigger.PERIODIC) syncNow(current)
                if (current.networking.lastFmTrackingEnabled && !current.networking.offlineMode) refreshLastFm()
                if (credentials.get(YTM_COOKIE)?.isNotBlank() == true && !current.networking.offlineMode) {
                    runCatching { refreshYouTubeMusicNow() }
                }
            }
        }
    }

    override suspend fun pickDownloadFolder(): Result<String> = runCatching {
        val chosen = filePicker.pickDirectory()?.value ?: throw CancellationException("Folder selection cancelled")
        val path = Path.of(chosen).toAbsolutePath().normalize()
        require(path.isDirectory()) { "The selected path is not a folder" }
        val probe = Files.createTempFile(path, ".inami-write-test-", ".tmp")
        Files.deleteIfExists(probe)
        require(Files.getFileStore(path).usableSpace >= 64L * 1024L * 1024L) { "The selected folder has less than 64 MB free" }
        path.toString()
    }

    override suspend fun getYouTubeMusicPlaylistTracks(playlistId: String): Result<List<RemoteTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val settings = settingsFlow.first()
            playlistTracks(playlistId, settings.youtubeMusicLightMetadata)
        }
    }

    override fun browserYouTubeMusicLogin() {
        openBrowser("https://music.youtube.com/")
        action.value = DesktopActionState(
            "YouTube Music login",
            "Sign in in the browser, export its music.youtube.com cookies as a Netscape cookies.txt file, then choose \u2018Choose cookies file\u2019.",
        )
    }

    override fun log(message: String) {
        println("${Instant.now()} [DesktopSettingsActions] $message")
    }

    override fun importYouTubeMusicCookies() = runAction("YouTube Music cookies") {
        val selected = filePicker.pickFile(setOf("txt", "json"))?.value ?: return@runAction "Import cancelled"
        val raw = Files.readString(Path.of(selected))
        val cookie = parseCookieFile(raw)
        require(cookie.contains("SAPISID") || cookie.contains("__Secure-3PAPISID")) { "The file has no signed-in YouTube cookies" }
        credentials.put(YTM_COOKIE, cookie)

        var authUser: String? = null
        if (raw.trim().startsWith("{") || raw.trim().startsWith("[")) {
            runCatching {
                val root = json.parseToJsonElement(raw)
                root.walkObjects { obj ->
                    if (authUser == null) {
                        authUser = obj["x-goog-authuser"]?.jsonPrimitive?.contentOrNull
                    }
                }
            }
        } else {
            authUser = raw.lineSequence()
                .map(String::trim)
                .firstOrNull { it.startsWith("x-goog-authuser:", ignoreCase = true) }
                ?.substringAfter(':')?.trim()?.takeIf(String::isNotBlank)
        }

        credentials.put(YTM_AUTH_USER, authUser ?: "0")
        refreshYouTubeMusicNow()
        "Cookies imported securely. YouTube Music library refreshed."
    }

    override fun refreshYouTubeMusic() {
        currentJob = scope.launch {
            youtube.value = YouTubeMusicConnection.Loading
            runCatching { refreshYouTubeMusicNow() }.onFailure { youtube.value = YouTubeMusicConnection.Error(it.safeMessage()) }
        }
    }

    private suspend fun refreshYouTubeMusicNow() {
        val root = try {
            innertubeBrowse("FEmusic_liked_playlists")
        } catch (e: Throwable) {
            log("FEmusic_liked_playlists failed (${e.message}), trying library corpus...")
            innertubeBrowse("FEmusic_library_corpus_track_playlists")
        }
        val remote = YouTubeMusicParser.parsePlaylists(root)
        val likedRemote = remote.firstOrNull { it.id.removePrefix("VL") == "LM" }
        val liked = YouTubeMusicPlaylist(
            id = "LM",
            title = "Liked songs",
            trackCount = likedRemote?.trackCount,
            thumbnailUrl = likedRemote?.thumbnailUrl,
            isLikedSongs = true,
        )
        val filtered = remote.filterNot {
            it.id.isBlank() || it.id.removePrefix("VL") == "LM"
        }
        val playlists = listOf(liked) + filtered
        val library = YouTubeMusicLibrary(playlists)
        cacheLibrary(library)
        youtube.value = YouTubeMusicConnection.Connected(library, lastSuccessfulUpdateMillis = System.currentTimeMillis())
        val settings = settingsFlow.first()
        if (settings.youtubeMusicAutoDownloadPlaylists || settings.youtubeMusicAutoDownloadLiked) {
            runCatching { queueYouTubeMusicDownloads(settings) }
                .onFailure { action.value = DesktopActionState("YouTube Music auto-download", it.safeMessage(), error = true) }
        }
    }

    override fun disconnectYouTubeMusic() {
        credentials.remove(YTM_COOKIE)
        youtube.value = YouTubeMusicConnection.Disconnected
    }

    override fun startYouTubeMusicDownloads(settings: AppSettings) = runAction("YouTube Music downloads") {
        val count = queueYouTubeMusicDownloads(settings)
        "Queued $count unique tracks."
    }

    private fun queueYouTubeMusicDownloads(settings: AppSettings): Int {
        require(!settings.downloadTreeUri.isNullOrBlank()) { "Choose a download folder first" }
        val library = (youtube.value as? YouTubeMusicConnection.Connected)?.library ?: error("Connect YouTube Music first")
        val playlistTracks = if (settings.youtubeMusicAutoDownloadPlaylists) {
            library.playlists.flatMap { playlist -> playlistTracks(playlist.id, settings.youtubeMusicLightMetadata) }
        } else emptyList()
        val likedTracks = if (settings.youtubeMusicAutoDownloadLiked) {
            playlistTracks("LM", settings.youtubeMusicLightMetadata)
        } else emptyList()
        val tracks = (playlistTracks + likedTracks).distinctBy(RemoteTrack::sourceId)
        require(tracks.isNotEmpty()) { "Enable playlist or liked-song downloads, or refresh the YouTube Music library" }
        tracks.forEach { streaming.download(it, DownloadFormat.MP3, settings) }
        return tracks.size
    }

    override fun syncNow(settings: AppSettings) {
        currentJob?.cancel()
        currentJob = scope.launch {
            runCatching {
                require(settings.crossSyncEnabled) { "Enable cross-syncing first" }
                require(com.tanos.inami.model.SyncProvider.YOUTUBE_MUSIC in settings.crossSyncProviders) { "Select YouTube Music as a sync provider" }
                val links = playlistRepository.crossSyncLinks()
                var matched = 0
                var missing = 0
                var failures = 0
                var queued = 0
                var pushed = 0
                links.forEachIndexed { index, link ->
                    sync.value = CrossSyncActionState.Running(index, links.size, "Playlist ${link.localPlaylistId}")
                    runCatching {
                        val remote = playlistTracks(link.remotePlaylistId, settings.youtubeMusicLightMetadata)
                        playlistRepository.recordYouTubeMusicRemoteItems(link.remotePlaylistId, remote, link.lastSyncedAtSec == null, Instant.now().epochSecond)
                        val local = playlistRepository.observePlaylistTracks(link.localPlaylistId).first()
                        val localKeys = local.associateBy { canonical("${it.artist} ${it.title}") }
                        val remoteKeys = remote.associateBy { canonical("${it.artist} ${it.title}") }
                        val found = remote.count { candidate -> syncKeyMatches(canonical("${candidate.artist} ${candidate.title}"), localKeys.keys, settings.crossSyncMethod) }
                        matched += found
                        missing += remote.size - found
                        playlistRepository.markYouTubeMusicPlaylistSynced(link.localPlaylistId, Instant.now().epochSecond)
                        val pullRemote = settings.crossSyncStrategy == com.tanos.inami.model.CrossSyncStrategy.ADDED_DATE ||
                            link.primary == CrossSyncPrimary.YOUTUBE_MUSIC
                        val pushLocal = settings.crossSyncStrategy == com.tanos.inami.model.CrossSyncStrategy.ADDED_DATE ||
                            link.primary == CrossSyncPrimary.LOCAL
                        if (pullRemote && link.missingTrackPolicy == CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD) {
                            remote.filterNot { candidate -> syncKeyMatches(canonical("${candidate.artist} ${candidate.title}"), localKeys.keys, settings.crossSyncMethod) }
                                .forEach { streaming.download(it, DownloadFormat.MP3, settings); queued++ }
                        }
                        if (pushLocal) {
                            val videoIds = local.filterNot { candidate ->
                                syncKeyMatches(canonical("${candidate.artist} ${candidate.title}"), remoteKeys.keys, settings.crossSyncMethod)
                            }.mapNotNull { candidate ->
                                youtubeReference("${candidate.artist} ${candidate.title}", settings)?.sourceId
                            }.distinct()
                            if (videoIds.isNotEmpty()) {
                                addYouTubeMusicPlaylistTracks(link.remotePlaylistId, videoIds)
                                pushed += videoIds.size
                            }
                        }
                    }.onFailure { failures++ }
                }
                CrossSyncReport(links.size - failures, matched, missing, failures, downloadsQueued = queued, tracksPushed = pushed)
            }.fold(
                onSuccess = { sync.value = CrossSyncActionState.Complete(it) },
                onFailure = { sync.value = CrossSyncActionState.Error(it.safeMessage()) },
            )
        }
    }

    override fun cancelCrossSync() {
        currentJob?.cancel()
        sync.value = CrossSyncActionState.Error("Sync cancelled. No local playlist was deleted.")
    }

    override fun linkPlaylists(localPlaylistId: Long, remotePlaylistId: String, primary: CrossSyncPrimary, missingTrackPolicy: CrossSyncMissingTrackPolicy) {
        scope.launch { playlistRepository.linkYouTubeMusicPlaylist(localPlaylistId, remotePlaylistId, primary, missingTrackPolicy) }
    }

    override fun unlinkPlaylist(localPlaylistId: Long) { scope.launch { playlistRepository.unlinkYouTubeMusicPlaylist(localPlaylistId) } }

    override fun connectLastFm() {
        currentJob = scope.launch {
            runCatching {
                val key = System.getenv("INAMI_LASTFM_API_KEY")?.takeIf(String::isNotBlank) ?: error("Set INAMI_LASTFM_API_KEY and INAMI_LASTFM_SHARED_SECRET before connecting")
                val secret = System.getenv("INAMI_LASTFM_SHARED_SECRET")?.takeIf(String::isNotBlank) ?: error("Set INAMI_LASTFM_SHARED_SECRET before connecting")
                val token = pendingLastFmToken ?: lastFmCall(mapOf("method" to "auth.getToken", "api_key" to key), secret)["token"]?.jsonPrimitive?.content
                    ?.also { pendingLastFmToken = it; openBrowser("https://www.last.fm/api/auth/?api_key=$key&token=$it") }
                    ?: error("Last.fm did not issue an authentication token")
                action.value = DesktopActionState("Last.fm", "Waiting for browser authorization\u2026", running = true)
                repeat(40) {
                    delay(3_000)
                    val result = runCatching { lastFmCall(mapOf("method" to "auth.getSession", "api_key" to key, "token" to token), secret) }.getOrNull()
                    val session = result?.get("session") as? JsonObject
                    val sessionKey = session?.get("key")?.jsonPrimitive?.contentOrNull
                    if (!sessionKey.isNullOrBlank()) {
                        credentials.put(LASTFM_SESSION, sessionKey)
                        credentials.put(LASTFM_USER, session["name"]?.jsonPrimitive?.content.orEmpty())
                        pendingLastFmToken = null
                        refreshLastFm()
                        action.value = DesktopActionState("Last.fm", "Account connected securely.")
                        return@launch
                    }
                }
                error("Authorization timed out. Press Connect after approving access in the browser.")
            }.onFailure { action.value = DesktopActionState("Last.fm", it.safeMessage(), error = true) }
        }
    }

    override fun disconnectLastFm() {
        credentials.remove(LASTFM_SESSION)
        credentials.remove(LASTFM_USER)
        profileCache.remove(PROFILE_CACHE)
        lastFm.value = ProfileUiState()
    }

    override fun refreshLastFm() {
        val user = credentials.get(LASTFM_USER)?.takeIf(String::isNotBlank) ?: return
        val key = System.getenv("INAMI_LASTFM_API_KEY")?.takeIf(String::isNotBlank) ?: return
        scope.launch {
            runCatching {
                fun call(method: String, limit: Int? = null): JsonObject {
                    val limitArg = limit?.let { "&limit=$it" }.orEmpty()
                    return getJson("https://ws.audioscrobbler.com/2.0/?method=$method&user=${enc(user)}&api_key=${enc(key)}&format=json$limitArg").jsonObject
                }
                val root = call("user.getinfo")["user"]!!.jsonObject
                val recent = (call("user.getrecenttracks", 50)["recenttracks"]?.jsonObject?.get("track") as? JsonArray)
                    .orEmpty().mapNotNull { it as? JsonObject }.map { track ->
                        LastFmRecentTrack(
                            name = track.stringValue("name"),
                            artist = track.objectText("artist"),
                            album = track.objectText("album").takeIf(String::isNotBlank),
                            artworkUrl = track.imageUrl(),
                            playedAtEpochSec = track["date"]?.jsonObject?.get("uts")?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
                            isNowPlaying = track["@attr"]?.jsonObject?.get("nowplaying")?.jsonPrimitive?.contentOrNull == "true",
                        )
                    }
                val topArtists = (call("user.gettopartists", 25)["topartists"]?.jsonObject?.get("artist") as? JsonArray)
                    .orEmpty().mapNotNull { it as? JsonObject }.map { artist ->
                        LastFmArtistPlayCount(artist.stringValue("name"), artist.stringValue("playcount").toLongOrNull() ?: 0, artist.imageUrl())
                    }
                val topTracks = (call("user.gettoptracks", 25)["toptracks"]?.jsonObject?.get("track") as? JsonArray)
                    .orEmpty().mapNotNull { it as? JsonObject }.map { track ->
                        LastFmTrackPlayCount(track.stringValue("name"), track.objectText("artist"), track.stringValue("playcount").toLongOrNull() ?: 0, track.imageUrl())
                    }
                val topAlbums = (call("user.gettopalbums", 25)["topalbums"]?.jsonObject?.get("album") as? JsonArray)
                    .orEmpty().mapNotNull { it as? JsonObject }.map { album ->
                        LastFmAlbumPlayCount(album.stringValue("name"), album.objectText("artist"), album.stringValue("playcount").toLongOrNull() ?: 0, album.imageUrl())
                    }
                val todayStart = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond()
                val profile = ProfileUiState(
                    username = root["name"]?.jsonPrimitive?.content ?: user,
                    realName = root["realname"]?.jsonPrimitive?.content.orEmpty(),
                    totalScrobbles = root["playcount"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                    artistCount = root["artist_count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                    albumCount = root["album_count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                    trackCount = root["track_count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                    avatarUrl = root.imageUrl(),
                    scrobblesToday = recent.count { (it.playedAtEpochSec ?: Long.MIN_VALUE) >= todayStart },
                    recentTracks = recent,
                    topArtists = topArtists,
                    topTracks = topTracks,
                    topAlbums = topAlbums,
                    lastUpdatedEpochMillis = System.currentTimeMillis(),
                    isLoggedIn = true,
                )
                lastFm.value = profile
                profileCache.put(PROFILE_CACHE, json.encodeToString(profile))
                profileCache.flush()
            }.onFailure { action.value = DesktopActionState("Last.fm refresh", it.safeMessage(), error = true) }
        }
    }

    private fun refreshLastFmBackground() {
        scope.launch {
            val current = settingsFlow.first()
            if (current.networking.lastFmTrackingEnabled && !current.networking.offlineMode) refreshLastFm()
        }
    }

    override fun exportBackup(settings: AppSettings) = runAction("Backup export", canExport = true) {
        val folder = filePicker.pickDirectory(settings.downloadTreeUri?.let(::PathRef))?.value ?: return@runAction "Export cancelled"
        val playlists = playlistRepository.observePlaylists().first().map { playlist ->
            BackupPlaylist(playlist.name, playlistRepository.observePlaylistTracks(playlist.id).first().map { it.id })
        }
        val payload = BackupPayload(
            settings = settings.sanitizedForBackup(),
            playlists = playlists,
            playEvents = database.playStatsDao().allEvents(),
            metadata = database.metadataCacheDao().all(),
        )
        val payloadJson = json.encodeToString(payload)
        val envelope = BackupEnvelope(2, sha256(payloadJson), payload)
        val file = uniqueFile(Path.of(folder), "inami-backup-${DateTimeFormatter.ISO_INSTANT.format(Instant.now()).replace(':', '-')}.json")
        Files.writeString(file, json.encodeToString(envelope), StandardOpenOption.CREATE_NEW)
        "Exported ${playlists.size} playlists to $file"
    }

    override fun importBackup() = runAction("Backup import") {
        val selected = filePicker.pickFile(setOf("json"))?.value ?: return@runAction "Import cancelled"
        val envelope = json.decodeFromString<BackupEnvelope>(Files.readString(Path.of(selected)))
        require(envelope.version == 2) { "Unsupported backup version ${envelope.version}; export a current Inami backup first" }
        require(sha256(json.encodeToString(envelope.payload)) == envelope.checksum) { "Backup checksum does not match" }
        val validIds = database.songDao().getAllActive().mapTo(hashSetOf()) { it.id }
        val referenced = envelope.payload.playEvents.map { it.songId } + envelope.payload.metadata.map { it.songId }
        require(referenced.all(validIds::contains)) { "Backup references songs that are not in this library" }
        primaryAction = { restoreBackup(envelope.payload) }
        action.value = DesktopActionState(
            title = "Backup import",
            message = "Validated backup. Review the changes before restoring.",
            details = listOf(
                "${envelope.payload.playlists.size} playlists",
                "${envelope.payload.playEvents.size} play-history entries",
                "${envelope.payload.metadata.size} metadata records",
                "Settings will be replaced; credentials and private paths remain unchanged",
            ),
            primaryActionLabel = "Restore",
        )
        ""
    }

    private fun restoreBackup(payload: BackupPayload) {
        currentJob?.cancel()
        currentJob = scope.launch {
            action.value = DesktopActionState("Backup import", "Restoring transaction\u2026", running = true)
            val previousSettings = settingsFlow.first()
            runCatching {
                settingsStore.setSettings(payload.settings)
                try {
                    database.useWriterConnection { connection ->
                        connection.immediateTransaction<Unit> {
                            payload.playlists.forEach { backup ->
                                val id = playlistRepository.createPlaylist("${backup.name} (restored)")
                                playlistRepository.addToPlaylist(id, backup.songIds)
                            }
                            database.playStatsDao().recordAll(payload.playEvents.map { it.copy(id = 0) })
                            database.metadataCacheDao().upsertAll(payload.metadata)
                        }
                    }
                } catch (error: Throwable) {
                    settingsStore.setSettings(previousSettings)
                    throw error
                }
            }.fold(
                onSuccess = {
                    primaryAction = null
                    action.value = DesktopActionState("Backup import", "Restore complete. Runtime services received the restored settings immediately.")
                },
                onFailure = { error ->
                    action.value = DesktopActionState("Backup import", "Restore failed and prior settings were restored: ${error.safeMessage()}", error = true, primaryActionLabel = "Retry")
                },
            )
        }
    }

    override fun showDownloads() {
        val items = streaming.downloads.value
        action.value = DesktopActionState(
            "Downloads",
            if (items.isEmpty()) "No downloads queued." else "${items.size} downloads",
            items.map { "${it.track.title} \u00b7 ${it.state}" },
        )
    }

    override fun showLogs() {
        val lines = if (logPath.exists()) Files.readAllLines(logPath).takeLast(500).map(::redact) else listOf("No log file exists yet.")
        action.value = DesktopActionState("Logs", "Latest ${lines.size} redacted lines", lines, canClear = true, canExport = true)
    }

    override fun showDebug() = runAction("Debug data", canExport = true) {
        val settings = settingsFlow.first()
        val songs = database.songDao().getAllActive().size
        val engine = streaming.engineState.value
        val details = listOf(
            "OS: ${System.getProperty("os.name")} ${System.getProperty("os.version")}",
            "Java: ${System.getProperty("java.version")}",
            "Songs: $songs \u00b7 Playlists: ${playlists.value.size}",
            "NewPipe: ready \u00b7 yt-dlp: ${engine.version ?: "not installed"}",
            "Soulseek: ${streaming.soulseekState.value.status ?: if (streaming.soulseekState.value.username == null) "logged out" else "connected"}",
            "Offline: ${settings.networking.offlineMode}",
            "Downloads: ${streaming.downloads.value.size}",
        )
        action.value = DesktopActionState("Debug data", "Runtime snapshot (secrets redacted)", details, canExport = true)
        ""
    }

    override fun showTelemetry() = runAction("Telemetry", canExport = true) {
        val rows = database.telemetryDao().all()
        action.value = DesktopActionState("Telemetry", "${rows.size} local counters", rows.map { "${it.category}/${it.key}: ${it.value}" }, canClear = true, canExport = true)
        ""
    }

    override fun showBpmAnalysis() {
        currentJob = scope.launch {
            val selected = filePicker.pickFile(setOf("mp3", "flac", "wav", "m4a", "ogg", "opus"))?.value ?: return@launch
            action.value = DesktopActionState("BPM predictor", "Decoding audio\u2026", running = true)
            runCatching { predictBpm(Path.of(selected)) }.fold(
                onSuccess = { bpm -> action.value = DesktopActionState("BPM predictor", "Estimated ${"%.1f".format(bpm)} BPM", listOf(selected)) },
                onFailure = { action.value = DesktopActionState("BPM predictor", it.safeMessage(), error = true) },
            )
        }
    }

    override fun showRecommendationAnalysis() = runAction("Recommendation analysis") {
        val settings = settingsFlow.first()
        val candidates = streaming.searchState.value.results
            .distinctBy { "${it.backend}:${it.sourceId}" }
        val profileState = lastFm.value
        val ranked = rankRemoteRecommendations(
            candidates = candidates,
            profile = profileState,
            improvementEnabled = settings.lastFmRecommendationImprovementEnabled,
        )
        val weights = profileState.topArtists.associate { it.name.lowercase() to it.playCount }
        action.value = DesktopActionState(
            "Recommendation analysis",
            when {
                candidates.isEmpty() -> "No live-radio candidates are loaded. Run an online search, then analyse again."
                !settings.lastFmRecommendationImprovementEnabled -> "${candidates.size} live-radio candidates \u00b7 profile reordering disabled"
                profileState.topArtists.isEmpty() -> "${candidates.size} live-radio candidates \u00b7 no cached Last.fm artist signals"
                else -> "${candidates.size} live-radio candidates \u00b7 ${profileState.topArtists.size} cached Last.fm artist signals"
            },
            ranked.mapIndexed { index, track ->
                val score = recommendationProfileScore(track, weights)
                "${index + 1}. ${track.artist.orEmpty()} \u2014 ${track.title} \u00b7 profile score $score"
            },
            canExport = true,
        )
        ""
    }

    override fun showTrueSongs(settings: AppSettings) {
        currentJob?.cancel()
        primaryAction = null
        currentJob = scope.launch {
            val localSongs = database.songDao().getAllActive().map { entity ->
                Song(
                    id = entity.id,
                    title = entity.title,
                    artist = entity.artist,
                    album = entity.album,
                    durationMs = entity.durationMs,
                    artworkUri = entity.artworkUri,
                    sourceUri = entity.mediaUri,
                    source = SongSource.LOCAL,
                )
            }
            val mismatches = mutableListOf<Pair<Song, RemoteTrack>>()
            var unavailable = 0
            localSongs.forEachIndexed { index, song ->
                action.value = DesktopActionState(
                    title = "True Songs",
                    message = "Checking ${index + 1} of ${localSongs.size}: ${song.title}",
                    running = true,
                )
                val query = listOf(song.artist, song.title).filter(String::isNotBlank).joinToString(" ")
                val itunesDuration = runCatching { itunesDurations(query).minByOrNull { kotlin.math.abs(it - song.durationMs) } }.getOrNull()
                val youtube = runCatching { youtubeReference(query, settings) }.getOrNull()
                val durations = listOfNotNull(itunesDuration, youtube?.durationMs?.takeIf { it > 0 })
                when {
                    durations.isEmpty() -> unavailable++
                    durations.none { durationsMatch(song.durationMs, it) } && youtube != null -> mismatches += song to youtube
                }
            }
            trueSongReplacements = mismatches
            primaryAction = if (mismatches.isEmpty()) null else ({ resolveTrueSongs(settings) })
            action.value = DesktopActionState(
                title = "True Songs",
                message = if (mismatches.isEmpty()) "All comparable songs match online sources." else "${mismatches.size} possible duration mismatches found.",
                details = mismatches.map { (song, remote) ->
                    "${song.artist} \u2014 ${song.title}: ${song.durationMs / 1000}s local, ${remote.durationMs / 1000}s online"
                } + if (unavailable > 0) listOf("$unavailable songs had no usable online reference") else emptyList(),
                primaryActionLabel = if (mismatches.isEmpty()) null else "Download replacements",
            )
        }
    }

    override fun runPrimaryAction() {
        primaryAction?.invoke()
    }

    private fun resolveTrueSongs(settings: AppSettings) {
        val replacements = trueSongReplacements
        currentJob?.cancel()
        currentJob = scope.launch {
            action.value = DesktopActionState("True Songs", "Queueing ${replacements.size} replacements\u2026", running = true)
            val before = streaming.downloads.value.mapTo(hashSetOf()) { it.id }
            replacements.forEach { (_, remote) -> streaming.download(remote, settings.defaultDownloadFormat, settings) }
            val addedIds = streaming.downloads.value.map { it.id }.filterNot(before::contains).toSet()
            runCatching {
                val terminal = withTimeout(10 * 60_000L) {
                    streaming.downloads.filter { items ->
                        items.filter { it.id in addedIds }.all { item ->
                            item.state is com.tanos.inami.model.DownloadState.Completed ||
                                item.state is com.tanos.inami.model.DownloadState.Failed ||
                                item.state is com.tanos.inami.model.DownloadState.Cancelled
                        }
                    }.first()
                }
                libraryManager.scan()
                terminal
            }.fold(
                onSuccess = { completed ->
                    val failed = completed.count { it.id in addedIds && it.state !is com.tanos.inami.model.DownloadState.Completed }
                    primaryAction = null
                    action.value = DesktopActionState("True Songs", "Downloaded ${addedIds.size - failed} replacements; $failed failed. Library rescanned.")
                },
                onFailure = { error -> action.value = DesktopActionState("True Songs", error.safeMessage(), error = true, primaryActionLabel = "Retry") },
            )
        }
    }

    private fun itunesDurations(query: String): List<Long> {
        val root = getJson("https://itunes.apple.com/search?term=${enc(query)}&entity=song&limit=5").jsonObject
        return (root["results"] as? JsonArray).orEmpty().mapNotNull { item ->
            (item as? JsonObject)?.get("trackTimeMillis")?.jsonPrimitive?.contentOrNull?.toLongOrNull()
        }
    }

    private suspend fun youtubeReference(query: String, settings: AppSettings): RemoteTrack? {
        streaming.search(query, RemoteSearchScope.YOUTUBE, settings)
        return withTimeout(25_000L) {
            streaming.searchState.filter { it.query == query && !it.searching }.first().results.firstOrNull()
        }
    }

    override fun clearCurrentData() {
        scope.launch {
            when (action.value?.title) {
                "Telemetry" -> database.telemetryDao().clear()
                "Logs" -> Files.writeString(logPath, "", StandardOpenOption.TRUNCATE_EXISTING)
            }
            action.value = DesktopActionState(action.value?.title.orEmpty(), "Cleared")
        }
    }

    override fun exportCurrentData() {
        scope.launch {
            val current = action.value ?: return@launch
            val folder = filePicker.pickDirectory()?.value ?: return@launch
            val file = uniqueFile(Path.of(folder), "inami-${canonical(current.title).replace(' ', '-')}.txt")
            Files.writeString(file, (listOf(current.title, current.message) + current.details.map(::redact)).joinToString("\n"), StandardOpenOption.CREATE_NEW)
            action.value = current.copy(message = "Exported to $file")
        }
    }

    override fun dismissAction() { currentJob?.cancel(); primaryAction = null; action.value = null }
    override fun close() { currentJob?.cancel(); scope.cancel() }

    private fun runAction(title: String, canExport: Boolean = false, block: suspend () -> String) {
        currentJob?.cancel()
        currentJob = scope.launch {
            action.value = DesktopActionState(title, "Working\u2026", running = true)
            runCatching { block() }.fold(
                onSuccess = { message -> if (message.isNotEmpty()) action.value = DesktopActionState(title, message, canExport = canExport) },
                onFailure = { error -> action.value = DesktopActionState(title, error.safeMessage(), error = true) },
            )
        }
    }

    private fun playlistTracks(id: String, cleanMetadata: Boolean): List<RemoteTrack> {
        val cached = cachedPlaylistTracks(id)
        if (cached != null) return cached
        val browseId = "VL${id.removePrefix("VL")}"
        val root = innertubeBrowse(browseId)
        val tracks = YouTubeMusicParser.parseTracks(root)
        val result = if (!cleanMetadata) tracks
        else tracks.map { track -> runCatching { cleanYouTubeMusicMetadata(track) }.getOrDefault(track) }
        cachePlaylistTracks(id, result)
        return result
    }

    private fun cleanYouTubeMusicMetadata(track: RemoteTrack): RemoteTrack {
        val query = listOfNotNull(track.artist, track.title).filter(String::isNotBlank).joinToString(" ")
        val results = getJson("https://itunes.apple.com/search?term=${enc(query)}&entity=song&limit=5")
            .jsonObject["results"] as? JsonArray ?: return track
        val best = results.mapNotNull { it as? JsonObject }.maxByOrNull { candidate ->
            val title = candidate.stringValue("trackName")
            val artist = candidate.stringValue("artistName")
            (if (canonical(title) == canonical(track.title)) 4 else if (canonical(title).contains(canonical(track.title))) 2 else 0) +
                (if (track.artist != null && canonical(artist).contains(canonical(track.artist))) 2 else 0)
        } ?: return track
        return track.copy(
            title = best.stringValue("trackName").ifBlank { track.title },
            artist = best.stringValue("artistName").takeIf(String::isNotBlank) ?: track.artist,
            album = best.stringValue("collectionName").takeIf(String::isNotBlank) ?: track.album,
            durationMs = best["trackTimeMillis"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: track.durationMs,
            thumbnailUrl = best.stringValue("artworkUrl100").takeIf(String::isNotBlank) ?: track.thumbnailUrl,
        )
    }

    private fun innertubeBrowse(browseId: String): JsonElement {
        val cookie = credentials.get(YTM_COOKIE)?.takeIf(String::isNotBlank) ?: error("Choose a YouTube Music cookies file first")
        val version = webRemixVersion()
        val auth = youtubeAuthorization(cookie)
        val authUser = credentials.get(YTM_AUTH_USER) ?: "0"
        val body = buildJsonObject {
            put("browseId", browseId)
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", version)
                    put("hl", "en")
                })
                put("user", buildJsonObject {})
            })
        }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())

        val url = "https://music.youtube.com/youtubei/v1/browse?alt=json&key=$YTM_KEY"
        log("POST $url with browseId $browseId (AuthUser: $authUser)")
        val request = Request.Builder().url(url)
            .header("Cookie", cookie)
            .header("Origin", "https://music.youtube.com")
            .header("X-Origin", "https://music.youtube.com")
            .header("Authorization", auth)
            .header("X-Goog-AuthUser", authUser)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Content-Type", "application/json")
            .post(body).build()
        
        return try {
            executeJson(request)
        } catch (error: Throwable) {
            if (browseId == "FEmusic_liked_playlists") {
                log("FEmusic_liked_playlists failed: ${error.message}; retrying with fallback...")
                return innertubeBrowse("FEmusic_library_corpus_track_playlists")
            }
            throw error
        }
    }

    private fun addYouTubeMusicPlaylistTracks(playlistId: String, videoIds: List<String>) {
        val cookie = credentials.get(YTM_COOKIE)?.takeIf(String::isNotBlank) ?: error("Choose a YouTube Music cookies file first")
        val version = webRemixVersion()
        val auth = youtubeAuthorization(cookie)
        val authUser = credentials.get(YTM_AUTH_USER) ?: "0"
        val body = buildJsonObject {
            put("playlistId", playlistId.removePrefix("VL"))
            put("actions", JsonArray(videoIds.map { id ->
                buildJsonObject {
                    put("action", "ACTION_ADD_VIDEO")
                    put("addedVideoId", id)
                }
            }))
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", version)
                    put("hl", "en")
                })
                put("user", buildJsonObject {})
            })
        }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())

        val url = "https://music.youtube.com/youtubei/v1/browse/edit_playlist?alt=json&key=$YTM_KEY"
        log("POST $url for playlist $playlistId (AuthUser: $authUser)")
        val request = Request.Builder().url(url)
            .header("Cookie", cookie)
            .header("Origin", "https://music.youtube.com")
            .header("X-Origin", "https://music.youtube.com")
            .header("Authorization", auth)
            .header("X-Goog-AuthUser", authUser)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Content-Type", "application/json")
            .post(body)
            .build()
        executeJson(request)
    }

    private fun webRemixVersion(): String =
        "1.${LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE)}.01.00"

    private fun lastFmCall(params: Map<String, String>, secret: String): JsonObject {
        val signature = md5(params.toSortedMap().entries.joinToString("") { it.key + it.value } + secret)
        val form = FormBody.Builder().apply { params.forEach(::add); add("api_sig", signature); add("format", "json") }.build()
        return executeJson(Request.Builder().url("https://ws.audioscrobbler.com/2.0/").post(form).build()).jsonObject
    }

    private fun getJson(url: String) = executeJson(Request.Builder().url(url).build())
    private fun executeJson(request: Request): JsonElement = http.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            log("Request failed: ${response.code} ${response.message}\nURL: ${request.url}\nResponse: $body")
        }
        check(response.isSuccessful) { "HTTP ${response.code}: ${body.take(180)}" }

        val cookieHeader = request.header("Cookie")
        if (cookieHeader != null) {
            persistRotatedCookies(cookieHeader, response.headers("Set-Cookie"))
        }

        json.parseToJsonElement(body)
    }

    private fun persistRotatedCookies(requestCookies: String, setCookieHeaders: List<String>) {
        if (setCookieHeaders.isEmpty()) return
        runCatching {
            val merged = mergeSetCookies(requestCookies, setCookieHeaders)
            if (merged != requestCookies && authCookieValue(merged) != null) {
                credentials.put(YTM_COOKIE, merged)
            }
        }
    }

    private suspend fun predictBpm(file: Path): Float = runInterruptible {
        val process = ProcessBuilder("ffmpeg", "-v", "error", "-i", file.toString(), "-t", "180", "-ac", "1", "-ar", "11025", "-f", "s16le", "-").start()
        try {
            val bytes = process.inputStream.readBytes()
            val error = process.errorStream.bufferedReader().readText()
            check(process.waitFor() == 0 && bytes.size > 22_050) { error.ifBlank { "ffmpeg could not decode this file" } }
            val samples = ShortArray(bytes.size / 2) { index ->
                val offset = index * 2
                ((bytes[offset + 1].toInt() shl 8) or (bytes[offset].toInt() and 0xff)).toShort()
            }
            val result = com.tanos.inami.playback.analysis.SharedTempoAnalyzer.analyzePcm16(
                samples = samples,
                sampleRate = 11_025,
                channels = 1,
            )
            check(result.dominantBpm > 0f) { "No beat could be detected in this song" }
            result.dominantBpm
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }

    private fun openBrowser(url: String) { check(Desktop.isDesktopSupported()) { "No desktop browser integration is available" }; Desktop.getDesktop().browse(URI(url)) }

    private companion object {
        const val YTM_COOKIE = "youtube-music-cookie"
        const val YTM_AUTH_USER = "youtube-music-auth-user"
        const val LASTFM_SESSION = "lastfm-session"
        const val LASTFM_USER = "lastfm-user"
        const val PROFILE_CACHE = "profile-json"
        const val LIBRARY_CACHE = "library-json"
        const val LIBRARY_UPDATED_AT = "library-updated-at"
        const val TRACKS_CACHE_PREFIX = "tracks-"
        const val YTM_KEY = "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
        const val DESKTOP_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
    }

    private fun cacheLibrary(library: YouTubeMusicLibrary) {
        runCatching {
            Files.writeString(cacheDir.resolve(LIBRARY_CACHE), json.encodeToString(library))
            ytmCache.putLong(LIBRARY_UPDATED_AT, System.currentTimeMillis())
            ytmCache.flush()
        }
    }

    private fun cachedLibrary(): YouTubeMusicLibrary? = runCatching {
        val path = cacheDir.resolve(LIBRARY_CACHE)
        if (!path.exists()) return@runCatching null
        json.decodeFromString<YouTubeMusicLibrary>(Files.readString(path))
    }.getOrNull()

    private fun cachePlaylistTracks(id: String, tracks: List<RemoteTrack>) {
        runCatching {
            Files.writeString(cacheDir.resolve(TRACKS_CACHE_PREFIX + id), json.encodeToString(tracks))
        }
    }

    private fun cachedPlaylistTracks(id: String): List<RemoteTrack>? = runCatching {
        val path = cacheDir.resolve(TRACKS_CACHE_PREFIX + id)
        if (!path.exists()) return@runCatching null
        json.decodeFromString<List<RemoteTrack>>(Files.readString(path))
    }.getOrNull()
}

@Serializable private data class BackupPlaylist(val name: String, val songIds: List<Long>)
@Serializable private data class BackupPayload(
    val settings: AppSettings,
    val playlists: List<BackupPlaylist>,
    val playEvents: List<PlayEventEntity> = emptyList(),
    val metadata: List<MetadataCacheEntity> = emptyList(),
)
@Serializable private data class BackupEnvelope(val version: Int, val checksum: String, val payload: BackupPayload)

private fun AppSettings.sanitizedForBackup() = copy(
    downloadTreeUri = null,
    soulseekUsername = "",
    ytDlpVersion = null,
    ytDlpUpdatedAtMs = null,
    customMetadataProviders = emptyList(),
)
private fun parseCookieFile(raw: String): String {
    val jsonCookie = runCatching { Json.parseToJsonElement(raw) as? JsonArray }.getOrNull()?.mapNotNull { item ->
        val obj = item as? JsonObject ?: return@mapNotNull null
        val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val value = obj["value"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        "$name=$value"
    }
    if (!jsonCookie.isNullOrEmpty()) return jsonCookie.joinToString("; ")
    return raw.lineSequence().map(String::trim).filter { it.isNotBlank() && (!it.startsWith('#') || it.startsWith("#HttpOnly_")) }.mapNotNull { line ->
        val actualLine = line.removePrefix("#HttpOnly_").trimStart()
        val fields = actualLine.split('\t')
        if (fields.size >= 7 && fields[0].contains("youtube.com")) "${fields[5]}=${fields[6]}" else null
    }.joinToString("; ").ifBlank { raw.lineSequence().firstOrNull { '=' in it && (!it.startsWith('#') || it.startsWith("#HttpOnly_")) }?.trim().orEmpty() }
}
private fun canonical(value: String): String = value.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
private fun JsonObject.stringValue(key: String): String = get(key)?.jsonPrimitive?.contentOrNull.orEmpty()
private fun JsonObject.objectText(key: String): String = (get(key) as? JsonObject)?.stringValue("#text")
    ?: stringValue(key)
private fun JsonObject.imageUrl(): String? = (get("image") as? JsonArray)
    ?.mapNotNull { (it as? JsonObject)?.stringValue("#text")?.takeIf(String::isNotBlank) }
    ?.lastOrNull()
private fun syncKeyMatches(
    key: String,
    candidates: Set<String>,
    method: com.tanos.inami.model.CrossSyncMethod,
): Boolean {
    if (key in candidates) return true
    if (method == com.tanos.inami.model.CrossSyncMethod.METHOD_A) return false
    val wanted = key.split(' ').filter(String::isNotBlank).toSet()
    if (wanted.isEmpty()) return false
    return candidates.any { candidate ->
        val actual = candidate.split(' ').filter(String::isNotBlank).toSet()
        val union = wanted union actual
        union.isNotEmpty() && (wanted intersect actual).size.toFloat() / union.size >= 0.72f
    }
}
private fun youtubeAuthorization(cookie: String): String {
    val values = cookie.split(';').mapNotNull { part ->
        val pieces = part.trim().split('=', limit = 2)
        if (pieces.size == 2) pieces[0] to pieces[1] else null
    }.toMap()
    val sapisid = values["__Secure-3PAPISID"] ?: values["SAPISID"] ?: error("YouTube Music SAPISID cookie is missing")
    val timestamp = Instant.now().epochSecond
    val digest = MessageDigest.getInstance("SHA-1")
        .digest("$timestamp $sapisid https://music.youtube.com".toByteArray())
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    return "SAPISIDHASH ${timestamp}_$digest"
}
internal fun durationsMatch(localMs: Long, referenceMs: Long): Boolean =
    localMs > 0L && referenceMs > 0L && kotlin.math.abs(localMs - referenceMs) <= maxOf(5_000L, referenceMs / 20L)
private fun enc(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8)
private fun md5(value: String) = MessageDigest.getInstance("MD5").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
private fun sha256(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
private fun uniqueFile(folder: Path, name: String): Path {
    Files.createDirectories(folder)
    val stem = name.substringBeforeLast('.'); val ext = ".${name.substringAfterLast('.')}"
    var result = folder.resolve(name); var i = 2
    while (result.exists()) result = folder.resolve("$stem-$i$ext").also { i++ }
    return result
}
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
private fun cookiePairs(header: String): List<Pair<String, String>> =
    header.split(';').mapNotNull { part ->
        val name = part.substringBefore('=', "").trim()
        val value = part.substringAfter('=', "").trim()
        if (name.isBlank() || value.isBlank()) null else name to value
    }
fun authCookieValue(header: String): String? {
    val cookies = cookiePairs(header).associate { it.first to it.second }
    return cookies["__Secure-3PAPISID"] ?: cookies["SAPISID"]
}
private fun redact(value: String): String = value
    .replace(Regex("(?i)(password|cookie|token|session|api[_-]?key|authorization)([=: ]+)([^\\s,;]+)"), "$1$2<redacted>")
    .replace(Regex("(?i)(SAPISID|SID|HSID|SSID)=[^;\\s]+"), "$1=<redacted>")
private fun Throwable.safeMessage(): String = redact(message?.lineSequence()?.firstOrNull()?.take(300) ?: this::class.simpleName.orEmpty())
