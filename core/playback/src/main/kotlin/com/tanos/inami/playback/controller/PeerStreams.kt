package com.tanos.inami.playback.controller

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SoulseekPeerStream
import com.tanos.inami.model.StreamSource
import com.tanos.inami.playback.queue.MediaItemMapper

/** Streaming a song straight from other Soulseek users instead of from its catalog page. */
@UnstableApi
internal class PeerStreams(
    private val preferences: PlayerPreferences,
    private val streamingRepository: StreamingRepository,
) {
    fun isOn(): Boolean = preferences.soulseekStreaming && !preferences.offlineMode && streamingRepository.isAvailable

    /** The song without its catalog address, so it is looked up again among peers when its turn comes. */
    fun awaitingPeer(spec: MediaItemSpec, keepPeer: Boolean): MediaItemSpec {
        if (!isOn() || spec.source != SongSource.STREAM) return spec
        val page = spec.sourceUrl ?: return spec
        if (spec.uri == page || spec.sourceBackend == null || spec.sourceBackend == StreamSource.SOULSEEK.name) return spec
        if (spec.uri.startsWith("file://") || spec.uri.startsWith("content://")) return spec
        if (keepPeer && SoulseekPeerStream.isPeerUri(spec.uri)) return spec
        return spec.copy(uri = page, httpHeaders = emptyMap(), mimeType = null, deliveryMethod = null, streamExpiresAtMillis = null)
    }

    fun keepCurrentAndNext(player: Player?, current: MediaItem? = player?.currentMediaItem) {
        val next = player?.nextMediaItemIndex
            ?.takeIf { it != C.INDEX_UNSET && it in 0 until player.mediaItemCount }
            ?.let(player::getMediaItemAt)
        streamingRepository.keepPeerStreams(
            currentSourceUrl = current?.let(MediaItemMapper::streamSourceUrlOf),
            nextSourceUrl = next?.let(MediaItemMapper::streamSourceUrlOf),
        )
    }
}
