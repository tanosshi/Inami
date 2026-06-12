package com.tanos.inami.data.metadata

import com.tanos.inami.database.MetadataCacheEntity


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
    notes = emptyList(),
)

private const val SEPARATOR = ","

private fun String.splitCsv(): List<String> =
    split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }
