package com.tanos.inami.provider.youtube.network.newpipe

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.provider.youtube.network.potoken.BotGuardProtocol
import com.tanos.inami.provider.youtube.network.potoken.PoTokenMinter
import com.tanos.inami.provider.youtube.network.potoken.SessionPoToken
import java.io.IOException
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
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
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

/**
 * Asks YouTube for a video's audio as its web embedded player, then its mobile web client, both with the shared PO
 * token and visitor identity. Anonymous innertube clients that YouTube no longer serves audio to (visionOS, the
 * shorts reel endpoint) are not tried: each one only adds a round trip before the bot check.
 */
@Singleton
class YouTubeDirectClient @Inject constructor(
    private val client: OkHttpClient,
    private val visitors: YouTubeVisitorStore,
    private val poTokenMinter: PoTokenMinter,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun warmUp() {
        runCatching { visitors.current() }
    }

    /** The visitor identity this client asks YouTube as; PO tokens bound to it work for any client sent with it. */
    suspend fun currentVisitorData(): String = visitors.current()

    suspend fun resolve(videoId: String, preferredItag: Int? = null): StreamResult = withContext(ioDispatcher) {
        // The token already in hand costs nothing; minting one is left for the retry so the first pass stays fast.
        var token = poTokenMinter.cachedToken()
        var lastFailure: Throwable? = null
        var mintedToken = false
        while (true) {
            val visitor = token?.visitorData ?: visitors.current()
            for (clientKind in CLIENT_ORDER) {
                val response = runCatching {
                    runInterruptible { requestPlayer(videoId, clientKind, visitor, token) }
                }.getOrElse { error ->
                    lastFailure = error
                    Log.i(TAG, "${clientKind.clientName} failed for $videoId: ${error.message}")
                    continue
                }
                if (response.identityRefused()) {
                    lastFailure = IOException("YouTube ${clientKind.clientName}: ${response.refusalReason()}")
                    Log.i(TAG, "${clientKind.clientName} refused $videoId: ${response.refusalReason()}")
                    continue
                }
                runCatching { response.toStreamResult(videoId, clientKind, response.userAgent, preferredItag) }
                    .onSuccess { return@withContext it }
                    .onFailure { error ->
                        lastFailure = error
                        Log.i(TAG, "${clientKind.clientName} returned no audio for $videoId: ${error.message}")
                    }
            }
            if (mintedToken) break
            mintedToken = true
            token?.let { poTokenMinter.invalidate(it.token) }
            Log.i(TAG, "Retrying $videoId with a freshly minted PO token")
            token = poTokenMinter.sessionToken() ?: break
        }
        throw lastFailure ?: IOException("YouTube: no anonymous client offered audio for $videoId")
    }

    private fun requestPlayer(
        videoId: String,
        clientKind: InnertubeClient,
        visitorData: String,
        token: SessionPoToken?,
    ): PlayerResponse {
        val cpn = randomToken(CPN_LENGTH)
        val body = requestBody(clientKind, visitorData, token?.token) {
            put("videoId", videoId)
            put("cpn", cpn)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val url = "$GAPIS_ENDPOINT/player?prettyPrint=false&t=${randomToken(T_PARAMETER_LENGTH)}&id=$videoId"
        // The web family asks under the identity the token was minted with; MWEB keeps its own mobile UA.
        val userAgent = token?.userAgent
            ?.takeIf { clientKind.usesTokenIdentity }
            ?: clientKind.userAgent
        return PlayerResponse(
            root = post(url, userAgent, clientKind, body),
            cpn = cpn,
            clientKind = clientKind,
            userAgent = userAgent,
        )
    }

    private fun requestBody(
        clientKind: InnertubeClient,
        visitorData: String,
        poToken: String?,
        extra: JsonObjectBuilder.() -> Unit,
    ): JsonObject = buildJsonObject {
        putJsonObject("context") {
            putJsonObject("client") {
                put("clientName", clientKind.clientName)
                put("clientVersion", clientKind.version)
                clientKind.clientScreen?.let { put("clientScreen", it) }
                put("hl", "en")
                put("gl", "US")
                put("visitorData", visitorData)
            }
            putJsonObject("thirdParty") { put("embedUrl", EMBED_URL) }
            if (!poToken.isNullOrBlank()) {
                putJsonObject("serviceIntegrityDimensions") { put("poToken", poToken) }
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

    private fun post(url: String, userAgent: String, clientKind: InnertubeClient, body: JsonObject): JsonObject {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("X-Goog-Api-Key", INNERTUBE_API_KEY)
            .header("X-Goog-Api-Format-Version", "2")
            .header("X-Youtube-Client-Name", clientKind.numericId.toString())
            .header("X-Youtube-Client-Version", clientKind.version)
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("YouTube ${clientKind.clientName}: HTTP ${response.code}")
            }
            val text = response.body?.string().orEmpty()
            json.parseToJsonElement(text) as? JsonObject
                ?: throw IOException("YouTube ${clientKind.clientName}: invalid response")
        }
    }

    /** Any playability answer other than OK is that client's own failure; the next client gets its turn. */
    private fun PlayerResponse.identityRefused(): Boolean =
        root.obj("playabilityStatus")?.string("status")
            ?.let { !it.equals("OK", ignoreCase = true) } == true

    private fun PlayerResponse.refusalReason(): String =
        root.obj("playabilityStatus")?.string("reason") ?: "playback refused"

    private fun PlayerResponse.toStreamResult(
        videoId: String,
        clientKind: InnertubeClient,
        userAgent: String,
        preferredItag: Int?,
    ): StreamResult {
        val playability = root.obj("playabilityStatus")
        val status = playability?.string("status")
        if (status != null && !status.equals("OK", ignoreCase = true)) {
            // Keep YouTube's wording: callers recognise "not a bot", "private" and "unavailable" in it.
            error("YouTube ${clientKind.clientName}: $status: ${playability.string("reason") ?: "no reason given"}")
        }
        val formats = (root.obj("streamingData")?.get("adaptiveFormats") as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.toDirectAudioFormat() }
        val best = selectDirectAudioFormat(formats, preferredItag)
            ?: error("YouTube ${clientKind.clientName}: no audio stream for $videoId")
        val url = "${best.url}&cpn=$cpn"
        val details = root.obj("videoDetails")
        return StreamResult(
            url = url,
            mimeType = best.mimeType,
            bitrateKbps = (best.bitrate / 1000L).toInt().takeIf { it > 0 },
            httpHeaders = mapOf("User-Agent" to userAgent),
            expiresAtMillis = expiryFromUrl(url),
            backend = StreamSource.NEWPIPE,
            artist = details?.string("author")?.takeIf(String::isNotBlank),
            title = details?.string("title")?.takeIf(String::isNotBlank),
            durationMs = details?.string("lengthSeconds")?.toLongOrNull()?.times(1000L),
        )
    }

    private class PlayerResponse(
        val root: JsonObject,
        val cpn: String,
        val clientKind: InnertubeClient,
        val userAgent: String,
    )

    /**
     * Anonymous clients that still answer a player request. WEB is the one the minted PO token is issued for; the
     * embedded and mobile web clients stay as fallbacks when a song is only served to them.
     */
    private enum class InnertubeClient(
        val clientName: String,
        val clientScreen: String?,
        val numericId: Int,
        val userAgent: String,
    ) {
        WEB(
            clientName = "WEB",
            clientScreen = null,
            numericId = 1,
            userAgent = BotGuardProtocol.USER_AGENT,
        ),
        WEB_EMBEDDED_PLAYER(
            clientName = "WEB_EMBEDDED_PLAYER",
            clientScreen = "EMBED",
            numericId = 56,
            userAgent = BotGuardProtocol.USER_AGENT,
        ),
        MWEB(
            clientName = "MWEB",
            clientScreen = "WATCH",
            numericId = 2,
            userAgent = runCatching { YoutubeParsingHelper.getAndroidUserAgent(Localization.DEFAULT) }
                .getOrNull()
                ?: BotGuardProtocol.USER_AGENT,
        );

        /** WEB and the embedded player share the BotGuard identity the token is minted for. */
        val usesTokenIdentity: Boolean
            get() = this == WEB || this == WEB_EMBEDDED_PLAYER

        val version: String
            get() = when (this) {
                WEB -> WEB_CLIENT_VERSION
                WEB_EMBEDDED_PLAYER -> EMBEDDED_CLIENT_VERSION
                MWEB -> runCatching { YoutubeParsingHelper.getClientVersion() }
                    .getOrElse { WEB_CLIENT_VERSION }
            }
    }

    companion object {
        private const val TAG = "YouTubeDirect"
        private const val GAPIS_ENDPOINT = "https://youtubei.googleapis.com/youtubei/v1"
        private const val INNERTUBE_API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
        private const val EMBED_URL = "https://www.youtube.com/"
        private const val CPN_LENGTH = 16
        private const val T_PARAMETER_LENGTH = 12
        private const val TOKEN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        private val CLIENT_ORDER = listOf(InnertubeClient.WEB, InnertubeClient.WEB_EMBEDDED_PLAYER, InnertubeClient.MWEB)
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }
        private val random = SecureRandom()

        private fun randomToken(length: Int): String =
            buildString(length) { repeat(length) { append(TOKEN_ALPHABET[random.nextInt(TOKEN_ALPHABET.length)]) } }
    }
}

// NewPipe's ClientsConstants carries the web embedded version; MWEB follows the current web version.
private const val EMBEDDED_CLIENT_VERSION = "1.20260122.01.00"
private const val WEB_CLIENT_VERSION = "2.20260120.01.00"

internal data class DirectAudioFormat(
    val url: String,
    val itag: Int?,
    val mimeType: String,
    val bitrate: Long,
    val isDrc: Boolean,
    val isDefaultTrack: Boolean,
)

/**
 * The best plain audio format: full dynamic range over DRC, the default dub over others, then highest bitrate.
 * [preferredItag] wins when offered in full range, so a refreshed URL keeps serving the file already cached.
 */
internal fun selectDirectAudioFormat(formats: List<DirectAudioFormat>, preferredItag: Int? = null): DirectAudioFormat? {
    val ranked = formats.sortedWith(
        compareByDescending<DirectAudioFormat> { !it.isDrc }.thenByDescending { it.isDefaultTrack }.thenByDescending { it.bitrate },
    )
    return ranked.firstOrNull { preferredItag != null && it.itag == preferredItag && !it.isDrc && it.isDefaultTrack }
        ?: ranked.firstOrNull()
}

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
        itag = (get("itag") as? JsonPrimitive)?.contentOrNull?.toIntOrNull(),
        mimeType = mimeType,
        bitrate = bitrate,
        isDrc = (get("isDrc") as? JsonPrimitive)?.booleanOrNull == true,
        isDefaultTrack = audioTrack == null || (audioTrack["audioIsDefault"] as? JsonPrimitive)?.booleanOrNull == true,
    )
}

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
