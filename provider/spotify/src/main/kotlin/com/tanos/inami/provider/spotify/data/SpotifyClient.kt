package com.tanos.inami.provider.spotify.data

import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.network.http.BoundedRetryInterceptor
import com.tanos.inami.network.http.HttpOriginTag
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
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

internal class SpotifyLoginExpiredException : UserFacingException("Your Spotify login ended. Connect Spotify again.")

/** Sends the web player's requests for the signed-in account. The session goes to open.spotify.com only. */
@Singleton
internal class SpotifyClient(
    client: OkHttpClient,
    private val store: SpotifyAccountStore,
    private val io: CoroutineDispatcher,
    private val site: String,
    private val queryUrl: String,
    private val playlistService: String,
) {
    @Inject
    constructor(client: OkHttpClient, store: SpotifyAccountStore, @Dispatcher(InamiDispatcher.IO) io: CoroutineDispatcher) :
        this(client, store, io, SITE, QUERY_URL, PLAYLIST_SERVICE)

    // The shared client repeats every failed request. A repeated edit would add songs twice, so only reads repeat here.
    private val client = client.newBuilder().apply { interceptors().removeAll { it is BoundedRetryInterceptor } }.build()

    // OkHttp repeats a request by itself when a reused connection breaks, and carries cookies along to where it is redirected.
    private val strictClient = this.client.newBuilder().retryOnConnectionFailure(false).followRedirects(false).build()

    private class Token(val session: String, val value: String, val expiresAtMs: Long)

    private val tokenLock = Mutex()
    private var token: Token? = null

    /** The answer's `data`. [repeatable] is false for edits, which must not be sent twice after a lost answer. */
    suspend fun query(operation: String, repeatable: Boolean, variables: JsonObject): JsonObject {
        var webPlayer = webPlayer()
        repeat(2) { attempt ->
            val body = buildJsonObject {
                put("operationName", operation)
                put("variables", variables)
                putJsonObject("extensions") {
                    putJsonObject("persistedQuery") {
                        put("version", 1)
                        put("sha256Hash", webPlayer.queryHashes[operation].orEmpty())
                    }
                }
            }
            val answer = send(queryUrl, body, webPlayer, operation, repeatable)
            if (answer.code == OUTDATED_QUERY && attempt == 0) {
                webPlayer = readWebPlayer()
                return@repeat
            }
            val root = answer.jsonOrThrow(operation)
            (root["errors"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.let {
                throw IOException("Spotify refused $operation: ${(it.first() as? JsonObject)?.text("message").orEmpty().take(120)}")
            }
            return root["data"] as? JsonObject ?: throw IOException("Spotify answered $operation without data")
        }
        throw IOException("Spotify no longer knows $operation")
    }

    suspend fun changePlaylists(path: String, body: JsonObject): JsonObject =
        send(playlistService + path, body, webPlayer(), "playlist change", repeatable = false).jsonOrThrow("playlist change")

    fun forgetToken() {
        token = null
    }

    private suspend fun send(url: String, body: JsonObject, webPlayer: SpotifyWebPlayer, label: String, repeatable: Boolean): Answer {
        var attempt = 0
        var renewed = false
        while (true) {
            val token = token()
            val request = request(url, label)
                .header("Authorization", "Bearer ${token.value}")
                .header("app-platform", "WebPlayer")
                .header("spotify-app-version", webPlayer.clientVersion)
                .header("Origin", site)
                .header("Referer", "$site/")
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .build()
            val answer = try {
                execute(request, strict = !repeatable)
            } catch (error: IOException) {
                if (!repeatable || attempt++ >= READ_RETRIES) throw error
                delay(RETRY_DELAY_MS)
                continue
            }
            when {
                answer.code == 401 && !renewed -> {
                    renewed = true
                    tokenLock.withLock { if (this.token === token) this.token = null }
                }
                answer.code == 401 -> throw SpotifyLoginExpiredException()
                // A refused request did nothing, so even an edit may go again once the wait is over.
                answer.code == 429 && attempt++ < READ_RETRIES && answer.retryAfterSec <= LONGEST_WAIT_SEC ->
                    delay(answer.retryAfterSec * 1_000L)
                answer.code == 429 -> throw UserFacingException("Spotify asks to slow down. Try again in a few minutes.")
                answer.code >= 500 && repeatable && attempt++ < READ_RETRIES -> delay(RETRY_DELAY_MS)
                else -> return answer
            }
        }
    }

    private suspend fun token(): Token = tokenLock.withLock {
        val session = store.session ?: throw UserFacingException("Connect Spotify first.")
        token?.takeIf { it.session == session && System.currentTimeMillis() < it.expiresAtMs - TOKEN_MARGIN_MS }?.let { return it }
        val saved = webPlayer()
        requestToken(session, saved) ?: run {
            // The player's login code changed since its page was read.
            val fresh = if (System.currentTimeMillis() - saved.readAtMs < JUST_READ_MS) saved else readWebPlayer()
            requestToken(session, fresh)
        }?.also { token = it } ?: throw UserFacingException("Spotify changed its login. Playlist sync with Spotify needs an app update.")
    }

    /** Null when Spotify doesn't take the login code of [webPlayer]. */
    private suspend fun requestToken(session: String, webPlayer: SpotifyWebPlayer): Token? {
        val clock = execute(request("$site/api/server-time", "server time").build()).jsonOrThrow("server time")
        val seconds = clock.number("serverTime") ?: throw IOException("Spotify didn't tell its time")
        val code = webPlayer.loginCode(seconds)
        val url = "$site/api/token".toHttpUrl().newBuilder()
            .addQueryParameter("reason", "transport")
            .addQueryParameter("productType", "web-player")
            .addQueryParameter("totp", code)
            .addQueryParameter("totpServer", code)
            .addQueryParameter("totpVer", webPlayer.codeVersion.toString())
            .build()
        val answer = execute(request(url.toString(), "token").header("Cookie", "sp_dc=$session").build(), strict = true)
        if (answer.code == 401) throw SpotifyLoginExpiredException()
        if (answer.code == 400) {
            Log.w(TAG, "token refused with login code version ${webPlayer.codeVersion}")
            return null
        }
        val root = answer.jsonOrThrow("token")
        if (root.flag("isAnonymous") != false) throw SpotifyLoginExpiredException()
        // Spotify extends a login by handing out a new session with a token.
        val current = answer.newSession?.also { if (store.session == session) store.session = it } ?: session
        return Token(
            session = current,
            value = root.text("accessToken") ?: throw IOException("Spotify answered without a token"),
            expiresAtMs = root.number("accessTokenExpirationTimestampMs") ?: 0L,
        )
    }

    private suspend fun webPlayer(): SpotifyWebPlayer =
        store.webPlayer?.takeIf { System.currentTimeMillis() - it.readAtMs in 0 until WEB_PLAYER_LIFETIME_MS } ?: readWebPlayer()

    private suspend fun readWebPlayer(): SpotifyWebPlayer {
        val page = execute(request("$site/", "web player").build()).textOrThrow("web player")
        val script = execute(request(SpotifyWebPlayer.scriptUrlIn(page), "web player script").build()).textOrThrow("web player script")
        return SpotifyWebPlayer.read(page, script, System.currentTimeMillis()).also {
            store.webPlayer = it
            Log.i(TAG, "web player read: code version ${it.codeVersion}, ${it.queryHashes.size} queries")
        }
    }

    private fun request(url: String, label: String): Request.Builder = Request.Builder().url(url)
        .header("User-Agent", USER_AGENT)
        .header("Accept", "application/json")
        .header("Accept-Language", "en")
        .tag(HttpOriginTag::class.java, HttpOriginTag("Spotify $label", "provider.spotify"))

    private suspend fun execute(request: Request, strict: Boolean = false): Answer = runInterruptible(io) {
        (if (strict) strictClient else client).newCall(request).execute().use { response ->
            Answer(
                code = response.code,
                body = response.body?.string().orEmpty(),
                retryAfterSec = response.header("Retry-After")?.toLongOrNull()?.coerceAtLeast(1L) ?: DEFAULT_WAIT_SEC,
                newSession = response.headers("Set-Cookie").firstNotNullOfOrNull { cookie ->
                    cookie.takeIf { it.startsWith("sp_dc=") }?.substringAfter('=')?.substringBefore(';')?.takeIf(String::isNotBlank)
                },
            )
        }
    }

    private class Answer(val code: Int, val body: String, val retryAfterSec: Long, val newSession: String?) {
        fun textOrThrow(label: String): String = if (code in 200..299) body else throw refusal(label)

        fun jsonOrThrow(label: String): JsonObject {
            val text = textOrThrow(label)
            return runCatching { Json.parseToJsonElement(text) as JsonObject }
                .getOrElse { throw IOException("Spotify answered $label with something else than JSON") }
        }

        private fun refusal(label: String): Exception {
            Log.w(TAG, "$label answered HTTP $code")
            return if (code == 403) {
                UserFacingException("Spotify didn't accept the change. You can only edit playlists you may add songs to.")
            } else {
                IOException("Spotify answered $label with HTTP $code")
            }
        }
    }

    private companion object {
        const val TAG = "SpotifyClient"
        const val SITE = "https://open.spotify.com"
        const val QUERY_URL = "https://api-partner.spotify.com/pathfinder/v2/query"
        const val PLAYLIST_SERVICE = "https://spclient.wg.spotify.com/playlist/v2"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36"
        const val OUTDATED_QUERY = 412
        const val READ_RETRIES = 2
        const val RETRY_DELAY_MS = 1_000L
        const val DEFAULT_WAIT_SEC = 5L
        const val LONGEST_WAIT_SEC = 10L
        const val TOKEN_MARGIN_MS = 60_000L
        const val JUST_READ_MS = 60_000L
        const val WEB_PLAYER_LIFETIME_MS = 24 * 60 * 60_000L
        val JSON_MEDIA = "application/json;charset=UTF-8".toMediaType()
    }
}
