package com.tanos.inami.data.metadata

import com.tanos.inami.database.MetadataCacheEntity
import org.json.JSONArray
import org.json.JSONObject


fun MetadataResult.toEntity(
    songId: Long,
    fetchedAtEpochMs: Long = System.currentTimeMillis(),
    enriched: Boolean = true,
): MetadataCacheEntity = MetadataCacheEntity(
    songId = songId,
    title = title,
    artist = artist,
    album = album,
    artworkUrl = artworkUrl,
    lyrics = lyrics,
    releaseDate = releaseDate,
    genres = genres.joinToString(SEPARATOR),
    artistMbid = artistMbid,
    artistCountry = artistCountry,
    sources = sources.joinToString(SEPARATOR),
    fetchedAtEpochMs = fetchedAtEpochMs,
    enriched = enriched,
    listeners = listeners,
    popularity = popularity,
    trackSmallInfo = trackSmallInfo,
    trackBigInfo = trackBigInfo,
    artistImageUrl = artistImageUrl,
    artistImageSource = artistImageSource,
    wikidataId = wikidataId,
    tumblrUrl = tumblrUrl,
    bandcampUrl = bandcampUrl,
    notes = notes.joinToString(NOTE_SEPARATOR),
    commentsJson = comments.encodeComments(),
)

fun MetadataCacheEntity.toResult(): MetadataResult = MetadataResult(
    title = title,
    artist = artist,
    album = album,
    artworkUrl = artworkUrl,
    lyrics = lyrics,
    releaseDate = releaseDate,
    genres = genres.splitCsv(),
    artistMbid = artistMbid,
    artistCountry = artistCountry,
    sources = sources.splitCsv(),
    notes = notes.splitNotes(),
    listeners = listeners,
    popularity = popularity,
    trackSmallInfo = trackSmallInfo,
    trackBigInfo = trackBigInfo,
    artistImageUrl = artistImageUrl,
    artistImageSource = artistImageSource,
    wikidataId = wikidataId,
    tumblrUrl = tumblrUrl,
    bandcampUrl = bandcampUrl,
    comments = commentsJson.decodeComments(),
)

fun List<SongComment>.encodeComments(): String? {
    if (isEmpty()) return null
    val array = JSONArray()
    forEach { comment ->
        val obj = JSONObject()
        obj.put("user", comment.user)
        obj.put("text", comment.text)
        obj.put("profile", comment.profile)
        obj.put("date", comment.date)
        array.put(obj)
    }
    return array.toString()
}

fun String?.decodeComments(): List<SongComment> {
    if (this.isNullOrBlank()) return emptyList()
    val array = runCatching { JSONArray(this) }.getOrNull() ?: return emptyList()
    val result = mutableListOf<SongComment>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        result += SongComment(
            user = obj.optString("user", ""),
            text = obj.optString("text", ""),
            profile = obj.optString("profile", ""),
            date = obj.optString("date", ""),
        )
    }
    return result
}

private const val SEPARATOR = ","
private const val NOTE_SEPARATOR = "\n"

private fun String.splitCsv(): List<String> =
    split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }

private fun String.splitNotes(): List<String> =
    split(NOTE_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }
