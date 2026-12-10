package com.tanos.inami.provider.soundcloud.network.soundcloud

import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamDeliveryMethod
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.SOUNDCLOUD_ORIGIN
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.network.soundCloudPlaybackHeaders
import java.io.IOException
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.tanos.inami.provider.newpipe.NewPipeInitializer
import org.schabi.newpipe.extractor.services.soundcloud.SoundcloudParsingHelper
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

class SoundCloudUnplayableException(message: String) : IOException(message)

internal class SoundCloudHttpException(
    val code: Int,
    val endpoint: String,
    retryAfterSeconds: Long?,
) : IOException(
    "SoundCloud: HTTP $code for $endpoint" + (retryAfterSeconds?.let { " (retry after ${it}s)" } ?: ""),
)

@Singleton
class SoundCloudDirectClient @Inject constructor(
    private val client: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val idLock = Mutex()
    @Volatile private var clientId: String? = null
    @Volatile private var clientIdFetchedAtMs = 0L
    @Volatile private var rateLimitedUntilMs = 0L

    suspend fun resolve(track: RemoteTrack): StreamResult {
        val waitMs = rateLimitedUntilMs - System.currentTimeMillis()
        if (waitMs > 0) {
            throw IOException("SoundCloud is limiting requests; try again in ${(waitMs / 1000).coerceAtLeast(1)} s")
        }
        val id = clientId()
        return try {
            runInterruptible(ioDispatcher) { resolveWith(track, id) }
        } catch (error: SoundCloudHttpException) {
            // A refused id is the one failure a fresh scrape fixes; anything else keeps its own meaning.
            if (error.code != 401 && error.code != 403) throw error
            Log.i(TAG, "SoundCloud refused client id (HTTP ${error.code}); scraping a new one")
            invalidateClientId()
            val fresh = clientId(forceScrape = true)
            runInterruptible(ioDispatcher) { resolveWith(track, fresh) }
        }
    }

    private fun resolveWith(track: RemoteTrack, id: String): StreamResult {
        val trackUrl = normalizeTrackUrl(track.sourceUrl)
        val json = getJson("$API/resolve?url=${urlEncode(trackUrl)}&client_id=$id")
        val policy = json.string("policy")
        val streamable = json.boolean("streamable") != false
        // SNIP is a 30 s Go+ preview: playing it looks like a broken song, so it takes the stand-in path instead.
        if (!streamable || policy.equals("BLOCK", ignoreCase = true) || policy.equals("SNIP", ignoreCase = true)) {
            throw SoundCloudUnplayableException(
                "SoundCloud: \"$trackUrl\" is not streamable (policy=${policy ?: "none"}, streamable=$streamable)",
            )
        }
        val transcodings = (json["media"] as? JsonObject)?.get("transcodings") as? JsonArray ?: JsonArray(emptyList())
        val candidates = transcodings.mapNotNull { (it as? JsonObject)?.toTranscoding() }
        val chosen = selectSoundCloudTranscoding(candidates)
            ?: throw SoundCloudUnplayableException(
                "SoundCloud: no playable transcoding in \"$trackUrl\" " +
                    "(${transcodings.size} offered, policy=${policy ?: "none"}, streamable=$streamable)",
            )
        val media = getJson(mediaEndpoint(chosen, id, json.string("track_authorization")))
        val streamUrl = media.string("url")?.takeIf { it.startsWith("http") }
            ?: throw IOException("SoundCloud: transcoding returned no media URL for \"$trackUrl\"")
        Log.i(
            TAG,
            "Resolved ${track.sourceId} directly: preset=${chosen.preset} protocol=${chosen.protocol} " +
                "mime=${chosen.mimeType} snipped=${chosen.snipped}",
        )
        return StreamResult(
            url = streamUrl,
            mimeType = chosen.mimeType,
            deliveryMethod = if (chosen.protocol == "hls") StreamDeliveryMethod.HLS else StreamDeliveryMethod.PROGRESSIVE_HTTP,
            bitrateKbps = chosen.bitrateKbps,
            httpHeaders = soundCloudPlaybackHeaders(),
            expiresAtMillis = expiryFromUrl(streamUrl),
            backend = StreamSource.SOUNDCLOUD,
            artist = (json["user"] as? JsonObject)?.string("username"),
            title = json.string("title"),
            durationMs = json.long("duration")?.takeIf { it > 0L },
            thumbnailUrl = json.string("artwork_url"),
        )
    }

    private fun mediaEndpoint(chosen: SoundCloudTranscoding, id: String, trackAuthorization: String?): String =
        buildString {
            append(chosen.url)
            append(if ('?' in chosen.url) '&' else '?')
            append("client_id=").append(id)
            if (!trackAuthorization.isNullOrBlank()) {
                append("&track_authorization=").append(urlEncode(trackAuthorization))
            }
        }

    private suspend fun clientId(forceScrape: Boolean = false): String {
        freshClientId()?.let { return it }
        return idLock.withLock {
            freshClientId()?.let { return@withLock it }
            val fromNewPipe = if (forceScrape) {
                null
            } else {
                runCatching {
                    NewPipeInitializer.ensureInitialized(client)
                    SoundcloudParsingHelper.clientId()
                }.getOrNull()
            }
            val id = fromNewPipe?.takeIf { it.isNotBlank() } ?: scrapeClientId()
            if (id == null) {
                throw IOException("SoundCloud: could not obtain an API client id")
            }
            clientId = id
            clientIdFetchedAtMs = System.currentTimeMillis()
            Log.i(TAG, "SoundCloud client id ready (${if (fromNewPipe != null) "NewPipe" else "scraped"})")
            id
        }
    }

    private fun freshClientId(): String? =
        clientId?.takeIf { System.currentTimeMillis() - clientIdFetchedAtMs < CLIENT_ID_TTL_MS }

    private fun invalidateClientId() {
        clientId = null
        clientIdFetchedAtMs = 0L
    }

    /**
     * The id lives in the page's hydration blob or, when that is absent, in one of the player's JS bundles. The
     * homepage alone does not carry it, and a bundle is read as a bounded range so a 2 MB file is not downloaded.
     */
    private fun scrapeClientId(): String? {
        val html = runCatching { getText(HOME) }.getOrNull()
        if (html != null) {
            HYDRATION_ID.find(html)?.groupValues?.getOrNull(1)?.let { return it }
            val scripts = SCRIPT_SRC.findAll(html).map { it.groupValues[1] }.toList().asReversed()
            for (src in scripts) {
                val absolute = if (src.startsWith("//")) "https:$src" else src
                val js = runCatching { getText(absolute, range = "bytes=0-50000") }.getOrNull() ?: continue
                CLIENT_ID_PATTERNS.firstNotNullOfOrNull { pattern -> pattern.find(js)?.groupValues?.getOrNull(1) }
                    ?.let { return it }
            }
        }
        return null
    }

    private fun getJson(url: String): JsonObject {
        val text = getText(url)
        return json.parseToJsonElement(text) as? JsonObject
            ?: throw IOException("SoundCloud: unexpected response for ${url.substringBefore('?')}")
    }

    private fun getText(url: String, range: String? = null): String {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/html;q=0.9")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Referer", "$SOUNDCLOUD_ORIGIN/")
        if (range != null) builder.header("Range", range)
        return client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                if (response.code == 401 || response.code == 403) invalidateClientId()
                val retryAfter = response.header("Retry-After")?.toLongOrNull()
                if (response.code == 429) {
                    rateLimitedUntilMs = System.currentTimeMillis() + (retryAfter ?: DEFAULT_RATE_LIMIT_SECONDS) * 1000L
                }
                throw SoundCloudHttpException(response.code, url.substringBefore('?'), retryAfter)
            }
            response.body?.string().orEmpty()
        }
    }

    private fun JsonObject.toTranscoding(): SoundCloudTranscoding? {
        val url = string("url") ?: return null
        val format = this["format"] as? JsonObject ?: return null
        val protocol = format.string("protocol") ?: return null
        if (protocol.contains("encrypted", ignoreCase = true)) return null
        if (protocol != "progressive" && protocol != "hls") return null
        val preset = string("preset").orEmpty()
        val quality = string("quality").orEmpty()
        return SoundCloudTranscoding(
            url = url,
            preset = preset,
            protocol = protocol,
            mimeType = format.string("mime_type")?.substringBefore(';')?.trim(),
            bitrateKbps = when {
                quality.equals("sq", ignoreCase = true) -> 128
                quality.equals("hq", ignoreCase = true) -> 256
                preset.contains("aac_160k") -> 160
                preset.contains("aac_96k") -> 96
                else -> null
            },
            snipped = boolean("snipped") == true,
        )
    }

    companion object {
        private const val TAG = "SoundCloudDirect"
        private const val API = "https://api-v2.soundcloud.com"
        private const val HOME = "$SOUNDCLOUD_ORIGIN/"
        private const val CLIENT_ID_TTL_MS = 6 * 60 * 60_000L
        private const val DEFAULT_RATE_LIMIT_SECONDS = 60L
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Safari/537.36"
        private val HYDRATION_ID = Regex(
            """"apiClient".{0,200}?"id"\s*:\s*"([A-Za-z0-9]{32})"""",
            RegexOption.DOT_MATCHES_ALL,
        )
        private val SCRIPT_SRC = Regex("""<script[^>]+src="((?:https?:)?//[^"]*sndcdn\.com/assets/[^"]+\.js)"""")
        private val CLIENT_ID_PATTERNS = listOf(
            Regex("""client_id\s*[:=]\s*"([A-Za-z0-9]{32})""""),
            Regex("""client_id=([A-Za-z0-9]{32})"""),
        )
        private val json = Json { ignoreUnknownKeys = true }

        private fun normalizeTrackUrl(url: String): String {
            val trimmed = url.trim()
            if (trimmed.isBlank()) return trimmed
            val absolute = when {
                trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
                trimmed.startsWith("/") -> "$SOUNDCLOUD_ORIGIN$trimmed"
                else -> "$SOUNDCLOUD_ORIGIN/$trimmed"
            }
            return absolute.replace("m.soundcloud.com", "soundcloud.com").substringBefore('?').trimEnd('/')
        }

        private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.boolean(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

        private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
    }
}

internal data class SoundCloudTranscoding(
    val url: String,
    val preset: String,
    val protocol: String,
    val mimeType: String?,
    val bitrateKbps: Int?,
    val snipped: Boolean,
)

/**
 * Progressive first (it seeks without playlist parsing), then the best preset. A snipped transcoding is a Go+
 * preview, so it only counts when the track offers nothing else.
 */
internal fun selectSoundCloudTranscoding(candidates: List<SoundCloudTranscoding>): SoundCloudTranscoding? {
    val full = candidates.filterNot { it.snipped }
    if (full.isEmpty()) return null
    return full.sortedWith(
        compareByDescending<SoundCloudTranscoding> { it.protocol == "progressive" }
            .thenByDescending { presetRank(it.preset) }
            .thenByDescending { it.mimeType == "audio/mpeg" },
    ).firstOrNull()
}

/** SoundCloud dropped MP3 and Opus URLs at the end of 2025; AAC HLS is what remains. */
internal fun presetRank(preset: String): Int = when {
    preset.contains("aac_160k") -> 6
    preset.contains("aac_96k") -> 5
    preset.contains("mp3_1_0") -> 4
    preset.contains("mp3_0_0") -> 3
    preset.contains("mp3_0_1") -> 2
    preset.contains("opus") -> 1
    else -> 0
}
