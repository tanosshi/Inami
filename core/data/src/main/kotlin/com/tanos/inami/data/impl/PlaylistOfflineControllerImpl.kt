package com.tanos.inami.data.impl

import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.data.canOnlyFollow
import com.tanos.inami.common.UserFacingException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.SharingStarted
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.core.DataStore
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PlaylistOfflineController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.YouTubeMusicPlaylist
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
internal class PlaylistOfflineControllerImpl @Inject constructor(
    @param:LocalBackend private val playlistRepository: PlaylistRepository,
    private val accounts: OnlineAccounts,
    private val crossSyncRepository: CrossSyncRepository,
    private val downloader: CrossSyncTrackDownloader,
    private val linkedPlaylists: LinkedPlaylistStore,
    private val dataStore: DataStore<Preferences>,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : PlaylistOfflineController {

    private val _messages = MutableSharedFlow<String>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val messages: Flow<String> = _messages.asSharedFlow()

    private val _preparing = MutableStateFlow<Set<Long>>(emptySet())
    override val preparing: StateFlow<Set<Long>> = _preparing.asStateFlow()

    override val hiddenBars: StateFlow<Set<String>?> = dataStore.data
        .map { it[HIDDEN_BARS].orEmpty() }
        .distinctUntilChanged()
        .stateIn(appScope, SharingStarted.Eagerly, null)

    override fun hideBar(key: String) {
        appScope.launch(ioDispatcher) {
            reporting("Couldn't remove the download bar.") {
                dataStore.edit { it[HIDDEN_BARS] = it[HIDDEN_BARS].orEmpty() + key }
                say("Removed. This playlist's downloads are in its menu.")
            }
        }
    }

    /** The latest "keep offline" choice of a playlist; a newer one stops the older. */
    private val choices = ConcurrentHashMap<Long, Job>()
    private val copyLock = Mutex()

    override fun setKeepOffline(playlistId: Long, enabled: Boolean) {
        choices.compute(playlistId) { _, previous ->
            appScope.launch(ioDispatcher) {
                previous?.cancelAndJoin()
                CrossSyncLog.step("keep offline playlist=$playlistId: $enabled")
                reporting("Couldn't change this playlist's downloads.") {
                    if (enabled) keepOffline(playlistId) else stopKeepingOffline(playlistId)
                }
            }
        }
    }

    override fun keepOffline(playlist: YouTubeMusicPlaylist) {
        appScope.launch(ioDispatcher) {
            reporting("Couldn't save this playlist.") {
                val blocked = downloader.downloadBlockedReason()
                if (blocked != null) {
                    say(blocked)
                    return@reporting
                }
                val playlistId = localCopyOf(playlist)
                linkOf(playlistId)?.takeIf { it.autoLinked }?.let { update(it, it.missingTrackPolicy) }
                setKeepOffline(playlistId, enabled = true)
            }
        }
    }

    override fun download(playlistId: Long, remoteTrackIds: Set<String>) {
        appScope.launch(ioDispatcher) {
            reporting("Couldn't start the download.") { downloadMissing(playlistId, remoteTrackIds) }
        }
    }

    override fun download(playlist: YouTubeMusicPlaylist, tracks: List<RemoteTrack>) {
        appScope.launch(ioDispatcher) {
            reporting("Couldn't start the download.") {
                downloadMissing(localCopyOf(playlist), tracks.mapTo(HashSet()) { it.sourceId })
            }
        }
    }

    override fun retryFailed(playlistId: Long) {
        appScope.launch(ioDispatcher) {
            reporting("Couldn't try the downloads again.") {
                val blocked = downloader.downloadBlockedReason()
                if (blocked != null) {
                    say(blocked)
                    return@reporting
                }
                val failed = playlistRepository.observePendingCrossSyncDownloads(playlistId).first()
                    .filter { it.state != PendingCrossSyncState.ACTIVE }
                val started = failed.count { downloader.retry(it) }
                if (started > 0) say("Trying ${songs(started)} again.")
            }
        }
    }

    override suspend fun keepSynced(playlist: YouTubeMusicPlaylist): Result<Long> = deciding(playlist) { playlistId ->
        val link = linkOf(playlistId) ?: throw UserFacingException("Couldn't keep this playlist in sync.")
        val library = accounts.current.library(link.service)
        playlistRepository.linkYouTubeMusicPlaylist(
            localPlaylistId = playlistId,
            remotePlaylistId = link.remotePlaylistId,
            missingTrackPolicy = link.missingTrackPolicy,
            followOnly = library?.canOnlyFollow(link.remotePlaylistId) ?: link.followOnly,
            fromYouTubeMusic = true,
        )
        playlist.thumbnailUrl?.let { playlistRepository.setPlaylistCover(playlistId, it) }
        crossSyncRepository.syncInBackground(playlistId)
    }

    override suspend fun makeLocalCopy(playlist: YouTubeMusicPlaylist): Result<Long> = deciding(playlist) { playlistId ->
        // The copy is the last thing that ever comes from the online playlist, so it should be the current one.
        accounts.ofPlaylist(playlist.id).currentPlaylistTracks(playlist.id).onSuccess { tracks ->
            linkOf(playlistId)?.let { link ->
                playlistRepository.recordYouTubeMusicRemoteItems(
                    link.remotePlaylistId, tracks, firstLoad = false, loadedAtSec = Instant.now().epochSecond,
                )
            }
        }
        playlist.thumbnailUrl?.let { playlistRepository.setPlaylistCover(playlistId, it) }
        // Nothing looks for its songs on the phone later: only linked playlists are matched again.
        linkedPlaylists.backOwnedSongs(playlistId, linkedPlaylists.libraryMatcher())
        playlistRepository.unlinkYouTubeMusicPlaylist(playlistId)
    }

    /** Runs to its end even when the user leaves the screen that asked. */
    private suspend fun deciding(playlist: YouTubeMusicPlaylist, decide: suspend (Long) -> Unit): Result<Long> =
        appScope.async(ioDispatcher) {
            try {
                Result.success(localCopyOf(playlist).also { decide(it) })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                CrossSyncLog.problem("deciding on online=${playlist.id} failed", error)
                Result.failure(error)
            }
        }.await()

    private suspend fun keepOffline(playlistId: Long) {
        val link = linkOf(playlistId)
        val blocked = downloader.downloadBlockedReason()
        if (blocked != null) {
            say(blocked)
            return
        }
        if (link != null) {
            update(link, CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD)
            // A sync also brings songs that were added online since; without a connection the known ones still download.
            preparing(playlistId) { crossSyncRepository.syncYouTubeMusicPlaylist(playlistId) }
                .onSuccess { report ->
                    say(
                        startedMessage(
                            queued = report.downloadsQueued,
                            onPhone = report.tracksMatched,
                            waiting = report.tracksNotFound - report.downloadsQueued,
                            blocked = report.downloadsPausedReason,
                        ),
                    )
                    return
                }
        }
        downloadMissing(playlistId, only = null)
    }

    private suspend fun stopKeepingOffline(playlistId: Long) {
        linkOf(playlistId)?.takeIf { it.keepsOffline }?.let { update(it, CrossSyncMissingTrackPolicy.SHOW_ONLINE) }
        val pending = playlistRepository.observePendingCrossSyncDownloads(playlistId).first()
        downloader.removeAll(pending)
        val stopped = pending.count { it.state == PendingCrossSyncState.ACTIVE }
        say(
            if (stopped > 0) "Stopped ${songs(stopped)}. Downloaded songs stay on this phone."
            else "New songs no longer download. Downloaded songs stay on this phone.",
        )
    }

    private suspend fun downloadMissing(playlistId: Long, only: Set<String>?) {
        val blocked = downloader.downloadBlockedReason()
        if (blocked != null) {
            say(blocked)
            return
        }
        val message = preparing(playlistId) {
            val found = linkedPlaylists.backOwnedSongs(playlistId, linkedPlaylists.libraryMatcher(), only)
            val missing = linkedPlaylists.missingFiles(playlistId).filter { only == null || it.track.sourceId in only }
            val queued = downloader.enqueue(playlistId, missing)
            startedMessage(queued = queued, onPhone = found, waiting = missing.size - queued, blocked = null)
        }
        say(message)
    }

    private fun startedMessage(queued: Int, onPhone: Int, waiting: Int, blocked: String?): String = when {
        blocked != null -> blocked
        queued > 0 && onPhone > 0 ->
            "Downloading ${songs(queued)}. ${songs(onPhone)} ${if (onPhone == 1) "was" else "were"} already on this phone."
        queued > 0 -> "Downloading ${songs(queued)}."
        waiting > 0 || onPhone == 0 -> "Everything here is already downloaded or on its way."
        onPhone == 1 -> "That song was already on this phone."
        else -> "All ${songs(onPhone)} were already on this phone."
    }

    /** The library's stand-in for an online playlist. A new one stays hidden behind the online entry until it is saved. */
    private suspend fun localCopyOf(playlist: YouTubeMusicPlaylist): Long = copyLock.withLock {
        val remoteId = playlist.id.removePrefix("VL")
        val existing = playlistRepository.crossSyncLinks().firstOrNull { it.remotePlaylistId.removePrefix("VL") == remoteId }
        if (existing?.lastSyncedAtSec != null) return existing.localPlaylistId
        // Loaded first, so a playlist that can't be read leaves no empty copy behind.
        val tracks = accounts.ofPlaylist(playlist.id).playlistTracks(playlist.id, preferCache = true).getOrThrow()
        val playlistId = existing?.localPlaylistId ?: playlistRepository.createPlaylist(playlist.title).also { id ->
            playlistRepository.linkYouTubeMusicPlaylist(
                localPlaylistId = id,
                remotePlaylistId = playlist.id,
                missingTrackPolicy = CrossSyncMissingTrackPolicy.SHOW_ONLINE,
                autoLinked = true,
            )
        }
        val nowSec = Instant.now().epochSecond
        playlistRepository.recordYouTubeMusicRemoteItems(playlist.id, tracks, firstLoad = true, loadedAtSec = nowSec)
        playlistRepository.markYouTubeMusicPlaylistSynced(playlistId, nowSec)
        playlistId
    }

    private suspend fun linkOf(playlistId: Long): CrossSyncPlaylistLink? =
        playlistRepository.crossSyncLinks().firstOrNull { it.localPlaylistId == playlistId }

    private suspend fun update(link: CrossSyncPlaylistLink, policy: CrossSyncMissingTrackPolicy) =
        playlistRepository.linkYouTubeMusicPlaylist(
            localPlaylistId = link.localPlaylistId,
            remotePlaylistId = link.remotePlaylistId,
            missingTrackPolicy = policy,
            autoLinked = false,
            followOnly = link.followOnly,
        )

    private suspend fun <T> preparing(playlistId: Long, block: suspend () -> T): T {
        _preparing.update { it + playlistId }
        return try {
            block()
        } finally {
            _preparing.update { it - playlistId }
        }
    }

    private suspend fun reporting(fallback: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            CrossSyncLog.problem(fallback, error)
            say(error.toUserMessage(fallback))
        }
    }

    private fun say(message: String) {
        _messages.tryEmit(message)
    }

    private fun songs(count: Int): String = if (count == 1) "1 song" else "$count songs"

    private companion object {
        val HIDDEN_BARS = stringSetPreferencesKey("hidden_playlist_download_bars")
    }
}
