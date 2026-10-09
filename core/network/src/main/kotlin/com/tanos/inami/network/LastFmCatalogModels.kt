package com.tanos.inami.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Last.fm returns a single object instead of a one-element array, an empty string instead of an empty
// object, and numbers as strings or as numbers depending on the method. These DTOs keep those fields
// as raw JSON and read them through the helpers below.

@Serializable
data class LastFmTrackInfoResponse(val track: LastFmTrackInfoDto? = null)

@Serializable
data class LastFmTrackInfoDto(
    val name: String = "",
    val url: String? = null,
    val duration: JsonElement? = null,
    val listeners: JsonElement? = null,
    val playcount: JsonElement? = null,
    val artist: JsonElement? = null,
    val album: LastFmTrackAlbumDto? = null,
    val userplaycount: JsonElement? = null,
    val userloved: JsonElement? = null,
    val toptags: JsonElement? = null,
    val wiki: LastFmWikiDto? = null,
)

@Serializable
data class LastFmTrackAlbumDto(
    val artist: String? = null,
    val title: String? = null,
    val image: List<LastFmImageDto> = emptyList(),
)

@Serializable
data class LastFmWikiDto(
    val summary: String? = null,
    val content: String? = null,
    val published: String? = null,
)

@Serializable
data class LastFmArtistInfoResponse(val artist: LastFmArtistInfoDto? = null)

@Serializable
data class LastFmArtistInfoDto(
    val name: String = "",
    val url: String? = null,
    val image: List<LastFmImageDto> = emptyList(),
    val stats: LastFmStatsDto? = null,
    val similar: JsonElement? = null,
    val tags: JsonElement? = null,
    val bio: LastFmWikiDto? = null,
)

@Serializable
data class LastFmStatsDto(
    val listeners: JsonElement? = null,
    val playcount: JsonElement? = null,
    val userplaycount: JsonElement? = null,
)

@Serializable
data class LastFmAlbumInfoResponse(val album: LastFmAlbumInfoDto? = null)

@Serializable
data class LastFmAlbumInfoDto(
    val name: String = "",
    val artist: String? = null,
    val url: String? = null,
    val image: List<LastFmImageDto> = emptyList(),
    val listeners: JsonElement? = null,
    val playcount: JsonElement? = null,
    val userplaycount: JsonElement? = null,
    val tags: JsonElement? = null,
    val wiki: LastFmWikiDto? = null,
)

@Serializable
data class LastFmSimilarTracksResponse(val similartracks: LastFmSimilarTracksDto? = null)

@Serializable
data class LastFmSimilarTracksDto(val track: JsonElement? = null)

@Serializable
data class LastFmSimilarArtistsResponse(val similarartists: LastFmSimilarArtistsDto? = null)

@Serializable
data class LastFmSimilarArtistsDto(val artist: JsonElement? = null)

@Serializable
data class LastFmLovedTracksResponse(val lovedtracks: LastFmLovedTracksDto? = null)

@Serializable
data class LastFmLovedTracksDto(val track: JsonElement? = null)

@Serializable
data class LastFmTagTopTracksResponse(val tracks: LastFmArtistTopTracksDto? = null)

@Serializable
data class LastFmUserTopTagsResponse(val toptags: LastFmUserTopTagsDto? = null)

@Serializable
data class LastFmUserTopTagsDto(val tag: JsonElement? = null)

@Serializable
data class LastFmArtistTopTracksResponse(val toptracks: LastFmArtistTopTracksDto? = null)

@Serializable
data class LastFmArtistTopTracksDto(val track: JsonElement? = null)

@Serializable
data class LastFmScrobbleResponse(val scrobbles: LastFmScrobblesDto? = null)

@Serializable
data class LastFmScrobblesDto(
    @SerialName("@attr") val attr: LastFmScrobbleAttrDto? = null,
    val scrobble: JsonElement? = null,
)

@Serializable
data class LastFmScrobbleAttrDto(
    val accepted: JsonElement? = null,
    val ignored: JsonElement? = null,
)

fun JsonElement?.lastFmObjects(): List<JsonObject> = when (this) {
    is JsonArray -> filterIsInstance<JsonObject>()
    is JsonObject -> listOf(this)
    else -> emptyList()
}

fun JsonElement?.lastFmObjects(key: String): List<JsonObject> = (this as? JsonObject)?.get(key).lastFmObjects()

fun JsonElement?.lastFmString(): String? = when (this) {
    is JsonPrimitive -> contentOrNull?.takeIf(String::isNotBlank)
    is JsonObject -> (this["#text"] ?: this["name"])?.lastFmString()
    else -> null
}

fun JsonElement?.lastFmLong(): Long? = lastFmString()?.toDoubleOrNull()?.toLong()

fun JsonElement?.lastFmDouble(): Double? = lastFmString()?.toDoubleOrNull()

fun JsonElement?.lastFmBoolean(): Boolean = lastFmString()?.let { it == "1" || it.equals("true", ignoreCase = true) } ?: false

fun JsonObject.string(key: String): String? = this[key].lastFmString()

fun JsonElement?.lastFmImage(): String? = lastFmObjects()
    .mapNotNull { (it["#text"] as? JsonPrimitive)?.contentOrNull }
    .lastOrNull { it.isNotBlank() && !it.contains(LastFmPlaceholderArtwork) }

fun List<LastFmImageDto>.largest(): String? =
    lastOrNull { it.url.isNotBlank() && !it.url.contains(LastFmPlaceholderArtwork) }?.url

/** Last.fm's grey star stands in for missing images; it is never real artwork. */
const val LastFmPlaceholderArtwork = "2a96cbd8b46e442fc41c2b86b821562f"

fun String?.lastFmPlainText(): String? = this
    ?.replace(Regex("<a [^>]*>.*?</a>\\.?"), "")
    ?.replace(Regex("<[^>]+>"), "")
    ?.replace("&quot;", "\"")
    ?.replace("&amp;", "&")
    ?.replace("&#39;", "'")
    ?.trim()
    ?.takeIf(String::isNotBlank)
