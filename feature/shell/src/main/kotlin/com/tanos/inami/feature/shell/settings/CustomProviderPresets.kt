package com.tanos.inami.feature.shell.settings

import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.CustomProviderFields
import com.tanos.inami.model.CustomProviderResponseFormat

/** Sources that are known to work, to start an own one from. */
internal data class ProviderPreset(
    val name: String,
    val category: CustomProviderCategory,
    val url: String,
    val rootPath: String,
    val mappings: Map<String, String>,
    val responseFormat: CustomProviderResponseFormat = CustomProviderResponseFormat.JSON,
    val mappingAttributes: Map<String, String> = emptyMap(),
    val headers: Map<String, String> = emptyMap(),
)

internal val providerPresets = listOf(
    ProviderPreset(
        "LRCLIB lyrics",
        CustomProviderCategory.LYRICS,
        "https://lrclib.net/api/search?track_name={song}&artist_name={artist}",
        "0",
        mapOf(CustomProviderFields.VALUE to "syncedLyrics"),
    ),
    ProviderPreset(
        "iTunes covers",
        CustomProviderCategory.COVERS,
        "https://itunes.apple.com/search?term={artist}%20{song}&entity=song&limit=1",
        "results.0",
        mapOf(CustomProviderFields.VALUE to "artworkUrl100"),
    ),
    ProviderPreset(
        "Deezer artist covers",
        CustomProviderCategory.ARTIST_COVERS,
        "https://api.deezer.com/search/artist?q={artist}&limit=1",
        "data.0",
        mapOf(CustomProviderFields.VALUE to "picture_xl"),
    ),
    ProviderPreset(
        "iTunes tags",
        CustomProviderCategory.TAGS,
        "https://itunes.apple.com/search?term={artist}%20{song}&entity=song&limit=1",
        "results.0",
        mapOf(
            CustomProviderFields.TITLE to "trackName",
            CustomProviderFields.ARTIST to "artistName",
            CustomProviderFields.ALBUM to "collectionName",
            CustomProviderFields.RELEASE_DATE to "releaseDate",
            CustomProviderFields.GENRES to "primaryGenreName",
        ),
    ),
    ProviderPreset(
        "Last.fm comments",
        CustomProviderCategory.COMMENTS,
        "https://www.last.fm/music/{artist}/_/{song}/+shoutbox?sort=popular",
        "li.shout-list-item",
        mapOf(
            CustomProviderFields.COMMENT_USER to ".link-block-target",
            CustomProviderFields.COMMENT_TEXT to ".shout-body p",
            CustomProviderFields.COMMENT_PROFILE to "img",
            CustomProviderFields.COMMENT_DATE to "time",
        ),
        responseFormat = CustomProviderResponseFormat.HTML,
        mappingAttributes = mapOf(
            CustomProviderFields.COMMENT_USER to "text",
            CustomProviderFields.COMMENT_TEXT to "text",
            CustomProviderFields.COMMENT_PROFILE to "src",
            CustomProviderFields.COMMENT_DATE to "datetime",
        ),
        headers = mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Referer" to "https://www.last.fm/",
        ),
    ),
)

/** Play: only an open lyrics API and a neutral example, never a template for a service Inami doesn't ship. */
internal val playProviderPresets = listOf(
    providerPresets.first(),
    ProviderPreset(
        "Example JSON API",
        CustomProviderCategory.TAGS,
        "https://example.com/api/song?title={song}&artist={artist}",
        "song",
        mapOf(CustomProviderFields.GENRES to "genres"),
    ),
)
