package com.tanos.inami.network.servers

import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.common.causeChain
import com.tanos.inami.data.MusicServerException
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.model.MusicServerKind
import com.tanos.inami.network.http.NetworkAccessPolicy
import com.tanos.inami.network.http.OfflineModeInterceptor
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.cert.CertificateException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLPeerUnverifiedException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * The only way to the user's own servers. [client] opens [mediaUrl] addresses for the player, the image loader and
 * downloads: the server's address and sign-in are added inside it and taken out of the response again, so neither ends
 * up in the player's state, a cache key or a log. It has no logging for the same reason.
 */
@Singleton
class MusicServerHttp @Inject constructor(
    offlineMode: OfflineModeInterceptor,
    private val networkAccess: NetworkAccessPolicy,
    connections: MusicServerConnections,
) {
    val client: OkHttpClient = OkHttpClient.Builder()
        .dns(ServerDns())
        .proxySelector(ServerProxies())
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(offlineMode)
        .addInterceptor(ServerInterceptor(connections))
        .build()

    /** The answer of a request to the server's own interface. Its body has been read. */
    internal suspend fun call(request: Request, timeoutSeconds: Long = API_TIMEOUT_SECONDS): Answer {
        if (networkAccess.isOffline) throw MusicServerException(MusicServerFailure.OFFLINE_MODE)
        val call = client.newCall(request).apply { timeout().timeout(timeoutSeconds, TimeUnit.SECONDS) }
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isCancelled) continuation.resumeWithException(e.toServerException())
                }

                override fun onResponse(call: Call, response: Response) {
                    val answer = runCatching {
                        response.use { Answer(it.code, it.header("Location"), it.body?.string().orEmpty()) }
                    }
                    if (continuation.isCancelled) return
                    answer.fold(continuation::resume) { continuation.resumeWithException(it.toServerException()) }
                }
            })
        }
    }

    internal class Answer(val code: Int, val location: String?, val body: String) {
        val isRedirect: Boolean get() = code in 300..399 && location != null

        fun jsonOrNull(): JsonObject? = runCatching { JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()

        fun json(): JsonObject = jsonOrNull() ?: throw MusicServerException(MusicServerFailure.BAD_RESPONSE)
    }

    companion object {
        private const val CONNECT_TIMEOUT_SECONDS = 10L
        private const val READ_TIMEOUT_SECONDS = 30L
        private const val API_TIMEOUT_SECONDS = 30L
        internal val JSON = Json { ignoreUnknownKeys = true }

        /** The address [client] opens an `inami-server://` song or cover under, or null for any other address. */
        fun mediaUrl(uri: String?): String? {
            val target = MusicServerUris.parse(uri) ?: return null
            val part = when (target.part) {
                MusicServerUris.Part.SONG -> ServerMedia.Part.STREAM
                MusicServerUris.Part.COVER -> ServerMedia.Part.COVER
                MusicServerUris.Part.LIBRARY -> return null
            }
            return ServerMedia(target.serverId, part, target.id).toUrl().toString()
        }

        /** The original file of an `inami-server://` song, for saving it. */
        fun fileUrl(songUri: String?): String? = MusicServerUris.parse(songUri)
            ?.takeIf { it.part == MusicServerUris.Part.SONG }
            ?.let { ServerMedia(it.serverId, ServerMedia.Part.FILE, it.id).toUrl().toString() }

        fun coverUrl(coverUri: String?, sizePx: Int): String? = MusicServerUris.parse(coverUri)
            ?.takeIf { it.part == MusicServerUris.Part.COVER }
            ?.let { ServerMedia(it.serverId, ServerMedia.Part.COVER, it.id, sizePx).toUrl().toString() }

        fun isMedia(url: HttpUrl): Boolean = ServerMedia.of(url) != null
    }
}

/** A song or cover of one server under a made-up address; only [ServerInterceptor] can open it. */
internal data class ServerMedia(val serverId: String, val part: Part, val id: String, val sizePx: Int? = null) {
    enum class Part(val path: String) { STREAM("stream"), FILE("file"), COVER("cover") }

    fun toUrl(): HttpUrl = HttpUrl.Builder().scheme("https").host("$serverId.$DOMAIN")
        .addPathSegment(part.path).addPathSegment(id)
        .apply { sizePx?.let { addQueryParameter("size", it.toString()) } }
        .build()

    companion object {
        private const val DOMAIN = "music-server.inami.internal"

        fun of(url: HttpUrl): ServerMedia? {
            val serverId = url.host.takeIf { it.endsWith(".$DOMAIN") }?.removeSuffix(".$DOMAIN") ?: return null
            val part = Part.entries.firstOrNull { it.path == url.pathSegments.first() } ?: return null
            val id = url.pathSegments.getOrNull(1) ?: return null
            return ServerMedia(serverId, part, id, url.queryParameter("size")?.toIntOrNull())
        }
    }
}

