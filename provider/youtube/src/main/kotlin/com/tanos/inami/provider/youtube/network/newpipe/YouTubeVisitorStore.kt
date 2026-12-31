package com.tanos.inami.provider.youtube.network.newpipe

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.network.http.HttpOriginTag
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The anonymous visitor identity YouTube hands out. PO tokens are bound to it, so every client that asks for playback
 * (Innertube, NewPipe, yt-dlp) shares this one value instead of each creating its own.
 */
@Singleton
class YouTubeVisitorStore @Inject constructor(
    private val client: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    @Volatile private var visitor: CachedVisitor? = null
    private val lock = Any()

    suspend fun current(): String = runInterruptible(ioDispatcher) { value(refresh = false) }

    suspend fun refresh(): String = runInterruptible(ioDispatcher) { value(refresh = true) }

    /** Drops [refused], unless another song's lookup already replaced it. */
    fun forget(refused: String) {
        synchronized(lock) { if (visitor?.value == refused) visitor = null }
    }

    private fun value(refresh: Boolean): String {
        val stale = visitor
        if (!refresh && stale != null && System.currentTimeMillis() < stale.expiresAtMillis) return stale.value
        synchronized(lock) {
            val current = visitor
            if (current != null && current !== stale && System.currentTimeMillis() < current.expiresAtMillis) {
                return current.value
            }
            return fetch()
        }
    }

    private fun fetch(): String {
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB")
                    put("clientVersion", CLIENT_VERSION)
                    put("hl", "en")
                    put("gl", "US")
                }
            }
        }
        val value = ENDPOINTS.firstNotNullOfOrNull { endpoint ->
            runCatching { post("$endpoint/visitor_id?prettyPrint=false", body) }.getOrNull()
                ?.get("responseContext")
                ?.let { it as? JsonObject }
                ?.get("visitorData")
                ?.let { (it as? JsonPrimitive)?.contentOrNull }
                ?.takeIf(String::isNotBlank)
        } ?: throw IOException("YouTube: no visitor data")
        visitor = CachedVisitor(value, System.currentTimeMillis() + VISITOR_TTL_MS)
        return value
    }

    private fun post(url: String, body: JsonObject): JsonObject {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("X-Goog-Api-Key", INNERTUBE_API_KEY)
            .header("X-Goog-Api-Format-Version", "2")
            .tag(HttpOriginTag::class.java, HttpOriginTag("YouTubeVisitorStore.post", "provider.youtube"))
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("YouTube visitor: HTTP ${response.code}")
            val text = response.body?.string().orEmpty()
            json.parseToJsonElement(text) as? JsonObject ?: throw IOException("YouTube visitor: invalid response")
        }
    }

    private class CachedVisitor(val value: String, val expiresAtMillis: Long)

    private companion object {
        const val GAPIS_ENDPOINT = "https://youtubei.googleapis.com/youtubei/v1"
        const val INNERTUBE_API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
        const val CLIENT_VERSION = "2.20260120.01.00"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Safari/537.36"
        const val VISITOR_TTL_MS = 30 * 60_000L
        val ENDPOINTS = listOf(GAPIS_ENDPOINT, "https://www.youtube.com/youtubei/v1")
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        val json = Json { ignoreUnknownKeys = true }
    }
}
