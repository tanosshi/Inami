package com.tanos.inami.provider.youtube.network.newpipe

import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.StreamPick
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.network.http.HttpOriginTag
import com.tanos.inami.network.lightestStream
import com.tanos.inami.network.streamContentLengthOf
import com.tanos.inami.provider.youtube.network.potoken.PoTokenMinter
import com.tanos.inami.provider.youtube.network.potoken.SessionPoToken
import com.tanos.inami.provider.youtube.network.recovery.YouTubeClientMemory
import com.tanos.inami.provider.youtube.network.recovery.YouTubeHealth
import com.tanos.inami.provider.youtube.network.recovery.YouTubeRecipeStore
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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

class SabrOnlyException(client: String) : IOException("YouTube $client: SABR-only response (no direct audio URL)")

/**
 * Asks YouTube for a video's audio as its visionOS app first: that client is still served without a PO token and
 * without a bot check, and offers Opus. The iPhone app for producers follows, which still serves songs whose visionOS
 * address answers 403, then an older version of each and the children's app. The web clients and the TV embedded player
 * come last because they need the shared token. Clients that only answer with SABR are skipped
 * by name instead of being reported as "no audio". That order is only the start: [YouTubeRecipe] can change it and
 * [YouTubeClientMemory] moves clients that keep refusing to the end.
 */
