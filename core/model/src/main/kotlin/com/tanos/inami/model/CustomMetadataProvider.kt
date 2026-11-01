package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class CustomProviderCategory {
    LYRICS,
    COVERS,
    ARTIST_COVERS,
    TAGS,
    COMMENTS,
}

val MetadataEnricherOption.providerCategory: CustomProviderCategory
    get() = when (this) {
        MetadataEnricherOption.LYRICS_LRCLIB,
        MetadataEnricherOption.LYRICS_NETEASE,
        MetadataEnricherOption.LYRICS_VOCADB,
        MetadataEnricherOption.LYRICS_QQ,
        MetadataEnricherOption.LYRICS_MUSIXMATCH,
        MetadataEnricherOption.LYRICS_KUGOU,
        MetadataEnricherOption.LYRICS_GENIUS,
        MetadataEnricherOption.LYRICS_LRC_RED,
        MetadataEnricherOption.LYRICS_BETTER_LYRICS,
        MetadataEnricherOption.LYRICS_LYRICS_PLUS,
        MetadataEnricherOption.LYRICS_APPLE_MUSIC,
        -> CustomProviderCategory.LYRICS

        MetadataEnricherOption.COVERS_ITUNES,
        MetadataEnricherOption.COVERS_BANDCAMP,
        MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE,
        MetadataEnricherOption.COVERS_DEEZER,
        -> CustomProviderCategory.COVERS

        MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA,
        MetadataEnricherOption.ARTIST_IMAGES_DEEZER,
        MetadataEnricherOption.ARTIST_IMAGES_TUMBLR,
        MetadataEnricherOption.ARTIST_LOGOS_WIKIMEDIA,
        MetadataEnricherOption.ARTIST_LOGOS_THEAUDIODB,
        -> CustomProviderCategory.ARTIST_COVERS

        MetadataEnricherOption.TAGS_ITUNES,
        MetadataEnricherOption.TAGS_LAST_FM,
        MetadataEnricherOption.TAGS_MUSICBRAINZ,
        MetadataEnricherOption.TAGS_DISCOGS,
        -> CustomProviderCategory.TAGS

        MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC,
        MetadataEnricherOption.COMMENTS_SOUNDCLOUD,
        MetadataEnricherOption.COMMENTS_LAST_FM,
        -> CustomProviderCategory.COMMENTS
    }

@Serializable
enum class CustomProviderHttpMethod {
    GET,
    POST,
}

@Serializable
enum class CustomProviderResponseFormat {
    JSON,
    HTML,

    /** The whole response is the result, e.g. an LRC file or an image address. */
    TEXT,
}

/**
 * A user-defined JSON metadata endpoint. Paths use dot notation and optional array indexes,
 * for example `results.0.artworkUrl100` or `comments[0].text`.
 */
@Serializable
data class CustomMetadataProvider(
    val id: String,
    val name: String,
    val category: CustomProviderCategory,
    val urlTemplate: String,
    val method: CustomProviderHttpMethod = CustomProviderHttpMethod.GET,
    val responseFormat: CustomProviderResponseFormat = CustomProviderResponseFormat.JSON,
    val requestBodyTemplate: String = "",
    val headers: Map<String, String> = emptyMap(),
    val rootPath: String = "",
    val mappings: Map<String, String> = emptyMap(),
    /** `text` or an HTML attribute name such as `src`, `href`, or `datetime`. */
    val mappingAttributes: Map<String, String> = emptyMap(),
    val enabled: Boolean = true,
)

object CustomProviderFields {
    const val VALUE = "value"
    const val TITLE = "title"
    const val ARTIST = "artist"
    const val ALBUM = "album"
    const val RELEASE_DATE = "releaseDate"
    const val GENRES = "genres"
    const val COMMENT_USER = "commentUser"
    const val COMMENT_TEXT = "commentText"
    const val COMMENT_PROFILE = "commentProfile"
    const val COMMENT_DATE = "commentDate"
    const val COMMENT_POSITION_MS = "commentPositionMs"
}
