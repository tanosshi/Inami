package com.tanos.inami.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonTransformingSerializer

@Serializable
data class LastFmHistoryResponseDto(
    val recenttracks: LastFmHistoryTracksDto? = null,
    val error: Int? = null,
    val message: String? = null,
)

@Serializable
data class LastFmHistoryTracksDto(
    @Serializable(with = SingleOrListTracksSerializer::class)
    @SerialName("track") val tracks: List<LastFmHistoryTrackDto> = emptyList(),
    @SerialName("@attr") val attr: LastFmHistoryPageAttrDto? = null,
)

/** Last.fm sends `track` as a bare object instead of a list when a page holds only one item. */
internal object SingleOrListTracksSerializer :
    JsonTransformingSerializer<List<LastFmHistoryTrackDto>>(ListSerializer(LastFmHistoryTrackDto.serializer())) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonObject) JsonArray(listOf(element)) else element
}

@Serializable
data class LastFmHistoryTrackDto(
    val name: String = "",
    val mbid: String? = null,
    val url: String? = null,
    val loved: String? = null,
    val artist: LastFmHistoryNamedDto = LastFmHistoryNamedDto(),
    val album: LastFmHistoryNamedDto = LastFmHistoryNamedDto(),
    val date: LastFmDateDto? = null,
    @SerialName("@attr") val attr: LastFmNowPlayingAttrDto? = null,
)

@Serializable
data class LastFmHistoryNamedDto(
    @SerialName("#text") val text: String = "",
    val name: String = "",
    val mbid: String? = null,
) {
    /** `extended=1` sends artists as `{"name": …}` while plain pages use `{"#text": …}`. */
    val value: String get() = text.trim().ifEmpty { name.trim() }
}

@Serializable
data class LastFmHistoryPageAttrDto(
    val user: String? = null,
    val page: String? = null,
    val perPage: String? = null,
    val totalPages: String? = null,
    val total: String? = null,
)

data class LastFmRecentTracksPage(
    val username: String,
    val page: Int,
    val perPage: Int,
    val totalPages: Int?,
    val total: Long?,
    val tracks: List<LastFmScrobbleRecord>,
    val hasNowPlaying: Boolean,
    val unreadableCount: Int = 0,
)

data class LastFmScrobbleRecord(
    val timestampEpochSec: Long,
    val trackTitle: String,
    val artistName: String,
    val albumName: String?,
    val trackMbid: String?,
    val artistMbid: String?,
    val albumMbid: String?,
    val lastFmUrl: String?,
    val loved: Boolean?,
)

fun LastFmHistoryResponseDto.toRecentTracksPage(requestedUsername: String): LastFmRecentTracksPage {
    error?.let { throw LastFmProviderException(it, message) }
    val payload = recenttracks ?: throw LastFmHistoryParseException("Missing recenttracks payload")
    val attributes = payload.attr ?: throw LastFmHistoryParseException("Missing recenttracks attributes")
    val responseUsername = attributes.user?.trim().orEmpty().ifBlank { requestedUsername.trim() }
    val page = attributes.page?.toIntOrNull() ?: 1
    val perPage = attributes.perPage?.toIntOrNull() ?: payload.tracks.size
    val nowPlaying = payload.tracks.any { it.attr?.nowplaying.equals("true", ignoreCase = true) }
    val tracks = payload.tracks.mapNotNull { track ->
        if (track.attr?.nowplaying.equals("true", ignoreCase = true)) return@mapNotNull null
        val timestamp = track.date?.uts?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        val title = track.name.trim()
        val artist = track.artist.value
        if (title.isEmpty() || artist.isEmpty()) return@mapNotNull null
        LastFmScrobbleRecord(
            timestampEpochSec = timestamp,
            trackTitle = title,
            artistName = artist,
            albumName = track.album.value.ifEmpty { null },
            trackMbid = track.mbid.normalizedId(),
            artistMbid = track.artist.mbid.normalizedId(),
            albumMbid = track.album.mbid.normalizedId(),
            lastFmUrl = track.url?.trim()?.takeIf(String::isNotEmpty),
            loved = when (track.loved?.trim()) {
                "1", "true" -> true
                "0", "false" -> false
                else -> null
            },
        )
    }
    return LastFmRecentTracksPage(
        username = responseUsername,
        page = page,
        perPage = perPage,
        totalPages = attributes.totalPages?.toIntOrNull(),
        total = attributes.total?.toLongOrNull(),
        tracks = tracks,
        hasNowPlaying = nowPlaying,
        unreadableCount = payload.tracks.count { !it.attr?.nowplaying.equals("true", ignoreCase = true) } - tracks.size,
    )
}

private fun String?.normalizedId(): String? = this?.trim()?.takeIf(String::isNotEmpty)

class LastFmProviderException(
    val providerCode: Int,
    providerMessage: String?,
) : Exception(providerMessage?.take(160) ?: "Last.fm request failed")

class LastFmHistoryParseException(message: String) : Exception(message)
