package com.tanos.inami.network.servers

import com.tanos.inami.model.MusicServerKind
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

@Serializable
sealed interface MusicServerCredential {
    /** What Subsonic calls token sign-in: the password itself is never kept. */
    @Serializable
    data class SubsonicToken(val salt: String, val token: String) : MusicServerCredential {
        override fun toString(): String = "SubsonicToken"
    }

    /** For servers whose accounts live elsewhere (LDAP) and that can only check the password. */
    @Serializable
    data class SubsonicPassword(val password: String) : MusicServerCredential {
        override fun toString(): String = "SubsonicPassword"
    }

    @Serializable
    data class JellyfinToken(val token: String, val userId: String, val deviceId: String) : MusicServerCredential {
        override fun toString(): String = "JellyfinToken"
    }
}

@Serializable
data class MusicServerConnection(
    val id: String,
    val kind: MusicServerKind,
    val name: String,
    /** Ends with a slash. */
    val url: String,
    val username: String,
    val credential: MusicServerCredential,
    val needsSignIn: Boolean = false,
)

/** The signed-in servers, asked for on network threads. */
interface MusicServerConnections {
    fun find(serverId: String): MusicServerConnection?

    /** The server refused this sign-in. */
    fun onRejected(connection: MusicServerConnection)
}

internal const val SUBSONIC_VERSION = "1.16.1"
internal const val SUBSONIC_CLIENT = "Inami"

fun subsonicToken(password: String, salt: String): String =
    MessageDigest.getInstance("MD5").digest((password + salt).toByteArray()).toHex()

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

internal fun subsonicUrl(
    base: HttpUrl,
    endpoint: String,
    username: String?,
    credential: MusicServerCredential?,
    parameters: List<Pair<String, String?>> = emptyList(),
): HttpUrl = base.newBuilder()
    .addPathSegment("rest")
    .addPathSegment("$endpoint.view")
    .apply {
        username?.let { addQueryParameter("u", it) }
        when (credential) {
            is MusicServerCredential.SubsonicToken -> {
                addQueryParameter("t", credential.token)
                addQueryParameter("s", credential.salt)
            }
            is MusicServerCredential.SubsonicPassword ->
                addQueryParameter("p", "enc:" + credential.password.toByteArray().toHex())
            is MusicServerCredential.JellyfinToken, null -> Unit
        }
        addQueryParameter("v", SUBSONIC_VERSION)
        addQueryParameter("c", SUBSONIC_CLIENT)
        addQueryParameter("f", "json")
        parameters.forEach { (name, value) -> if (value != null) addQueryParameter(name, value) }
    }
    .build()

internal fun jellyfinUrl(base: HttpUrl, path: String, parameters: List<Pair<String, String?>> = emptyList()): HttpUrl =
    base.newBuilder()
        .apply {
            path.split('/').forEach(::addPathSegment)
            parameters.forEach { (name, value) -> if (value != null) addQueryParameter(name, value) }
        }
        .build()

internal fun jellyfinAuthorization(deviceId: String, token: String?): String = buildString {
    append("MediaBrowser Client=\"Inami\", Device=\"Android\", DeviceId=\"").append(deviceId).append("\", Version=\"1\"")
    if (token != null) append(", Token=\"").append(token).append('"')
}

internal fun Request.Builder.authorized(credential: MusicServerCredential): Request.Builder = apply {
    if (credential is MusicServerCredential.JellyfinToken) {
        header("Authorization", jellyfinAuthorization(credential.deviceId, credential.token))
    }
}

internal val MusicServerConnection.baseUrl: HttpUrl get() = url.toHttpUrl()
