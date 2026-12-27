package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.SpotifyTrackMatcher

import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SpotifyPlaylistSource
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.SpotifyCollection
import com.tanos.inami.model.SpotifyImportTrack
import com.tanos.inami.model.SpotifyPlaylistLink
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.YouTubeMusicPlaylist
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.tanos.inami.data.SongSearchUnavailableException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope

/** One Spotify sync at a time across screens, so a bulk import and an open never create the same playlist twice. */
private val spotifySyncLocks = ConcurrentHashMap<String, Mutex>()

private fun spotifySyncLock(playlistId: String): Mutex = spotifySyncLocks.getOrPut(playlistId) { Mutex() }

/** Spotify playlists whose songs are still being matched, so their page can say so. */
internal val spotifySyncing = MutableStateFlow<Map<String, Float>>(emptyMap())

/** Copies a Spotify playlist or album into the library, matching every song to one that can be played, and keeps it fresh. */
internal class SpotifyPlaylistSync(
    private val applicationScope: CoroutineScope,
    private val playlistRepository: PlaylistRepository,
    private val spotifyPlaylistSource: SpotifyPlaylistSource,
    streamingRepository: StreamingRepository,
) {
    private val refreshed = mutableSetOf<String>()
    private val matcher = SpotifyTrackMatcher(
        searchSongs = { query, limit -> streamingRepository.searchSongsResult(query, limit) },
        searchVideos = { query, limit -> streamingRepository.searchVideosResult(query, limit) },
    )

    /**
     * Matching runs app-wide so it keeps filling the playlist page after the open screen is gone; the result
     * completes as soon as the library playlist exists, long before every song is found.
     */
    fun start(playlistId: String): Deferred<Long> {
        val ready = CompletableDeferred<Long>()
        applicationScope.launch {
            try {
                read(playlistId) { ready.complete(it) }
            } catch (cancelled: CancellationException) {
                ready.cancel(cancelled)
                throw cancelled
            } catch (error: Throwable) {
                if (!ready.completeExceptionally(error)) {
                    android.util.Log.w("PlaylistViewModel", "Spotify matching stopped for $playlistId", error)
                }
            }
        }
        return ready
    }

    /**
     * Spotify cannot stream here, so every song is matched onto a YouTube Music result and stored as an
     * online row. Matches land in Spotify order as they are found, so the playlist is usable at once.
     * A playlist opened before is refreshed in place: only songs not matched last time are searched again.
     */
    suspend fun read(
        playlistId: String,
        onPlaylistReady: (Long) -> Unit = {},
    ): SpotifyPlaylistImport = spotifySyncLock(playlistId).withLock {
        val snapshot = spotifyPlaylistSource.readPlaylist(playlistId).getOrThrow()
        val existing = playlistRepository.spotifyPlaylistLink(playlistId)
        val listedUris = snapshot.tracks.mapTo(HashSet()) { it.uri }
        val matchedUris = LinkedHashSet(existing?.matchedTrackUris.orEmpty().intersect(listedUris))
        val pending = snapshot.tracks.filterNot { it.uri in matchedUris }
        val name = snapshot.title.ifBlank { "Spotify ${SpotifyCollection.ofKey(playlistId)?.kind ?: "playlist"}" }
        val songs = snapshot.tracks.size + snapshot.skippedTracks
        var createdPlaylistId: Long? = null
        var handedOver = false
        spotifySyncing.update { it + (playlistId to 0f) }
        try {
            val localPlaylistId = existing?.localPlaylistId
                ?: playlistRepository.createPlaylist(name).also { createdPlaylistId = it }
            fun link(finished: Boolean) = SpotifyPlaylistLink(
                spotifyPlaylistId = playlistId,
                localPlaylistId = localPlaylistId,
                owner = snapshot.owner,
                totalSongs = songs,
                matchedSongs = matchedUris.size,
                matchedTrackUris = matchedUris.toSet(),
                // An unfinished sync stays stale, so matching cut short by the process dying is retried.
                syncedAtSec = if (finished) System.currentTimeMillis() / 1_000L else existing?.syncedAtSec ?: 0L,
            )
            val currentCover = if (existing != null) {
                playlistRepository.observePlaylist(localPlaylistId).first()?.customArtworkUri
            } else {
                null
            }
            // A cover the user picked stays. Spotify's own art is refreshed each sync, which also heals
            // older imports stuck on the 60 px image.
            val spotifyCover = snapshot.coverUrl?.takeUnless(::isSpotifyMosaic)
            val ownCover = currentCover != null && !isSpotifyImage(currentCover)
            if (!ownCover && spotifyCover != currentCover) {
                playlistRepository.setPlaylistCover(localPlaylistId, spotifyCover)
            }
            playlistRepository.saveSpotifyPlaylistLink(link(finished = false))
            handedOver = true
            onPlaylistReady(localPlaylistId)

            val listed = if (existing != null) {
                playlistRepository.observeResolvedOnlineTracks(localPlaylistId).first().mapTo(HashSet()) { it.sourceId }
            } else {
                HashSet()
            }
            var combined = 0
            var savedCount = matchedUris.size
            var searchQueue = pending
            var attempt = 0
            fun progressOf(searchedThisRound: Int) =
                (pending.size - searchQueue.size + searchedThisRound).toFloat() / pending.size.coerceAtLeast(1)
            while (true) {
                val backlog = matchInOrder(
                    tracks = searchQueue,
                    onSearched = { searched -> spotifySyncing.update { it + (playlistId to progressOf(searched)) } },
                ) { batch ->
                    val fresh = batch.map { it.second }.filter { listed.add(it.sourceId) }
                    combined += batch.size - fresh.size
                    if (fresh.isNotEmpty()) playlistRepository.addResolvedOnlineTracks(localPlaylistId, fresh)
                    batch.mapTo(matchedUris) { it.first }
                    if (matchedUris.size - savedCount >= SPOTIFY_LINK_SAVE_STEP) {
                        playlistRepository.saveSpotifyPlaylistLink(link(finished = false))
                        savedCount = matchedUris.size
                    }
                }
                searchQueue = backlog.tracks
                if (searchQueue.isEmpty() || attempt++ >= SPOTIFY_SEARCH_RETRIES) break
                // Searches paused by YouTube Music resume once its cooldown ends instead of counting as misses.
                playlistRepository.saveSpotifyPlaylistLink(link(finished = false))
                savedCount = matchedUris.size
                spotifySyncing.update { it - playlistId }
                delay(spotifyRetryDelayMillis(backlog.retryAtMillis, System.currentTimeMillis()))
                spotifySyncing.update { it + (playlistId to progressOf(0)) }
            }
            playlistRepository.saveSpotifyPlaylistLink(link(finished = searchQueue.isEmpty()))
            SpotifyPlaylistImport(
                playlist = YouTubeMusicPlaylist(
                    id = playlistId,
                    title = name,
                    trackCount = matchedUris.size,
                    thumbnailUrl = snapshot.coverUrl,
                ),
                localPlaylistId = localPlaylistId,
                note = buildList {
                    if (existing != null) add("already in your library, updated")
                    if (matchedUris.size < songs) add("${matchedUris.size} of $songs songs matched")
                    if (searchQueue.isNotEmpty()) add("${searchQueue.size} not searched yet, refresh later")
                    if (snapshot.skippedTracks > 0) add("${snapshot.skippedTracks} could not be read from Spotify")
                    if (combined > 0) add("duplicate songs combined")
                }.joinToString(" · ").ifEmpty { null },
            )
        } catch (error: Throwable) {
            // Once the playlist page is open its partial matches stay; a refresh finishes the rest.
            if (!handedOver) createdPlaylistId?.let { playlistRepository.removeFailedImport(it) }
            throw error
        } finally {
            spotifySyncing.update { it - playlistId }
        }
    }

    fun refreshIfStale(link: SpotifyPlaylistLink) {
        if (link.spotifyPlaylistId in spotifySyncing.value.keys) return
        val ageSec = System.currentTimeMillis() / 1_000L - link.syncedAtSec
        if (ageSec < SPOTIFY_REFRESH_AFTER_SEC || !refreshed.add(link.spotifyPlaylistId)) return
        start(link.spotifyPlaylistId)
    }

    suspend fun refresh(spotifyPlaylistId: String) {
        if (spotifySyncLock(spotifyPlaylistId).isLocked) return
        try {
            read(spotifyPlaylistId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            android.util.Log.w("PlaylistViewModel", "Spotify refresh failed for $spotifyPlaylistId", error)
        }
    }

    /**
     * Searches in parallel but hands results over in playlist order, batching every run already finished.
     * Returns the songs whose search could not run; once YouTube Music pauses searches the rest are not tried.
     */
    private suspend fun matchInOrder(
        tracks: List<SpotifyImportTrack>,
        onSearched: (Int) -> Unit,
        onMatched: suspend (List<Pair<String, RemoteTrack>>) -> Unit,
    ): SpotifySearchBacklog = coroutineScope {
        val gate = Semaphore(SpotifyTrackMatcher.PARALLEL_SEARCHES)
        val paused = AtomicReference<SongSearchUnavailableException?>(null)
        val results = tracks.map { track ->
            async {
                gate.withPermit {
                    paused.get()?.let { Result.failure(it) } ?: matcher.match(track).onFailure { error ->
                        (error as? SongSearchUnavailableException)
                            ?.takeIf { it.retryAtMillis != null }
                            ?.let { paused.compareAndSet(null, it) }
                    }
                }
            }
        }
        val ready = ArrayList<Pair<String, RemoteTrack>>()
        val unsearched = ArrayList<SpotifyImportTrack>()
        var retryAt: Long? = null
        results.forEachIndexed { index, result ->
            result.await().fold(
                onSuccess = { match -> match?.let { ready += tracks[index].uri to it } },
                onFailure = { error ->
                    unsearched += tracks[index]
                    (error as? SongSearchUnavailableException)?.retryAtMillis?.let { at ->
                        retryAt = retryAt?.let { maxOf(it, at) } ?: at
                    }
                },
            )
            val nextFinished = results.getOrNull(index + 1)?.isCompleted == true
            if (!nextFinished) onSearched(index + 1)
            if (ready.isNotEmpty() && !nextFinished) {
                onMatched(ready.toList())
                ready.clear()
            }
        }
        SpotifySearchBacklog(unsearched, retryAt)
    }
}

/** Takes back everything an import wrote before it failed. */
internal suspend fun PlaylistRepository.removeFailedImport(playlistId: Long) {
    runCatching { clearResolvedOnlineTracks(playlistId) }
    runCatching { unlinkYouTubeMusicPlaylist(playlistId) }
    runCatching { deletePlaylist(playlistId) }
}
