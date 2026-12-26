package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class SoulseekSearchItem(
    val username: String,
    val fileName: String,
    val sizeBytes: Long,
    val bitrateKbps: Int? = null,
    val durationSeconds: Int? = null,
    val freeUploadSlot: Boolean = false,
    val uploadSpeedBytesPerSecond: Long = 0L,
    val queueLength: Int = 0,
)

@Serializable
data class SoulseekLoginResult(
    val username: String,
    val serverMessage: String = "",
)

@Serializable
data class SoulseekSearchResult(
    val items: List<SoulseekSearchItem>,
    val userCount: Int = 0,
)

@Serializable
data class SoulseekDownloadResult(
    val ok: Boolean,
    val localFile: String? = null,
    val receivedBytes: Long = 0,
    val message: String? = null,
)

data class SoulseekRanked(
    val query: String,
    val items: List<SoulseekSearchItem>,
    val best: SoulseekSearchItem?,
    val alternates: List<SoulseekSearchItem> = emptyList(),
)

/** Uploaders kept out of Soulseek results, matched without regard to case. */
@Serializable
data class SoulseekHiddenUploaders(
    val blocked: Set<String> = emptySet(),
    /** Uploader to the epoch-millis moment its hiding ends. */
    val ignoredUntil: Map<String, Long> = emptyMap(),
)

@Serializable
data class SoulseekConnectionState(
    val username: String? = null,
    val connecting: Boolean = false,
    val status: String? = null,
)

object SoulseekPeerStream {
    const val KEY_PREFIX = "peer-"

    private const val LOOPBACK_PREFIX = "http://127.0.0.1:"

    fun isPeerUri(uri: String?): Boolean {
        if (uri == null || !uri.startsWith(LOOPBACK_PREFIX)) return false
        return uri.substringAfter(LOOPBACK_PREFIX).substringAfter('/').startsWith(KEY_PREFIX)
    }
}

val Song.streamOriginName: String?
    get() = when {
        source == SongSource.STREAM && streamSourceBackend == StreamSource.SERVER -> "Your server"
        source != SongSource.STREAM || sourceUri == streamSourceUrl -> null
        SoulseekPeerStream.isPeerUri(sourceUri) -> "Soulseek"
        else -> when (streamSourceBackend) {
            StreamSource.NEWPIPE, StreamSource.YT_DLP -> "YouTube"
            StreamSource.SOUNDCLOUD -> "SoundCloud"
            StreamSource.SOULSEEK -> "Soulseek"
            StreamSource.SERVER, null -> null
        }
    }

enum class SoulseekAccess {
    SIGNED_OUT,

    /** Signed in, but giving nothing back by choice; Soulseek stays locked until sharing is on again. */
    SHARING_OFF,

    /** Fewer than [SoulseekStanding.SONGS_TO_SHARE] own songs are shared; good downloads fill the gap. */
    STARTER,
    OPEN,
}

/** Whether Soulseek can be used right now, and what the person gives back for it. */
data class SoulseekStanding(
    val access: SoulseekAccess,
    val ownSongs: Int = 0,
    val sharedDownloads: Int = 0,
) {
    val isUsable: Boolean get() = access == SoulseekAccess.STARTER || access == SoulseekAccess.OPEN
    val sharedSongs: Int get() = ownSongs + sharedDownloads

    companion object {
        const val SONGS_TO_SHARE = 5
    }
}
