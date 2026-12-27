package com.tanos.inami.provider.spotify.data

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SpotifyPlaylistSource
import com.tanos.inami.model.SpotifyCollection
import com.tanos.inami.model.SpotifyImportTrack
import com.tanos.inami.model.SpotifyPlaylistSnapshot
import com.tanos.inami.model.SpotifyPlaylistSummary
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Reads public Spotify playlists through the embed page's anonymous web token: the embed supplies the
 * first 100 songs, spclient supplies the canonical full item list, and remaining songs come from their
 * own embed pages. An album's embed lists its songs itself. No Spotify account or API key is involved.
 */
@Singleton
class SpotifyPlaylistSourceImpl @Inject constructor(
    private val httpClient: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : SpotifyPlaylistSource {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private var accessToken: String? = null
    private var accessTokenExpiresAtMs = 0L

    override suspend fun readPlaylist(playlistId: String): Result<SpotifyPlaylistSnapshot> =
        withContext(ioDispatcher) {
            try {
                Result.success(read(playlistId))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
        }

    override suspend fun readPlaylistSummary(playlistId: String): Result<SpotifyPlaylistSummary> =
        withContext(ioDispatcher) {
            try {
                val collection = collectionOf(playlistId)
                val entity = embedEntity(collection.kind, collection.id)
                val header = if (collection.isAlbum) null else listing(collection.id, SPCLIENT_HEADER_QUERY)
                Result.success(
                    SpotifyPlaylistSummary(
                        id = playlistId,
                        title = entity.string("name") ?: entity.string("title") ?: "Spotify ${collection.kind}",
                        owner = entity.string("subtitle")?.takeIf(String::isNotBlank),
                        description = header?.obj("attributes")?.string("description")?.plainDescription(),
                        coverUrl = coverUrl(entity),
                        totalTracks = header?.long("length")?.toInt()
                            ?: entity.array("trackList")?.size?.takeIf { it < EMBED_TRACK_LIMIT },
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
        }

    private suspend fun read(playlistId: String): SpotifyPlaylistSnapshot {
        val collection = collectionOf(playlistId)
        val entity = embedEntity(collection.kind, collection.id)
        val embedItems = entity.array("trackList").orEmpty().mapNotNull { it.asObject() }
        val embedById = buildMap {
            embedItems.forEach { item ->
                val trackId = item.string("uri")?.spotifyTrackId() ?: return@forEach
                put(trackId, item)
            }
        }
        val listing = if (collection.isAlbum) null else listing(collection.id)
        val contents = listing?.obj("contents")
        val listedItems = contents?.array("items")
        if (contents?.bool("truncated") == true) {
            throw SpotifyImportException("Spotify returned only part of this playlist. Try again in a moment.")
        }
        if (listedItems == null && embedItems.size >= EMBED_TRACK_LIMIT) {
            throw SpotifyImportException(
                if (collection.isAlbum) {
                    "Spotify shows only the first $EMBED_TRACK_LIMIT songs of an album this long, so it can't be imported in full."
                } else {
                    "Spotify returned only the first $EMBED_TRACK_LIMIT songs. Try again in a moment."
                },
            )
        }
        val uris = listedItems?.mapNotNull { it.asObject()?.string("uri") }
            ?: embedItems.mapNotNull { it.string("uri") }
        val slots = arrayOfNulls<SpotifyImportTrack>(uris.size)
        val missing = ArrayList<Pair<Int, String>>()
        uris.forEachIndexed { index, uri ->
            val trackId = uri.spotifyTrackId() ?: return@forEachIndexed
            val embedded = embedById[trackId]
            if (embedded != null) {
                slots[index] = SpotifyImportTrack(
                    uri = uri,
                    title = embedded.string("title") ?: embedded.string("name").orEmpty(),
                    artist = embedded.string("subtitle").orEmpty(),
                    durationMs = embedded.long("duration") ?: 0L,
                )
            } else {
                missing += index to trackId
            }
        }
        fillMissingTracks(missing, slots)
        val tracks = slots.filterNotNull().filter { it.title.isNotBlank() }
        if (tracks.isEmpty()) {
            throw SpotifyImportException("This Spotify ${collection.kind} has no songs that can be imported.")
        }
        val total = listing?.long("length")?.toInt() ?: uris.size
        return SpotifyPlaylistSnapshot(
            id = playlistId,
            title = entity.string("name") ?: entity.string("title") ?: "Spotify ${collection.kind}",
            owner = entity.string("subtitle"),
            description = listing?.obj("attributes")?.string("description"),
            coverUrl = coverUrl(entity),
            totalTracks = total,
            tracks = tracks,
            skippedTracks = (total - tracks.size).coerceAtLeast(0),
        )
    }

    private fun collectionOf(key: String): SpotifyCollection =
        requireNotNull(SpotifyCollection.ofKey(key)) { "That is not a Spotify playlist or album link." }

    private suspend fun fillMissingTracks(missing: List<Pair<Int, String>>, slots: Array<SpotifyImportTrack?>) {
        if (missing.isEmpty()) return
        val gate = Semaphore(TRACK_PARALLELISM)
        coroutineScope {
            missing.map { (index, trackId) ->
                async {
                    gate.withPermit {
                        val entity = try {
                            embedEntity("track", trackId)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            null
                        } ?: return@withPermit
                        slots[index] = SpotifyImportTrack(
                            uri = "spotify:track:$trackId",
                            title = entity.string("title") ?: entity.string("name").orEmpty(),
                            artist = entity.array("artists")
                                ?.mapNotNull { artist -> artist.asObject()?.string("name") }
                                ?.joinToString(", ")
                                .orEmpty(),
                            durationMs = entity.long("duration") ?: 0L,
                        )
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun embedEntity(kind: String, entityId: String): JsonObject {
        val html = get(EMBED_URL.format(kind, entityId), kind = kind)
        val raw = NEXT_DATA.find(html)?.groupValues?.getOrNull(1)
            ?: throw SpotifyImportException("Spotify did not return page data. Try again in a moment.")
        val props = parseObject(raw).obj("props")?.obj("pageProps")
            ?: throw SpotifyImportException("Spotify did not return page data. Try again in a moment.")
        captureSession(props)
        val entity = props.obj("state")?.obj("data")?.obj("entity")
        if (entity == null) {
            if (props["status"] != null) throw SpotifyImportException(unavailable(kind))
            throw SpotifyImportException("Spotify did not return this $kind.")
        }
        return entity
    }

    private suspend fun listing(playlistId: String, query: String = ""): JsonObject? {
        for (attempt in 0..1) {
            val token = token(playlistId) ?: return null
            val body = try {
                get(SPCLIENT_URL.format(playlistId) + query, bearer = token, accept = JSON_ACCEPT)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (refused: SpotifyImportException) {
                if (attempt == 0 && refused.status == 401) {
                    accessToken = null
                    continue
                }
                return null
            } catch (error: IOException) {
                return null
            }
            return runCatching { parseObject(body) }.getOrNull()
        }
        return null
    }

    private suspend fun token(playlistId: String): String? {
        val current = accessToken
        if (!current.isNullOrBlank() && System.currentTimeMillis() < accessTokenExpiresAtMs - TOKEN_SKEW_MS) {
            return current
        }
        accessToken = null
        embedEntity("playlist", playlistId)
        return accessToken
    }

    private fun captureSession(props: JsonObject) {
        val session = props.obj("state")?.obj("settings")?.obj("session") ?: return
        val token = session.string("accessToken") ?: return
        accessToken = token
        accessTokenExpiresAtMs = session.long("accessTokenExpirationTimestampMs") ?: 0L
    }

    private suspend fun get(
        url: String,
        bearer: String? = null,
        accept: String = HTML_ACCEPT,
        kind: String = "playlist",
    ): String {
        var lastError: IOException? = null
        for (attempt in 0 until MAX_ATTEMPTS) {
            if (attempt > 0) delay(RETRY_BASE_DELAY_MS shl (attempt - 1))
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Accept", accept)
                .apply { if (bearer != null) header("Authorization", "Bearer $bearer") }
                .build()
            val response = try {
                withContext(ioDispatcher) { httpClient.newCall(request).execute() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                lastError = error
                continue
            }
            response.use { result ->
                if (result.isSuccessful) return result.body?.string().orEmpty()
                if (result.code == 429 || result.code >= 500) {
                    lastError = IOException("Spotify answered HTTP ${result.code}")
                    return@use
                }
                throw SpotifyImportException(messageFor(result.code, kind), status = result.code)
            }
        }
        throw SpotifyImportException(
            "Spotify could not be reached. Check your connection and try again.",
            cause = lastError,
        )
    }

    private fun parseObject(raw: String): JsonObject =
        json.parseToJsonElement(raw) as? JsonObject
            ?: throw SpotifyImportException("Spotify returned unexpected page data.")

    private fun messageFor(code: Int, kind: String): String = when (code) {
        401, 403, 404 -> unavailable(kind)
        else -> "Spotify answered HTTP $code. Try again in a moment."
    }

    private fun unavailable(kind: String) = "This Spotify $kind is not public or no longer exists."

    /** The largest cover Spotify lists. The embed orders sources 640, 300, 60, so taking the last gave 60 px. */
    private fun coverUrl(entity: JsonObject): String? =
        largestImageUrl(entity.obj("coverArt")?.array("sources"))
            ?: largestImageUrl(entity.obj("visualIdentity")?.array("image"))

    private fun largestImageUrl(images: JsonArray?): String? =
        images.orEmpty()
            .mapNotNull { it.asObject() }
            .filter { it.string("url") != null }
            .maxByOrNull { maxOf(it.long("width") ?: 0L, it.long("maxWidth") ?: 0L) }
            ?.string("url")

    private companion object {
        const val EMBED_TRACK_LIMIT = 100
        const val MAX_ATTEMPTS = 3
        const val TRACK_PARALLELISM = 4
        const val TOKEN_SKEW_MS = 90_000L
        const val RETRY_BASE_DELAY_MS = 600L
        const val EMBED_URL = "https://open.spotify.com/embed/%s/%s"
        const val SPCLIENT_URL = "https://spclient.wg.spotify.com/playlist/v2/playlist/%s"
        const val SPCLIENT_HEADER_QUERY = "?decorate=attributes,length&from=0&length=0"
        const val HTML_ACCEPT = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
        const val JSON_ACCEPT = "application/json"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        val NEXT_DATA = Regex("<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
    }
}

internal class SpotifyImportException(
    message: String,
    val status: Int = 0,
    cause: Throwable? = null,
) : IOException(message, cause)

private fun String.spotifyTrackId(): String? =
    if (startsWith("spotify:track:")) removePrefix("spotify:track:").takeIf { it.length == 22 } else null

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }

private fun JsonObject.long(key: String): Long? =
    (this[key] as? JsonPrimitive)?.content?.toLongOrNull()

private fun JsonObject.bool(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()

private fun kotlinx.serialization.json.JsonElement.asObject(): JsonObject? = this as? JsonObject

private val HTML_TAG = Regex("<[^>]+>")
private val NUMERIC_ENTITY = Regex("&#(x?)([0-9A-Fa-f]+);")
private val NAMED_ENTITIES = mapOf("&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'", "&nbsp;" to " ")

/** Spotify descriptions carry inline anchors and HTML entities; previews need plain text. */
internal fun String.plainDescription(): String? {
    val decoded = NUMERIC_ENTITY.replace(replace(HTML_TAG, "")) { match ->
        val radix = if (match.groupValues[1].isEmpty()) 10 else 16
        match.groupValues[2].toIntOrNull(radix)?.takeIf(Character::isValidCodePoint)?.let { String(Character.toChars(it)) } ?: match.value
    }
    return NAMED_ENTITIES.entries.fold(decoded) { text, (entity, char) -> text.replace(entity, char) }
        .replace(Regex("\\s+"), " ")
        .trim()
        .takeIf { it.isNotEmpty() }
}
