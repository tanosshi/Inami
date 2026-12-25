package com.tanos.inami.provider.youtube.network.invidious

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.lightestStream
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Resolves YouTube audio through Invidious instances with `local=true`: the instance talks to YouTube and relays the
 * audio, so YouTube never sees this device's address. Only used when the user turns it on, since the instance sees
 * what is played.
 */
@Singleton
class InvidiousClient @Inject constructor(
    client: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    // Public instances come and go; a dead one must cost seconds, not the whole resolve budget.
    private val client = client.newBuilder()
        .callTimeout(INSTANCE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    @Volatile private var directory: CachedDirectory? = null
    @Volatile private var lastWorkingInstance: String? = null

    suspend fun resolve(
        videoId: String,
        configuredInstances: String,
        light: Boolean = false,
    ): StreamResult = runInterruptible(ioDispatcher) {
        val configured = parseInvidiousInstances(configuredInstances)
        val candidates = configured.ifEmpty { publicInstances() }
        if (candidates.isEmpty()) throw IOException("Invidious: no instances available")
        val ordered = listOfNotNull(lastWorkingInstance?.takeIf { it in candidates }) + candidates
        val failures = mutableListOf<Throwable>()
        for (instance in ordered.distinct().take(MAX_INSTANCES_PER_RESOLVE)) {
            try {
                return@runInterruptible resolveOn(instance, videoId, light).also { lastWorkingInstance = instance }
            } catch (error: Exception) {
                if (Thread.currentThread().isInterrupted) throw error
                failures += error
            }
        }
        throw IOException(
            "Invidious: ${failures.size} instances failed: " +
                failures.joinToString(" | ") { it.message ?: it.javaClass.simpleName },
        ).apply { failures.forEach(::addSuppressed) }
    }

    private fun resolveOn(instance: String, videoId: String, light: Boolean): StreamResult {
        val host = URI(instance).host ?: instance
        val video = getJson("$instance/api/v1/videos/$videoId?local=true") as? JsonObject
            ?: throw IOException("Invidious $host: invalid response")
        video.string("error")?.let { throw IOException("Invidious $host: $it") }
        val formats = (video["adaptiveFormats"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.toInvidiousAudioFormat() }
        val best = (if (light) formats.lightestStream { it.bitrate } else null)
            ?: formats.maxByOrNull { it.bitrate }
            ?: throw IOException("Invidious $host: no audio stream")
        // latest_version re-fetches the format on every request and relays it through the instance.
        val url = "$instance/latest_version?id=$videoId&itag=${best.itag}&local=true"
        requirePlayable(url, host)
        return StreamResult(
            url = url,
            mimeType = best.mimeType,
            bitrateKbps = (best.bitrate / 1000L).toInt().takeIf { it > 0 },
            httpHeaders = mapOf("User-Agent" to InamiConstants.BROWSER_USER_AGENT),
            expiresAtMillis = System.currentTimeMillis() + URL_LIFETIME_MS,
            backend = StreamSource.NEWPIPE,
            artist = video.string("author")?.takeIf(String::isNotBlank),
            title = video.string("title")?.takeIf(String::isNotBlank),
            durationMs = video.string("lengthSeconds")?.toLongOrNull()?.times(1000L),
            channelId = video.string("authorId")?.takeIf(String::isNotBlank),
        )
    }

    /**
     * Many instances answer the API but cannot relay media, and a dead instance answers with its own HTML page under
     * HTTP 200. One byte proves the relay itself serves audio; anything else is rejected before ExoPlayer sees it.
     */
    private fun requirePlayable(url: String, host: String) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", InamiConstants.BROWSER_USER_AGENT)
            .header("Range", "bytes=0-0")
            .build()
        val call = client.newCall(request)
        call.timeout().timeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        call.execute().use { response ->
            if (response.code != 200 && response.code != 206) {
                throw IOException("Invidious $host: media relay answered HTTP ${response.code}")
            }
            val contentType = response.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
            val media = contentType.startsWith("audio/") ||
                contentType.startsWith("video/") ||
                contentType.startsWith("application/octet-stream")
            if (contentType.startsWith("text/html") || !media) {
                throw IOException("Invidious $host: media relay served ${contentType.ifBlank { "no content type" }}")
            }
        }
    }

    private fun publicInstances(): List<String> {
        directory?.takeIf { System.currentTimeMillis() < it.expiresAtMillis }?.let { return it.instances }
        val instances = runCatching {
            (getJson(DIRECTORY_URL) as? JsonArray).orEmpty().mapNotNull { entry ->
                val details = (entry as? JsonArray)?.getOrNull(1) as? JsonObject ?: return@mapNotNull null
                val usable = details.string("type") == "https" &&
                    (details["api"] as? JsonPrimitive)?.booleanOrNull == true
                details.string("uri")?.trimEnd('/')?.takeIf { usable && it.startsWith("https://") }
            }
        }.getOrDefault(emptyList())
        if (instances.isNotEmpty()) {
            directory = CachedDirectory(instances, System.currentTimeMillis() + DIRECTORY_TTL_MS)
        }
        return instances
    }

    private fun getJson(url: String): JsonElement {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", InamiConstants.USER_AGENT)
            .header("Accept", "application/json")
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Invidious ${URI(url).host}: HTTP ${response.code}")
            }
            json.parseToJsonElement(response.body?.string().orEmpty())
        }
    }

    private class CachedDirectory(val instances: List<String>, val expiresAtMillis: Long)

    private companion object {
        const val DIRECTORY_URL = "https://api.invidious.io/instances.json?sort_by=health"
        const val DIRECTORY_TTL_MS = 6 * 60 * 60_000L
        const val INSTANCE_TIMEOUT_SECONDS = 4L
        const val PROBE_TIMEOUT_SECONDS = 3L
        const val MAX_INSTANCES_PER_RESOLVE = 2
        const val URL_LIFETIME_MS = 60 * 60_000L
        val json = Json { ignoreUnknownKeys = true }
    }
}

internal data class InvidiousAudioFormat(
    val itag: String,
    val mimeType: String,
    val bitrate: Long,
)

private fun JsonObject.toInvidiousAudioFormat(): InvidiousAudioFormat? {
    val mimeType = string("type")?.substringBefore(';')?.trim() ?: return null
    if (!mimeType.startsWith("audio/")) return null
    val itag = string("itag")?.takeIf(String::isNotBlank) ?: return null
    return InvidiousAudioFormat(
        itag = itag,
        mimeType = mimeType,
        // Invidious sends numbers as strings in some versions and as numbers in others.
        bitrate = string("bitrate")?.toLongOrNull() ?: 0L,
    )
}

/** Instance URLs from free text: comma, space or line separated, `https://` added when missing, duplicates dropped. */
internal fun parseInvidiousInstances(text: String): List<String> =
    text.split(',', ' ', '\n', '\t', ';')
        .map(String::trim)
        .filter(String::isNotEmpty)
        .map { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }
        .map { it.trimEnd('/') }
        .filter { runCatching { URI(it).host }.getOrNull() != null }
        .distinct()

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
