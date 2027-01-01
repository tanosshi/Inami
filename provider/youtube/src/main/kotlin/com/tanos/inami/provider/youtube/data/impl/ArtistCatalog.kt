package com.tanos.inami.provider.youtube.data.impl

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.common.isOtherVersionOf
import com.tanos.inami.data.YouTubeMusicParser
import com.tanos.inami.data.albumTitle
import com.tanos.inami.data.findFirstString
import com.tanos.inami.data.findPlaylistContinuationToken
import com.tanos.inami.data.findThumbnail
import com.tanos.inami.data.metadata.albumsAgree
import com.tanos.inami.data.metadata.catalogWords
import com.tanos.inami.data.metadata.creditsShareAct
import com.tanos.inami.data.stringValue
import com.tanos.inami.data.walkObjects
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.ArtistDiscography
import com.tanos.inami.model.ArtistRelease
import com.tanos.inami.model.ReleaseType
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.security.MessageDigest

/**
 * Artist discographies from the public YouTube Music catalog, kept on disk: a release's songs do not change once it
 * is out, so opening an artist again costs one request at most.
 */
internal class ArtistCatalog(
    private val cacheDir: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val request: suspend (endpoint: String, payload: JsonObject) -> JsonElement,
) {
    suspend fun discography(artistName: String): ArtistDiscography? {
        val name = ArtistCredit.billedAct(artistName)
        if (name.isEmpty()) return null
        return cached("artist_" + name.lowercase(), DISCOGRAPHY_TTL_MS, ArtistDiscography.serializer()) {
            fetchDiscography(name)
        }
    }

    suspend fun releaseTracks(release: ArtistRelease): List<RemoteTrack> =
        cached("release_" + release.id, RELEASE_TTL_MS, TrackList) {
            val pages = browsePages(release.id)
            val credit = pages.firstOrNull()?.let(::parseReleaseCredit) ?: release.artist
            pages.flatMap { parseReleaseTracks(it, release, credit) }.distinctBy(RemoteTrack::sourceId)
        }.orEmpty()

    suspend fun songOnAlbum(title: String, artist: String, album: String, durationMs: Long): RemoteTrack? {
        val release = cached("album_${artist.lowercase()}_${album.lowercase()}", RELEASE_TTL_MS, ArtistRelease.serializer()) {
            val words = catalogWords(album)
            parseAlbumResults(request("search", buildAlbumSearchBody("$artist $album")))
                .filter { albumsAgree(album, it.title) && creditsShareAct(artist, it.artist) }
                .maxByOrNull { if (catalogWords(it.title) == words) 1 else 0 }
        } ?: return null
        return releaseTracks(release).firstOrNull { song ->
            val score = TrackMatching.score(title, artist, durationMs, song.title, song.artist, song.durationMs)
            score != null && score >= TrackMatching.SameRecording && !song.isOtherVersionOf(title) &&
                TrackMatching.sameLength(durationMs, song.durationMs)
        }?.let { it.copy(youtubeInfo = YouTubeMusicResultInfo(videoId = it.sourceId, resultType = "song")) }
    }

    suspend fun songs(discography: ArtistDiscography): List<RemoteTrack> {
        val playlist = discography.songsPlaylistId ?: return emptyList()
        return cached("songs_$playlist", DISCOGRAPHY_TTL_MS, TrackList) {
            browsePages(playlist).flatMap(::parseSongRows).distinctBy(RemoteTrack::sourceId)
        }.orEmpty()
    }

    private suspend fun fetchDiscography(name: String): ArtistDiscography? {
        val results = parseArtistResults(request("search", buildArtistSearchBody(name)))
        val artist = pickArtist(name, results) ?: return null
        val page = request("browse", buildBrowseBody(artist.browseId))
        val releases = coroutineScope {
            parseReleaseShelves(page, artist.name).map { shelf ->
                async {
                    val all = shelf.more ?: return@async shelf.releases
                    parseReleases(request("browse", buildBrowseBody(all.browseId, all.params)), artist.name)
                        .ifEmpty { shelf.releases }
                }
            }.awaitAll()
        }.flatten().distinctBy(ArtistRelease::id)
        return ArtistDiscography(
            artistName = artist.name,
            imageUrl = (page as? JsonObject)?.get("header")?.findThumbnail(),
            songsPlaylistId = parseSongsPlaylistId(page),
            releases = releases,
        )
    }

    private suspend fun browsePages(browseId: String): List<JsonElement> {
        val pages = mutableListOf(request("browse", buildBrowseBody(browseId)))
        val seen = HashSet<String>()
        while (pages.size < MAX_PAGES) {
            val token = pages.last().findPlaylistContinuationToken()?.takeIf(seen::add) ?: break
            pages += request("browse", buildContinuationBody(token))
        }
        return pages
    }

    /** A saved copy while it is fresh, else [load]; an older copy still beats a failed request. */
    private suspend fun <T : Any> cached(key: String, ttlMs: Long, serializer: KSerializer<T>, load: suspend () -> T?): T? {
        val file = File(cacheDir, key.sha1() + ".json")
        val saved = read(file, serializer)
        if (saved != null && now() - file.lastModified() in 0..ttlMs) return saved
        val loaded = try {
            load()
        } catch (error: Exception) {
            if (error is CancellationException || saved == null) throw error
            return saved
        }
        if (loaded != null && !(loaded is Collection<*> && loaded.isEmpty())) write(file, serializer, loaded)
        return loaded
    }

    private fun <T> read(file: File, serializer: KSerializer<T>): T? = runCatching {
        if (file.isFile) catalogJson.decodeFromString(serializer, file.readText()) else null
    }.getOrNull()

    private fun <T> write(file: File, serializer: KSerializer<T>, value: T) {
        runCatching {
            cacheDir.mkdirs()
            val pending = File.createTempFile("pending", null, cacheDir)
            pending.writeText(catalogJson.encodeToString(serializer, value))
            pending.setLastModified(now())
            if (!pending.renameTo(file)) {
                file.delete()
                if (!pending.renameTo(file)) pending.delete()
            }
            trim()
        }
    }

    @Synchronized
    private fun trim() {
        val files = cacheDir.listFiles() ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy(File::lastModified).take(files.size - MAX_FILES * 3 / 4).forEach(File::delete)
    }

    private companion object {
        const val DISCOGRAPHY_TTL_MS = 12 * 60 * 60 * 1_000L
        const val RELEASE_TTL_MS = 30 * 24 * 60 * 60 * 1_000L
        const val MAX_PAGES = 20
        const val MAX_FILES = 1_200
        val TrackList = ListSerializer(RemoteTrack.serializer())
    }
}

internal data class ArtistResult(val browseId: String, val name: String)

internal data class BrowseTarget(val browseId: String, val params: String?)

/** One row of releases on an artist page; [more] opens the full list when the row is only a preview. */
internal data class ReleaseShelf(val releases: List<ArtistRelease>, val more: BrowseTarget?)

internal fun buildArtistSearchBody(query: String): JsonObject = buildJsonObject {
    put("query", query)
    put("params", "EgWKAQIgAWoKEAkQChAFEAMQBA%3D%3D")
}

internal fun buildAlbumSearchBody(query: String): JsonObject = buildJsonObject {
    put("query", query)
    put("params", "EgWKAQIYAWoKEAkQChAFEAMQBA%3D%3D")
}

internal fun buildBrowseBody(browseId: String, params: String? = null): JsonObject = buildJsonObject {
    put("browseId", browseId)
    if (params != null) put("params", params)
}

internal fun parseArtistResults(root: JsonElement): List<ArtistResult> = buildList {
    root.walkObjects { node ->
        val row = node["musicResponsiveListItemRenderer"] as? JsonObject ?: return@walkObjects
        val browseId = row["navigationEndpoint"]?.findFirstString("browseId")?.takeIf { it.startsWith("UC") }
            ?: return@walkObjects
        val name = row.columnText(0) ?: return@walkObjects
        add(ArtistResult(browseId, name))
    }
}