internal class ServerInterceptor(private val connections: MusicServerConnections) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val asked = chain.request()
        val media = ServerMedia.of(asked.url)
        val connection = media?.let { connections.find(it.serverId) ?: throw MusicServerFailure.REMOVED.asIo() }
        val real = if (connection == null) asked else asked.newBuilder().url(connection.urlOf(media)).authorized(connection.credential).build()
        val response = try {
            chain.proceed(CleartextServerHost.wrap(real))
        } catch (error: IOException) {
            if (chain.call().isCanceled()) throw error
            throw error.toServerException().let { IOException(it.message, it) }
        }
        if (connection != null) {
            failureOf(media, connection, response)?.let { failure ->
                response.close()
                if (failure == MusicServerFailure.SIGN_IN_AGAIN) connections.onRejected(connection)
                throw failure.asIo()
            }
        }
        return response.newBuilder().request(asked).build()
    }

    private fun MusicServerConnection.urlOf(media: ServerMedia): HttpUrl = when (kind) {
        MusicServerKind.SUBSONIC -> when (media.part) {
            ServerMedia.Part.STREAM -> subsonicUrl(baseUrl, "stream", username, credential, listOf("id" to media.id, "format" to "raw"))
            ServerMedia.Part.FILE -> subsonicUrl(baseUrl, "download", username, credential, listOf("id" to media.id))
            ServerMedia.Part.COVER ->
                subsonicUrl(baseUrl, "getCoverArt", username, credential, listOf("id" to media.id, "size" to media.sizePx?.toString()))
        }
        MusicServerKind.JELLYFIN -> when (media.part) {
            ServerMedia.Part.STREAM -> jellyfinUrl(baseUrl, "Audio/${media.id}/stream", listOf("static" to "true"))
            ServerMedia.Part.FILE -> jellyfinUrl(baseUrl, "Items/${media.id}/Download")
            ServerMedia.Part.COVER -> jellyfinUrl(
                baseUrl, "Items/${media.id}/Images/Primary", listOf("maxWidth" to media.sizePx?.toString(), "quality" to "90"),
            )
        }
    }

    /** Subsonic answers a refused song with HTTP 200 and a text body, which the player would try to play. */
    private fun failureOf(media: ServerMedia, connection: MusicServerConnection, response: Response): MusicServerFailure? {
        if (media.part == ServerMedia.Part.COVER && response.code == 404) return null
        val type = response.body?.contentType()
        val isText = type != null && (type.type == "text" || type.subtype == "json" || type.subtype == "xml")
        return when {
            response.code == 401 -> MusicServerFailure.SIGN_IN_AGAIN
            response.code == 403 -> MusicServerFailure.NOT_ALLOWED
            response.code == 404 -> MusicServerFailure.NOT_FOUND
            response.code == 416 -> null
            response.code in 300..399 -> MusicServerFailure.BAD_RESPONSE
            !response.isSuccessful -> MusicServerFailure.SERVER
            !isText -> null
            connection.kind != MusicServerKind.SUBSONIC -> MusicServerFailure.BAD_RESPONSE
            else -> {
                val code = ERROR_CODE.find(response.peekBody(MAX_ERROR_BYTES).string())?.groupValues?.get(1)?.toIntOrNull()
                subsonicFailure(code, signingIn = false)
            }
        }
    }

    private companion object {
        const val MAX_ERROR_BYTES = 8_192L
        val ERROR_CODE = Regex("""["']?code["']?\s*[:=]\s*["']?(\d+)""")
    }
}

internal fun subsonicFailure(code: Int?, signingIn: Boolean): MusicServerFailure = when (code) {
    40, 41, 42, 43, 44 -> if (signingIn) MusicServerFailure.WRONG_PASSWORD else MusicServerFailure.SIGN_IN_AGAIN
    50 -> MusicServerFailure.NOT_ALLOWED
    70 -> MusicServerFailure.NOT_FOUND
    null -> MusicServerFailure.BAD_RESPONSE
    else -> MusicServerFailure.SERVER
}

internal fun Throwable.toServerException(): MusicServerException {
    val causes = causeChain().toList()
    causes.firstNotNullOfOrNull { it as? MusicServerException }?.let { return it }
    val failure = when {
        causes.any { it.message == NetworkAccessPolicy.OFFLINE_MESSAGE } -> MusicServerFailure.OFFLINE_MODE
        causes.any { it is CertificateException || it is SSLPeerUnverifiedException } -> MusicServerFailure.UNTRUSTED_CERTIFICATE
        // OkHttp ends a whole call that took too long with an InterruptedIOException named "timeout".
        causes.any { it is SocketTimeoutException || it.message == "timeout" } -> MusicServerFailure.TIMEOUT
        this is IOException -> MusicServerFailure.UNREACHABLE
        else -> MusicServerFailure.BAD_RESPONSE
    }
    return MusicServerException(failure, this)
}
