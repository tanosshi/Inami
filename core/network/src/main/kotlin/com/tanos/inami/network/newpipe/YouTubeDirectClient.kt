package com.tanos.inami.network.newpipe

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.expiryFromUrl
import java.io.IOException
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Asks YouTube for a video's audio as its visionOS app. That client is still served without a PO token or a
 * JavaScript challenge, so it keeps working after YouTube bot-checks NewPipe's regular clients. The request mirrors
 * NewPipe's own visionOS request (dev branch, August 2026) and does not depend on the bundled NewPipe version.
 */
@Singleton
class YouTubeDirectClient @Inject constructor(
    private val client: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    @Volatile private var preferredUntilMillis = 0L
    @Volatile private var visitor: CachedVisitor? = null

    /** True for a while after NewPipe's own clients were refused, so asking as visionOS first saves a round trip. */
    val isPreferred: Boolean
        get() = System.currentTimeMillis() < preferredUntilMillis

    fun preferForAWhile() {
        preferredUntilMillis = System.currentTimeMillis() + PREFERRED_FOR_MS
    }

    fun stopPreferring() {
        preferredUntilMillis = 0L
    }

    suspend fun resolve(videoId: String): StreamResult = runInterruptible(ioDispatcher) {
        val first = requestPlayer(videoId, visitorData(refresh = false))
        // A bot check can be tied to the visitor identity rather than the address; one fresh identity is worth a try.
        val response = if (first.isBotCheck()) requestPlayer(videoId, visitorData(refresh = true)) else first
        response.toStreamResult(videoId)
    }

    private fun requestPlayer(videoId: String, visitorData: String): PlayerResponse {
        val cpn = randomToken(CPN_LENGTH)
        val body = requestBody(visitorData) {
            put("videoId", videoId)
            put("cpn", cpn)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val url = "$GAPIS_ENDPOINT/player?prettyPrint=false&t=${randomToken(T_PARAMETER_LENGTH)}&id=$videoId"
        return PlayerResponse(root = post(url, body), cpn = cpn)
    }

    private fun visitorData(refresh: Boolean): String {
        val cached = visitor
        if (!refresh && cached != null && System.currentTimeMillis() < cached.expiresAtMillis) return cached.value
        val body = requestBody(visitorData = null) {}
        // NewPipe asks www.youtube.com; the API host answers the same call when www is cooling down after a 429.
        val value = VISITOR_ENDPOINTS.firstNotNullOfOrNull { endpoint ->
            runCatching { post("$endpoint/visitor_id?prettyPrint=false", body) }.getOrNull()
                ?.obj("responseContext")
                ?.string("visitorData")
                ?.takeIf(String::isNotBlank)
        } ?: throw IOException("YouTube visionOS: no visitor data")
        visitor = CachedVisitor(value, System.currentTimeMillis() + VISITOR_TTL_MS)
        return value
    }

    private fun post(url: String, body: JsonObject): JsonObject {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("X-Goog-Api-Format-Version", "2")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("YouTube visionOS: HTTP ${response.code}")
            val text = response.body?.string().orEmpty()
            json.parseToJsonElement(text) as? JsonObject ?: throw IOException("YouTube visionOS: invalid response")
        }
    }

    private fun requestBody(visitorData: String?, extra: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject {
        putJsonObject("context") {
            putJsonObject("client") {
                put("clientName", CLIENT_NAME)
                put("clientVersion", CLIENT_VERSION)
                put("clientScreen", "WATCH")
                put("platform", "MOBILE")
                if (visitorData != null) put("visitorData", visitorData)
                put("deviceMake", "Apple")
                put("deviceModel", DEVICE_MODEL)
                put("osName", "visionOS")
                put("osVersion", OS_VERSION)
                put("hl", "en")
                put("gl", "US")
                put("utcOffsetMinutes", 0)
            }
            putJsonObject("request") {
                putJsonArray("internalExperimentFlags") {}
                put("useSsl", true)
            }
            putJsonObject("user") {
                put("lockedSafetyMode", false)
            }
        }
        extra()
    }

    private fun PlayerResponse.isBotCheck(): Boolean =
        root.obj("playabilityStatus")?.string("reason")?.contains("not a bot", ignoreCase = true) == true

    private fun PlayerResponse.toStreamResult(videoId: String): StreamResult {
        val playability = root.obj("playabilityStatus")
        val status = playability?.string("status")
        if (status != null && !status.equals("OK", ignoreCase = true)) {
            // Keep YouTube's wording: callers recognise "not a bot", "private" and "unavailable" in it.
            error("YouTube visionOS: $status: ${playability.string("reason") ?: "no reason given"}")
        }
        val formats = (root.obj("streamingData")?.get("adaptiveFormats") as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.toDirectAudioFormat() }
        val best = selectDirectAudioFormat(formats) ?: error("YouTube visionOS: no audio stream for $videoId")
        val url = "${best.url}&cpn=$cpn"
        val details = root.obj("videoDetails")
        return StreamResult(
            url = url,
            mimeType = best.mimeType,
            bitrateKbps = (best.bitrate / 1000L).toInt().takeIf { it > 0 },
            httpHeaders = mapOf("User-Agent" to USER_AGENT),
            expiresAtMillis = expiryFromUrl(url),
            backend = StreamSource.NEWPIPE,
            artist = details?.string("author")?.takeIf(String::isNotBlank),
            title = details?.string("title")?.takeIf(String::isNotBlank),
            durationMs = details?.string("lengthSeconds")?.toLongOrNull()?.times(1000L),
        )
    }

    private class PlayerResponse(val root: JsonObject, val cpn: String)

    private class CachedVisitor(val value: String, val expiresAtMillis: Long)

    companion object {
        // Same values as NewPipe's ClientsConstants on dev; update both together when YouTube moves on.
        private const val CLIENT_NAME = "VISIONOS"
        private const val CLIENT_VERSION = "1.04"
        private const val DEVICE_MODEL = "RealityDevice17,1"
        private const val OS_VERSION = "26.6.0.23O770"
        private const val USER_AGENT_OS_VERSION = "26_6_0"

        /** Stream URLs from this client are fetched with the same identity that asked for them. */
        const val USER_AGENT =
            "com.google.visionos.youtube/$CLIENT_VERSION($DEVICE_MODEL; U; CPU visionOS $USER_AGENT_OS_VERSION " +
                "like Mac OS X; US)"

        private const val GAPIS_ENDPOINT = "https://youtubei.googleapis.com/youtubei/v1"
        private val VISITOR_ENDPOINTS = listOf("https://www.youtube.com/youtubei/v1", GAPIS_ENDPOINT)
        private const val PREFERRED_FOR_MS = 30 * 60_000L
        private const val VISITOR_TTL_MS = 30 * 60_000L
        private const val CPN_LENGTH = 16
        private const val T_PARAMETER_LENGTH = 12
        private const val TOKEN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }
        private val random = SecureRandom()

        private fun randomToken(length: Int): String =
            buildString(length) { repeat(length) { append(TOKEN_ALPHABET[random.nextInt(TOKEN_ALPHABET.length)]) } }
    }
}

