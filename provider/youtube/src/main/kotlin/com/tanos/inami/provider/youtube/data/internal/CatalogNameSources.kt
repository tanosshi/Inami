package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.network.http.HttpOriginTag
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

internal interface CatalogNameSource {
    val label: String

    /** Candidates in the catalog's own order; empty when it knows nothing. Throws when the request failed. */
    suspend fun search(query: String): List<CoverMatch>
}

internal class CatalogRateLimitedException(val retryAfterMs: Long) : IOException("rate limited for ${retryAfterMs / 1000} s")

@Singleton
internal class LyricsPlusNameSource @Inject constructor(
    private val client: OkHttpClient,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : CatalogNameSource {
    override val label = "LyricsPlus"

    override suspend fun search(query: String): List<CoverMatch> {
        val url = SEARCH_URL.toHttpUrl().newBuilder().addQueryParameter("q", query).build()
        val body = getJson(
            client,
            ioDispatcher,
            Request.Builder().url(url)
                .header("User-Agent", USER_AGENT)
                .tag(HttpOriginTag::class.java, HttpOriginTag("LyricsPlusNameSource.search", "provider.youtube"))
                .build(),
        )
        return (body["results"] as? JsonArray).orEmpty().mapNotNull { item ->
            val song = item as? JsonObject ?: return@mapNotNull null
            val title = song.text("title") ?: return@mapNotNull null
            val artist = song.text("artist") ?: return@mapNotNull null
            CoverMatch(
                artist = artist,
                title = title,
                album = song.text("album"),
                artworkUrl = song.text("albumArtUrl"),
                durationMs = (song["durationMs"] as? JsonPrimitive)?.longOrNull ?: 0L,
            )
        }
    }

    private companion object {
        const val SEARCH_URL = "https://lyricsplus.binimum.org/v1/songlist/search"
    }
}

/**
 * Spotify's catalog search through the web player's search query, with the anonymous token the embed
 * player hands out (the same token the playlist importer reads). The public Web API rejects that token
 * (shared quota, 429); the web player's own search accepts it. Spotify credits the performing artist,
 * never the uploading label.
 */
@Singleton
internal class SpotifyNameSource @Inject constructor(
    private val client: OkHttpClient,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : CatalogNameSource {
    override val label = "Spotify"

    private val tokenLock = Mutex()
    private var token: String? = null
    private var tokenExpiresAtMs = 0L

    override suspend fun search(query: String): List<CoverMatch> {
        val payload = buildJsonObject {
            put("operationName", "searchTracks")
            putJsonObject("variables") {
                put("searchTerm", query)
                put("offset", 0)
                put("limit", RESULT_LIMIT)
                put("numberOfTopResults", RESULT_LIMIT)
                put("includeAudiobooks", false)
                put("includePreReleases", false)
            }
            putJsonObject("extensions") {
                putJsonObject("persistedQuery") {
                    put("version", 1)
                    put("sha256Hash", SEARCH_TRACKS_HASH)
                }
            }
        }
        val request = Request.Builder().url(SEARCH_URL)
            .header("Authorization", "Bearer ${token()}")
            .header("User-Agent", USER_AGENT)
            .header("app-platform", "WebPlayer")
            .header("Accept-Language", "en")
            .tag(HttpOriginTag::class.java, HttpOriginTag("SpotifyNameSource.search", "provider.youtube"))
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        val body = try {
            getJson(client, ioDispatcher, request)
        } catch (unauthorized: UnauthorizedException) {
            tokenLock.withLock { token = null }
            throw unauthorized
        }
        // A rotated query hash answers with errors and no data: a failure, so three of them bench Spotify.
        val tracks = (((body["data"] as? JsonObject)?.get("searchV2") as? JsonObject)?.get("tracksV2") as? JsonObject)
            ?.get("items") as? JsonArray ?: throw IOException("Spotify search answered without tracks")
        return tracks.mapNotNull { entry ->
            val track = ((entry as? JsonObject)?.get("item") as? JsonObject)?.get("data") as? JsonObject
                ?: return@mapNotNull null
            val title = track.text("name") ?: return@mapNotNull null
            val artists = ((track["artists"] as? JsonObject)?.get("items") as? JsonArray).orEmpty()
                .mapNotNull { ((it as? JsonObject)?.get("profile") as? JsonObject)?.text("name") }
            if (artists.isEmpty()) return@mapNotNull null
            val album = track["albumOfTrack"] as? JsonObject
            val cover = ((album?.get("coverArt") as? JsonObject)?.get("sources") as? JsonArray).orEmpty()
                .mapNotNull { it as? JsonObject }
                .maxByOrNull { (it["width"] as? JsonPrimitive)?.longOrNull ?: 0L }
                ?.text("url")
                ?.replace(SMALL_COVER, LARGE_COVER)
            CoverMatch(
                artist = artists.joinToString(", "),
                title = bracketVersionSuffix(title),
                displayTitle = title.takeIf { it != bracketVersionSuffix(it) },
                album = album?.text("name"),
                artworkUrl = cover,
                durationMs = ((track["duration"] as? JsonObject)?.get("totalMilliseconds") as? JsonPrimitive)?.longOrNull ?: 0L,
            )
        }
    }

    private suspend fun token(): String = tokenLock.withLock {
        val current = token
        if (current != null && System.currentTimeMillis() < tokenExpiresAtMs - TOKEN_SKEW_MS) return current
        val html = runInterruptible(ioDispatcher) {
            val request = Request.Builder().url(EMBED_URL)
                .header("User-Agent", USER_AGENT)
                .tag(HttpOriginTag::class.java, HttpOriginTag("SpotifyNameSource.token", "provider.youtube"))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Spotify embed answered ${response.code}")
                response.body?.string().orEmpty()
            }
        }
        val fresh = ACCESS_TOKEN.find(html)?.groupValues?.get(1) ?: throw IOException("Spotify embed carried no token")
        token = fresh
        tokenExpiresAtMs = TOKEN_EXPIRY.find(html)?.groupValues?.get(1)?.toLongOrNull()
            ?: (System.currentTimeMillis() + FALLBACK_TOKEN_LIFETIME_MS)
        fresh
    }

    private companion object {
        const val SEARCH_URL = "https://api-partner.spotify.com/pathfinder/v2/query"
        const val SEARCH_TRACKS_HASH = "1d021289df50166c61630e02f002ec91182b518e56bcd681ac6b0640390c0245"
        const val SMALL_COVER = "ab67616d00001e02"
        const val LARGE_COVER = "ab67616d0000b273"
        const val EMBED_URL = "https://open.spotify.com/embed/track/4uLU6hMCjMI75M1A2tKUQC"
        const val RESULT_LIMIT = 5
        const val TOKEN_SKEW_MS = 60_000L
        const val FALLBACK_TOKEN_LIFETIME_MS = 30 * 60_000L
        val ACCESS_TOKEN = Regex("\"accessToken\":\"([^\"]+)\"")
        val TOKEN_EXPIRY = Regex("\"accessTokenExpirationTimestampMs\":(\\d+)")
    }
}

internal fun bracketVersionSuffix(title: String): String {
    val dash = title.lastIndexOf(" - ")
    if (dash <= 0) return title
    val head = title.substring(0, dash).trim()
    val suffix = title.substring(dash + 3).trim()
    return if (head.isEmpty() || suffix.isEmpty()) title else "$head ($suffix)"
}

/**
 * needs to follow last.fm standards (proper scrobbling)
 */
internal fun lastFmDashed(title: String): String? {
    val match = DASHABLE_TAIL.matchEntire(title.trim()) ?: return null
    val head = match.groupValues[1].trim()
    val tag = match.groupValues[2].trim()
    if (head.isEmpty() || NOT_A_VERSION.containsMatchIn(tag)) return null
    return "$head - $tag"
}

private val DASHABLE_TAIL = Regex("([^()\\[\\]]+?)\\s*\\(([^()\\[\\]]+)\\)")
private val NOT_A_VERSION = Regex("^(feat\\.?|ft\\.?|featuring|with|from|prod\\.?|by|vs\\.?)\\b", RegexOption.IGNORE_CASE)

private class UnauthorizedException(code: Int) : IOException("unauthorized ($code)")

private val JSON = Json { ignoreUnknownKeys = true }
private val JSON_MEDIA = "application/json;charset=UTF-8".toMediaType()

private const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"
private const val DEFAULT_RETRY_AFTER_MS = 60 * 60_000L

private suspend fun getJson(client: OkHttpClient, dispatcher: CoroutineDispatcher, request: Request): JsonObject =
    runInterruptible(dispatcher) {
        client.newCall(request).execute().use { response ->
            when {
                response.code == 429 -> throw CatalogRateLimitedException(
                    response.header("Retry-After")?.toLongOrNull()?.times(1000) ?: DEFAULT_RETRY_AFTER_MS,
                )
                response.code == 401 || response.code == 403 -> throw UnauthorizedException(response.code)
                !response.isSuccessful -> throw IOException("${request.url.host} answered ${response.code}")
            }
            JSON.parseToJsonElement(response.body?.string().orEmpty()) as? JsonObject ?: throw IOException("not a JSON object")
        }
    }

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf(String::isNotEmpty)
