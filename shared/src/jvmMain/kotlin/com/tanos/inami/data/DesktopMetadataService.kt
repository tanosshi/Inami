package com.tanos.inami.data

import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import java.util.Base64
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile

class DesktopMetadataService(
    private val songDao: SongDao,
    private val metadataCacheDao: MetadataCacheDao,
    private val settings: Flow<AppSettings>,
    private val libraryState: StateFlow<LibraryManagementState>,
    private val backupDirectory: Path,
) : MetadataService, PlayerCommentsRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val stateMutable = MutableStateFlow<MetadataJobState>(MetadataJobState.Idle)
    private val candidatesMutable = MutableStateFlow<List<Song>>(emptyList())
    private val inspectorMutable = MutableStateFlow<List<MetadataInspectorItem>>(emptyList())
    private val commentsLoading = MutableStateFlow<Set<Long>>(emptySet())
    private val commentsErrors = MutableStateFlow<Map<Long, String>>(emptyMap())
    private var job: Job? = null
    private var lastRequest: Pair<AppSettings, Set<MetadataEnricherOption>>? = null

    override val state: StateFlow<MetadataJobState> = stateMutable.asStateFlow()
    override val higherQualityCandidates: StateFlow<List<Song>> = candidatesMutable.asStateFlow()
    override val inspectorItems: StateFlow<List<MetadataInspectorItem>> = inspectorMutable.asStateFlow()

    override fun observe(songId: Long): Flow<SongComments> = combine(
        metadataCacheDao.observe(songId),
        commentsLoading,
        commentsErrors,
    ) { cache, loading, errors ->
        SongComments(
            comments = cache?.commentsJson.decodeComments(),
            translatedComments = cache?.translatedCommentsJson.decodeComments(),
            translatedLanguage = cache?.translatedCommentsLang,
            loading = songId in loading,
            error = errors[songId],
        )
    }

    override fun refresh(song: Song, settings: AppSettings, force: Boolean) {
        if (settings.networking.offlineMode) {
            commentsErrors.value += song.id to "Offline mode blocks comment fetching"
            return
        }
        val options = settings.metadataEnricherOptions intersect COMMENT_OPTIONS
        if (options.isEmpty()) {
            commentsErrors.value += song.id to "Enable at least one comment provider in Metadata"
            return
        }
        scope.launch {
            if (!force && metadataCacheDao.get(song.id)?.commentsJson?.isNotBlank() == true) return@launch
            commentsLoading.value += song.id
            commentsErrors.value -= song.id
            runCatching {
                val entity = songDao.getById(song.id) ?: SongEntity(
                    id = song.id,
                    mediaUri = song.streamSourceUrl ?: song.sourceUri,
                    displayName = song.title,
                    title = song.title,
                    artist = song.artist,
                    album = song.album,
                    durationMs = song.durationMs,
                    artworkUri = song.artworkUri,
                    mimeType = song.mimeType.orEmpty(),
                )
                val comments = fetchComments(entity, options, settings.networking.commentProfilePicturesEnabled)
                val previous = metadataCacheDao.get(song.id) ?: MetadataCacheEntity(songId = song.id, enriched = false)
                metadataCacheDao.upsert(
                    previous.copy(
                        commentsJson = json.encodeToString(comments),
                        sources = (previous.sources.split(',').filter(String::isNotBlank) + comments.map(SongComment::provider))
                            .distinct().joinToString(","),
                        fetchedAtEpochMs = System.currentTimeMillis(),
                    ),
                )
            }.onFailure { error -> commentsErrors.value += song.id to (error.message ?: "Comments failed") }
            commentsLoading.value -= song.id
        }
    }

    init {
        backupDirectory.createDirectories()
        scope.launch {
            combine(settings, libraryState) { current, library -> current to library.phase }
                .distinctUntilChanged()
                .collectLatest { (current, phase) ->
                    if (current.networking.offlineMode) {
                        if (job?.isActive == true) {
                            job?.cancel()
                            stateMutable.value = MetadataJobState.Failed("Offline mode stopped metadata enrichment")
                        }
                    } else if (current.autoEnrichEnabled && phase == LibraryScanPhase.COMPLETE) {
                        enrich(current)
                    }
                }
        }
    }

    override fun enrich(settings: AppSettings, categories: Set<MetadataEnricherOption>) {
        if (job?.isActive == true) return
        if (settings.networking.offlineMode) {
            stateMutable.value = MetadataJobState.Failed("Offline mode blocks metadata enrichment")
            return
        }
        if (categories.isEmpty()) {
            stateMutable.value = MetadataJobState.Failed("Choose at least one metadata provider")
            return
        }
        lastRequest = settings to categories
        job = scope.launch {
            val outcome = runCatching {
                val all = songDao.getAllActive().filterNot(SongEntity::isUnavailable)
                val eligible = if (settings.autoEnrichOnlineOnly) {
                    val root = settings.downloadTreeUri?.let { runCatching { Path.of(it).toAbsolutePath().normalize() }.getOrNull() }
                    check(root != null) { "Choose a download folder before using online-only enrichment" }
                    all.filter { song -> song.filePath()?.startsWith(root) == true }
                } else all
                var success = 0
                var failed = 0
                eligible.forEachIndexed { index, song ->
                    stateMutable.value = MetadataJobState.Running(song.title, index, eligible.size)
                    runCatching { enrichSong(song, categories, settings) }
                        .onSuccess { success++ }
                        .onFailure { if (it is CancellationException) throw it else failed++ }
                    delay(if (MetadataEnricherOption.TAGS_MUSICBRAINZ in categories) MUSICBRAINZ_REQUEST_DELAY_MS else METADATA_REQUEST_DELAY_MS)
                }
                MetadataJobState.Completed("Enriched $success of ${eligible.size} songs", success, failed)
            }
            stateMutable.value = outcome.getOrElse { error ->
                if (error is CancellationException) MetadataJobState.Idle
                else MetadataJobState.Failed(error.message ?: "Metadata enrichment failed")
            }
            refreshInspector()
        }
    }

    private suspend fun enrichSong(song: SongEntity, options: Set<MetadataEnricherOption>, settings: AppSettings) {
        val previous = metadataCacheDao.get(song.id) ?: MetadataCacheEntity(songId = song.id, enriched = false)
        var title = previous.title
        var artist = previous.artist
        var album = previous.album
        var artwork = previous.artworkUrl
        var lyrics = previous.lyrics
        var releaseDate = previous.releaseDate
        var genres = previous.genres
        var artistImage = previous.artistImageUrl
        var commentsJson = previous.commentsJson
        val sources = previous.sources.split(',').map(String::trim).filter(String::isNotEmpty).toMutableSet()
        var foundAny = false

        if (MetadataEnricherOption.TAGS_ITUNES in options || MetadataEnricherOption.COVERS_ITUNES in options) {
            findItunes(song)?.let { match ->
                if (MetadataEnricherOption.TAGS_ITUNES in options) {
                    title = match.string("trackName") ?: title
                    artist = match.string("artistName") ?: artist
                    album = match.string("collectionName") ?: album
                    releaseDate = match.string("releaseDate") ?: releaseDate
                    genres = match.string("primaryGenreName") ?: genres
                    sources += "iTunes"
                    foundAny = true
                }
                if (MetadataEnricherOption.COVERS_ITUNES in options) {
                    artwork = match.string("artworkUrl100")?.replace("100x100", "1000x1000") ?: artwork
                    if (artwork != null) {
                        sources += "iTunes artwork"
                        foundAny = true
                    }
                }
            }
        }
        if (MetadataEnricherOption.TAGS_MUSICBRAINZ in options) {
            fetchMusicBrainz(song)?.let { match ->
                title = match.title ?: title
                artist = match.artist ?: artist
                album = match.album ?: album
                releaseDate = match.releaseDate ?: releaseDate
                genres = match.genres.takeIf(String::isNotBlank) ?: genres
                sources += "MusicBrainz"
                foundAny = true
            }
        }
        if (MetadataEnricherOption.TAGS_LAST_FM in options) {
            fetchLastFmTags(song)?.let { found ->
                genres = found.joinToString(", ").takeIf(String::isNotBlank) ?: genres
                sources += "Last.fm"
                foundAny = true
            }
        }
        if (MetadataEnricherOption.COVERS_BANDCAMP in options) {
            fetchBandcampArtwork(song.artist, song.album)?.let { image ->
                artwork = image
                sources += "Bandcamp artwork"
                foundAny = true
            }
        }
        LYRIC_PROVIDER_ORDER.firstNotNullOfOrNull { (option, label) ->
            if (option !in options) null else runCatching { fetchLyrics(option, song) }.getOrNull()?.let { it to label }
        }?.let { (found, label) ->
            lyrics = found
            sources += label
            foundAny = true
        }
        if (MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA in options) {
            fetchWikimediaArtist(song.artist)?.let { image ->
                artistImage = image
                sources += "Wikimedia"
                foundAny = true
            }
        }
        if (MetadataEnricherOption.ARTIST_IMAGES_DEEZER in options) {
            fetchDeezerArtist(song.artist)?.let { image ->
                artistImage = image
                sources += "Deezer"
                foundAny = true
            }
        }
        val commentOptions = options intersect COMMENT_OPTIONS
        if (commentOptions.isNotEmpty()) {
            val comments = fetchComments(song, commentOptions, settings.networking.commentProfilePicturesEnabled)
            if (comments.isNotEmpty()) {
                commentsJson = json.encodeToString(comments)
                sources += comments.map(SongComment::provider).distinct()
                foundAny = true
            }
        }
        settings.customMetadataProviders.filter { it.enabled }.forEach { provider ->
            runCatching { fetchCustomProvider(song, provider) }.getOrNull()?.let { custom ->
                if (custom.isEmpty()) return@let
                title = custom["title"] ?: title
                artist = custom["artist"] ?: artist
                album = custom["album"] ?: album
                lyrics = custom["value"] ?: lyrics
                artwork = custom["artworkUrl"] ?: artwork
                releaseDate = custom["releaseDate"] ?: releaseDate
                genres = custom["genres"] ?: genres
                sources += provider.name
                foundAny = true
            }
        }
        check(foundAny) { "No selected metadata provider returned a match for ${song.artist} — ${song.title}" }
        metadataCacheDao.upsert(
            previous.copy(
                title = title,
                artist = artist,
                album = album,
                artworkUrl = artwork,
                lyrics = lyrics,
                releaseDate = releaseDate,
                genres = genres,
                artistImageUrl = artistImage,
                artistImageSource = when {
                    "Wikimedia" in sources -> "Wikimedia"
                    "Deezer" in sources -> "Deezer"
                    else -> previous.artistImageSource
                },
                commentsJson = commentsJson,
                sources = sources.joinToString(","),
                fetchedAtEpochMs = System.currentTimeMillis(),
                enriched = true,
            ),
        )
    }

    private fun findItunes(song: SongEntity): JsonObject? {
        val query = encode("${song.artist} ${song.title}")
        val results = getJson("https://itunes.apple.com/search?term=$query&entity=song&limit=10")
            ?.jsonObject?.get("results") as? JsonArray ?: return null
        return results.mapNotNull { it as? JsonObject }.maxByOrNull { candidate ->
            matchScore(song.title, candidate.string("trackName")) * 0.65 +
                matchScore(song.artist, candidate.string("artistName")) * 0.35
        }?.takeIf { candidate ->
            matchScore(song.title, candidate.string("trackName")) >= 0.55 &&
                matchScore(song.artist, candidate.string("artistName")) >= 0.45
        }
    }

    private fun fetchLrcLib(song: SongEntity): String? {
        val url = "https://lrclib.net/api/get?artist_name=${encode(song.artist)}&track_name=${encode(song.title)}&album_name=${encode(song.album)}"
        val objectValue = getJson(url)?.jsonObject ?: return null
        return objectValue.string("syncedLyrics")?.takeIf(String::isNotBlank)
            ?: objectValue.string("plainLyrics")?.takeIf(String::isNotBlank)
    }

    private fun fetchLyrics(option: MetadataEnricherOption, song: SongEntity): String? = when (option) {
        MetadataEnricherOption.LYRICS_LRCLIB -> fetchLrcLib(song)
        MetadataEnricherOption.LYRICS_NETEASE -> fetchNeteaseLyrics(song)
        MetadataEnricherOption.LYRICS_VOCADB -> fetchVocaDbLyrics(song)
        MetadataEnricherOption.LYRICS_QQ -> fetchQqLyrics(song)
        MetadataEnricherOption.LYRICS_MUSIXMATCH -> fetchMusixmatchLyrics(song)
        else -> null
    }

    private fun fetchNeteaseLyrics(song: SongEntity): String? {
        val headers = mapOf("Referer" to "https://music.163.com/")
        val found = getJson(
            "https://music.163.com/api/search/get?s=${encode("${song.artist} ${song.title}")}&type=1&limit=1&offset=0",
            headers,
        )?.jsonObject?.get("result")?.jsonObject?.get("songs") as? JsonArray ?: return null
        val id = found.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull ?: return null
        return getJson("https://music.163.com/api/song/lyric?id=$id&lv=1&tv=1", headers)
            ?.jsonObject?.get("lrc")?.jsonObject?.string("lyric")?.takeIf(String::isNotBlank)
    }

    private fun fetchVocaDbLyrics(song: SongEntity): String? {
        val search = getJson(
            "https://vocadb.net/api/songs?query=${encode(song.title)}&start=0&maxResults=10",
        )?.jsonObject?.get("items") as? JsonArray ?: return null
        val match = search.mapNotNull { it as? JsonObject }
            .maxByOrNull { matchScore(song.title, it.string("name")) }
            ?.takeIf { matchScore(song.title, it.string("name")) >= 0.55 } ?: return null
        val id = match["id"]?.jsonPrimitive?.contentOrNull ?: return null
        val entries = getJson("https://vocadb.net/api/songs/$id?fields=Lyrics")
            ?.jsonObject?.get("lyrics") as? JsonArray ?: return null
        val ordered = entries.mapNotNull { it as? JsonObject }.sortedBy { item ->
            when (item.string("translationType").orEmpty().lowercase()) {
                "original" -> 0
                "romanized" -> 1
                else -> 2
            }
        }
        return ordered.mapNotNull { item ->
            item.string("value")?.takeIf(String::isNotBlank)?.let { value ->
                "=== ${item.string("translationType") ?: "Lyrics"} ===\n$value"
            }
        }.joinToString("\n\n").takeIf(String::isNotBlank)
    }

    private fun fetchQqLyrics(song: SongEntity): String? {
        val headers = mapOf("Referer" to "https://y.qq.com/")
        val search = getJson(
            "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?format=json&inCharset=utf8&outCharset=utf-8&platform=yqq.json&new_json=1&w=${encode("${song.artist} ${song.title}")}",
            headers,
        )?.jsonObject?.get("data")?.jsonObject?.get("song")?.jsonObject?.get("list") as? JsonArray ?: return null
        val match = search.mapNotNull { it as? JsonObject }
            .maxByOrNull { matchScore(song.title, it.string("title") ?: it.string("name") ?: it.string("songname")) }
            ?: return null
        val mid = match.string("mid") ?: match.string("songmid") ?: return null
        val encoded = getJson(
            "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$mid&g_tk=5381&format=json&inCharset=utf8&outCharset=utf-8&nobase64=0",
            headers,
        )?.jsonObject?.string("lyric") ?: return null
        return runCatching { String(Base64.getDecoder().decode(encoded), Charsets.UTF_8) }
            .getOrNull()?.decodeHtml()?.takeIf(String::isNotBlank)
    }

    private fun fetchMusixmatchLyrics(song: SongEntity): String? {
        val headers = mapOf("Cookie" to "AWSELB=0; AWSELBCORS=0")
        val tokenRoot = getJson(
            "https://apic-desktop.musixmatch.com/ws/1.1/token.get?app_id=web-desktop-app-v1.0&user_language=en",
            headers,
        )?.jsonObject ?: return null
        val token = tokenRoot["message"]?.jsonObject?.get("body")?.jsonObject?.string("user_token")
            ?.takeUnless { it.contains("UpgradeOnly") } ?: return null
        val root = getJson(
            "https://apic-desktop.musixmatch.com/ws/1.1/macro.subtitles.get?format=json&namespace=lyrics_richsynched&subtitle_format=lrc&app_id=web-desktop-app-v1.0&q_artist=${encode(song.artist)}&q_track=${encode(song.title)}&usertoken=${encode(token)}",
            headers,
        )?.jsonObject ?: return null
        val macro = root["message"]?.jsonObject?.get("body")?.jsonObject?.get("macro_calls")?.jsonObject ?: return null
        return macro["track.subtitles.get"]?.jsonObject?.get("message")?.jsonObject?.get("body")?.jsonObject
            ?.get("subtitle_list")?.jsonArray?.firstOrNull()?.jsonObject?.get("subtitle")?.jsonObject?.string("subtitle_body")
            ?: macro["track.lyrics.get"]?.jsonObject?.get("message")?.jsonObject?.get("body")?.jsonObject
                ?.get("lyrics")?.jsonObject?.string("lyrics_body")
    }

    private fun fetchMusicBrainz(song: SongEntity): MusicBrainzMatch? {
        val query = "recording:\"${song.title}\" AND artist:\"${song.artist}\""
        val recordings = getJson(
            "https://musicbrainz.org/ws/2/recording?query=${encode(query)}&fmt=json&limit=5",
        )?.jsonObject?.get("recordings") as? JsonArray ?: return null
        val best = recordings.mapNotNull { it as? JsonObject }.maxByOrNull { candidate ->
            matchScore(song.title, candidate.string("title"))
        } ?: return null
        if (matchScore(song.title, best.string("title")) < 0.55) return null
        val credit = (best["artist-credit"] as? JsonArray)?.firstOrNull()?.jsonObject
        val release = (best["releases"] as? JsonArray)?.firstOrNull()?.jsonObject
        val tagNames = (best["tags"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.string("name") }
        return MusicBrainzMatch(
            title = best.string("title"),
            artist = credit?.string("name"),
            album = release?.string("title"),
            releaseDate = release?.string("date"),
            genres = tagNames.joinToString(", "),
        )
    }

    private fun fetchLastFmTags(song: SongEntity): List<String>? {
        val apiKey = System.getenv("INAMI_LASTFM_API_KEY")?.takeIf(String::isNotBlank) ?: return null
        val root = getJson(
            "https://ws.audioscrobbler.com/2.0/?method=track.getInfo&api_key=${encode(apiKey)}&artist=${encode(song.artist)}&track=${encode(song.title)}&format=json",
        )?.jsonObject ?: return null
        return (root["track"]?.jsonObject?.get("toptags")?.jsonObject?.get("tag") as? JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.string("name") }?.take(8)?.takeIf(List<String>::isNotEmpty)
    }

    private fun fetchBandcampArtwork(artist: String, album: String): String? {
        if (artist.isBlank() || album.isBlank()) return null
        val host = artist.lowercase().replace(Regex("[^a-z0-9]"), "").takeIf(String::isNotBlank) ?: return null
        val slug = album.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        val html = getText("https://$host.bandcamp.com/album/$slug") ?: return null
        return Regex("<meta\\s+property=[\\\"']og:image[\\\"']\\s+content=[\\\"']([^\\\"']+)", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.decodeHtml()
    }

    private fun fetchWikimediaArtist(artist: String): String? {
        val root = getJson(
            "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrsearch=${encode("$artist musician")}&gsrnamespace=6&gsrlimit=5&prop=imageinfo&iiprop=url&format=json&origin=*",
        )?.jsonObject ?: return null
        val pages = root["query"]?.jsonObject?.get("pages")?.jsonObject?.values.orEmpty()
        return pages.mapNotNull { page ->
            (page.jsonObject["imageinfo"] as? JsonArray)?.firstOrNull()?.jsonObject?.string("thumburl")
                ?: (page.jsonObject["imageinfo"] as? JsonArray)?.firstOrNull()?.jsonObject?.string("url")
        }.firstOrNull()
    }

    private fun fetchDeezerArtist(artist: String): String? {
        val items = getJson("https://api.deezer.com/search/artist?q=${encode(artist)}&limit=3")
            ?.jsonObject?.get("data") as? JsonArray ?: return null
        val best = items.mapNotNull { it as? JsonObject }.maxByOrNull { matchScore(artist, it.string("name")) }
        return best?.takeIf { matchScore(artist, it.string("name")) >= 0.6 }?.string("picture_xl")
    }

    private fun fetchComments(
        song: SongEntity,
        options: Set<MetadataEnricherOption>,
        includeAvatars: Boolean,
    ): List<SongComment> = buildList {
        if (MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC in options) {
            addAll(fetchNewPipeComments(song, youtube = true, includeAvatars = includeAvatars))
        }
        if (MetadataEnricherOption.COMMENTS_SOUNDCLOUD in options) {
            addAll(fetchNewPipeComments(song, youtube = false, includeAvatars = includeAvatars))
        }
        if (MetadataEnricherOption.COMMENTS_LAST_FM in options) {
            addAll(fetchLastFmShouts(song, includeAvatars))
        }
    }.distinctBy { "${it.provider}|${it.user}|${it.text}" }.take(150)

    private fun fetchNewPipeComments(
        song: SongEntity,
        youtube: Boolean,
        includeAvatars: Boolean,
    ): List<SongComment> {
        DesktopNewPipe.ensureInitialized(client)
        val service = if (youtube) ServiceList.YouTube else ServiceList.SoundCloud
        val streamUrl = song.mediaUri
        val targetUrl = if (!streamUrl.isNullOrBlank() && ((youtube && ("youtube.com" in streamUrl || "youtu.be" in streamUrl)) || (!youtube && "soundcloud.com" in streamUrl))) {
            streamUrl
        } else {
            val extractor = service.getSearchExtractor("${song.artist} ${song.title}")
            extractor.fetchPage()
            val candidates = extractor.initialPage.items.filterIsInstance<StreamInfoItem>().take(if (youtube) 2 else 5)
            val selected = candidates.maxByOrNull { candidate ->
                matchScore(song.title, candidate.name) * 0.7 + matchScore(song.artist, candidate.uploaderName) * 0.3
            } ?: return emptyList()
            if (matchScore(song.title, selected.name) < 0.35) return emptyList()
            selected.url
        }
        val info = CommentsInfo.getInfo(service, targetUrl)
        val provider = if (youtube) "YouTube Music" else "SoundCloud"
        return info.relatedItems.mapNotNull { item -> item.toCachedComment(provider, includeAvatars) }
    }

    private fun fetchLastFmShouts(song: SongEntity, includeAvatars: Boolean): List<SongComment> {
        val url = "https://www.last.fm/music/${encode(song.artist)}/_/${encode(song.title)}/+shoutbox?sort=popular"
        val html = getText(url) ?: return emptyList()
        return Regex(
            "<li[^>]*class=[\\\"'][^\\\"']*shout-list-item[^\\\"']*[\\\"'][^>]*>([\\s\\S]*?)</li>",
            RegexOption.IGNORE_CASE,
        ).findAll(html).mapNotNull { match ->
            val block = match.groupValues[1]
            val text = Regex("<div[^>]*class=[\\\"'][^\\\"']*shout-body[^\\\"']*[\\\"'][^>]*>[\\s\\S]*?<p[^>]*>([\\s\\S]*?)</p>", RegexOption.IGNORE_CASE)
                .find(block)?.groupValues?.getOrNull(1)?.stripHtml()?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val user = Regex("class=[\\\"'][^\\\"']*shout-user[^\\\"']*[\\\"'][^>]*>[\\s\\S]*?<a[^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE)
                .find(block)?.groupValues?.getOrNull(1)?.stripHtml()?.ifBlank { "Unknown" } ?: "Unknown"
            val avatar = if (includeAvatars) Regex("<img[^>]+src=[\\\"']([^\\\"']+)", RegexOption.IGNORE_CASE)
                .find(block)?.groupValues?.getOrNull(1)?.decodeHtml().orEmpty() else ""
            SongComment(provider = "Last.fm", user = user, text = text, profile = avatar)
        }.take(50).toList()
    }

    private fun fetchCustomProvider(
        song: SongEntity,
        provider: com.tanos.inami.model.CustomMetadataProvider,
    ): Map<String, String> {
        val substitutions = mapOf("title" to song.title, "artist" to song.artist, "album" to song.album)
        fun render(template: String): String = substitutions.entries.fold(template) { value, (key, replacement) ->
            value.replace("{$key}", encode(replacement)).replace("{{$key}}", encode(replacement))
        }
        val request = Request.Builder().url(render(provider.urlTemplate)).apply {
            provider.headers.forEach { (key, value) -> header(key, render(value)) }
            if (provider.method == com.tanos.inami.model.CustomProviderHttpMethod.POST) {
                post(render(provider.requestBodyTemplate).toRequestBody("application/json".toMediaType()))
            }
        }.build()
        val root = client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "${provider.name}: HTTP ${response.code}" }
            json.parseToJsonElement(response.body?.string().orEmpty())
        }.atPath(provider.rootPath)
        return provider.mappings.mapNotNull { (field, path) ->
            root.atPath(path).primitiveContent()?.let { field to it }
        }.toMap()
    }

    override fun retry() {
        lastRequest?.let { enrich(it.first, it.second) }
    }

    override fun cancel() {
        job?.cancel()
        stateMutable.value = MetadataJobState.Idle
    }

    override fun applyToFiles() {
        if (job?.isActive == true) return
        job = scope.launch {
            val rows = metadataCacheDao.allForBackup().filter { it.enriched }
            var successful = 0
            val failures = mutableListOf<String>()
            rows.forEachIndexed { index, row ->
                stateMutable.value = MetadataJobState.Running("Writing tags", index, rows.size)
                runCatching {
                    val source = uriToPath(row.mediaUri)
                    check(source.isRegularFile()) { "Audio file is missing" }
                    val backup = uniqueBackup(source)
                    Files.copy(source, backup, StandardCopyOption.COPY_ATTRIBUTES)
                    try {
                        val audio = AudioFileIO.read(source.toFile())
                        val tag = audio.tagOrCreateAndSetDefault
                        row.title?.takeIf(String::isNotBlank)?.let { tag.setField(FieldKey.TITLE, it) }
                        row.artist?.takeIf(String::isNotBlank)?.let { tag.setField(FieldKey.ARTIST, it) }
                        row.album?.takeIf(String::isNotBlank)?.let { tag.setField(FieldKey.ALBUM, it) }
                        row.genres.takeIf(String::isNotBlank)?.let { tag.setField(FieldKey.GENRE, it) }
                        row.lyrics?.takeIf(String::isNotBlank)?.let { tag.setField(FieldKey.LYRICS, it) }
                        row.releaseDate?.take(4)?.toIntOrNull()?.let { tag.setField(FieldKey.YEAR, it.toString()) }
                        AudioFileIO.write(audio)
                        check(source.isRegularFile() && Files.size(source) > 0L) { "Tag writer produced an empty file" }
                        successful++
                    } catch (error: Throwable) {
                        Files.copy(backup, source, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES)
                        throw error
                    }
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    failures += "${row.mediaUri.substringAfterLast('/').substringAfterLast('\\')}: ${error.message ?: "write failed"}"
                }
            }
            val report = buildString {
                append("Updated $successful files · ${failures.size} failed · backups kept")
                if (failures.isNotEmpty()) append("\n").append(failures.joinToString("\n"))
            }
            stateMutable.value = MetadataJobState.Completed(report, successful, failures.size)
        }
    }

    override fun scanHigherQuality() {
        scope.launch {
            candidatesMutable.value = songDao.getAllActive().map(SongEntity::toSong).filter(Song::needsHigherQuality)
        }
    }

    override fun refreshInspector() {
        scope.launch {
            inspectorMutable.value = songDao.getAllActive().map { song ->
                val cache = metadataCacheDao.get(song.id)
                MetadataInspectorItem(
                    song.toSong(),
                    buildMap {
                        cache?.title?.let { put("Title", it) }
                        cache?.artist?.let { put("Artist", it) }
                        cache?.album?.let { put("Album", it) }
                        cache?.releaseDate?.let { put("Release date", it) }
                        cache?.genres?.takeIf(String::isNotBlank)?.let { put("Genres", it) }
                        cache?.sources?.takeIf(String::isNotBlank)?.let { put("Sources", it) }
                        cache?.lyricsOrigin?.let { put("Lyrics origin", it) }
                    },
                )
            }
        }
    }

    private fun getJson(url: String, headers: Map<String, String> = emptyMap()): JsonElement? =
        getText(url, headers)?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() }

    private fun getText(url: String, headers: Map<String, String> = emptyMap()): String? = client.newCall(
        Request.Builder().url(url).header("User-Agent", DESKTOP_USER_AGENT).apply {
            headers.forEach { (name, value) -> header(name, value) }
        }.build(),
    ).execute().use { response ->
        if (!response.isSuccessful) return null
        response.body?.string()
    }

    private fun uniqueBackup(source: Path): Path {
        val directory = backupDirectory.resolve(System.currentTimeMillis().toString()).also(Path::createDirectories)
        var target = directory.resolve(source.fileName.toString())
        var index = 2
        while (target.exists()) target = directory.resolve("${source.fileName}.$index").also { index++ }
        return target
    }

    override fun close() {
        job?.cancel()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
        scope.cancel()
    }

    internal suspend fun fetchOnlineLyrics(title: String, artist: String, album: String, options: Set<MetadataEnricherOption>): Pair<String, String>? = withContext(Dispatchers.IO) {
        val dummy = SongEntity(
            mediaUri = "",
            displayName = title,
            title = title,
            artist = artist,
            album = album,
            durationMs = 0,
        )
        LYRIC_PROVIDER_ORDER.firstNotNullOfOrNull { (option, label) ->
            if (option !in options) null else runCatching { fetchLyrics(option, dummy) }.getOrNull()?.let { it to label }
        }
    }

    private companion object {
        const val METADATA_REQUEST_DELAY_MS = 120L
        const val MUSICBRAINZ_REQUEST_DELAY_MS = 1_050L
        val LYRIC_OPTIONS = setOf(
            MetadataEnricherOption.LYRICS_LRCLIB,
            MetadataEnricherOption.LYRICS_NETEASE,
            MetadataEnricherOption.LYRICS_VOCADB,
            MetadataEnricherOption.LYRICS_QQ,
            MetadataEnricherOption.LYRICS_MUSIXMATCH,
        )
        val TAG_OPTIONS = setOf(
            MetadataEnricherOption.TAGS_ITUNES,
            MetadataEnricherOption.TAGS_LAST_FM,
            MetadataEnricherOption.TAGS_MUSICBRAINZ,
        )
        val COVER_OPTIONS = setOf(MetadataEnricherOption.COVERS_ITUNES, MetadataEnricherOption.COVERS_BANDCAMP)
        val COMMENT_OPTIONS = setOf(
            MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC,
            MetadataEnricherOption.COMMENTS_SOUNDCLOUD,
            MetadataEnricherOption.COMMENTS_LAST_FM,
        )
        val LYRIC_PROVIDER_ORDER = listOf(
            MetadataEnricherOption.LYRICS_LRCLIB to "LRCLIB",
            MetadataEnricherOption.LYRICS_NETEASE to "NetEase",
            MetadataEnricherOption.LYRICS_VOCADB to "VocaDB",
            MetadataEnricherOption.LYRICS_QQ to "QQ Music",
            MetadataEnricherOption.LYRICS_MUSIXMATCH to "Musixmatch",
        )
    }
}

