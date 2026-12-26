package com.tanos.inami.common

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Addresses of songs and covers on the user's own servers: `inami-server://<server>/song/<id>`. They are saved in
 * queues, playlists and likes, so they hold neither the server's real address nor a password or token; the network
 * layer adds both when it opens one.
 */
object MusicServerUris {
    const val SCHEME = "inami-server"
    private const val PREFIX = "$SCHEME://"

    enum class Part(val path: String) { SONG("song"), COVER("cover"), LIBRARY("library") }

    data class Target(val serverId: String, val part: Part, val id: String)

    fun song(serverId: String, songId: String): String = uri(serverId, Part.SONG, songId)

    fun cover(serverId: String, coverId: String): String = uri(serverId, Part.COVER, coverId)

    /** Stands for all songs a source has in the library, for the one download that saves them. */
    fun library(sourceId: String): String = uri(sourceId, Part.LIBRARY, "all")

    fun isServer(uri: String?): Boolean = uri != null && uri.startsWith(PREFIX)

    /** Whether [uri] is on a server that is not in [signedIn]. False while the servers are unknown (null). */
    fun isOnRemovedServer(uri: String?, signedIn: List<String>?): Boolean {
        if (signedIn == null) return false
        val serverId = parse(uri)?.serverId ?: return false
        return serverId !in signedIn
    }

    fun parse(uri: String?): Target? {
        if (uri == null || !uri.startsWith(PREFIX)) return null
        val parts = uri.substring(PREFIX.length).split('/')
        if (parts.size != 3 || parts.any(String::isEmpty)) return null
        val part = Part.entries.firstOrNull { it.path == parts[1] } ?: return null
        val id = runCatching { URLDecoder.decode(parts[2], Charsets.UTF_8.name()) }.getOrNull() ?: return null
        return Target(parts[0], part, id)
    }

    private fun uri(serverId: String, part: Part, id: String): String =
        "$PREFIX$serverId/${part.path}/${URLEncoder.encode(id, Charsets.UTF_8.name())}"
}
