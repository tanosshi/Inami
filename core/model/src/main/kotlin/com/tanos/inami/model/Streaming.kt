package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class StreamSource {
    YT_DLP,
    NEWPIPE,
    SOUNDCLOUD,
    SOULSEEK,

    /** The user's own Subsonic or Jellyfin server. */
    SERVER,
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
    /** Marked explicit by YouTube Music; false also means nobody said. */
    val explicit: Boolean = false,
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
data class StreamFailure(val source: String, val reason: String) {
    /** One line for people. [reason] can be pages of tool output and belongs under the technical details. */
    val shortReason: String
        get() {
            val text = reason.lowercase()
            return when {
                OFFLINE_WORDS.any(text::contains) -> "No connection"
                SIGN_IN_WORDS.any(text::contains) -> "Asked for a sign-in check"
                "timeout" in text || "timed out" in text -> "Took too long to answer"
                GONE_WORDS.any(text::contains) -> "Not available there"
                else -> reason.lineSequence().firstOrNull(String::isNotBlank).orEmpty().trim().let { line ->
                    if (line.length > MAX_SHORT_REASON || TOOL_WORDS.any(line::contains)) "Couldn't open this song" else line
                }
            }
        }

    private companion object {
        const val MAX_SHORT_REASON = 90
        val OFFLINE_WORDS = listOf("no address associated", "unable to resolve host", "unknownhost", "network is unreachable")
        val SIGN_IN_WORDS = listOf("not a bot", "sign in to confirm", "login_required")
        val GONE_WORDS = listOf("video unavailable", "private video", "has been removed", "not available in your")
        val TOOL_WORDS = listOf("WARNING:", "ERROR:", "Exception", "Traceback")
    }
}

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
    SWITCHING_SOURCE,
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
    SIGN_IN_CHECK,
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
