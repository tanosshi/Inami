package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class StreamSource {
    YT_DLP,
    NEWPIPE,
    SOUNDCLOUD,
    SOULSEEK,
}

@Serializable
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
    val viewCount: Long = 0L,
    /** Title and artist come from a music catalog; later cleanup passes must leave them as they are. */
    val namedByCatalog: Boolean = false,
)

@Serializable
data class YouTubeMusicResultInfo(
    val resultType: String? = null,
    val category: String? = null,
    val videoId: String? = null,
    /** Place in YouTube Music's song search (0 = its top answer); null for rows it did not return. */
    val catalogRank: Int? = null,
    /** Place in the regular YouTube search before any filtering; null for rows only the song search returned. */
    val videoRank: Int? = null,
    /** The other half of a two-script catalog title ("Cirno's Perfect Math Class"), dropped from the shown name. */
    val otherTitle: String? = null,
    /** YouTube channels of the credited artists, or of the uploader; empty when the source names none. */
    val channelIds: List<String> = emptyList(),
)

data class RemoteArtist(
    val sourceId: String,
    val name: String,
    val imageUrl: String? = null,
    val fans: Int? = null,
)

data class CatalogTrack(
    val title: String,
    val artist: String,
    val trackNumber: Int = 0,
    val durationMs: Long = 0L,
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
    val artist: String? = null,
    val title: String? = null,
    val durationMs: Long? = null,
    val thumbnailUrl: String? = null,
    val sourceUrl: String? = null,
    val channelId: String? = null,
)

/** One source or stage that could not open a song, kept so the failure dialog can list every attempt. */
data class StreamFailure(val source: String, val reason: String)

class StreamFailuresException(
    val failures: List<StreamFailure>,
    cause: Throwable? = null,
    message: String = failures.joinToString(" | ") { "${it.source}: ${it.reason}" },
) : Exception(message, cause)

/** Every attempt behind a failed resolve, in the order they were tried. */
fun Throwable.streamFailures(): List<StreamFailure> =
    generateSequence(this) { it.cause }
        .filterIsInstance<StreamFailuresException>()
        .firstOrNull()
        ?.failures
        .orEmpty()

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

enum class DownloadPhase {
    PREPARING,
    RESOLVING,
    CONNECTING,
    DOWNLOADING,
    PROCESSING,
    TAGGING,
    MOVING_TO_DESTINATION,
}

enum class DownloadFailureKind {
    NETWORK,
    STORAGE_FULL,
    DESTINATION_PERMISSION,
    DESTINATION_EXISTS,
    PROCESSING,
    SOURCE_UNAVAILABLE,
    UNKNOWN,
}

sealed interface DownloadState {
    data object Queued : DownloadState
    data class Running(
        val progress: Float,
        val etaSeconds: Long,
        val line: String,
        val phase: DownloadPhase = DownloadPhase.DOWNLOADING,
        val bytesReceived: Long = 0L,
        val totalBytes: Long? = null,
        val bytesPerSecond: Long = 0L,
    ) : DownloadState
    data class WaitingForPermission(
        val reason: String,
        val recoveryAction: String = "Choose download folder",
    ) : DownloadState
    data class Completed(val libraryUri: String) : DownloadState
    data class Failed(
        val reason: String,
        val kind: DownloadFailureKind = DownloadFailureKind.UNKNOWN,
        val recoveryAction: String? = null,
    ) : DownloadState
    data object Cancelled : DownloadState

    data object Paused : DownloadState
}
