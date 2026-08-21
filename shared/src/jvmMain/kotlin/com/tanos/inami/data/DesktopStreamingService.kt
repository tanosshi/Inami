package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadFailureKind
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadPhase
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.StreamDeliveryMethod
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.model.applyMinimalQuickFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Duration
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap

import java.util.prefs.Preferences
import kotlin.io.path.absolutePathString
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

private data class RemoteSearchResults(
    val tracks: List<RemoteTrack>,
    val artists: List<RemoteArtist>,
)

private fun String?.normalizedArtworkUrl(): String? = this
    ?.trim()
    ?.takeIf(String::isNotEmpty)
    ?.let { value ->
        when {
            value.startsWith("//") -> "https:$value"
            value.startsWith("http://") -> "https://${value.removePrefix("http://")}"
            else -> value
        }
    }

class DesktopStreamingService(
    private val dataDirectory: Path,
    private val preferences: Preferences,
    settings: Flow<AppSettings>? = null,
) : com.tanos.inami.data.StreamingService {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val credentials = WindowsCredentialStore(preferences.node("credentials"))
    private val soulseek = DesktopSoulseekClient()
    private val searchMutable = MutableStateFlow(RemoteSearchState())
    private val engineMutable = MutableStateFlow(detectEngine())
    private val soulseekMutable = MutableStateFlow(
        SoulseekConnectionState(username = credentials.get(SOULSEEK_USER)?.takeIf(String::isNotBlank)),
    )
    private val downloadsMutable = MutableStateFlow<List<DesktopDownloadItem>>(emptyList())
    private val downloadJobs = ConcurrentHashMap<String, Job>()
    private val downloadSettings = ConcurrentHashMap<String, AppSettings>()
    private val downloadPreferences = preferences.node("downloads")
    private val permitLock = Any()
    private var activeDownloads = 0
    private var searchJob: Job? = null
    private var engineJob: Job? = null
    @Volatile private var offlineMode = false

    override val searchState: StateFlow<RemoteSearchState> = searchMutable.asStateFlow()
    override val engineState: StateFlow<StreamingEngineState> = engineMutable.asStateFlow()
    override val soulseekState: StateFlow<SoulseekConnectionState> = soulseekMutable.asStateFlow()
    override val downloads: StateFlow<List<DesktopDownloadItem>> = downloadsMutable.asStateFlow()

    init {
        dataDirectory.createDirectories()
        DesktopNewPipe.ensureInitialized(client)
        restoreInterruptedDownloads()
        if (settings != null) scope.launch {
            settings.map { it.networking.offlineMode }.distinctUntilChanged().collectLatest { offline ->
                offlineMode = offline
                if (offline) {
                    cancelSearch()
                    downloadJobs.keys.toList().forEach(::pauseDownload)
                }
            }
        }
    }

    override fun search(query: String, scope: RemoteSearchScope, settings: AppSettings) {
        searchJob?.cancel()
        val clean = query.trim()
        if (clean.isEmpty()) {
            searchMutable.value = RemoteSearchState(scope = scope)
            return
        }
        searchMutable.value = RemoteSearchState(clean, scope, searching = true)
        searchJob = this.scope.launch {
            delay(220)
            val result = runCatching { searchNow(clean, scope, settings) }
            searchMutable.value = result.fold(
                onSuccess = { found -> RemoteSearchState(clean, scope, found.tracks, found.artists, message = if (found.tracks.isEmpty() && found.artists.isEmpty()) "No online results" else null) },
                onFailure = { error ->
                    RemoteSearchState(clean, scope, message = error.userMessage("Online search failed"))
                },
            )
        }
    }

    override fun cancelSearch() {
        searchJob?.cancel()
        searchMutable.update { it.copy(searching = false) }
    }

    override suspend fun findMissingAlbumSongs(
        artist: String,
        album: String,
        localTitles: Set<String>,
    ): Result<List<CatalogTrack>> = runCatching {
        check(!offlineMode) { "Offline mode is enabled" }
        val term = java.net.URLEncoder.encode("$artist $album", Charsets.UTF_8)
        val searchRequest = okhttp3.Request.Builder().url("https://itunes.apple.com/search?term=$term&entity=album&limit=10").build()
        val albums = client.newCall(searchRequest).execute().use { response ->
            check(response.isSuccessful) { "iTunes album search HTTP ${response.code}" }
            Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject["results"] as? JsonArray
        }.orEmpty().mapNotNull { it as? JsonObject }
        val match = albums.maxByOrNull { candidate ->
            searchSimilarity(album, candidate["collectionName"]?.jsonPrimitive?.contentOrNull.orEmpty()) * 0.7 +
                searchSimilarity(artist, candidate["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty()) * 0.3
        } ?: error("Album was not found in the online catalogue")
        val collectionId = match["collectionId"]?.jsonPrimitive?.contentOrNull ?: error("Catalogue album has no identifier")
        val lookupRequest = okhttp3.Request.Builder().url("https://itunes.apple.com/lookup?id=$collectionId&entity=song").build()
        val tracks = client.newCall(lookupRequest).execute().use { response ->
            check(response.isSuccessful) { "iTunes album lookup HTTP ${response.code}" }
            Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject["results"] as? JsonArray
        }.orEmpty().mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            if (obj["wrapperType"]?.jsonPrimitive?.contentOrNull != "track") return@mapNotNull null
            val title = obj["trackName"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            CatalogTrack(
                title = title,
                artist = obj["artistName"]?.jsonPrimitive?.contentOrNull ?: artist,
                trackNumber = obj["trackNumber"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
            )
        }
        tracks.filter { remote -> localTitles.none { searchSimilarity(it, remote.title) >= 0.82 } }
            .distinctBy { it.title.lowercase() }
            .sortedBy { it.trackNumber }
    }

    private suspend fun searchNow(
        query: String,
        scope: RemoteSearchScope,
        settings: AppSettings,
    ): RemoteSearchResults {
        check(!settings.networking.offlineMode) { "Offline mode is enabled" }
        val sources = when (scope) {
            RemoteSearchScope.YOUTUBE -> listOf(StreamSource.NEWPIPE)
            RemoteSearchScope.SOUNDCLOUD -> listOf(StreamSource.SOUNDCLOUD)
            RemoteSearchScope.SOULSEEK -> listOf(StreamSource.SOULSEEK)
            RemoteSearchScope.ALL -> buildList {
                if (settings.streamingEnabled) add(StreamSource.NEWPIPE)
                if (settings.soundCloudSearchEnabled) add(StreamSource.SOUNDCLOUD)
                if (settings.soulseekSearchEnabled) add(StreamSource.SOULSEEK)
            }
        }
        val results = mutableListOf<RemoteTrack>()
        val failures = mutableListOf<String>()
        sources.forEach { source ->
            val found = runCatching {
                when (source) {
                    StreamSource.NEWPIPE, StreamSource.YT_DLP -> searchNewPipe(query, 30)
                    StreamSource.SOUNDCLOUD -> searchNewPipe(query, 30, ServiceList.SoundCloud)
                    StreamSource.SOULSEEK -> searchSoulseek(query, 30)
                }
            }.onFailure { failures += "${source.name}: ${it.message.orEmpty()}" }.getOrDefault(emptyList())
            results += found
        }
        if (results.isEmpty() && failures.isNotEmpty()) error(failures.joinToString("\n"))
        val tracks = results
            .asSequence()
            .mapNotNull { it.applyMinimalQuickFilter(settings.minimalQuickFilterEnabled) }
            .filter { !settings.ensureYouTubeMusicResults || it.backend != StreamSource.NEWPIPE || it.durationMs >= 30_000L }
            .sortedByDescending { scoreSearchResult(it, query, settings.strictYouTubeSearchEnabled) }
            .distinctBy { "${it.backend}:${it.sourceId}" }
            .take(80)
            .toList()
            .let { candidates ->
                if (settings.autoEnrichEnabled) candidates.map { enrichRemoteTrack(it, settings) } else candidates
            }
        val artists = if (scope == RemoteSearchScope.ALL && settings.deezerArtistSearchEnabled) {
            runCatching { searchDeezerArtists(query) }.onFailure { failures += "Deezer: ${it.message.orEmpty()}" }.getOrDefault(emptyList())
        } else emptyList()
        return RemoteSearchResults(tracks, artists)
    }

    private fun searchDeezerArtists(query: String): List<RemoteArtist> {
        val request = okhttp3.Request.Builder().url("https://api.deezer.com/search/artist?q=${java.net.URLEncoder.encode(query, Charsets.UTF_8)}&limit=20").build()
        val root = client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
        }
        return (root["data"] as? JsonArray).orEmpty().mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            RemoteArtist(
                sourceId = obj["id"]?.jsonPrimitive?.contentOrNull ?: name,
                name = name,
                imageUrl = obj["picture_xl"]?.jsonPrimitive?.contentOrNull ?: obj["picture_medium"]?.jsonPrimitive?.contentOrNull,
            )
        }
    }

    private suspend fun searchNewPipe(
        query: String,
        limit: Int,
        service: StreamingService = ServiceList.YouTube,
    ): List<RemoteTrack> = withContext(Dispatchers.IO) {
        runInterruptible {
            DesktopNewPipe.ensureInitialized(client)
            val extractor = service.getSearchExtractor(query)
            extractor.fetchPage()
            extractor.initialPage.items.asSequence()
                .filterIsInstance<StreamInfoItem>()
                .filter { it.infoType == InfoItem.InfoType.STREAM }
                .take(limit)
                .map { item ->
                    val source = if (service == ServiceList.SoundCloud) StreamSource.SOUNDCLOUD else StreamSource.NEWPIPE
                    val videoId = item.url.youtubeId()
                    val thumb = item.thumbnails.maxByOrNull { it.width }?.url
                        ?: item.thumbnails.firstOrNull()?.url
                        ?: videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
                    RemoteTrack(
                        sourceId = item.url.sourceId(),
                        sourceUrl = item.url,
                        title = item.name.orEmpty().unescapeHtml(),
                        artist = item.uploaderName?.unescapeHtml(),
                        durationMs = item.duration.takeIf { it > 0 }?.times(1000L) ?: 0L,
                        thumbnailUrl = thumb.normalizedArtworkUrl(),
                        backend = source,
                        youtubeInfo = if (source == StreamSource.NEWPIPE) {
                            YouTubeMusicResultInfo(resultType = "song", category = "Music", videoId = videoId)
                        } else null,
                    )
                }
                .toList()
        }
    }

    private suspend fun searchSoulseek(query: String, limit: Int): List<RemoteTrack> = withContext(Dispatchers.IO) {
        val username = credentials.get(SOULSEEK_USER) ?: error("Connect a Soulseek account in Settings")
        val password = credentials.get(SOULSEEK_PASSWORD) ?: error("Connect a Soulseek account in Settings")
        soulseek.search(username, password, query, limit).items.map { item ->
            RemoteTrack(
                sourceId = "${item.username}:${item.fileName}:${item.sizeBytes}",
                sourceUrl = "soulseek://${item.username}/${item.fileName.replace('\\', '/')}",
                title = item.fileName.substringAfterLast('\\').substringAfterLast('/').substringBeforeLast('.'),
                artist = item.username,
                durationMs = item.durationSeconds?.times(1000L) ?: 0L,
                backend = StreamSource.SOULSEEK,
                soulseekItem = item,
            )
        }
    }

    private suspend fun enrichRemoteTrack(track: RemoteTrack, settings: AppSettings): RemoteTrack = withContext(Dispatchers.IO) {
        if (!settings.autoEnrichEnabled) return@withContext track
        runCatching {
            val cleanTitle = track.title
                .replace(Regex("""(?i)\s*[\(\[\{]?(?:official\s*(?:video|audio|music\s*video|lyric\s*video|visualizer|hd|4k)?|lyrics|audio|mv|remastered)[\)\]\}]?"""), "")
                .trim()
            val (cleanArtist, pureTitle) = if (" - " in cleanTitle && (track.artist.isNullOrBlank() || track.artist.contains("VEVO", true) || track.artist.contains("Topic", true))) {
                val parts = cleanTitle.split(" - ", limit = 2)
                parts[0].trim() to parts[1].trim()
            } else {
                (track.artist.orEmpty().removeSuffix(" - Topic").removeSuffix("VEVO").trim()) to cleanTitle
            }
            val cleanedTrack = track.copy(
                title = pureTitle.ifBlank { track.title },
                artist = cleanArtist.ifBlank { track.artist },
            )

            val query = java.net.URLEncoder.encode("$cleanArtist $pureTitle", Charsets.UTF_8)
            val itunesRequest = okhttp3.Request.Builder()
                .url("https://itunes.apple.com/search?term=$query&entity=song&limit=5")
                .build()
            val response = client.newCall(itunesRequest).execute()
            if (response.isSuccessful) {
                val body = response.body?.string().orEmpty()
                val jsonArr = (json.parseToJsonElement(body).jsonObject["results"] as? JsonArray)?.mapNotNull { it as? JsonObject }
                val best = jsonArr?.maxByOrNull { item ->
                    val itunesTitle = item["trackName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val itunesArtist = item["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    searchSimilarity(pureTitle, itunesTitle) * 0.65 + searchSimilarity(cleanArtist, itunesArtist) * 0.35
                }
                if (best != null) {
                    val itunesTitle = best["trackName"]?.jsonPrimitive?.contentOrNull
                    val itunesArtist = best["artistName"]?.jsonPrimitive?.contentOrNull
                    val itunesAlbum = best["collectionName"]?.jsonPrimitive?.contentOrNull
                    val itunesCover = best["artworkUrl100"]?.jsonPrimitive?.contentOrNull?.replace("100x100", "1000x1000")
                    return@runCatching track.copy(
                        title = itunesTitle ?: track.title,
                        artist = itunesArtist ?: track.artist,
                        album = itunesAlbum ?: track.album,
                        thumbnailUrl = (itunesCover ?: track.thumbnailUrl).normalizedArtworkUrl(),
                    )
                }
            }
            cleanedTrack
        }.getOrDefault(
            track.copy(title = track.title.replace(Regex("""(?i)\s*[\[(].*?(?:official|lyrics|audio|video).*?[\])]"""), "").trim()),
        )
    }

    override suspend fun resolve(track: RemoteTrack, settings: AppSettings): Result<MediaItemSpec> = withContext(Dispatchers.IO) {
        runCatching {
            check(!settings.networking.offlineMode) { "Offline mode is enabled" }
            val enriched = enrichRemoteTrack(track, settings)
            val stream = when (track.backend) {
                StreamSource.NEWPIPE -> resolveNewPipe(track, ServiceList.YouTube)
                StreamSource.SOUNDCLOUD -> resolveNewPipe(track, ServiceList.SoundCloud)
                StreamSource.YT_DLP -> resolveYtDlp(track, settings)
                StreamSource.SOULSEEK -> resolveSoulseek(track)
            }
            MediaItemSpec(
                id = "${track.backend}:${track.sourceId}",
                uri = stream.url,
                title = enriched.title.ifBlank { stream.title ?: track.title },
                artist = enriched.artist?.ifBlank { null } ?: stream.artist ?: track.artist.orEmpty(),
                album = enriched.album.orEmpty().ifBlank { track.album.orEmpty() },
                artworkUri = (enriched.thumbnailUrl ?: stream.thumbnailUrl ?: track.thumbnailUrl).normalizedArtworkUrl(),
                source = SongSource.STREAM,
                httpHeaders = stream.httpHeaders,
                mimeType = stream.mimeType,
                deliveryMethod = stream.deliveryMethod,
                sourceUrl = track.sourceUrl,
                sourceBackend = stream.backend.name,
                durationMs = stream.durationMs?.takeIf { it > 0 } ?: track.durationMs,
            )
        }
    }

    private suspend fun resolveNewPipe(track: RemoteTrack, service: StreamingService): StreamResult = withContext(Dispatchers.IO) {
        runInterruptible {
            DesktopNewPipe.ensureInitialized(client)
            val info = StreamInfo.getInfo(service, track.sourceUrl)
            val best = info.audioStreams.mapNotNull(::audioCandidate).maxWithOrNull(
                compareBy<AudioCandidate>({ it.lossless }, { it.bitrate ?: 0 }),
            ) ?: error("No playable audio stream")
            val videoId = track.sourceUrl.youtubeId()
            val thumb = info.thumbnails.maxByOrNull { it.width }?.url
                ?: info.thumbnails.firstOrNull()?.url
                ?: track.thumbnailUrl
                ?: videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
            StreamResult(
                url = best.url,
                mimeType = best.mimeType,
                deliveryMethod = best.delivery,
                bitrateKbps = best.bitrate,
                isLossless = best.lossless,
                httpHeaders = mapOf("User-Agent" to DESKTOP_USER_AGENT),
                expiresAtMillis = expiryFromUrl(best.url),
                backend = track.backend,
                artist = info.uploaderName?.unescapeHtml(),
                title = info.name?.unescapeHtml(),
                durationMs = info.duration.takeIf { it > 0 }?.times(1000L),
                thumbnailUrl = thumb.normalizedArtworkUrl(),
            )
        }
    }

    private suspend fun resolveYtDlp(track: RemoteTrack, settings: AppSettings): StreamResult {
        val result = runYtDlp(
            listOf("--dump-single-json", "--no-playlist", "-f", "bestaudio") +
                parseYtDlpArguments(settings.ytDlpCustomArguments) + track.sourceUrl,
        )
        val objectValue = json.parseToJsonElement(result).jsonObject
        val url = objectValue.string("url") ?: error("yt-dlp returned no stream URL")
        return StreamResult(
            url = url,
            mimeType = objectValue.string("ext"),
            bitrateKbps = objectValue.double("abr")?.toInt(),
            isLossless = objectValue.string("acodec")?.contains("flac", true) == true,
            httpHeaders = mapOf("User-Agent" to DESKTOP_USER_AGENT),
            expiresAtMillis = expiryFromUrl(url),
            backend = StreamSource.YT_DLP,
            artist = objectValue.string("artist") ?: objectValue.string("uploader"),
        )
    }

    private suspend fun resolveSoulseek(track: RemoteTrack): StreamResult {
        val item = track.soulseekItem ?: error("Soulseek transfer metadata is missing")
        val user = credentials.get(SOULSEEK_USER) ?: error("Connect a Soulseek account in Settings")
        val pass = credentials.get(SOULSEEK_PASSWORD) ?: error("Connect a Soulseek account in Settings")
        val cache = dataDirectory.resolve("stream-cache").also(Path::createDirectories)
        val target = cache.resolve(safeFileName(item.fileName.substringAfterLast('\\').substringAfterLast('/'))).toFile()
        val result = soulseek.download(user, pass, item, target) { _, _ -> }
        check(result.ok) { result.message ?: "Soulseek transfer failed" }
        return StreamResult(target.toURI().toString(), backend = StreamSource.SOULSEEK, isLossless = target.extension.equals("flac", true))
    }

    override fun updateEngine() {
        if (offlineMode) {
            engineMutable.value = engineMutable.value.copy(status = "Offline mode is enabled")
            return
        }
        if (engineJob?.isActive == true) return
        engineJob = scope.launch {
            engineMutable.value = engineMutable.value.copy(updating = true, status = "Downloading yt-dlp…")
            val result = runCatching {
                dataDirectory.createDirectories()
                val target = bundledEnginePath()
                val temp = target.resolveSibling("${target.name}.download")
                val request = HttpRequest.newBuilder(YT_DLP_DOWNLOAD_URI)
                    .timeout(Duration.ofMinutes(5))
                    .header("User-Agent", DESKTOP_USER_AGENT)
                    .build()
                val response = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.ALWAYS).build()
                    .send(request, HttpResponse.BodyHandlers.ofFile(temp))
                check(response.statusCode() in 200..299) { "Download failed with HTTP ${response.statusCode()}" }
                check(Files.size(temp) > 1_000_000L) { "Downloaded engine is incomplete" }
                val backup = target.resolveSibling("${target.name}.backup")
                if (target.exists()) Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING)
                try {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                    val version = runYtDlp(listOf("--version"), target).lineSequence().first().trim()
                    Files.deleteIfExists(backup)
                    StreamingEngineState(true, version, status = "yt-dlp $version")
                } catch (error: Throwable) {
                    Files.deleteIfExists(temp)
                    if (backup.exists()) Files.move(backup, target, StandardCopyOption.REPLACE_EXISTING)
                    throw error
                }
            }
            engineMutable.value = result.getOrElse { error ->
                detectEngine().copy(status = error.userMessage("yt-dlp update failed"))
            }
        }
    }

    override fun loginSoulseek(username: String, password: String) {
        if (soulseekMutable.value.connecting) return
        soulseekMutable.value = SoulseekConnectionState(connecting = true, status = "Connecting…")
        scope.launch {
            val result = runCatching { soulseek.login(username.trim(), password) }
            soulseekMutable.value = result.fold(
                onSuccess = { login ->
                    credentials.put(SOULSEEK_USER, username.trim())
                    credentials.put(SOULSEEK_PASSWORD, password)
                    SoulseekConnectionState(username.trim(), status = login.serverMessage.ifBlank { "Connected" })
                },
                onFailure = { SoulseekConnectionState(status = it.userMessage("Soulseek login failed")) },
            )
        }
    }

    override fun logoutSoulseek() {
        credentials.remove(SOULSEEK_USER, SOULSEEK_PASSWORD)
        soulseekMutable.value = SoulseekConnectionState(status = "Signed out")
    }

    override fun download(track: RemoteTrack, format: DownloadFormat, settings: AppSettings) {
        if (settings.networking.offlineMode || offlineMode) {
            val id = UUID.randomUUID().toString()
            downloadsMutable.update { it + DesktopDownloadItem(id, track, format, DownloadState.Failed("Offline mode is enabled", DownloadFailureKind.NETWORK)) }
            return
        }
        val id = UUID.randomUUID().toString()
        val item = DesktopDownloadItem(id, track, format, DownloadState.Queued)
        downloadsMutable.update { it + item }
        downloadSettings[id] = settings
        startDownload(item, settings)
    }

    private fun startDownload(item: DesktopDownloadItem, settings: AppSettings) {
        downloadJobs[item.id]?.cancel()
        downloadJobs[item.id] = scope.launch {
            var permit = false
            val result = runCatching {
                while (!permit) {
                    permit = synchronized(permitLock) {
                        if (activeDownloads < settings.maxConcurrentDownloads.coerceIn(1, 8)) {
                            activeDownloads++
                            true
                        } else false
                    }
                    if (!permit) {
                        updateDownload(item.id, DownloadState.Queued)
                        delay(200L)
                    }
                }
                updateDownload(item.id, DownloadState.Running(0f, 0, "Preparing", DownloadPhase.PREPARING))
                val folder = settings.downloadTreeUri?.let(Path::of) ?: error("Choose a download folder first")
                folder.createDirectories()
                check(Files.isWritable(folder)) { "Download folder is not writable" }
                val selectedTrack = if (
                    settings.streamLikeDownloadSource == StreamLikeDownloadSource.SOULSEEK &&
                    item.track.backend != StreamSource.SOULSEEK
                ) {
                    searchSoulseek("${item.track.artist.orEmpty()} ${item.track.title}".trim(), 5).firstOrNull()
                        ?: error("No matching Soulseek result was found")
                } else item.track
                val tempFolder = dataDirectory.resolve("download-temp").resolve(item.id).also(Path::createDirectories)
                if (selectedTrack.backend == StreamSource.SOULSEEK) {
                    val source = selectedTrack.soulseekItem ?: error("Soulseek transfer metadata is missing")
                    val user = credentials.get(SOULSEEK_USER) ?: error("Connect a Soulseek account first")
                    val pass = credentials.get(SOULSEEK_PASSWORD) ?: error("Connect a Soulseek account first")
                    val fileName = safeFileName(source.fileName.substringAfterLast('\\').substringAfterLast('/'))
                    val temporary = tempFolder.resolve(fileName)
                    val transfer = soulseek.download(user, pass, source, temporary.toFile()) { bytes, total ->
                        val progress = if (total > 0) bytes.toFloat() / total else 0f
                        updateDownload(item.id, DownloadState.Running(progress, 0, "Receiving from ${source.username}", DownloadPhase.DOWNLOADING, bytes, total))
                    }
                    check(transfer.ok) { transfer.message ?: "Soulseek transfer failed" }
                    atomicMove(temporary, uniqueTarget(folder, fileName))
                } else {
                    val targetTemplate = tempFolder.resolve("%(title)s.%(ext)s").absolutePathString()
                    val args = listOf("--newline", "--no-playlist", "-x", "--audio-format", item.format.ytArg, "-o", targetTemplate) +
                        parseYtDlpArguments(settings.ytDlpCustomArguments) + selectedTrack.sourceUrl
                    runYtDlp(args) { line ->
                        val percent = YT_PROGRESS.find(line)?.groupValues?.get(1)?.toFloatOrNull()?.div(100f) ?: return@runYtDlp
                        updateDownload(item.id, DownloadState.Running(percent, 0, line, DownloadPhase.DOWNLOADING))
                    }
                    val completed = Files.list(tempFolder).use { files -> files.filter(Files::isRegularFile).findFirst().orElseThrow { IllegalStateException("yt-dlp produced no audio file") } }
                    atomicMove(completed, uniqueTarget(folder, completed.fileName.toString()))
                }
            }
            updateDownload(
                item.id,
                result.fold(
                    onSuccess = { DownloadState.Completed(it.toUri().toString()) },
                    onFailure = { error ->
                        if (error is CancellationException) DownloadState.Cancelled
                        else DownloadState.Failed(error.userMessage("Download failed"), error.downloadFailureKind())
                    },
                ),
            )
            if (permit) synchronized(permitLock) { activeDownloads = (activeDownloads - 1).coerceAtLeast(0) }
            cleanTempDownload(item.id)
            downloadJobs.remove(item.id)
        }
    }

    override fun pauseDownload(id: String) {
        downloadJobs.remove(id)?.cancel()
        updateDownload(id, DownloadState.Cancelled)
    }

    override fun resumeDownload(id: String, settings: AppSettings) {
        downloadsMutable.value.firstOrNull { it.id == id }?.let { startDownload(it, settings) }
    }

    override fun cancelDownload(id: String) {
        downloadJobs.remove(id)?.cancel()
        updateDownload(id, DownloadState.Cancelled)
    }

    override fun retryDownload(id: String, settings: AppSettings) = resumeDownload(id, settings)

    override fun removeDownload(id: String) {
        downloadJobs.remove(id)?.cancel()
        downloadSettings.remove(id)
        downloadsMutable.update { list -> list.filterNot { it.id == id } }
        runCatching { downloadPreferences.node(id).removeNode(); downloadPreferences.flush() }
        cleanTempDownload(id)
    }

    private fun updateDownload(id: String, state: DownloadState) {
        downloadsMutable.update { list -> list.map { if (it.id == id) it.copy(state = state) else it } }
        downloadsMutable.value.firstOrNull { it.id == id }?.let { persistDownload(it, downloadSettings[id]) }
    }

    private fun restoreInterruptedDownloads() {
        val restored = runCatching {
            downloadPreferences.childrenNames().mapNotNull { id ->
                val encoded = downloadPreferences.node(id).get("item", null) ?: return@mapNotNull null
                val saved = json.decodeFromString<PersistedDownload>(encoded)
                val track = saved.toTrack()
                val settings = AppSettings(
                    downloadTreeUri = saved.folder,
                    ytDlpCustomArguments = saved.ytDlpArguments,
                    maxConcurrentDownloads = saved.maxConcurrent,
                    streamLikeDownloadSource = saved.downloadSource,
                )
                downloadSettings[id] = settings
                cleanTempDownload(id)
                DesktopDownloadItem(id, track, saved.format, DownloadState.Cancelled)
            }
        }.getOrDefault(emptyList())
        downloadsMutable.value = restored
    }

    private fun persistDownload(item: DesktopDownloadItem, settings: AppSettings?) {
        if (item.state is DownloadState.Completed) {
            runCatching { downloadPreferences.node(item.id).removeNode(); downloadPreferences.flush() }
            return
        }
        val saved = PersistedDownload.from(item, settings ?: return)
        runCatching {
            downloadPreferences.node(item.id).put("item", json.encodeToString(saved))
            downloadPreferences.flush()
        }
    }

    private fun atomicMove(source: Path, target: Path): Path {
        return try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(source, target)
        }
    }

    private fun cleanTempDownload(id: String) {
        val root = dataDirectory.resolve("download-temp").toAbsolutePath().normalize()
        val target = root.resolve(id).toAbsolutePath().normalize()
        if (!target.startsWith(root) || !target.exists()) return
        runCatching {
            Files.walk(target).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists) }
        }
    }

    private fun detectEngine(): StreamingEngineState {
        val path = locateYtDlp() ?: return StreamingEngineState(status = "NewPipe ready · yt-dlp is not installed")
        return runCatching {
            val version = runYtDlpBlocking(listOf("--version"), path).lineSequence().first().trim()
            StreamingEngineState(true, version, status = "NewPipe ready · yt-dlp $version")
        }.getOrElse { StreamingEngineState(status = "NewPipe ready · yt-dlp failed validation: ${it.message}") }
    }

    private fun locateYtDlp(): Path? {
        val bundled = bundledEnginePath()
        if (bundled.isRegularFile()) return bundled
        val executable = if (isWindows()) "yt-dlp.exe" else "yt-dlp"
        return System.getenv("PATH").orEmpty().split(File.pathSeparatorChar)
            .asSequence().map { Path.of(it).resolve(executable) }.firstOrNull(Path::isRegularFile)
    }

    private fun bundledEnginePath(): Path = dataDirectory.resolve(if (isWindows()) "yt-dlp.exe" else "yt-dlp")

    private suspend fun runYtDlp(args: List<String>, executable: Path? = null, onLine: (String) -> Unit = {}): String =
        runInterruptible {
            val engine = executable ?: locateYtDlp() ?: error("yt-dlp is not installed; use Update yt-dlp in Settings")
            val process = ProcessBuilder(listOf(engine.absolutePathString()) + args)
                .redirectErrorStream(true)
                .start()
            try {
                val output = buildString {
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { line -> appendLine(line); onLine(line) }
                    }
                }
                check(process.waitFor() == 0) { output.lineSequence().toList().takeLast(8).joinToString("\n") }
                output
            } catch (error: Throwable) {
                process.destroyForcibly()
                throw error
            }
        }

    private fun runYtDlpBlocking(args: List<String>, executable: Path): String {
        val process = ProcessBuilder(listOf(executable.absolutePathString()) + args).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0) { output }
        return output
    }

    override fun close() {
        searchJob?.cancel()
        engineJob?.cancel()
        downloadJobs.values.forEach(Job::cancel)
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
        scope.cancel()
    }

    private companion object {
        const val SOULSEEK_USER = "soulseek-user"
        const val SOULSEEK_PASSWORD = "soulseek-password"
        val YT_DLP_DOWNLOAD_URI: URI = URI("https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe")
        val YT_PROGRESS = Regex("\\[download]\\s+([0-9.]+)%")
    }
}

