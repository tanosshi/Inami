package com.tanos.inami.playback.controller

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.data.ArtworkPrefetcher
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.metadata.StreamArtworkMatcher
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.applyMinimalQuickFilter
import com.tanos.inami.playback.queue.MediaItemMapper
import dagger.Lazy
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Keeps titles, artists and covers in the queue right: cleans up online names and follows edits in the library. */
@UnstableApi
internal class QueueSongDetails(
    private val session: PlayerSession,
    private val preferences: PlayerPreferences,
    private val streamingRepository: StreamingRepository,
    private val musicRepository: MusicRepository,
    private val artworkPrefetcher: ArtworkPrefetcher,
    artworkMatcherProvider: Lazy<StreamArtworkMatcher>,
) {
    private val scope = session.scope
    private val artworkMatcher by lazy { artworkMatcherProvider.get() }
    private var artworkJob: Job? = null
    private var artworkItem: MediaItem? = null
    private var polishJob: Job? = null
    private var activeSongJob: Job? = null
    private var observedSongId: Long? = null

    fun onCoverSettingChanged(wasEnabled: Boolean, isEnabled: Boolean) {
        if (!isEnabled) {
            artworkJob?.cancel()
            artworkJob = null
        } else if (!wasEnabled) {
            session.controller?.let(::improveCover)
        }
    }

    fun stopObservingSong() {
        activeSongJob?.cancel()
        observedSongId = null
    }

    fun improveCover(player: Player) {
        val item = player.currentMediaItem
        if (item !== artworkItem) {
            artworkJob?.cancel()
            artworkJob = null
            artworkItem = item
        }
        if (!player.playWhenReady || item == null || artworkJob != null ||
            MediaItemMapper.sourceOf(item) != SongSource.STREAM || MediaItemMapper.isPendingStream(item)) return
        if (MediaItemMapper.streamBackendOf(item) == StreamSource.SOULSEEK.name && item.mediaMetadata.artworkUri != null) return
        if (MediaItemMapper.isOwnNetwork(item) && item.mediaMetadata.artworkUri != null) return
        if (LibraryStreams.isLibraryId(item.mediaId.toLongOrNull()) && item.mediaMetadata.artworkUri != null) return
        artworkJob = scope.launch {
            val song = item.toSong()
            val artwork = artworkMatcher.match(song.artist, song.title, song.album, song.durationMs, preferences.artworkSettings) ?: return@launch
            artworkPrefetcher.prefetch(artwork)
            if (player.currentMediaItem !== item ||
                !StreamArtworkMatcher.enabled(preferences.artworkSettings) ||
                item.mediaMetadata.artworkUri?.toString() == artwork) return@launch
            val replacement = item.buildUpon().setMediaMetadata(
                item.mediaMetadata.buildUpon().setArtworkUri(Uri.parse(artwork)).build()
            ).build()
            artworkItem = replacement
            player.replaceMediaItem(player.currentMediaItemIndex, replacement)
        }
    }

    /**
     * Online songs ahead in the queue get readable names: upload labels like "(Official Video)" always go, and the
     * enricher (when allowed) finds the real artist and title. Covers the whole lookahead the radio and Smart Shuffle
     * line up, nearest first, so the queue never lists raw upload titles.
     */
    fun polishUpcoming(player: Player) {
        val targets = upcomingIndices(player, UPCOMING_POLISHED_ITEMS).filter { index ->
            val item = player.getMediaItemAt(index)
            MediaItemMapper.sourceOf(item) == SongSource.STREAM && !MediaItemMapper.isPolished(item)
        }
        if (targets.isEmpty()) return
        polishJob?.cancel()
        polishJob = scope.launch {
            val online = !preferences.offlineMode
            val improvesCovers = online && StreamArtworkMatcher.enabled(preferences.artworkSettings)
            // Lookups run a few at a time, nearest songs first; one after another left the queue sheet renaming
            // a row every few seconds. Rate-limited sources still queue their own requests.
            val permits = Semaphore(POLISH_PARALLELISM)
            for ((position, index) in targets.withIndex()) launch { permits.withPermit {
                val item = session.controller?.takeIf { index in 0 until it.mediaItemCount }?.getMediaItemAt(index) ?: return@withPermit
                val raw = item.toRemoteTrack() ?: return@withPermit
                val filtered = raw.applyMinimalQuickFilter(true) ?: raw
                val polished = if (online && preferences.autoEnrichMetadataEnabled) {
                    runCatching { streamingRepository.cleanTrackMetadata(filtered) }.getOrDefault(filtered)
                        .let { it.applyMinimalQuickFilter(true) ?: it }
                } else {
                    filtered
                }
                val matchedArtwork = if (improvesCovers) {
                    runCatching {
                        artworkMatcher.match(polished.artist.orEmpty(), polished.title, polished.album.orEmpty(), 0L, preferences.artworkSettings)
                    }.getOrNull()
                } else {
                    null
                }
                val artwork = matchedArtwork ?: polished.thumbnailUrl
                if (position < PREFETCHED_POLISHED_COVERS) artworkPrefetcher.prefetch(artwork)
                val live = session.controller ?: return@withPermit
                // Earlier replacements or queue edits may have moved the song; find it again by id.
                val at = index.takeIf { it in 0 until live.mediaItemCount && live.getMediaItemAt(it).mediaId == item.mediaId }
                    ?: return@withPermit
                if (at == live.currentMediaItemIndex) return@withPermit
                val current = live.getMediaItemAt(at)
                if (MediaItemMapper.isPolished(current)) return@withPermit
                live.replaceMediaItem(
                    at,
                    MediaItemMapper.withPolishedMetadata(current, polished.title, polished.artist, artwork),
                )
            } }
        }
    }

    fun applyLate(mediaId: String, metadata: RemoteTrack) {
        val live = session.controller ?: return
        val index = live.indexOfMediaId(mediaId).takeIf { it != C.INDEX_UNSET } ?: return
        val current = live.getMediaItemAt(index)
        if (MediaItemMapper.isPendingStream(current)) return
        live.replaceMediaItem(
            index,
            MediaItemMapper.withPolishedMetadata(current, metadata.title, metadata.artist, metadata.thumbnailUrl),
        )
    }

    fun observeActiveSong(mediaItem: MediaItem?) {
        val songId = mediaItem?.mediaId?.toLongOrNull()
        if (songId == observedSongId) return

        observedSongId = songId
        activeSongJob?.cancel()
        activeSongJob = songId?.let { id ->
            musicRepository.observeSong(id)
                .onEach { song -> song?.let(::refreshQueuedSong) }
                .launchIn(scope)
        }
    }

    private fun refreshQueuedSong(song: Song) {
        val liveController = session.controller ?: return
        val mediaId = song.id.toString()
        for (index in 0 until liveController.mediaItemCount) {
            val item = liveController.getMediaItemAt(index)
            if (item.mediaId == mediaId && !MediaItemMapper.hasSongMetadata(item, song)) {
                liveController.replaceMediaItem(index, MediaItemMapper.withSongMetadata(item, song))
            }
        }
    }

    private companion object {
        const val UPCOMING_POLISHED_ITEMS = 30
        const val PREFETCHED_POLISHED_COVERS = 3
        const val POLISH_PARALLELISM = 4
    }
}
