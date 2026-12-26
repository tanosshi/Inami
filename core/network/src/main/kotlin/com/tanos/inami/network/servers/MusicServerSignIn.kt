package com.tanos.inami.network.servers

import com.tanos.inami.data.MusicServerException
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.data.MusicServerLogin
import com.tanos.inami.model.MusicServerKind
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Works out what runs at an address the way a person types it, then signs in. */
class MusicServerSignIn @Inject constructor(private val http: MusicServerHttp) {
    private val random = SecureRandom()

    suspend fun signIn(login: MusicServerLogin): MusicServerConnection {
        val candidates = serverAddresses(login.address).ifEmpty { throw MusicServerException(MusicServerFailure.BAD_ADDRESS) }
        val found = find(candidates)
        if (!found.base.isHttps && !login.allowUnencrypted) throw MusicServerException(MusicServerFailure.NOT_ENCRYPTED)
        val username = login.username.trim()
        val (name, credential) = when (found.kind) {
            MusicServerKind.SUBSONIC -> signInToSubsonic(found, username, login.password)
            MusicServerKind.JELLYFIN -> signInToJellyfin(found, username, login.password)
        }
        return MusicServerConnection(
            id = login.replacesServerId ?: serverId(found, username),
            kind = found.kind,
            name = name,
            url = found.base.toString(),
            username = username,
            credential = credential,
        )
    }

    internal class Found(val kind: MusicServerKind, val base: HttpUrl, val name: String?)

    /** All at once, because a wrong guess usually only ends with a timeout; the first in the list wins. */
    private suspend fun find(candidates: List<HttpUrl>): Found = coroutineScope {
        val results = candidates.map { base -> async { runCatching { probe(base) } } }.awaitAll()
        results.firstNotNullOfOrNull { it.getOrNull() }
            ?: throw results.mapNotNull { it.exceptionOrNull() }.map { it.toServerException() }
                .minBy { FAILURES_BY_USE.indexOf(it.failure).takeIf { rank -> rank >= 0 } ?: FAILURES_BY_USE.size }
    }

    private suspend fun probe(base: HttpUrl): Found {
        val (jellyfinBase, jellyfin) = follow(base, JELLYFIN_PROBE) { jellyfinUrl(it, JELLYFIN_PROBE) }
        val info = jellyfin.jsonOrNull()
        if (info?.string("ProductName")?.contains("jellyfin", ignoreCase = true) == true) {
            return Found(MusicServerKind.JELLYFIN, jellyfinBase, info.string("ServerName"))
        }
        // Asked without an account: every Subsonic server answers, if only to say what is missing.
        val (subsonicBase, subsonic) = follow(base, "rest/ping.view") { subsonicUrl(it, "ping", null, null) }
        if ("subsonic-response" in subsonic.body) {
            val type = subsonic.jsonOrNull()?.child("subsonic-response")?.string("type")
            return Found(MusicServerKind.SUBSONIC, subsonicBase, type?.replaceFirstChar(Char::titlecase))
        }
        throw MusicServerException(MusicServerFailure.NOT_A_MUSIC_SERVER)
    }

    /** Follows a server that moved, mostly from `http` to `https`, and never the other way round. */
    private suspend fun follow(base: HttpUrl, path: String, url: (HttpUrl) -> HttpUrl): Pair<HttpUrl, MusicServerHttp.Answer> {
        var current = base
        repeat(MAX_REDIRECTS) {
            val asked = url(current)
            val answer = http.call(Request.Builder().url(asked).build(), PROBE_TIMEOUT_SECONDS)
            val target = answer.location?.takeIf { answer.isRedirect }?.let(asked::resolve) ?: return current to answer
            if (current.isHttps && !target.isHttps) return current to answer
            if (!target.encodedPath.endsWith("/$path")) return current to answer
            current = target.newBuilder().encodedPath(target.encodedPath.removeSuffix(path)).query(null).fragment(null).build()
        }
        throw MusicServerException(MusicServerFailure.NOT_A_MUSIC_SERVER)
    }

    private suspend fun signInToSubsonic(found: Found, username: String, password: String): Pair<String, MusicServerCredential> {
        val salt = randomHex(SALT_BYTES)
        val token = MusicServerCredential.SubsonicToken(salt, subsonicToken(password, salt))
        val accepted = try {
            ping(found, username, token)
            token
        } catch (error: MusicServerException) {
            if ((error.cause as? SubsonicError.Code)?.value != TOKEN_NOT_SUPPORTED) throw error
            MusicServerCredential.SubsonicPassword(password).also { ping(found, username, it) }
        }
        return (found.name ?: "Subsonic") to accepted
    }