@Serializable
private data class PersistedDownload(
    val sourceId: String,
    val sourceUrl: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val backend: StreamSource,
    val soulseekUsername: String? = null,
    val soulseekFileName: String? = null,
    val soulseekSizeBytes: Long = 0,
    val soulseekBitrateKbps: Int? = null,
    val soulseekDurationSeconds: Int? = null,
    val soulseekFreeUploadSlot: Boolean = false,
    val format: DownloadFormat,
    val folder: String?,
    val ytDlpArguments: String,
    val maxConcurrent: Int,
    val downloadSource: StreamLikeDownloadSource,
) {
    fun toTrack() = RemoteTrack(
        sourceId = sourceId,
        sourceUrl = sourceUrl,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
        backend = backend,
        soulseekItem = soulseekFileName?.let {
            SoulseekSearchItem(
                username = soulseekUsername.orEmpty(),
                fileName = it,
                sizeBytes = soulseekSizeBytes,
                bitrateKbps = soulseekBitrateKbps,
                durationSeconds = soulseekDurationSeconds,
                freeUploadSlot = soulseekFreeUploadSlot,
            )
        },
    )

    companion object {
        fun from(item: DesktopDownloadItem, settings: AppSettings): PersistedDownload {
            val track = item.track
            val soulseek = track.soulseekItem
            return PersistedDownload(
                sourceId = track.sourceId,
                sourceUrl = track.sourceUrl,
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs,
                thumbnailUrl = track.thumbnailUrl,
                backend = track.backend,
                soulseekUsername = soulseek?.username,
                soulseekFileName = soulseek?.fileName,
                soulseekSizeBytes = soulseek?.sizeBytes ?: 0,
                soulseekBitrateKbps = soulseek?.bitrateKbps,
                soulseekDurationSeconds = soulseek?.durationSeconds,
                soulseekFreeUploadSlot = soulseek?.freeUploadSlot ?: false,
                format = item.format,
                folder = settings.downloadTreeUri,
                ytDlpArguments = settings.ytDlpCustomArguments,
                maxConcurrent = settings.maxConcurrentDownloads,
                downloadSource = settings.streamLikeDownloadSource,
            )
        }
    }
}

private data class AudioCandidate(
    val url: String,
    val mimeType: String?,
    val delivery: StreamDeliveryMethod,
    val bitrate: Int?,
    val lossless: Boolean,
)

private fun audioCandidate(stream: AudioStream): AudioCandidate? {
    val delivery = when (stream.deliveryMethod) {
        DeliveryMethod.PROGRESSIVE_HTTP -> StreamDeliveryMethod.PROGRESSIVE_HTTP
        DeliveryMethod.HLS -> StreamDeliveryMethod.HLS
        else -> return null
    }
    val url = when {
        stream.isUrl -> stream.content
        !stream.manifestUrl.isNullOrBlank() -> stream.manifestUrl
        else -> null
    }?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return null
    return AudioCandidate(
        url,
        stream.format?.mimeType,
        delivery,
        stream.averageBitrate.takeIf { it > 0 },
        stream.format?.name?.contains("flac", true) == true,
    )
}

internal fun parseYtDlpArguments(value: String): List<String> {
    val tokens = mutableListOf<String>()
    val current = StringBuilder()
    var quote: Char? = null
    var escaping = false
    value.forEach { char ->
        when {
            escaping -> { current.append(char); escaping = false }
            char == '\\' && quote == '"' -> escaping = true
            quote != null && char == quote -> quote = null
            quote == null && (char == '\'' || char == '"') -> quote = char
            quote == null && char.isWhitespace() -> if (current.isNotEmpty()) {
                tokens += current.toString(); current.clear()
            }
            else -> current.append(char)
        }
    }
    require(quote == null) { "Unclosed quote in yt-dlp arguments" }
    if (current.isNotEmpty()) tokens += current.toString()
    val forbidden = setOf("--exec", "--exec-before-download", "--output", "-o", "--paths", "-P", "--config-locations")
    require(tokens.none { it.substringBefore('=') in forbidden }) { "File and command options are managed by Inami" }
    require(tokens.none { !it.startsWith('-') && tokens.getOrNull(tokens.indexOf(it) - 1)?.startsWith('-') != true }) {
        "Custom arguments cannot contain another URL"
    }
    return tokens
}