/** Album rows of a search; their second line reads "Album • Artist • 2006". */
internal fun parseAlbumResults(root: JsonElement): List<ArtistRelease> = root.songRows().mapNotNull { row ->
    val id = row["navigationEndpoint"]?.findFirstString("browseId")?.takeIf { it.startsWith("MPRE") } ?: return@mapNotNull null
    val details = row.columnText(1).orEmpty()
    ArtistRelease(
        id = id,
        title = row.columnText(0) ?: return@mapNotNull null,
        artist = details.split(" • ").getOrNull(1) ?: return@mapNotNull null,
        type = releaseType(details.substringBefore(" • ")),
        year = YEAR.find(details.substringAfterLast(" • "))?.value?.toInt(),
        artworkUrl = row["thumbnail"]?.findThumbnail(),
    )
}

/**
 * The searched artist among [results]: the same name first, then another form of it ("Hikaru Utada" is listed as
 * "Utada", but "John" is not "John Legend"). The catalog lists names in Latin letters, so for a name written in another script its top
 * answer is taken. Anyone else is a different artist.
 */
internal fun pickArtist(name: String, results: List<ArtistResult>): ArtistResult? {
    val wanted = name.artistWords()
    if (wanted.isEmpty()) return results.firstOrNull()
    val compact = wanted.joinToString("")
    results.firstOrNull { it.name.artistWords().joinToString("") == compact }?.let { return it }
    val top = results.firstOrNull() ?: return null
    val topWords = top.name.artistWords()
    val samePerson = topWords.isNotEmpty() && 
        (wanted.containsAll(topWords) || (wanted.size > 1 && topWords.containsAll(wanted)))
    val otherScript = name.none(Char::isLatinLetter) && top.name.any(Char::isLatinLetter)
    return top.takeIf { samePerson || otherScript }
}

internal fun parseReleaseShelves(page: JsonElement, artist: String): List<ReleaseShelf> = buildList {
    page.walkObjects { node ->
        val shelf = node["musicCarouselShelfRenderer"] as? JsonObject ?: return@walkObjects
        val header = shelf["header"] ?: return@walkObjects
        val title = (header.firstObject("musicCarouselShelfBasicHeaderRenderer")?.get("title")).runText().orEmpty()
        if (!RELEASE_SHELF.containsMatchIn(title)) return@walkObjects
        val releases = shelf["contents"]?.let { parseReleases(it, artist) }.orEmpty()
        if (releases.isEmpty()) return@walkObjects
        val more = header.firstObject("moreContentButton")?.firstObject("browseEndpoint")
            ?.let { endpoint ->
                endpoint["browseId"].stringValue()?.let { BrowseTarget(it, endpoint["params"].stringValue()) }
            }
        add(ReleaseShelf(releases, more))
    }
}

internal fun parseReleases(root: JsonElement, artist: String): List<ArtistRelease> = buildList {
    root.walkObjects { node ->
        val tile = node["musicTwoRowItemRenderer"] as? JsonObject ?: return@walkObjects
        val id = tile["navigationEndpoint"]?.findFirstString("browseId")?.takeIf { it.startsWith("MPRE") }
            ?: return@walkObjects
        val title = tile["title"].runText() ?: return@walkObjects
        val subtitle = tile["subtitle"].runText().orEmpty()
        add(
            ArtistRelease(
                id = id,
                title = title,
                artist = artist,
                type = releaseType(subtitle),
                year = YEAR.find(subtitle)?.value?.toInt(),
                artworkUrl = tile["thumbnailRenderer"]?.findThumbnail(),
            ),
        )
    }
}

internal fun parseSongsPlaylistId(page: JsonElement): String? {
    var id: String? = null
    page.walkObjects { node ->
        if (id != null) return@walkObjects
        val shelf = node["musicShelfRenderer"] as? JsonObject ?: return@walkObjects
        id = shelf["bottomEndpoint"]?.findFirstString("browseId")?.takeIf { it.startsWith("VL") }
    }
    return id
}

internal fun parseReleaseCredit(root: JsonElement): String? =
    root.firstObject("musicResponsiveHeaderRenderer")?.get("straplineTextOne").runText()