    private suspend fun ping(found: Found, username: String, credential: MusicServerCredential) {
        subsonicResponse(http.call(Request.Builder().url(subsonicUrl(found.base, "ping", username, credential)).build()), signingIn = true)
    }

    private suspend fun signInToJellyfin(found: Found, username: String, password: String): Pair<String, MusicServerCredential> {
        val deviceId = randomHex(DEVICE_ID_BYTES)
        val body = buildJsonObject {
            put("Username", JsonPrimitive(username))
            put("Pw", JsonPrimitive(password))
        }
        val answer = http.call(
            Request.Builder()
                .url(jellyfinUrl(found.base, "Users/AuthenticateByName"))
                .header("Authorization", jellyfinAuthorization(deviceId, token = null))
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build(),
        )
        when (answer.code) {
            in 200..299 -> Unit
            400, 401 -> throw MusicServerException(MusicServerFailure.WRONG_PASSWORD)
            403 -> throw MusicServerException(MusicServerFailure.NOT_ALLOWED)
            else -> throw MusicServerException(MusicServerFailure.SERVER)
        }
        val json = answer.json()
        val token = json.string("AccessToken")
        val userId = json.child("User")?.string("Id")
        if (token == null || userId == null) throw MusicServerException(MusicServerFailure.BAD_RESPONSE)
        return (found.name ?: "Jellyfin") to MusicServerCredential.JellyfinToken(token, userId, deviceId)
    }

    /** The same account on the same server always gets the same id, so removing and adding it again revives its songs. */
    private fun serverId(found: Found, username: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest("${found.kind}|${found.base}|${username.lowercase()}".toByteArray())
            .toHex().take(SERVER_ID_LENGTH)

    private fun randomHex(bytes: Int): String = ByteArray(bytes).also(random::nextBytes).toHex()

    private companion object {
        const val JELLYFIN_PROBE = "System/Info/Public"
        const val PROBE_TIMEOUT_SECONDS = 8L
        const val MAX_REDIRECTS = 4
        const val TOKEN_NOT_SUPPORTED = 41
        const val SALT_BYTES = 8
        const val DEVICE_ID_BYTES = 16
        const val SERVER_ID_LENGTH = 16

        /** When every guess fails, the reason that helps most. */
        val FAILURES_BY_USE = listOf(
            MusicServerFailure.OFFLINE_MODE,
            MusicServerFailure.UNTRUSTED_CERTIFICATE,
            MusicServerFailure.NOT_A_MUSIC_SERVER,
            MusicServerFailure.NOT_ENCRYPTED_PUBLIC,
            MusicServerFailure.TIMEOUT,
            MusicServerFailure.UNREACHABLE,
        )
    }
}

/** Where a server may be when someone types [input]: encrypted first, then plain, then the usual home ports. */
internal fun serverAddresses(input: String): List<HttpUrl> {
    val typed = input.trim().trimEnd('/').ifEmpty { return emptyList() }
    if (typed.any(Char::isWhitespace)) return emptyList()
    if ("://" in typed) return listOfNotNull(typed.toHttpUrlOrNull()?.asServerBase())
    val https = "https://$typed".toHttpUrlOrNull()?.asServerBase() ?: return emptyList()
    val http = "http://$typed".toHttpUrlOrNull()?.asServerBase() ?: return emptyList()
    val hasPort = https.port != HttpUrl.defaultPort("https") || typed.substringBefore('/').endsWith(":443")
    val isName = https.host.any(Char::isLetter) && ':' !in https.host
    val isPublicName = isName && '.' in https.host && LOCAL_ENDINGS.none(https.host::endsWith)
    if (hasPort || isPublicName) return listOf(https, http)
    return listOf(https, http) + HOME_PORTS.map { http.newBuilder().port(it).build() }
}

/** Drops what a copied browser address adds after the server's own path. */
private fun HttpUrl.asServerBase(): HttpUrl {
    val own = pathSegments.filter(String::isNotEmpty).takeWhile { it !in WEB_APP_PATHS }
    return newBuilder().encodedPath("/").query(null).fragment(null).username("").password("")
        .apply {
            own.forEach(::addPathSegment)
            addPathSegment("")
        }
        .build()
}

private val WEB_APP_PATHS = setOf("web", "app", "rest", "index.html")
private val LOCAL_ENDINGS = listOf(".local", ".lan", ".home", ".internal", ".home.arpa")
private val HOME_PORTS = listOf(4533, 8096, 4040)