internal data class DirectAudioFormat(
    val url: String,
    val mimeType: String,
    val bitrate: Long,
    val isDrc: Boolean,
    val isDefaultTrack: Boolean,
)

/** The best plain audio format: full dynamic range over DRC, the default dub over others, then highest bitrate. */
internal fun selectDirectAudioFormat(formats: List<DirectAudioFormat>): DirectAudioFormat? =
    formats.maxWithOrNull(
        compareBy<DirectAudioFormat>({ !it.isDrc }, { it.isDefaultTrack }, { it.bitrate }),
    )

private fun JsonObject.toDirectAudioFormat(): DirectAudioFormat? {
    val url = string("url")?.takeIf { it.startsWith("https://") } ?: return null
    val mimeType = string("mimeType")?.substringBefore(';')?.trim() ?: return null
    if (!mimeType.startsWith("audio/")) return null
    val bitrate = (get("averageBitrate") as? JsonPrimitive)?.longOrNull
        ?: (get("bitrate") as? JsonPrimitive)?.longOrNull
        ?: 0L
    val audioTrack = obj("audioTrack")
    return DirectAudioFormat(
        url = url,
        mimeType = mimeType,
        bitrate = bitrate,
        isDrc = (get("isDrc") as? JsonPrimitive)?.booleanOrNull == true,
        isDefaultTrack = audioTrack == null || (audioTrack["audioIsDefault"] as? JsonPrimitive)?.booleanOrNull == true,
    )
}

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