@Singleton
class YouTubeDirectClient @Inject constructor(
    private val client: OkHttpClient,
    private val visitors: YouTubeVisitorStore,
    private val poTokenMinter: PoTokenMinter,
    private val recipes: YouTubeRecipeStore,
    private val memory: YouTubeClientMemory,
    private val health: YouTubeHealth,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    /** An address names its client but not the version, so the version that last served under a name is kept here. */
    private val lastServed = ConcurrentHashMap<String, InnertubeClient>()

    suspend fun warmUp() {
        runCatching { visitors.current() }
    }

    private fun report(videoId: String, asked: InnertubeClient, token: SessionPoToken?, startedAtNanos: Long, error: Exception?) =
        PerfDiagnostics.event("stream_client") {
            val ms = (System.nanoTime() - startedAtNanos) / 1_000_000L
            "song=${PerfDiagnostics.quote(videoId)} client=${PerfDiagnostics.quote(asked.identity)} ms=$ms withPot=${token != null}" +
                error?.let { " error=${PerfDiagnostics.quote("${it.javaClass.simpleName}: ${it.message}")}" }.orEmpty()
        }

    suspend fun currentVisitorData(): String = visitors.current()

    suspend fun resolve(videoId: String, pick: StreamPick = StreamPick()): StreamResult = withContext(ioDispatcher) {
        // The token already in hand costs nothing; minting one is left for the retry so the first pass stays fast.
        var token = poTokenMinter.cachedToken()
        var lastFailure: Throwable? = null
        var mintedToken = false
        while (true) {
            val visitor = token?.visitorData ?: visitors.current()
            val refused = mutableListOf<InnertubeClient>()
            for (clientKind in memory.order(recipes.current.clients)) {
                val startedAtNanos = System.nanoTime()
                try {
                    val stream = ask(videoId, clientKind, visitor, token, pick)
                    report(videoId, clientKind, token, startedAtNanos, null)
                    memory.served(clientKind, refused)
                    lastServed[clientKind.clientName] = clientKind
                    return@withContext stream
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    lastFailure = error
                    report(videoId, clientKind, token, startedAtNanos, error)
                    refused += clientKind
                    // Reported one by one, because the lane often runs out of time before its last client answers.
                    health.sourceFailed(videoId, error)
                    Log.i(TAG, "${clientKind.clientName} can't play $videoId: ${error.message}")
                }
            }
            if (mintedToken) break
            mintedToken = true
            token?.let { poTokenMinter.invalidate(it.token) }
            // Refusals follow the visitor for as long as it lives, so the second pass asks as somebody new.
            visitors.forget(visitor)
            PerfDiagnostics.event("stream_new_visitor") { "song=${PerfDiagnostics.quote(videoId)} refusedBy=${refused.size}" }
            Log.i(TAG, "Retrying $videoId as a new visitor")
            token = poTokenMinter.sessionToken()
        }
        throw lastFailure ?: IOException("YouTube: no anonymous client offered audio for $videoId")
    }

    /**
     * Whether any client of [recipe] serves [videoId] right now, whatever recipe is in use. Clients that take a token
     * get a second try with a fresh one, as in [resolve]. Null when time ran out before that was clear.
     */
    internal suspend fun plays(recipe: YouTubeRecipe, videoId: String): Boolean? = withContext(ioDispatcher) {
        withTimeoutOrNull(TRIAL_TIMEOUT_MS) {
            val inHand = poTokenMinter.cachedToken()
            if (anyServes(recipe.clients, videoId, inHand)) return@withTimeoutOrNull true
            val takesToken = recipe.clients.filter { it.token != ClientToken.NONE }
            val fresh = if (inHand == null && takesToken.isNotEmpty()) poTokenMinter.sessionToken() else null
            fresh != null && anyServes(takesToken, videoId, fresh)
        }
    }

    private suspend fun anyServes(clients: List<InnertubeClient>, videoId: String, token: SessionPoToken?): Boolean =
        clients.any { clientKind ->
            try {
                ask(videoId, clientKind, token?.visitorData ?: visitors.current(), token, StreamPick())
                true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Log.i(TAG, "Trial: ${clientKind.clientName} can't play $videoId: ${error.message}")
                false
            }
        }

    internal suspend fun startAsNewVisitor() {
        poTokenMinter.invalidate(null)
        try {
            visitors.refresh()
        } catch (error: IOException) {
            Log.i(TAG, "No new visitor: ${error.message}")
        }
    }

    /** Playback was refused after [clientName] had already handed out the address. */
    internal fun refusedDuringPlayback(clientName: String) {
        val sameName = recipes.current.clients.filter { it.clientName.equals(clientName, ignoreCase = true) }
        val served = sameName.firstOrNull { it == lastServed[it.clientName] } ?: sameName.firstOrNull()
        served?.let(memory::refuse)
    }

    /** NewPipe and yt-dlp never ask as these, so an address naming one came from here. */
    internal fun isOnlyAskedHere(clientName: String): Boolean =
        clientName !in SHARED_CLIENTS && recipes.current.clients.any { it.clientName == clientName }

    private suspend fun ask(
        videoId: String,
        clientKind: InnertubeClient,
        visitor: String,
        token: SessionPoToken?,
        pick: StreamPick,
    ): StreamResult {
        val response = runInterruptible {
            requestPlayer(videoId, clientKind, visitor, token.takeIf { clientKind.token != ClientToken.NONE })
        }
        if (response.identityRefused()) throw IOException("YouTube ${clientKind.clientName}: ${response.refusalReason()}")
        val stream = response.toStreamResult(videoId, clientKind, response.userAgent, pick)
        runInterruptible {
            client.requireServedMedia(stream.url, mapOf("User-Agent" to response.userAgent), "YouTube ${clientKind.clientName}")
        }
        return stream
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
        val userAgent = token?.userAgent
            ?.takeIf { clientKind.token == ClientToken.TOKEN_WITH_USER_AGENT }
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
                clientKind.device?.let { device ->
                    put("deviceMake", device.make)
                    put("deviceModel", device.model)
                    put("osName", device.osName)
                    put("osVersion", device.osVersion)
                }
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
            .tag(HttpOriginTag::class.java, HttpOriginTag("YouTubeDirectClient.post", "provider.youtube"))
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
        pick: StreamPick,
    ): StreamResult {
        val playability = root.obj("playabilityStatus")
        val status = playability?.string("status")
        if (status != null && !status.equals("OK", ignoreCase = true)) {
            error("YouTube ${clientKind.clientName}: $status: ${playability.string("reason") ?: "no reason given"}")
        }
        val streamingData = root.obj("streamingData")
        val formats = (streamingData?.get("adaptiveFormats") as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.toDirectAudioFormat() }
        if (formats.isEmpty()) {
            if (streamingData?.string("serverAbrStreamingUrl") != null) throw SabrOnlyException(clientKind.clientName)
            error("YouTube ${clientKind.clientName}: no audio stream for $videoId")
        }
        val best = selectDirectAudioFormat(formats, pick)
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
            channelId = details?.string("channelId")?.takeIf(String::isNotBlank),
        )
    }

    private class PlayerResponse(
        val root: JsonObject,
        val cpn: String,
        val clientKind: InnertubeClient,
        val userAgent: String,
    )

    companion object {
        private const val TAG = "YouTubeDirect"
        private const val GAPIS_ENDPOINT = "https://youtubei.googleapis.com/youtubei/v1"
        private const val INNERTUBE_API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
        private const val EMBED_URL = "https://www.youtube.com/"
        private const val CPN_LENGTH = 16

        /** Long enough to mint a token on a slow phone. */
        private const val TRIAL_TIMEOUT_MS = 40_000L
        private const val T_PARAMETER_LENGTH = 12
        private const val TOKEN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        private val SHARED_CLIENTS = setOf("WEB", "MWEB", "WEB_REMIX", "TVHTML5_SIMPLY_EMBEDDED_PLAYER", "TVHTML5", "ANDROID", "ANDROID_VR", "IOS")
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }
        private val random = SecureRandom()

        private fun randomToken(length: Int): String =
            buildString(length) { repeat(length) { append(TOKEN_ALPHABET[random.nextInt(TOKEN_ALPHABET.length)]) } }
    }
}

