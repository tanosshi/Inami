package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class StreamSource {
    YT_DLP,
    NEWPIPE,
    SOUNDCLOUD,
    SOULSEEK,
}

data class RemoteTrack(
    val sourceId: String,
    val sourceUrl: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0L,
    val thumbnailUrl: String? = null,
    val backend: StreamSource,
    val soulseekItem: SoulseekSearchItem? = null,
    val youtubeInfo: YouTubeMusicResultInfo? = null,
)

data class YouTubeMusicResultInfo(
    val resultType: String? = null,
    val category: String? = null,
    val videoId: String? = null,
)

data class RemoteArtist(
    val sourceId: String,
    val name: String,
    val imageUrl: String? = null,
)

data class CatalogTrack(
    val title: String,
    val artist: String,
    val trackNumber: Int = 0,
)

enum class StreamDeliveryMethod {
    PROGRESSIVE_HTTP,
    HLS,
}

data class StreamResult(
    val url: String,
    val mimeType: String? = null,
    val deliveryMethod: StreamDeliveryMethod? = null,
    val bitrateKbps: Int? = null,
    val isLossless: Boolean = false,
    val httpHeaders: Map<String, String> = emptyMap(),
    val expiresAtMillis: Long? = null,
    val backend: StreamSource,
    /** Uploader/artist name discovered while resolving, when the source exposes one. */
    val artist: String? = null,
)

sealed interface ResolveError {
    data class ExtractorFailed(val backend: StreamSource, val cause: Throwable) : ResolveError
    data object NoAudioStream : ResolveError
    data object Network : ResolveError
    data object AllBackendsExhausted : ResolveError
    data object UnsupportedProtectedStream : ResolveError {
        override fun toString(): String =
            "This SoundCloud track is DRM protected and cannot be played."
    }
}

@Serializable
enum class DownloadFormat(val ytArg: String) {
    MP3("mp3"),
    FLAC("flac"),
}

data class DownloadRequest(
    val track: RemoteTrack,
    val format: DownloadFormat,
    val destTreeUri: String,
    val embedThumbnail: Boolean = true,
)

sealed interface DownloadState {
    data object Queued : DownloadState
    data class Running(val progress: Float, val etaSeconds: Long, val line: String) : DownloadState
    data class Completed(val libraryUri: String) : DownloadState
    data class Failed(val reason: String) : DownloadState
    data object Cancelled : DownloadState
}
