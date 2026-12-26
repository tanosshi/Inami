package com.tanos.inami.data

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.model.RadioPage
import com.tanos.inami.model.YouTubeRecommendationMode
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RecommendationSource
import com.tanos.inami.model.RecommendationContentType
import com.tanos.inami.model.RecommendationPlayability
import kotlinx.serialization.json.*

object YouTubeMusicParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val TRACK_COUNT = Regex("(\\d[\\d,]*)\\s+(?:songs?|tracks?)", RegexOption.IGNORE_CASE)
    private val DURATION = Regex("\\d{1,2}:\\d{2}(?::\\d{2})?")
    private val SQUARE_SIZE = Regex("([/=])s(\\d+).*$")
    private val WIDTH_HEIGHT_SIZE = Regex("([/=])w(\\d+)-h\\d+[^&#]*$")
    const val TRACK_THUMBNAIL_SIZE = 544
    /** Playlist covers fill the poster header edge to edge, so they ask Google for the full-size image. */
    const val PLAYLIST_COVER_SIZE = 1200

    fun parsePlaylists(root: JsonElement): List<YouTubeMusicPlaylist> {
        val result = mutableListOf<YouTubeMusicPlaylist>()
        root.walkObjects { objectNode ->
            val twoRow = objectNode["musicTwoRowItemRenderer"] as? JsonObject
            val responsive = objectNode["musicResponsiveListItemRenderer"] as? JsonObject
            val renderer = twoRow ?: responsive ?: return@walkObjects
            
            val browseId = renderer.findStrings("browseId")
                .firstOrNull { it.startsWith("VL") || it.startsWith("PL") }
                ?: return@walkObjects
                
            val columns = responsive?.get("flexColumns")?.jsonArray.orEmpty()
                .map { it.allRunTexts() }
                
            val title = twoRow?.get("title")?.allRunTexts()?.firstOrNull()
                ?: columns.firstOrNull()?.firstOrNull()
                ?: renderer.findFirstString("text")
                ?: return@walkObjects
                
            val subtitle = if (twoRow != null) {
                twoRow["subtitle"]?.allRunTexts().orEmpty().joinToString(" ")
            } else {
                columns.drop(1).flatten().joinToString(" ")
            }
            
            result += YouTubeMusicPlaylist(
                id = browseId.removePrefix("VL"),
                title = title,
                trackCount = TRACK_COUNT.find(subtitle)?.groupValues?.getOrNull(1)
                    ?.replace(",", "")?.toIntOrNull(),
                thumbnailUrl = renderer.findThumbnail(PLAYLIST_COVER_SIZE),
            )
        }
        return result.distinctBy { it.id }
    }

    fun parseTracks(root: JsonElement): List<RemoteTrack> {
        val tracks = mutableListOf<RemoteTrack>()
        root.walkObjects { objectNode ->
            val responsive = objectNode["musicResponsiveListItemRenderer"] as? JsonObject
            val panel = objectNode["playlistPanelVideoRenderer"] as? JsonObject
            val renderer = responsive ?: panel ?: return@walkObjects
            
            val videoId = renderer.findFirstString("videoId") ?: return@walkObjects
            
            val columns = (renderer["flexColumns"] as? JsonArray)
                ?.map { it.allRunTexts() }
                .orEmpty()
            
            val title = if (responsive != null) {
                columns.getOrNull(0)?.firstOrNull()
            } else {
                renderer["title"]?.allRunTexts()?.firstOrNull()
            }
            if (title.isNullOrBlank()) return@walkObjects
            
            val artist = if (responsive != null) {
                columns.getOrNull(1)?.firstOrNull { it.isMeaningfulMetadata() }
                    ?: (renderer["flexColumns"] as? JsonArray)?.drop(1)?.firstNotNullOfOrNull { it.linkedArtistName() }
            } else {
                renderer["shortBylineText"]?.allRunTexts()?.firstOrNull { it.isMeaningfulMetadata() }
                    ?: renderer["longBylineText"]?.linkedArtistName()
            }
            
            val album = renderer.albumTitle()
            val durationText = renderer.findStrings("text").firstOrNull { DURATION.matches(it) }
            
            tracks += RemoteTrack(
                sourceId = videoId,
                sourceUrl = "https://music.youtube.com/watch?v=$videoId",
                title = title,
                artist = artist,
                album = album,
                durationMs = durationText.toDurationMs(),
                thumbnailUrl = renderer.findThumbnail(),
                backend = StreamSource.NEWPIPE,
                explicit = "MUSIC_EXPLICIT_BADGE" in renderer.findStrings("iconType"),
                youtubeInfo = YouTubeMusicResultInfo(
                    // Official catalog audio; anything else is a video whose title may name the act.
                    resultType = "song".takeIf { renderer.findFirstString("musicVideoType") == "MUSIC_VIDEO_TYPE_ATV" },
                    videoId = videoId,
                    channelIds = renderer.findStrings("browseId").filter { it.startsWith("UC") }.distinct(),
                ),
            )
        }
        return tracks.distinctBy { it.sourceId }
    }

    fun parsePlaylistMetadata(root: JsonElement, playlistId: String): YouTubeMusicPlaylist? {
        var microformat: JsonObject? = null
        var header: JsonObject? = null
        root.walkObjects { objectNode ->
            if (microformat == null) {
                microformat = objectNode["microformatDataRenderer"] as? JsonObject
            }
            if (header == null) {
                header = objectNode["musicResponsiveHeaderRenderer"] as? JsonObject
                    ?: objectNode["musicDetailHeaderRenderer"] as? JsonObject
            }
        }
        
        val title = header?.get("title")?.allRunTexts()?.firstOrNull()
            ?: (microformat?.get("title") as? JsonPrimitive)?.contentOrNull
        if (title.isNullOrBlank()) return null
        
        val subtitle = header?.get("secondSubtitle")?.allRunTexts().orEmpty().joinToString(" ")
        
        return YouTubeMusicPlaylist(
            id = playlistId.removePrefix("VL"),
            title = title,
            trackCount = TRACK_COUNT.find(subtitle)?.groupValues?.getOrNull(1)
                ?.replace(",", "")?.toIntOrNull(),
            thumbnailUrl = microformat?.get("thumbnail")?.findThumbnail(PLAYLIST_COVER_SIZE)
                ?: header?.get("thumbnail")?.findThumbnail(PLAYLIST_COVER_SIZE),
        )
    }

    fun parseRadioPage(
        root: JsonElement,
        mode: YouTubeRecommendationMode,
        requestedPlaylistId: String?,
        limit: Int,
    ): RadioPage {
        val playlistId = root.findStrings("playlistId")
            .firstOrNull { it.startsWith("RD") }
            ?: requestedPlaylistId
        val continuation = root.findContinuationToken()
        val candidates = parseTracks(root).take(limit).mapIndexed { index, track ->
            RecommendationCandidate(
                remoteId = track.sourceId,
                title = track.title,
                artists = listOfNotNull(track.artist?.takeIf(String::isNotBlank)),
                album = track.album,
                durationMs = track.durationMs.takeIf { it > 0L },
                artworkUrl = track.thumbnailUrl,
                sourceUrl = track.sourceUrl,
                source = RecommendationSource.YOUTUBE_MUSIC,
                providerRank = index,
                providerPlaylistId = playlistId,
                continuationContext = continuation,
                contentType = if (track.youtubeInfo?.resultType == "song") {
                    RecommendationContentType.SONG
                } else {
                    RecommendationContentType.UNKNOWN
                },
                explicit = track.explicit,
                playability = RecommendationPlayability.UNKNOWN,
                channelIds = track.youtubeInfo?.channelIds.orEmpty(),
            )
        }
        return RadioPage(
            candidates = candidates,
            providerPlaylistId = playlistId,
            continuation = continuation,
            youtubeMode = mode,
            source = RecommendationSource.YOUTUBE_MUSIC,
        )
    }

    fun extractInitialData(html: String): JsonElement? {
        val markers = listOf("var ytInitialData =", "window[\"ytInitialData\"] =", "ytInitialData =")
        for (marker in markers) {
            val markerIndex = html.indexOf(marker)
            if (markerIndex < 0) continue
            val start = html.indexOf('{', markerIndex + marker.length)
            val jsonStr = extractBalancedObject(html, start) ?: continue
            runCatching { json.parseToJsonElement(jsonStr) }.getOrNull()?.let { return it }
        }
        return null
    }

    fun countObjects(root: JsonElement, key: String): Int {
        var count = 0
        root.walkObjects { if (key in it) count++ }
        return count
    }

    private fun extractBalancedObject(text: String, start: Int): String? {
        if (start !in text.indices || text[start] != '{') return null
        var depth = 0
        var quoted = false
        var escaped = false
        for (index in start until text.length) {
            val char = text[index]
            if (quoted) {
                if (escaped) escaped = false
                else if (char == '\\') escaped = true
                else if (char == '"') quoted = false
            } else {
                when (char) {
                    '"' -> quoted = true
                    '{' -> depth++
                    '}' -> if (--depth == 0) return text.substring(start, index + 1)
                }
            }
        }
        return null
    }

    /** Raises a Google image URL to at least [size] px. Never lowers it: a 1200 px playlist cover stays 1200. */
    fun upscaleThumbnailUrl(url: String?, size: Int = TRACK_THUMBNAIL_SIZE): String? {
        if (url.isNullOrBlank()) return url
        val clean = if (url.startsWith("//")) "https:$url" else url
        return when {
            "googleusercontent.com" in clean || "ggpht.com" in clean ->
                clean.replace(SQUARE_SIZE) { match ->
                    if (match.groupValues[2].toInt() >= size) match.value
                    else "${match.groupValues[1]}s$size-c-k-c0x00ffffff-no-rj"
                }.replace(WIDTH_HEIGHT_SIZE) { match ->
                    if (match.groupValues[2].toInt() >= size) match.value
                    else "${match.groupValues[1]}w$size-h$size-l90-rj"
                }
            "i.ytimg.com/vi/" in clean ->
                clean.replace(Regex("/(default|mqdefault)\\.jpg"), "/hqdefault.jpg")
            else -> clean
        }
    }

    private fun String?.toDurationMs(): Long {
        val parts = this?.split(':')?.mapNotNull(String::toLongOrNull) ?: return 0L
        if (parts.size !in 2..3) return 0L
        return parts.fold(0L) { seconds, value -> seconds * 60 + value } * 1_000L
    }

    private fun JsonElement.linkedArtistName(): String? {
        var name: String? = null
        walkObjects { node ->
            if (name != null) return@walkObjects
            val pageType = node["navigationEndpoint"]?.findFirstString("pageType")
            if (pageType == "MUSIC_PAGE_TYPE_ARTIST" || pageType == "MUSIC_PAGE_TYPE_USER_CHANNEL") {
                name = node["text"]?.stringValue()?.trim()?.takeIf(String::isNotBlank)
            }
        }
        return name
    }

    private fun String.isMeaningfulMetadata(): Boolean =
        isNotBlank() && this != " • " && this != "·" && !DURATION.matches(this)
}