private data class MusicBrainzMatch(
    val title: String?,
    val artist: String?,
    val album: String?,
    val releaseDate: String?,
    val genres: String,
)

private fun SongEntity.filePath(): Path? = runCatching { uriToPath(mediaUri) }.getOrNull()

private fun uriToPath(value: String): Path = when {
    value.startsWith("file:") -> Path.of(java.net.URI(value))
    else -> Path.of(value)
}.toAbsolutePath().normalize()

private fun SongEntity.toSong() = Song(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    trackNumber = trackNumber ?: 0,
    year = year ?: 0,
    artworkUri = artworkUri,
    sourceUri = mediaUri,
    source = SongSource.LOCAL,
    trackGainDb = trackGainDb,
    albumGainDb = albumGainDb,
    mimeType = mimeType.takeIf(String::isNotBlank),
    sizeBytes = sizeBytes,
    bitrate = bitrate,
    sampleRate = sampleRate,
    discNumber = discNumber ?: 0,
    dateAddedSec = dateAddedSec,
)

private fun Song.needsHigherQuality(): Boolean {
    val extension = sourceUri.substringBefore('?').substringAfterLast('.', "").lowercase()
    val lossless = extension in setOf("flac", "wav", "wave", "alac", "aiff", "aif", "ape") ||
        mimeType.orEmpty().contains("flac", true) || (bitrate ?: 0) >= 700_000
    return !lossless
}

private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)

private fun matchScore(expected: String, candidate: String?): Double {
    val a = expected.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().split(' ').filter(String::isNotBlank).toSet()
    val b = candidate.orEmpty().lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().split(' ').filter(String::isNotBlank).toSet()
    if (a.isEmpty() || b.isEmpty()) return 0.0
    return (a intersect b).size.toDouble() / (a union b).size
}

private fun JsonObject.string(name: String): String? = get(name)?.jsonPrimitive?.contentOrNull

private fun JsonElement.atPath(path: String): JsonElement {
    if (path.isBlank()) return this
    return path.replace("[", ".").replace("]", "").split('.').filter(String::isNotBlank).fold(this) { current, part ->
        when (current) {
            is JsonObject -> current[part] ?: return current
            is JsonArray -> current.getOrNull(part.toIntOrNull() ?: -1) ?: return current
            else -> return current
        }
    }
}

private fun JsonElement.primitiveContent(): String? = runCatching { jsonPrimitive.contentOrNull }.getOrNull()

private fun CommentsInfoItem.toCachedComment(provider: String, includeAvatar: Boolean): SongComment? {
    val body = commentText?.content?.stripHtml().orEmpty()
    if (body.isBlank()) return null
    val position = streamPosition.takeIf { it != CommentsInfoItem.NO_STREAM_POSITION && it >= 0 }?.times(1_000L)
    return SongComment(
        provider = provider,
        user = uploaderName?.trim().orEmpty().ifBlank { "Unknown" },
        text = body,
        profile = if (includeAvatar) uploaderAvatars.maxByOrNull { it.width }?.url.orEmpty() else "",
        date = uploadDate?.instant?.toString() ?: textualUploadDate.orEmpty(),
        streamPositionMs = position,
    )
}

private fun String.stripHtml(): String = replace(Regex("<[^>]+>"), " ")
    .replace(Regex("\\s+"), " ")
    .decodeHtml()
    .trim()

private fun String.decodeHtml(): String = replace("&amp;", "&")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&lt;", "<")
    .replace("&gt;", ">")

private fun String?.decodeComments(): List<SongComment> = this?.takeIf(String::isNotBlank)?.let { raw ->
    runCatching { Json { ignoreUnknownKeys = true }.decodeFromString<List<SongComment>>(raw) }.getOrDefault(emptyList())
}.orEmpty()
