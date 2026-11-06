package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.Playlist
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.data.CrossSyncPlaylistLink
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class BulkPlaylistRequest(
    val input: String,
    val playlistId: String?,
    val canonicalUrl: String?,
    val validationError: String?,
) {
    val key: String = playlistId ?: "invalid:${input.hashCode()}"
}

enum class BulkPlaylistImportStatus {
    PENDING,
    IMPORTING,
    SUCCEEDED,
    FAILED,
}

data class BulkPlaylistImportItem(
    val request: BulkPlaylistRequest,
    val status: BulkPlaylistImportStatus = BulkPlaylistImportStatus.PENDING,
    val playlist: YouTubeMusicPlaylist? = null,
    val error: String? = null,
)

internal data class PlaylistListEntries(
    val local: List<Playlist>,
    val online: List<YouTubeMusicPlaylist>,
)

internal fun parseBulkPlaylistRequests(raw: String): List<BulkPlaylistRequest> {
    val seenIds = mutableSetOf<String>()
    return raw.lineSequence()
        .map(String::trim)
        .filter(String::isNotBlank)
        .map { input -> parsePlaylistRequest(input) }
        .filter { request ->
            request.playlistId == null || seenIds.add(request.playlistId)
        }
        .toList()
}

internal fun playlistListEntries(
    playlists: List<Playlist>,
    links: List<CrossSyncPlaylistLink>,
    accountPlaylists: List<YouTubeMusicPlaylist>,
): PlaylistListEntries {
    // Opened online playlists and auto-download copies are listed once, as their online playlist.
    val listedOnline = links.filter { it.autoLinked || it.autoDownloadCopy }
    val hiddenLocalIds = listedOnline.mapTo(mutableSetOf(), CrossSyncPlaylistLink::localPlaylistId)
    val playlistById = playlists.associateBy(Playlist::id)
    val importedOnline = listedOnline.mapNotNull { link ->
        val local = playlistById[link.localPlaylistId] ?: return@mapNotNull null
        YouTubeMusicPlaylist(
            id = link.remotePlaylistId,
            title = local.name,
            trackCount = local.trackCount.takeIf { it > 0 },
            thumbnailUrl = local.customArtworkUri ?: local.artworkUris.firstOrNull(),
        )
    }
    val online = (accountPlaylists + importedOnline)
        .distinctBy { it.id.removePrefix("VL") }
    return PlaylistListEntries(
        local = playlists.filterNot { it.id in hiddenLocalIds },
        online = online,
    )
}

private fun parsePlaylistRequest(input: String): BulkPlaylistRequest {
    val uri = runCatching { URI(input) }.getOrNull()
        ?: return invalidRequest(input, "Invalid URL")
    val host = uri.host?.lowercase()
        ?: return invalidRequest(input, "URL has no host")
    if (host != "youtu.be" && host != "youtube.com" && !host.endsWith(".youtube.com")) {
        return invalidRequest(input, "Not a YouTube playlist URL")
    }
    val playlistId = uri.rawQuery
        ?.split('&')
        ?.asSequence()
        ?.mapNotNull { part ->
            val separator = part.indexOf('=')
            if (separator < 0) return@mapNotNull null
            val key = URLDecoder.decode(part.substring(0, separator), StandardCharsets.UTF_8.name())
            val value = URLDecoder.decode(part.substring(separator + 1), StandardCharsets.UTF_8.name())
            key to value
        }
        ?.firstOrNull { it.first == "list" }
        ?.second
        ?.removePrefix("VL")
        ?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{2,}")) }
        ?: return invalidRequest(input, "Missing or invalid playlist ID")
    return BulkPlaylistRequest(
        input = input,
        playlistId = playlistId,
        canonicalUrl = "https://music.youtube.com/playlist?list=$playlistId",
        validationError = null,
    )
}

private fun invalidRequest(input: String, reason: String) = BulkPlaylistRequest(
    input = input,
    playlistId = null,
    canonicalUrl = null,
    validationError = reason,
)
