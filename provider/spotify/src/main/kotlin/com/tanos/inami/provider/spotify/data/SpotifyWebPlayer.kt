package com.tanos.inami.provider.spotify.data

import com.tanos.inami.network.SPOTIFY_SEARCH_TRACKS_HASH
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.ByteString.Companion.decodeBase64
import java.io.IOException
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * What Spotify's own web player sends with its requests. All of it changes when Spotify ships a new version, so it is
 * read from the player's page instead of being built in.
 */
@Serializable
internal data class SpotifyWebPlayer(
    val clientVersion: String,
    val codeKey: String,
    val codeVersion: Int,
    val queryHashes: Map<String, String>,
    val readAtMs: Long,
) {
    /** The six digits the token request has to carry; they change every 30 seconds. */
    fun loginCode(serverSeconds: Long): String {
        val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(codeKey.toByteArray(), "HmacSHA1")) }
        val step = serverSeconds / 30
        val digest = mac.doFinal(ByteArray(8) { (step ushr (56 - 8 * it)).toByte() })
        val offset = digest.last().toInt() and 0xF
        val number = (0 until 4).fold(0) { value, index -> (value shl 8) or (digest[offset + index].toInt() and 0xFF) } and Int.MAX_VALUE
        return String.format(Locale.ROOT, "%06d", number % 1_000_000)
    }

    companion object {
        private val SCRIPT = Regex("""https://[^"'\s]+/web-player\.[0-9a-f]+\.js""")
        private val CONFIG = Regex("""id="appServerConfig"[^>]*>([^<]+)""")
        private val SECRET = Regex("""secret:(?:'((?:[^'\\]|\\.)*)'|"((?:[^"\\]|\\.)*)"),version:(\d+)""")
        private val QUERY = Regex(""""(\w+)","(?:query|mutation)","([0-9a-f]{64})"""")
        private val ESCAPE = Regex("""\\(?:x([0-9a-fA-F]{2})|u([0-9a-fA-F]{4})|(.))""")

        fun scriptUrlIn(page: String): String = SCRIPT.find(page)?.value ?: throw IOException("Spotify's page names no player script")

        fun read(page: String, script: String, nowMs: Long): SpotifyWebPlayer {
            val config = CONFIG.find(page)?.groupValues?.get(1)?.trim()?.decodeBase64()?.utf8()
                ?: throw IOException("Spotify's page carries no configuration")
            val version = (Json.parseToJsonElement(config) as? JsonObject)?.get("clientVersion")?.jsonPrimitive?.content
                ?: throw IOException("Spotify's configuration names no version")
            val secret = SECRET.findAll(script).maxByOrNull { it.groupValues[3].toInt() }
                ?: throw IOException("Spotify's player script carries no login secret")
            val hashes = QUERY.findAll(script).associate { it.groupValues[1] to it.groupValues[2] }
            return SpotifyWebPlayer(
                clientVersion = version,
                codeKey = codeKey(unescape(secret.groupValues[1] + secret.groupValues[2])),
                codeVersion = secret.groupValues[3].toInt(),
                queryHashes = mapOf("searchTracks" to SPOTIFY_SEARCH_TRACKS_HASH) + hashes.filterKeys { it in SpotifyQueries.ALL },
                readAtMs = nowMs,
            )
        }

        internal fun codeKey(secret: String): String =
            secret.mapIndexed { index, char -> char.code xor (index % 33 + 9) }.joinToString("")

        private fun unescape(text: String): String = ESCAPE.replace(text) { match ->
            val code = match.groupValues[1] + match.groupValues[2]
            Regex.escapeReplacement(if (code.isEmpty()) match.groupValues[3] else code.toInt(16).toChar().toString())
        }
    }
}

internal object SpotifyQueries {
    const val PROFILE = "profileAttributes"
    const val LIBRARY = "libraryV3"
    const val LIKED_SONGS = "fetchLibraryTracks"
    const val PLAYLIST_SONGS = "fetchPlaylistContents"
    const val PLAYLIST = "fetchPlaylistMetadata"
    const val ADD = "addToPlaylist"
    const val MOVE = "moveItemsInPlaylist"
    const val REMOVE = "removeFromPlaylist"
    const val SEARCH = "searchTracks"

    val ALL = setOf(PROFILE, LIBRARY, LIKED_SONGS, PLAYLIST_SONGS, PLAYLIST, ADD, MOVE, REMOVE, SEARCH)
}
