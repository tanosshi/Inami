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

@Serializable
enum class CustomProviderHttpMethod {
    GET,
    POST,
}

@Serializable
enum class CustomProviderResponseFormat {
    JSON,
    HTML,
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
