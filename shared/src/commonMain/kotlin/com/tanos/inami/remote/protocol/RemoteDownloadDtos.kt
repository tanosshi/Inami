package com.tanos.inami.remote.protocol

import kotlinx.serialization.Serializable

/** Where one of the host's own downloads is (G02). Unknown future values read as [UNKNOWN]. */
@Serializable
enum class RemoteDownloadStatus { QUEUED, RUNNING, WAITING, DONE, FAILED, CANCELLED, UNKNOWN }

/**
 * One download on the host (FOCUS §50): the song's title and how far along it is. The ID is opaque; no file
 * locations, source links or tool output are sent.
 */
@Serializable
data class RemoteDownloadDto(
    val id: String,
    val title: String,
    val status: RemoteDownloadStatus = RemoteDownloadStatus.UNKNOWN,
    /** 0 to 1 while running, when known. */
    val progress: Float? = null,
) {
    init {
        require(id.isNotBlank() && id.length <= 64) { "Invalid download ID" }
        require(title.length <= MAX_TITLE) { "Download title too long" }
        require(progress == null || progress in 0f..1f) { "Invalid progress" }
    }

    companion object {
        const val MAX_TITLE = 256
    }
}

@Serializable
data class RemoteDownloadsDto(val items: List<RemoteDownloadDto> = emptyList())

/**
 * The host songs the host started downloading. Songs already stored on the host are skipped. [destinationMissing]
 * means the host has no download folder chosen, so nothing started.
 */
@Serializable
data class RemoteDownloadStartResult(
    val songIds: List<String> = emptyList(),
    val destinationMissing: Boolean = false,
)
