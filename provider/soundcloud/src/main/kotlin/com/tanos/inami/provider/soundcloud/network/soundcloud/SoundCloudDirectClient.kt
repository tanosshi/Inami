package com.tanos.inami.provider.soundcloud.network.soundcloud

import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamDeliveryMethod
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.network.streamPlaybackHeaders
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

/**
 * SoundCloud's own v2 API, used when NewPipe's extractor finds no stream: a public track resolves fine there but its
 * transcoding list is sometimes unreadable to the extractor. The client id is the one SoundCloud embeds in its web
 * player, scraped from the site and reused until it expires.
 */
@Singleton
class SoundCloudDirectClient @Inject constructor(
    private val client: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val idLock = Mutex()
    @Volatile private var clientId: String? = null
    @Volatile private var clientIdFetchedAtMs = 0L

    suspend fun resolve(track: RemoteTrack): StreamResult {
        val id = clientId()
        return runInterruptible(ioDispatcher) { resolveWith(track, id) }
    }

    private fun resolveWith(track: RemoteTrack, id: String): StreamResult {
        val trackUrl = normalizeTrackUrl(track.sourceUrl)
        val json = getJson("$API/resolve?url=${urlEncode(trackUrl)}&client_id=$id")
        val policy = json.string("policy")
        val streamable = json.boolean("streamable") != false
        if (!streamable || policy.equals("BLOCK", ignoreCase = true)) {
            throw IOException("SoundCloud: \\\"$trackUrl\\\" is not streamable (policy=${policy ?: "none"})")
        }
        val transcodings = (json["media"] as? JsonObject)?.get("transcodings") as? JsonArray ?: JsonArray(emptyList())
        val candidates = transcodings.mapNotNull { (it as? JsonObject)?.toTranscoding() }
        val chosen = selectTranscoding(candidates)
            ?: throw IOException(
                "SoundCloud: no audio transcoding in \\\"$trackUrl\\\" " +
                    "(${transcodings.size} offered, policy=${policy ?: "none"}, streamable=$streamable)",
            )
        val media = getJson("${chosen.url}${if ('?' in chosen.url) '&' else '?'}client_id=$id")
        val streamUrl = media.string("url")?.takeIf { it.startsWith("http") }
            ?: throw IOException("SoundCloud: transcoding returned no media URL for \\\"$trackUrl\\\"")
        Log.i(
            TAG,
            "Resolved ${track.sourceId} directly: preset=${chosen.preset} protocol=${chosen.protocol} " +
                "mime=${chosen.mimeType}",
        )
        return StreamResult(
            url = streamUrl,
            mimeType = chosen.mimeType,
            deliveryMethod = if (chosen.protocol == "hls") StreamDeliveryMethod.HLS else StreamDeliveryMethod.PROGRESSIVE_HTTP,
            bitrateKbps = chosen.bitrateKbps,
            httpHeaders = streamPlaybackHeaders(),
            expiresAtMillis = expiryFromUrl(streamUrl),
            backend = StreamSource.SOUNDCLOUD,
            artist = (json["user"] as? JsonObject)?.string("username"),
            title = json.string("title"),
            durationMs = json.long("duration")?.takeIf { it > 0L },
            thumbnailUrl = json.string("artwork_url"),
        )
    }

    private suspend fun clientId(): String {
        freshClientId()?.let { return it }
        return idLock.withLock {
            freshClientId()?.let { return@withLock it }
            // NewPipe already keeps a working id (the same one its resolve call uses); scraping is the last resort.
            val fromNewPipe = runCatching {
                NewPipeInitializer.ensureInitialized(client)
                SoundcloudParsingHelper.clientId()
            }.getOrNull()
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

    private fun scrapeClientId(): String? {
        val pages = listOf("https://soundcloud.com/", "https://soundcloud.com/discover")
        for (page in pages) {
            val html = runCatching { getText(page) }.getOrNull() ?: continue
            CLIENT_ID_PATTERNS.firstNotNullOfOrNull { pattern -> pattern.find(html)?.groupValues?.get(1) }
                ?.let { return it }
        }
        return null
    }

    private fun getJson(url: String): JsonObject {
        val text = getText(url)
        return json.parseToJsonElement(text) as? JsonObject
            ?: throw IOException("SoundCloud: unexpected response for ${url.substringBefore('?')}")
    }

    private fun getText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/html;q=0.9")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                if (response.code == 401 || response.code == 403) {
                    clientId = null
                    clientIdFetchedAtMs = 0L
                }
                throw IOException("SoundCloud: HTTP ${response.code} for ${url.substringBefore('?')}")
            }
            response.body?.string().orEmpty()
        }
    }

    private data class Transcoding(
        val url: String,
        val preset: String,
        val protocol: String,
        val mimeType: String?,
        val bitrateKbps: Int?,
    )

    private fun JsonObject.toTranscoding(): Transcoding? {
        val url = string("url") ?: return null
        val format = this["format"] as? JsonObject ?: return null
        val protocol = format.string("protocol") ?: return null
        if (protocol != "progressive" && protocol != "hls") return null
        val preset = string("preset").orEmpty()
        val quality = string("quality").orEmpty()
        return Transcoding(
            url = url,
            preset = preset,
            protocol = protocol,
            mimeType = format.string("mime_type")?.substringBefore(';')?.trim(),
            bitrateKbps = quality.takeIf { it.equals("sq", true) }?.let { 128 }
                ?: quality.takeIf { it.equals("hq", true) }?.let { 256 },
        )
    }

    /** Progressive MP3 first (seeks without playlist parsing), then HLS; higher preset quality inside each. */
    private fun selectTranscoding(candidates: List<Transcoding>): Transcoding? {
        if (candidates.isEmpty()) return null
        return candidates.sortedWith(
            compareByDescending<Transcoding> { it.protocol == "progressive" }
                .thenByDescending { presetRank(it.preset) }
                .thenByDescending { it.mimeType == "audio/mpeg" },
        ).firstOrNull()
    }

    private fun presetRank(preset: String): Int = when (preset) {
        "mp3_1_0" -> 5
        "mp3_0_0" -> 4
        "mp3_0_1" -> 3
        "aac_160k" -> 2
        "opus_0_0" -> 1
        else -> 0
    }

    companion object {
        private const val TAG = "SoundCloudDirect"
        private const val API = "https://api-v2.soundcloud.com"
        private const val CLIENT_ID_TTL_MS = 6 * 60 * 60_000L
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Safari/537.36"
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
                trimmed.startsWith("/") -> "https://soundcloud.com$trimmed"
                else -> "https://soundcloud.com/$trimmed"
            }
            return absolute.replace("m.soundcloud.com", "soundcloud.com").substringBefore('?').trimEnd('/')
        }

        private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.boolean(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

        private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
    }
}
