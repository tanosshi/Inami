package com.tanos.inami.remote.protocol

import kotlinx.serialization.Serializable

/** New song info for a host song (G11). Null leaves a field as it is; at least one field changes. */
@Serializable
data class RemoteMetadataEditRequest(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
) {
    init {
        require(listOf(title, artist, album, genre).all { it == null || isValidText(it) }) { "Invalid song info" }
        require(year == null || year in 1..9999) { "Invalid year" }
        require(trackNumber == null || trackNumber in 1..9999) { "Invalid track number" }
        require(listOf(title, artist, album, genre, year, trackNumber).any { it != null }) { "Nothing to change" }
    }

    companion object {
        const val MAX_TEXT = 256

        fun isValidText(value: String): Boolean = value.isNotBlank() && value.length <= MAX_TEXT && value.none(Char::isISOControl)
    }
}

/** How a song info edit went on the host. Unknown future values read as [FAILED]. */
@Serializable
enum class RemoteMetadataEditOutcome {
    SAVED,
    /** The host's own user has to let Inami change that song's files first. */
    NEEDS_HOST_ACCESS,
    FAILED,
}

/** [song] is the saved song as this device may see it, present only when the edit was [RemoteMetadataEditOutcome.SAVED]. */
@Serializable
data class RemoteMetadataEditResult(
    val outcome: RemoteMetadataEditOutcome = RemoteMetadataEditOutcome.FAILED,
    val song: RemoteSongDto? = null,
)