private fun scoreSearchResult(track: RemoteTrack, query: String, strict: Boolean): Int {
    if (!strict) return 0
    val words = query.lowercase().split(Regex("\\s+")).filter(String::isNotBlank)
    val text = "${track.title} ${track.artist.orEmpty()}".lowercase()
    return words.count(text::contains) * 10 + if (track.durationMs in 45_000L..900_000L) 3 else 0
}

private fun searchSimilarity(left: String, right: String): Double {
    val a = left.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().split(' ').filter(String::isNotBlank).toSet()
    val b = right.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().split(' ').filter(String::isNotBlank).toSet()
    return if (a.isEmpty() || b.isEmpty()) 0.0 else (a intersect b).size.toDouble() / (a union b).size
}

private fun String.unescapeHtml(): String {
    if ('&' !in this) return this
    return this
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&ndash;", "–")
        .replace("&mdash;", "—")
        .replace("&#8216;", "‘")
        .replace("&#8217;", "’")
        .replace("&#8220;", "“")
        .replace("&#8221;", "”")
}

private fun String.sourceId(): String = youtubeId() ?: substringBefore('?').trimEnd('/').substringAfterLast('/').ifBlank { this }
private fun String.youtubeId(): String? = when {
    "v=" in this -> substringAfter("v=").substringBefore('&')
    "youtu.be/" in this -> substringAfter("youtu.be/").substringBefore('?').substringBefore('/')
    else -> null
}?.takeIf(String::isNotBlank)

