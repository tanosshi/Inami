package com.tanos.inami.data.metadata

import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.EditedField

/**
 * Partial provider responses preserve cached fields and invalidate only stale translations. Fields a person typed
 * themselves keep their value.
 */
fun mergeEnrichedMetadata(
    songId: Long,
    previous: MetadataCacheEntity?,
    result: MetadataResult,
    fetchedAtEpochMs: Long = System.currentTimeMillis(),
): MetadataCacheEntity {
    val old = previous ?: MetadataCacheEntity(songId = songId, enriched = false)
    val fresh = result.toEntity(songId, fetchedAtEpochMs)
    val lyrics = fresh.lyrics.presentOr(old.lyrics)
    val comments = fresh.commentsJson.takeIf { result.comments.isNotEmpty() } ?: old.commentsJson
    val lyricsChanged = lyrics != old.lyrics
    val commentsChanged = comments != old.commentsJson
    val edited = EditedField.decode(old.editedFields)
    fun keep(field: EditedField, stored: String?, found: String?) =
        if (field in edited) stored.presentOr(found) else found.presentOr(stored)
    return fresh.copy(
        title = keep(EditedField.TITLE, old.title, fresh.title),
        artist = keep(EditedField.ARTIST, old.artist, fresh.artist),
        album = keep(EditedField.ALBUM, old.album, fresh.album),
        artworkUrl = fresh.artworkUrl.presentOr(old.artworkUrl),
        lyrics = lyrics,
        releaseDate = keep(EditedField.YEAR, old.releaseDate, fresh.releaseDate),
        genres = keep(EditedField.GENRES, old.genres, fresh.genres).orEmpty(),
        artistMbid = fresh.artistMbid.presentOr(old.artistMbid),
        artistCountry = fresh.artistCountry.presentOr(old.artistCountry),
        sources = (old.sources.split(',') + result.sources).map(String::trim)
            .filter(String::isNotEmpty).distinct().joinToString(","),
        listeners = fresh.listeners ?: old.listeners,
        popularity = fresh.popularity ?: old.popularity,
        trackSmallInfo = fresh.trackSmallInfo.presentOr(old.trackSmallInfo),
        trackBigInfo = fresh.trackBigInfo.presentOr(old.trackBigInfo),
        artistImageUrl = fresh.artistImageUrl.presentOr(old.artistImageUrl),
        artistImageSource = fresh.artistImageSource.presentOr(old.artistImageSource),
        wikidataId = fresh.wikidataId.presentOr(old.wikidataId),
        tumblrUrl = fresh.tumblrUrl.presentOr(old.tumblrUrl),
        bandcampUrl = fresh.bandcampUrl.presentOr(old.bandcampUrl),
        notes = fresh.notes.ifBlank { old.notes },
        normalTrackDurationMs = fresh.normalTrackDurationMs ?: old.normalTrackDurationMs,
        commentsJson = comments,
        lyricsOrigin = if (lyricsChanged) fresh.lyricsOrigin else old.lyricsOrigin,
        translatedLyrics = old.translatedLyrics.takeUnless { lyricsChanged },
        translatedLang = old.translatedLang.takeUnless { lyricsChanged },
        translationProvider = old.translationProvider.takeUnless { lyricsChanged },
        lyricsMissAtEpochMs = old.lyricsMissAtEpochMs.takeUnless { lyricsChanged },
        lyricsMissSignature = old.lyricsMissSignature.takeUnless { lyricsChanged },
        translatedCommentsJson = old.translatedCommentsJson.takeUnless { commentsChanged },
        translatedCommentsLang = old.translatedCommentsLang.takeUnless { commentsChanged },
        editedFields = old.editedFields,
    )
}

/** Leaves out what a person typed themselves, so applying the result can't replace it. */
fun MetadataResult.withoutEdited(fields: Set<EditedField>): MetadataResult = if (fields.isEmpty()) this else copy(
    title = title.takeUnless { EditedField.TITLE in fields },
    artist = artist.takeUnless { EditedField.ARTIST in fields },
    album = album.takeUnless { EditedField.ALBUM in fields },
    genres = genres.takeUnless { EditedField.GENRES in fields }.orEmpty(),
    releaseDate = releaseDate.takeUnless { EditedField.YEAR in fields },
)

/** Without the info of [kinds], which makes a lookup fetch those again instead of answering from the cache. */
fun MetadataResult.forgetting(kinds: Set<CustomProviderCategory>): MetadataResult {
    var result = this
    if (CustomProviderCategory.LYRICS in kinds) result = result.copy(lyrics = null)
    if (CustomProviderCategory.COVERS in kinds) result = result.copy(artworkUrl = null)
    if (CustomProviderCategory.ARTIST_COVERS in kinds) result = result.copy(artistImageUrl = null, artistImageSource = null)
    if (CustomProviderCategory.TAGS in kinds) {
        result = result.copy(
            releaseDate = null,
            genres = emptyList(),
            artistMbid = null,
            artistCountry = null,
            listeners = null,
            popularity = null,
            trackSmallInfo = null,
            trackBigInfo = null,
            wikidataId = null,
            tumblrUrl = null,
            bandcampUrl = null,
        )
    }
    if (CustomProviderCategory.COMMENTS in kinds) {
        result = result.copy(comments = emptyList(), commentsFetchCompleted = false, commentGroups = emptyMap())
    }
    return result
}

private fun String?.presentOr(previous: String?): String? = takeUnless { it.isNullOrBlank() } ?: previous