internal data class DirectAudioFormat(
    val url: String,
    val itag: Int?,
    val mimeType: String,
    val bitrate: Long,
    val isDrc: Boolean,
    val isDefaultTrack: Boolean,
)

/**
 * A client YouTube stopped exempting from the streaming token still answers the first bytes and refuses everything
 * past about a megabyte, so a probe at byte 0 passed while playback's ranges got 403. The probe reads past that point.
 */
internal fun mediaProbeRange(url: String): String {
    val length = streamContentLengthOf(url) ?: return "bytes=0-${PROBE_BYTES - 1}"
    val start = minOf(PROBE_OFFSET, (length - PROBE_BYTES).coerceAtLeast(0L))
    return "bytes=$start-${minOf(length, start + PROBE_BYTES) - 1}"
}

/** Throws when YouTube refuses [url] past its first megabyte, before a song starts that would stop a minute in. */
internal fun OkHttpClient.requireServedMedia(url: String, headers: Map<String, String>, source: String) {
    val request = Request.Builder()
        .url(url)
        .apply { headers.forEach { (name, value) -> header(name, value) } }
        .header("Range", mediaProbeRange(url))
        .tag(HttpOriginTag::class.java, HttpOriginTag("requireServedMedia", "provider.youtube"))
        .build()
    newCall(request).execute().use { response ->
        if (response.code != 200 && response.code != 206) throw IOException("$source: media URL answered HTTP ${response.code}")
    }
}

private const val PROBE_BYTES = 2048L
private const val PROBE_OFFSET = 2L * 1024L * 1024L

internal fun selectDirectAudioFormat(formats: List<DirectAudioFormat>, pick: StreamPick = StreamPick()): DirectAudioFormat? {
    val ranked = formats.sortedWith(
        compareByDescending<DirectAudioFormat> { !it.isDrc }.thenByDescending { it.isDefaultTrack }.thenByDescending { it.bitrate },
    )
    val usual = ranked.filter { !it.isDrc && it.isDefaultTrack }
    return usual.firstOrNull { pick.itag != null && it.itag == pick.itag }
        ?: (if (pick.light) usual.lightestStream { it.bitrate } else null)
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
