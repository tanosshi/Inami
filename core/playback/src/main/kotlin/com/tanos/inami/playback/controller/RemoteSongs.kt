package com.tanos.inami.playback.controller

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.data.PlaybackSourceResolver
import com.tanos.inami.data.RemotePlaybackUnavailableException
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.queue.MediaItemMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Songs that live on another device, played on this one. */
@UnstableApi
internal class RemoteSongs(private val session: PlayerSession) {
    private val scope = session.scope

    /** Play here's resolver; another device's songs never open without it (I01). */
    @Volatile var sources: PlaybackSourceResolver? = null
    private var startAt: Pair<String, Long>? = null

    fun startAt(mediaId: String, positionMs: Long) {
        startAt = mediaId to positionMs
    }

    /** Where [mediaId] should start, used once. */
    fun takeStart(mediaId: String): Long {
        val start = startAt?.takeIf { it.first == mediaId }?.second ?: 0L
        startAt = null
        return start
    }

    fun reloadCurrent() {
        session.whenConnected { c ->
            val item = c.currentMediaItem ?: return@whenConnected
            if (MediaItemMapper.sourceOf(item) != SongSource.REMOTE) return@whenConnected
            resolve(c.currentMediaItemIndex, item, c.currentPosition.coerceAtLeast(0L), c.playWhenReady)
        }
    }

    /**
     * Another device's song gets its audio from Play here's resolver: this phone's copy, a saved copy, a stream
     * from the device or an online match (D3). Without a resolver it fails closed (I01).
     */
    fun resolve(index: Int, item: MediaItem, positionMs: Long, playAfter: Boolean) {
        val origin = MediaItemMapper.remoteOriginOf(item) ?: return
        val spec = MediaItemSpec(
            id = item.mediaId,
            uri = origin,
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
            artworkUri = item.mediaMetadata.artworkUri?.toString(),
            source = SongSource.REMOTE,
        )
        scope.launch {
            val resolved = try {
                val resolver = sources
                    ?: throw RemotePlaybackUnavailableException("This song is on another device. Choose Play here for it to play")
                resolver.resolve(spec)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (session.pendingStreamMediaId == item.mediaId) session.pendingStreamMediaId = null
                session.state.value = session.state.value.copy(
                    playbackError = failure.message?.takeIf { failure is RemotePlaybackUnavailableException }
                        ?: "This song can't be played here right now",
                )
                return@launch
            }
            val newItem = MediaItemMapper.withRemoteOrigin(
                MediaItemMapper.fromSpec(resolved.copy(id = item.mediaId, source = SongSource.REMOTE)), origin,
            )
            session.controller?.let { ctrl ->
                val at = ctrl.indexOfMediaId(item.mediaId, lastIndex = index)
                if (at != C.INDEX_UNSET) {
                    if (session.pendingStreamMediaId == item.mediaId) session.pendingStreamMediaId = null
                    ctrl.replaceMediaItem(at, newItem)
                    ctrl.seekTo(at, positionMs)
                    ctrl.prepare()
                    if (playAfter) ctrl.play()
                }
            }
        }
    }
}