internal fun parseReleaseTracks(root: JsonElement, release: ArtistRelease, credit: String): List<RemoteTrack> =
    root.songRows().mapNotNull { row ->
        row.toTrack(album = release.title, artworkUrl = release.artworkUrl, fallbackArtist = credit)
    }

private fun parseSongRows(root: JsonElement): List<RemoteTrack> = root.songRows().mapNotNull { row ->
    row.toTrack(album = row.albumTitle(), artworkUrl = row["thumbnail"]?.findThumbnail(), fallbackArtist = null)
}

/** Song rows only: a release page also carries rows of "Releases for you" tiles. */
private fun JsonElement.songRows(): List<JsonObject> = buildList {
    walkObjects { node -> (node["musicResponsiveListItemRenderer"] as? JsonObject)?.let(::add) }
}

private fun JsonObject.toTrack(album: String?, artworkUrl: String?, fallbackArtist: String?): RemoteTrack? {
    // A greyed out row has no video behind it.
    val videoId = (this["playlistItemData"] as? JsonObject)?.get("videoId").stringValue() ?: return null
    val title = columnText(0) ?: return null
    val length = (this["fixedColumns"] as? JsonArray)?.firstOrNull()
        ?.firstObject("musicResponsiveListItemFixedColumnRenderer")?.get("text").runText()
    return RemoteTrack(
        sourceId = videoId,
        sourceUrl = "https://music.youtube.com/watch?v=$videoId",
        title = title,
        artist = columnText(1) ?: fallbackArtist,
        album = album,
        durationMs = length.clockMs(),
        thumbnailUrl = artworkUrl ?: YouTubeMusicParser.upscaleThumbnailUrl("https://i.ytimg.com/vi/$videoId/hqdefault.jpg"),
        backend = StreamSource.NEWPIPE,
        namedByCatalog = true,
    )
}

private fun releaseType(subtitle: String): ReleaseType = when {
    SINGLE.containsMatchIn(subtitle) -> ReleaseType.SINGLE
    EP.containsMatchIn(subtitle) -> ReleaseType.EP
    else -> ReleaseType.ALBUM
}

private fun JsonObject.columnText(index: Int): String? = (this["flexColumns"] as? JsonArray)?.getOrNull(index)
    ?.firstObject("musicResponsiveListItemFlexColumnRenderer")?.get("text").runText()

private fun JsonElement?.runText(): String? = ((this as? JsonObject)?.get("runs") as? JsonArray)
    ?.joinToString("") { (it as? JsonObject)?.get("text").stringValue().orEmpty() }
    ?.trim()
    ?.takeIf(String::isNotEmpty)

private fun JsonElement.firstObject(key: String): JsonObject? {
    when (this) {
        is JsonObject -> {
            (this[key] as? JsonObject)?.let { return it }
            for (child in values) child.firstObject(key)?.let { return it }
        }
        is JsonArray -> for (child in this) child.firstObject(key)?.let { return it }
        else -> Unit
    }
    return null
}

private fun String?.clockMs(): Long {
    val parts = this?.split(':')?.map { it.trim().toLongOrNull() ?: return 0L } ?: return 0L
    return parts.fold(0L) { total, part -> total * 60 + part } * 1_000L
}

private fun String.artistWords(): Set<String> =
    lowercase().split(NON_WORD).filterTo(LinkedHashSet(), String::isNotEmpty)

private fun Char.isLatinLetter(): Boolean =
    isLetter() && Character.UnicodeScript.of(code) == Character.UnicodeScript.LATIN

private fun String.sha1(): String =
    MessageDigest.getInstance("SHA-1").digest(toByteArray()).joinToString("") { "%02x".format(it) }

private val catalogJson = Json { ignoreUnknownKeys = true }
private val RELEASE_SHELF = Regex("\\b(albums?|singles?|eps?)\\b", RegexOption.IGNORE_CASE)
private val SINGLE = Regex("\\bsingle\\b", RegexOption.IGNORE_CASE)
private val EP = Regex("\\bep\\b", RegexOption.IGNORE_CASE)
private val YEAR = Regex("\\b(19|20)\\d{2}\\b")
private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
