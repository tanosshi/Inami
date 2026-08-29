package com.tanos.inami.data.metadata

import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.CommentProvider
import com.tanos.inami.data.metadata.JSONArray
import com.tanos.inami.data.metadata.JSONObject
import com.tanos.inami.data.metadata.optStr


fun MetadataResult.toEntity(
    songId: Long,
    fetchedAtEpochMs: Long = System.currentTimeMillis(),
    enriched: Boolean = true,
    lyricsOrigin: String? = lyrics?.let { "ONLINE" },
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
    commentsJson = if (commentsFetchCompleted) comments.encodeComments() else null,
    normalTrackDurationMs = normalTrackDurationMs,
    lyricsOrigin = lyricsOrigin,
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
    commentsFetchCompleted = commentsJson != null,
    normalTrackDurationMs = normalTrackDurationMs,
)

fun List<EnrichedComment>.encodeComments(): String? {
    val array = JSONArray()
    forEach { comment ->
        val obj = JSONObject()
        obj.put("provider", comment.provider)
        obj.put("user", comment.user)
        obj.put("text", comment.text)
        obj.put("profile", comment.profile)
        obj.put("date", comment.date)
        obj.put("streamPositionMs", comment.streamPositionMs ?: JSONObject.NULL)
        array.put(obj)
    }
    return array.toString()
}

fun String?.decodeComments(): List<EnrichedComment> {
    if (this.isNullOrBlank()) return emptyList()
    val array = runCatching { JSONArray(this) }.getOrNull() ?: return emptyList()
    val result = mutableListOf<EnrichedComment>()
    for (i in 0 until array.length) {
        val obj = array.optJSONObject(i) ?: continue
        result += EnrichedComment(
            provider = obj.optString("provider", "Unknown"),
            user = obj.optString("user", ""),
            text = obj.optString("text", ""),
            profile = obj.optString("profile", ""),
            date = obj.optString("date", ""),
            streamPositionMs = obj.optLong("streamPositionMs", -1L).takeIf { it >= 0L },
        )
    }
    return result
}

fun MetadataResult.toJson(pretty: Boolean = true): String {
    val root = JSONObject()
    root.put("title", title ?: JSONObject.NULL)
    root.put("artist", artist ?: JSONObject.NULL)
    root.put("album", album ?: JSONObject.NULL)
    root.put("artworkUrl", artworkUrl ?: JSONObject.NULL)
    val lyricsObj = JSONObject()
    lyricsObj.put("present", !lyrics.isNullOrBlank())
    lyricsObj.put("length", lyrics?.length ?: 0)
    root.put("lyrics", lyricsObj)
    root.put("releaseDate", releaseDate ?: JSONObject.NULL)
    root.put("genres", JSONArray(genres))
    root.put("artistMbid", artistMbid ?: JSONObject.NULL)
    root.put("artistCountry", artistCountry ?: JSONObject.NULL)
    root.put("listeners", listeners ?: JSONObject.NULL)
    root.put("popularity", popularity ?: JSONObject.NULL)
    root.put("trackSmallInfo", trackSmallInfo ?: JSONObject.NULL)
    root.put("trackBigInfo", trackBigInfo ?: JSONObject.NULL)
    val artistImage = JSONObject()
    artistImage.put("url", artistImageUrl ?: JSONObject.NULL)
    artistImage.put("source", artistImageSource ?: JSONObject.NULL)
    root.put("artistImage", artistImage)
    root.put("wikidataId", wikidataId ?: JSONObject.NULL)
    root.put("tumblrUrl", tumblrUrl ?: JSONObject.NULL)
    root.put("bandcampUrl", bandcampUrl ?: JSONObject.NULL)
    root.put("sources", JSONArray(sources))
    root.put("notes", JSONArray(notes))
    val commentsArray = JSONArray()
    comments.forEach { comment ->
        val obj = JSONObject()
        obj.put("provider", comment.provider)
        obj.put("user", comment.user)
        obj.put("text", comment.text)
        obj.put("profile", comment.profile)
        obj.put("date", comment.date)
        obj.put("streamPositionMs", comment.streamPositionMs ?: JSONObject.NULL)
        commentsArray.put(obj)
    }
    root.put("comments", commentsArray)
    val groupedComments = JSONObject()
    commentGroups.forEach { (provider, providerComments) ->
        groupedComments.put(provider.name, JSONArray(providerComments.encodeComments() ?: "[]"))
    }
    root.put("commentGroups", groupedComments)
    root.put("commentsFetchCompleted", commentsFetchCompleted)
    root.put("normalTrackDurationMs", normalTrackDurationMs ?: JSONObject.NULL)
    return if (pretty) root.toString(2) else root.toString()
}

private const val SEPARATOR = ","
private const val NOTE_SEPARATOR = "\n"

private fun String.splitCsv(): List<String> =
    split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }

private fun String.splitNotes(): List<String> =
    split(NOTE_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }
