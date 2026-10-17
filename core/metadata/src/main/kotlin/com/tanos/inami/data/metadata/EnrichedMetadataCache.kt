package com.tanos.inami.data.metadata

import com.tanos.inami.database.MetadataCacheEntity

/** Partial provider responses preserve cached fields and invalidate only stale translations. */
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
    return fresh.copy(
        title = fresh.title.presentOr(old.title),
        artist = fresh.artist.presentOr(old.artist),
        album = fresh.album.presentOr(old.album),
        artworkUrl = fresh.artworkUrl.presentOr(old.artworkUrl),
        lyrics = lyrics,
        releaseDate = fresh.releaseDate.presentOr(old.releaseDate),
        genres = fresh.genres.ifBlank { old.genres },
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
    )
}

private fun String?.presentOr(previous: String?): String? = takeUnless { it.isNullOrBlank() } ?: previous