fun JsonElement?.stringValue(): String? =
    (this as? JsonPrimitive)?.contentOrNull

fun JsonElement.walkObjects(block: (JsonObject) -> Unit) {
    when (this) {
        is JsonObject -> {
            block(this)
            values.forEach { it.walkObjects(block) }
        }
        is JsonArray -> forEach { it.walkObjects(block) }
        else -> Unit
    }
}

fun JsonElement.findStrings(key: String): List<String> = buildList {
    fun visit(element: JsonElement) {
        when (element) {
            is JsonObject -> {
                element[key]?.stringValue()?.let(::add)
                element.values.forEach(::visit)
            }
            is JsonArray -> element.forEach(::visit)
            else -> Unit
        }
    }
    visit(this@findStrings)
}

fun JsonElement.findFirstString(key: String): String? {
    if (this is JsonObject) {
        this[key]?.stringValue()?.let { return it }
        for (child in values) child.findFirstString(key)?.let { return it }
    } else if (this is JsonArray) {
        for (child in this) child.findFirstString(key)?.let { return it }
    }
    return null
}

fun JsonElement.findContinuationToken(): String? {
    var token: String? = null
    walkObjects { objectNode ->
        if (token != null) return@walkObjects
        token = (objectNode["continuationCommand"] as? JsonObject)?.findFirstString("token")
            ?: (objectNode["nextContinuationData"] as? JsonObject)?.findFirstString("continuation")
            ?: (objectNode["reloadContinuationData"] as? JsonObject)?.findFirstString("continuation")
    }
    return token
}