private fun expiryFromUrl(value: String): Long? = runCatching {
    val query = URI(value).rawQuery ?: return@runCatching null
    query.split('&').firstNotNullOfOrNull { pair ->
        val (key, encoded) = pair.split('=', limit = 2).let { it.first() to it.getOrElse(1) { "" } }
        if (key == "expire" || key == "expires") encoded.toLongOrNull()?.let { if (it < 10_000_000_000L) it * 1000L else it } else null
    }
}.getOrNull()

private fun JsonObject.string(name: String): String? = get(name)?.jsonPrimitive?.contentOrNull
private fun JsonObject.double(name: String): Double? = string(name)?.toDoubleOrNull()

private fun Throwable.userMessage(prefix: String): String =
    "$prefix: ${message?.lineSequence()?.firstOrNull()?.take(240) ?: this::class.simpleName.orEmpty()}"

private fun Throwable.downloadFailureKind(): DownloadFailureKind = when {
    message?.contains("space", true) == true -> DownloadFailureKind.STORAGE_FULL
    message?.contains("folder", true) == true || message?.contains("writable", true) == true -> DownloadFailureKind.DESTINATION_PERMISSION
    message?.contains("network", true) == true || message?.contains("HTTP", true) == true -> DownloadFailureKind.NETWORK
    else -> DownloadFailureKind.UNKNOWN
}

private fun uniqueTarget(folder: Path, name: String): Path {
    val base = name.substringBeforeLast('.', name)
    val extension = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
    var target = folder.resolve(name)
    var index = 2
    while (target.exists()) target = folder.resolve("$base ($index)$extension").also { index++ }
    return target
}

private fun safeFileName(value: String): String = value.replace(Regex("[<>:\"/\\\\|?*\\p{Cntrl}]"), "_").trim().ifBlank { "audio" }
private fun isWindows(): Boolean = System.getProperty("os.name").contains("Windows", true)
