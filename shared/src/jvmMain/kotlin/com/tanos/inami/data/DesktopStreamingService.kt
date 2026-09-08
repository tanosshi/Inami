package com.tanos.inami.data

import com.tanos.inami.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService as NewPipeService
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
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.prefs.Preferences
import java.time.Duration
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

private data class RemoteSearchResults(
    val tracks: List<RemoteTrack>,
    val artists: List<RemoteArtist>,
)

private fun String?.normalizedArtworkUrl(): String? {
    if (this == null) return null
    return when {
        contains("itunes.apple.com") -> replace("100x100", "1000x1000")
        contains("dzcdn.net") -> replace("50x50", "500x500").replace("100x100", "500x500")
        startsWith("http://") -> "https://${removePrefix("http://")}"
        else -> this
    }
}

class DesktopStreamingService(
    private val dataDirectory: Path,
    private val preferences: Preferences,
    private val client: OkHttpClient,
    private val scope: CoroutineScope,
    private val json: Json,
    private val lyricsRepository: LyricsRepository? = null,
    settingsFlow: Flow<AppSettings>? = null,
    private val artistSearchService: com.tanos.inami.network.ArtistSearchService =
        com.tanos.inami.network.deezer.SharedDeezerArtistSearchService(client),
    private val ytmCookieProvider: (() -> String?)? = null,
    private val ytmSetCookieConsumer: ((requestCookies: String, setCookieHeaders: List<String>) -> Unit)? = null,
    private val playbackLogger: ((String) -> Unit)? = null,
) : StreamingService {

    private val credentials = WindowsCredentialStore(preferences)
    private val soulseek = DesktopSoulseekClient()

    private val searchMutable = MutableStateFlow(RemoteSearchState())
    private val engineMutable = MutableStateFlow(StreamingEngineState())
    private val soulseekMutable = MutableStateFlow(SoulseekConnectionState())
    private val downloadsMutable = MutableStateFlow<List<DesktopDownloadItem>>(emptyList())
    private val downloadJobs = ConcurrentHashMap<String, Job>()
    private val downloadSettings = ConcurrentHashMap<String, AppSettings>()
    private val downloadPreferences = preferences.node("downloads")

    private val permitLock = Any()
    private var activeDownloads = 0
    private var searchJob: Job? = null
    private var engineJob: Job? = null
    private var offlineMode = false
    private var lastResolveLogMs = 0L

    private fun plog(message: String) {
        val ts = java.time.Instant.now().toString()
        val line = "[$ts] [Streaming] $message"
        println(line)
        runCatching { playbackLogger?.invoke(line) }
    }

    override val searchState: StateFlow<RemoteSearchState> = searchMutable.asStateFlow()
    override val engineState: StateFlow<StreamingEngineState> = engineMutable.asStateFlow()
    override val soulseekState: StateFlow<SoulseekConnectionState> = soulseekMutable.asStateFlow()
    override val downloads: StateFlow<List<DesktopDownloadItem>> = downloadsMutable.asStateFlow()

    init {
        restoreInterruptedDownloads()
        refreshEngineState()
        settingsFlow?.let { flow ->
            scope.launch {
                flow.map { it.networking.offlineMode }.distinctUntilChanged().collectLatest { offline ->
                    offlineMode = offline
                    if (offline) cancelSearch()
                    refreshEngineState()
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

            val resultsMap = ConcurrentHashMap<StreamSource, List<RemoteTrack>>()
            val artists = Collections.synchronizedList(mutableListOf<RemoteArtist>())
            val failures = Collections.synchronizedList(mutableListOf<String>())

            coroutineScope {
                sources.forEach { source ->
                    launch {
                        runCatching {
                            when (source) {
                                StreamSource.NEWPIPE, StreamSource.YT_DLP -> searchNewPipe(clean, 30)
                                StreamSource.SOUNDCLOUD -> searchNewPipe(clean, 30, ServiceList.SoundCloud)
                                StreamSource.SOULSEEK -> searchSoulseek(clean, 30)
                            }
                        }.onSuccess { found ->
                            var processed = found
                                .asSequence()
                                .mapNotNull { it.applyMinimalQuickFilter(settings.minimalQuickFilterEnabled) }
                                .filter { !settings.ensureYouTubeMusicResults || it.backend != StreamSource.NEWPIPE || it.durationMs >= 30_000L }
                                .toList()

                            if (settings.autoEnrichEnabled) {
                                processed = processed.map { track ->
                                    async { enrichRemoteTrack(track, settings) }
                                }.awaitAll()
                            }

                            resultsMap[source] = processed
                            updateSearchState(clean, scope, resultsMap, artists, false, settings)
                        }.onFailure { error ->
                            if (error is CancellationException) throw error
                            failures += "${source.name}: ${error.message.orEmpty()}"
                        }
                    }
                }

                if (scope == RemoteSearchScope.ALL && settings.deezerArtistSearchEnabled) {
                    launch {
                        runCatching { artistSearchService.search(clean, limit = 20) }.onSuccess { found ->
                            artists.addAll(found)
                            updateSearchState(clean, scope, resultsMap, artists, false, settings)
                        }.onFailure { error ->
                            if (error is CancellationException) throw error
                            failures += "Deezer: ${error.message.orEmpty()}"
                        }
                    }
                }
            }

            updateSearchState(
                clean,
                scope,
                resultsMap,
                artists,
                true,
                settings,
                if (resultsMap.isEmpty() && artists.isEmpty() && failures.isNotEmpty()) failures.joinToString("\n") else null
            )
        }
    }

    private fun updateSearchState(
        query: String,
        scope: RemoteSearchScope,
        resultsMap: Map<StreamSource, List<RemoteTrack>>,
        artists: List<RemoteArtist>,
        finished: Boolean,
        settings: AppSettings,
        message: String? = null
    ) {
        val merged = resultsMap.values.flatten()
            .sortedByDescending { scoreSearchResult(it, query, settings.strictYouTubeSearchEnabled) }
            .distinctBy { "${it.backend}:${it.sourceId}" }
            .take(40) // Reduced from 80 for RAM optimization

        searchMutable.value = RemoteSearchState(
            query = query,
            scope = scope,
            results = merged,
            artists = artists.toList(),
            searching = !finished,
            message = message
        )
    }

    /** Independent searches used by artist pages; never publish into global searchState. */
    suspend fun artistTracks(query: String, limit: Int, settings: AppSettings): List<RemoteTrack> = coroutineScope {
        check(!settings.networking.offlineMode) { "Offline mode is enabled" }
        suspend fun attempt(search: suspend () -> List<RemoteTrack>): Result<List<RemoteTrack>> = try {
            Result.success(search())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) { Result.failure(error) }
        val searches = buildList {
            if (settings.streamingEnabled) add(async { attempt { searchNewPipe(query, limit) } })
            if (settings.soundCloudSearchEnabled) add(async { attempt { searchNewPipe(query, limit, ServiceList.SoundCloud) } })
            if (settings.soulseekSearchEnabled) add(async { attempt { searchSoulseek(query, limit) } })
        }.awaitAll()
        if (searches.isNotEmpty() && searches.all { it.isFailure }) throw searches.first().exceptionOrNull()!!
        searches.flatMap { it.getOrDefault(emptyList()) }
            .mapNotNull { it.applyMinimalQuickFilter(settings.minimalQuickFilterEnabled) }
    }

    suspend fun artistProfiles(query: String, limit: Int): List<RemoteArtist> =
        artistSearchService.search(query, limit)

    override fun cancelSearch() {
        searchJob?.cancel()
        searchJob = null
        searchMutable.update { it.copy(searching = false) }
    }

    override suspend fun findMissingAlbumSongs(artist: String, album: String, localTitles: Set<String>): Result<List<CatalogTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            check(!offlineMode) { "Offline mode is enabled" }
            val query = "$artist $album"
            val searchRequest = okhttp3.Request.Builder().url("https://itunes.apple.com/search?term=${URLEncoder.encode(query, "UTF-8")}&entity=album&limit=10").build()
            val results = client.newCall(searchRequest).execute().use { r ->
                if (!r.isSuccessful) error("iTunes search failed: ${r.code}")
                val body = r.body?.string().orEmpty()
                val collectionId = (json.parseToJsonElement(body).jsonObject["results"] as? JsonArray)
                    ?.mapNotNull { it as? JsonObject }
                    ?.firstOrNull { item ->
                        val itunesArtist = item["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val itunesAlbum = item["collectionName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        searchSimilarity(artist, itunesArtist) > 0.7 && searchSimilarity(album, itunesAlbum) > 0.7
                    }?.get("collectionId")?.jsonPrimitive?.contentOrNull ?: error("Album not found on iTunes")

                val lookupRequest = okhttp3.Request.Builder().url("https://itunes.apple.com/lookup?id=$collectionId&entity=song").build()
                client.newCall(lookupRequest).execute().use { lr ->
                    val lookupBody = lr.body?.string().orEmpty()
                    (json.parseToJsonElement(lookupBody).jsonObject["results"] as? JsonArray)
                        ?.mapNotNull { it as? JsonObject }
                        ?.filter { it["wrapperType"]?.jsonPrimitive?.contentOrNull == "track" }
                        ?.map { item ->
                            CatalogTrack(
                                title = item["trackName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                artist = item["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                trackNumber = item["trackNumber"]?.jsonPrimitive?.intOrNull ?: 0,
                            )
                        } ?: emptyList()
                }
            }

            val normalizedLocal = localTitles.map { it.lowercase().replace(Regex("[^a-z0-9]"), "") }.toSet()
            results.filter { track ->
                track.title.lowercase().replace(Regex("[^a-z0-9]"), "") !in normalizedLocal
            }
        }
    }


    private suspend fun searchNewPipe(
        query: String,
        limit: Int,
        service: NewPipeService = ServiceList.YouTube,
    ): List<RemoteTrack> = withContext(Dispatchers.IO) {
        runInterruptible {
            DesktopNewPipe.ensureInitialized(client, ytmCookieProvider, ytmSetCookieConsumer)
            val extractor = service.getSearchExtractor(query)
            extractor.fetchPage()
            var page = extractor.initialPage
            val items = page.items.toMutableList()
            var pages = 1
            while (items.count { it is StreamInfoItem } < limit && page.hasNextPage() && pages < 5) {
                if (Thread.currentThread().isInterrupted) throw CancellationException("Artist search cancelled")
                page = extractor.getPage(page.nextPage)
                items.addAll(page.items)
                pages++
            }
            items.asSequence()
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

            val query = URLEncoder.encode("$cleanArtist $pureTitle", "UTF-8")
            val itunesRequest = okhttp3.Request.Builder()
                .url("https://itunes.apple.com/search?term=$query&entity=song&limit=5")
                .build()
            val best = client.newCall(itunesRequest).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    val jsonArr = (json.parseToJsonElement(body).jsonObject["results"] as? JsonArray)?.mapNotNull { it as? JsonObject }
                    jsonArr?.maxByOrNull { item ->
                        val itunesTitle = item["trackName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val itunesArtist = item["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        searchSimilarity(pureTitle, itunesTitle) * 0.65 + searchSimilarity(cleanArtist, itunesArtist) * 0.35
                    }
                } else null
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
            cleanedTrack
        }.getOrDefault(
            track.copy(title = track.title.replace(Regex("""(?i)\s*[\[(].*?(?:official|lyrics|audio|video).*?[\])]"""), "").trim()),
        )
    }

    override suspend fun resolve(track: RemoteTrack, settings: AppSettings): Result<MediaItemSpec> = withContext(Dispatchers.IO) {
        val startNs = System.nanoTime()
        plog("RESOLVE START title=\"${track.title.take(80)}\" sourceId=${track.sourceId} backend=${track.backend} durationMs=${track.durationMs}")
        runCatching {
            check(!settings.networking.offlineMode) { "Offline mode is enabled" }
            val enriched = track // Metadata and cover lookup must not delay audio preparation.
            val stream = try {
                when (track.backend) {
                    StreamSource.NEWPIPE, StreamSource.SOUNDCLOUD -> resolveWithFallback(
                        primary = { resolveNewPipe(track, if (track.backend == StreamSource.SOUNDCLOUD) ServiceList.SoundCloud else ServiceList.YouTube, settings) },
                        fallbackAvailable = { locateYtDlp() != null },
                        fallback = { resolveYtDlp(track, settings) },
                    )
                    StreamSource.YT_DLP -> resolveYtDlp(track, settings)
                    StreamSource.SOULSEEK -> resolveSoulseek(track)
                }
            } catch (error: Throwable) {
                plog("RESOLVE FAIL title=\"${track.title.take(60)}\" error=${error.message?.take(120)}")
                throw error
            }

            val expiryMs = stream.expiresAtMillis
            if (expiryMs != null) {
                val ttlSec = (expiryMs - System.currentTimeMillis()) / 1000L
                if (ttlSec < 120L) {
                    plog("RESOLVE WARN stream URL expiring soon (${ttlSec}s) for ${track.sourceId}; re-resolve recommended")
                }
            }

            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            plog("RESOLVE OK title=\"${track.title.take(60)}\" backend=${stream.backend} bitrate=${stream.bitrateKbps}kbps mime=${stream.mimeType} delivery=${stream.deliveryMethod} dur=${stream.durationMs?.div(1000)}s expirySec=${expiryMs?.let { (it - System.currentTimeMillis()) / 1000L }} took=${elapsedMs}ms urlPrefix=${stream.url.take(48)}...")

            val spec = MediaItemSpec(
                id = "${track.backend}:${track.sourceId}",
                uri = stream.url,
                title = enriched.title.ifBlank { stream.title ?: track.title },
                artist = enriched.artist?.ifBlank { null } ?: stream.artist ?: track.artist.orEmpty(),
                album = enriched.album.orEmpty().ifBlank { track.album.orEmpty() },
                artworkUri = (stream.thumbnailUrl ?: track.thumbnailUrl).normalizedArtworkUrl(),
                source = SongSource.STREAM,
                httpHeaders = stream.httpHeaders,
                mimeType = stream.mimeType,
                deliveryMethod = stream.deliveryMethod,
                sourceUrl = track.sourceUrl,
                sourceBackend = track.backend.name,
                streamExpiresAtMillis = expiryMs ?: (System.currentTimeMillis() + 15 * 60_000L),
                durationMs = stream.durationMs?.takeIf { it > 0 } ?: track.durationMs,
            )

            if (lyricsRepository != null) {
                val songId = spec.id.toLongOrNull() ?: spec.id.hashCode().toLong()
                scope.launch {
                    lyricsRepository.load(
                        songId = songId,
                        title = spec.title,
                        artist = spec.artist,
                        album = spec.album,
                    )
                }
            }

            spec
        }.also { result -> result.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it } }
    }

    private suspend fun resolveNewPipe(track: RemoteTrack, service: NewPipeService, settings: AppSettings): StreamResult = withContext(Dispatchers.IO) {
        runInterruptible {
            plog("NewPipe EXTRACT url=${track.sourceUrl.take(80)}")
            DesktopNewPipe.ensureInitialized(client, ytmCookieProvider, ytmSetCookieConsumer)
            val info = try {
                StreamInfo.getInfo(service, track.sourceUrl)
            } catch (error: Throwable) {
                plog("NewPipe FAIL extract ${track.sourceUrl.take(60)}: ${error.message?.take(120)}")
                if (error is org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException) {
                    plog("NewPipe INFO: Content not available (might be age-restricted or region-locked)")
                }
                throw error
            }
            val allStreams = info.audioStreams.mapNotNull(::audioCandidate)
            
            plog("NewPipe STREAMS ${track.sourceId}: total=${allStreams.size}")
            // Prefer progressive AAC (m4a/mp4) for VLC compatibility and stability
            val best = allStreams.maxWithOrNull(
                compareBy<AudioCandidate> { it.delivery == StreamDeliveryMethod.PROGRESSIVE_HTTP }
                    .thenBy { it.mimeType?.contains("mp4", true) == true || it.mimeType?.contains("m4a", true) == true }
                    .thenBy { it.bitrate ?: 0 }
            ) ?: error("No playable audio stream found for ${track.title}")
            
            val expiryMs = expiryFromUrl(best.url)
            plog("NewPipe SELECT ${track.sourceId}: delivery=${best.delivery} bitrate=${best.bitrate}kbps mime=${best.mimeType} ttlSec=${expiryMs?.let { (it - System.currentTimeMillis()) / 1000L }}")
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
                httpHeaders = mapOf(
                    "User-Agent" to DESKTOP_USER_AGENT,
                    "Referer" to if (track.backend == StreamSource.SOUNDCLOUD) "https://soundcloud.com/" else "https://music.youtube.com/"
                ),
                expiresAtMillis = expiryMs,
                backend = track.backend,
                artist = info.uploaderName?.unescapeHtml(),
                title = info.name?.unescapeHtml(),
                durationMs = info.duration.takeIf { it > 0 }?.times(1000L),
                thumbnailUrl = thumb.normalizedArtworkUrl(),
            )
        }
    }

    private suspend fun resolveYtDlp(track: RemoteTrack, settings: AppSettings): StreamResult {
        plog("yt-dlp EXTRACT ${track.sourceId} url=${track.sourceUrl.take(80)}")
        val format = if (track.backend == StreamSource.SOUNDCLOUD) "bestaudio[ext=m4a]/bestaudio" else "bestaudio[ext=m4a]/bestaudio"
        val args = mutableListOf("--dump-single-json", "--no-playlist", "-f", format) +
            parseYtDlpArguments(settings.ytDlpCustomArguments) +
            track.sourceUrl
        val result = runYtDlp(args)
        val payload = result.lineSequence().lastOrNull { it.trimStart().startsWith("{") }
            ?: error("yt-dlp returned no stream metadata: ${result.takeLast(500)}")
        val objectValue = json.parseToJsonElement(payload).jsonObject
        val url = objectValue.string("url") ?: error("yt-dlp returned no stream URL")
        val protocol = objectValue.string("protocol")
        val ext = objectValue.string("ext")
        val delivery = when {
            protocol?.contains("m3u8", true) == true || ext?.contains("m3u8", true) == true -> StreamDeliveryMethod.HLS
            else -> StreamDeliveryMethod.PROGRESSIVE_HTTP
        }
        val ttlSec = objectValue.string("fragment_base_url")
            ?.let { expiryFromUrl(it) }
            ?.let { (it - System.currentTimeMillis()) / 1000L }
            ?: expiryFromUrl(url)?.let { (it - System.currentTimeMillis()) / 1000L }
        plog("yt-dlp OK ${track.sourceId}: abr=${objectValue.double("abr")} ext=$ext protocol=$protocol delivery=$delivery ttlSec=$ttlSec")
        return StreamResult(
            url = url,
            mimeType = ext,
            bitrateKbps = objectValue.double("abr")?.toInt(),
            isLossless = objectValue.string("acodec")?.contains("flac", true) == true,
            httpHeaders = mapOf(
                "User-Agent" to DESKTOP_USER_AGENT,
                "Referer" to if (track.backend == StreamSource.SOUNDCLOUD) "https://soundcloud.com/" else "https://music.youtube.com/"
            ),
            expiresAtMillis = expiryFromUrl(url),
            backend = StreamSource.YT_DLP,
            deliveryMethod = delivery,
            artist = objectValue.string("artist") ?: objectValue.string("uploader"),
            title = objectValue.string("title"),
            durationMs = objectValue.double("duration")?.times(1_000L)?.toLong(),
            thumbnailUrl = objectValue.string("thumbnail"),
        )
    }

    private suspend fun resolveSoulseek(track: RemoteTrack): StreamResult {
        val item = track.soulseekItem ?: error("Soulseek transfer metadata is missing")
        val user = credentials.get(SOULSEEK_USER) ?: error("Connect a Soulseek account in Settings")
        val pass = credentials.get(SOULSEEK_PASSWORD) ?: error("Connect a Soulseek account in Settings")
        val cache = dataDirectory.resolve("stream-cache").also(Files::createDirectories)
        val target = cache.resolve(safeFileName(item.fileName.substringAfterLast('\\').substringAfterLast('/'))).toFile()
        val result = soulseek.download(user, pass, item, target) { _, _ -> }
        check(result.ok) { result.message ?: "Soulseek transfer failed" }
        return StreamResult(target.toURI().toString(), backend = StreamSource.SOULSEEK, isLossless = target.extension.equals("flac", true))
    }

    private fun refreshEngineState() {
        scope.launch(Dispatchers.IO) {
            engineMutable.value = if (offlineMode) StreamingEngineState(status = "Offline mode is enabled")
                else detectEngine()
        }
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
                Files.createDirectories(dataDirectory)
                val target = bundledEnginePath()
                val temp = target.resolveSibling("${target.fileName}.download")
                val request = HttpRequest.newBuilder(YT_DLP_DOWNLOAD_URI)
                    .timeout(Duration.ofMinutes(5))
                    .header("User-Agent", DESKTOP_USER_AGENT)
                    .build()
                val response = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.ALWAYS).build()
                    .send(request, HttpResponse.BodyHandlers.ofFile(temp))
                check(response.statusCode() in 200..299) { "Download failed with HTTP ${response.statusCode()}" }
                check(Files.size(temp) > 1_000_000L) { "Downloaded engine is incomplete" }
                val backup = target.resolveSibling("${target.fileName}.backup")
                if (Files.exists(target)) Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING)
                try {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                    val version = runYtDlp(listOf("--version"), target).lineSequence().first().trim()
                    Files.deleteIfExists(backup)
                    StreamingEngineState(true, version, status = "yt-dlp $version")
                } catch (error: Throwable) {
                    Files.deleteIfExists(temp)
                    if (Files.exists(backup)) Files.move(backup, target, StandardCopyOption.REPLACE_EXISTING)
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
                val folder = settings.downloadTreeUri?.let { Paths.get(it) } ?: error("Choose a download folder first")
                Files.createDirectories(folder)
                check(Files.isWritable(folder)) { "Download folder is not writable" }
                val selectedTrack = if (
                    settings.streamLikeDownloadSource == StreamLikeDownloadSource.SOULSEEK &&
                    item.track.backend != StreamSource.SOULSEEK
                ) {
                    searchSoulseek("${item.track.artist.orEmpty()} ${item.track.title}".trim(), 5).firstOrNull()
                        ?: error("No matching Soulseek result was found")
                } else item.track
                val tempFolder = dataDirectory.resolve("download-temp").resolve(item.id).also(Files::createDirectories)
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
                    val targetTemplate = tempFolder.resolve("%(title)s.%(ext)s").toAbsolutePath().toString()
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
            downloadSettings.remove(item.id)
        }
    }

    override fun pauseDownload(id: String) {
        downloadJobs.remove(id)?.cancel()
        updateDownload(id, DownloadState.Cancelled)
        downloadSettings.remove(id)
    }

    override fun resumeDownload(id: String, settings: AppSettings) {
        downloadsMutable.value.firstOrNull { it.id == id }?.let { startDownload(it, settings) }
    }

    override fun cancelDownload(id: String) {
        downloadJobs.remove(id)?.cancel()
        updateDownload(id, DownloadState.Cancelled)
        downloadSettings.remove(id)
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
        }.getOrElse { emptyList() }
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
        if (!target.startsWith(root) || !Files.exists(target)) return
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
        if (Files.isRegularFile(bundled)) return bundled
        val executable = if (isWindows()) "yt-dlp.exe" else "yt-dlp"
        return System.getenv("PATH").orEmpty().split(File.pathSeparatorChar)
            .asSequence().map { Paths.get(it).resolve(executable) }.firstOrNull(Files::isRegularFile)
    }

    private fun bundledEnginePath(): Path = dataDirectory.resolve(if (isWindows()) "yt-dlp.exe" else "yt-dlp")

    private suspend fun runYtDlp(args: List<String>, executable: Path? = null, onLine: (String) -> Unit = {}): String {
        val engine = executable ?: locateYtDlp() ?: error("yt-dlp is not installed; use Update yt-dlp in Settings")
        return runDesktopExtractor(listOf(engine.toAbsolutePath().toString()) + args, onLine)
    }

    private fun runYtDlpBlocking(args: List<String>, executable: Path): String {
        val process = ProcessBuilder(listOf(executable.toAbsolutePath().toString()) + args).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0) { output }
        return output
    }

    override fun close() {
        searchJob?.cancel()
        engineJob?.cancel()
        downloadJobs.values.forEach(Job::cancel)
        downloadJobs.clear()
        downloadSettings.clear()
        downloadsMutable.value = emptyList()
        scope.cancel()
    }

    private companion object {
        const val SOULSEEK_USER = "soulseek-user"
        const val SOULSEEK_PASSWORD = "soulseek-password"
        val YT_DLP_DOWNLOAD_URI: URI = URI("https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe")
        val YT_PROGRESS = Regex("\\[download]\\s+([0-9.]+)%")
        const val DESKTOP_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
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
    while (Files.exists(target)) target = folder.resolve("$base ($index)$extension").also { index++ }
    return target
}

private fun safeFileName(value: String): String = value.replace(Regex("[<>:\"/\\\\|?*\\p{Cntrl}]"), "_").trim().ifBlank { "audio" }
private fun isWindows(): Boolean = System.getProperty("os.name").contains("Windows", true)