private val PLAYLIST_SHELF_KEYS = listOf(
    "musicPlaylistShelfRenderer",
    "musicPlaylistShelfContinuation",
    "musicShelfRenderer",
    "musicShelfContinuation",
)

fun JsonElement.findPlaylistContinuationToken(): String? {
    var shelfFound = false
    var token: String? = null
    walkObjects { objectNode ->
        if (token != null) return@walkObjects
        val shelf = PLAYLIST_SHELF_KEYS.firstNotNullOfOrNull { key -> objectNode[key] as? JsonObject }
            ?: return@walkObjects
        shelfFound = true
        token = shelf.findContinuationToken()
    }
    return token?.takeIf { it.isNotBlank() }
        ?: if (shelfFound) null else findContinuationToken()?.takeIf { it.isNotBlank() }
}

fun JsonElement.allRunTexts(): List<String> =
    findStrings("text").map(String::trim).filter(String::isNotBlank)

/** The largest listed thumbnail, raised to at least [size] px; thumbnail lists run smallest first. */
fun JsonElement.findThumbnail(size: Int = YouTubeMusicParser.TRACK_THUMBNAIL_SIZE): String? {
    var best: String? = null
    var bestWidth = -1
    walkObjects { node ->
        val url = node["url"].stringValue() ?: return@walkObjects
        if ("ytimg.com" !in url && "googleusercontent.com" !in url) return@walkObjects
        val width = node["width"].stringValue()?.toIntOrNull() ?: 0
        if (width > bestWidth) {
            best = url
            bestWidth = width
        }
    }
    return YouTubeMusicParser.upscaleThumbnailUrl(best, size)
}

fun JsonElement.albumTitle(): String? {
    var album: String? = null
    walkObjects { objectNode ->
        val browseId = objectNode["navigationEndpoint"]?.findFirstString("browseId")
        if (album == null && browseId?.startsWith("MPRE") == true) {
            album = objectNode["text"]?.stringValue()?.trim()?.takeIf(String::isNotBlank)
        }
    }
    return album
}
