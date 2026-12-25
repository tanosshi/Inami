package com.tanos.inami.provider.youtube.data.impl

import com.tanos.inami.data.*
import com.tanos.inami.common.movesTo
import com.tanos.inami.common.ListMove
import com.tanos.inami.common.reorderedLike
import com.tanos.inami.model.RemoteTrack
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal const val MAX_PLAYLIST_TITLE = 150

/** The "params" value picks one kind of result: the catalogue's songs, or videos. */
internal fun buildSearchBody(query: String, videos: Boolean = false): JsonObject = buildJsonObject {
    put("query", query)
    put("params", if (videos) "EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D" else "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D")
}

internal fun buildTrackLookupBody(videoId: String): JsonObject = buildJsonObject {
    put("videoId", videoId)
}

internal fun radioPlaylistId(videoId: String): String = "RDAMVM$videoId"

internal fun buildRadioBody(videoId: String): JsonObject = buildJsonObject {
    put("videoId", videoId)
    put("playlistId", radioPlaylistId(videoId))
    put("params", "wAEB")
}

internal fun buildContinuationBody(continuation: String): JsonObject = buildJsonObject {
    put("continuation", continuation)
}

internal fun buildPlaylistSearchBody(query: String): JsonObject = buildJsonObject {
    put("query", query)
    put("params", "EgWKAQIoAWoKEAkQChAFEAMQBA%3D%3D")
}

internal fun buildCreatePlaylistBody(title: String): JsonObject = buildJsonObject {
    put("title", title)
    put("privacyStatus", "PRIVATE")
}

internal fun buildDeletePlaylistBody(playlistId: String): JsonObject = buildJsonObject {
    put("playlistId", playlistId)
}

internal fun buildEditPlaylistAddBody(playlistId: String, trackIds: List<String>): JsonObject = buildJsonObject {
    put("playlistId", playlistId)
    put("actions", buildJsonArray {
        trackIds.forEach { videoId ->
            add(buildJsonObject {
                put("action", "ACTION_ADD_VIDEO")
                put("addedVideoId", videoId)
                put("dedupeOption", "DEDUPE_OPTION_SKIP")
            })
        }
    })
}

internal fun buildEditPlaylistRemoveBody(
    playlistId: String,
    entries: List<PlaylistEntryId>,
): JsonObject = buildJsonObject {
    put("playlistId", playlistId)
    put("actions", buildJsonArray {
        entries.forEach { (videoId, setVideoId) ->
            add(buildJsonObject {
                put("action", "ACTION_REMOVE_VIDEO")
                put("removedVideoId", videoId)
                put("setVideoId", setVideoId)
            })
        }
    })
}

internal data class PlaylistEntryId(val videoId: String, val setVideoId: String)

/** Moves [entry] right in front of [before], or to the end of the playlist. */
internal fun buildEditPlaylistMoveBody(playlistId: String, moves: List<ListMove<PlaylistEntryId>>): JsonObject = buildJsonObject {
    put("playlistId", playlistId)
    put("actions", buildJsonArray {
        moves.forEach { (entry, before) ->
            add(buildJsonObject {
                put("action", "ACTION_MOVE_VIDEO_BEFORE")
                put("setVideoId", entry.setVideoId)
                before?.let { put("movedSetVideoIdSuccessor", it.setVideoId) }
            })
        }
    })
}

internal fun buildEditPlaylistNameBody(playlistId: String, name: String): JsonObject = buildJsonObject {
    put("playlistId", playlistId)
    put("actions", buildJsonArray {
        add(buildJsonObject {
            put("action", "ACTION_SET_PLAYLIST_NAME")
            put("playlistName", name)
        })
    })
}

/** The moves that bring [entries] into the order of [trackIds], in the order they have to be made. */
internal fun planPlaylistMoves(entries: List<PlaylistEntryId>, trackIds: List<String>): List<ListMove<PlaylistEntryId>> {
    val firstEntry = HashMap<String, PlaylistEntryId>()
    entries.forEach { firstEntry.putIfAbsent(it.videoId, it) }
    return entries.movesTo(entries.reorderedLike(trackIds.mapNotNull(firstEntry::get)))
}

internal fun parsePlaylistEntryIds(root: JsonElement): Set<PlaylistEntryId> {
    val entries = LinkedHashSet<PlaylistEntryId>()
    with(YouTubeMusicParser) {
        root.walkObjects { obj ->
            val setVideoId = (obj["playlistSetVideoId"] ?: obj["setVideoId"])?.stringValue()
            val videoId = (obj["videoId"] ?: obj["removedVideoId"])?.stringValue()
            if (setVideoId != null && videoId != null) entries += PlaylistEntryId(videoId, setVideoId)
        }
    }
    return entries
}

internal suspend fun fetchPlaylistTrackPages(
    firstPage: suspend () -> JsonElement,
    nextPage: suspend (String) -> JsonElement?,
): List<RemoteTrack> {
    val tracks = LinkedHashMap<String, RemoteTrack>()
    val seenTokens = HashSet<String>()
    var root: JsonElement? = firstPage()
    var continuationPages = 0
    while (continuationPages < MAX_PLAYLIST_CONTINUATION_PAGES) {
        val page = root ?: break
        YouTubeMusicParser.parseTracks(page).forEach { track ->
            if (track.sourceId !in tracks) tracks[track.sourceId] = track
        }
        val token = page.findPlaylistContinuationToken()
            ?.takeIf { it.isNotBlank() && seenTokens.add(it) }
            ?: break
        root = nextPage(token) ?: break
        continuationPages++
    }
    return tracks.values.toList()
}

private const val MAX_PLAYLIST_CONTINUATION_PAGES = 100

internal fun parseSetVideoIds(root: JsonElement): Map<String, String> {
    val map = LinkedHashMap<String, String>()
    with(YouTubeMusicParser) {
        root.walkObjects { obj ->
            val setVideoId = obj["setVideoId"]?.stringValue()
            val videoId = obj["videoId"]?.stringValue()
            if (setVideoId != null && videoId != null) map[videoId] = setVideoId
        }
    }
    return map
}

internal fun JsonObject.string(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
