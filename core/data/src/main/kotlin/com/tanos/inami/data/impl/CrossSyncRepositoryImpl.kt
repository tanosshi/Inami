package com.tanos.inami.data.impl

import com.tanos.inami.model.OnlineService
import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.data.canOnlyFollow
import kotlinx.coroutines.flow.first
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncReport
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.CrossSyncStatus
import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.NoTelemetry
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.database.OutgoingKind
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.model.YouTubeMusicLibrary
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
internal class CrossSyncRepositoryImpl @Inject constructor(
    private val accounts: OnlineAccounts,
    @param:LocalBackend private val playlistRepository: PlaylistRepository,
    private val trackDownloader: CrossSyncTrackDownloader,
    private val linkedPlaylists: LinkedPlaylistStore,
    private val pusher: PlaylistChangePusher,
    private val playlistDao: PlaylistDao,
    private val songDao: SongDao,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val telemetry: TelemetryRepository = NoTelemetry,
) : CrossSyncRepository {

    private val _status = MutableStateFlow(CrossSyncStatus())
    override val status: StateFlow<CrossSyncStatus> = _status.asStateFlow()

    // Launch sync, "Sync now", per-playlist sync and auto-download can overlap; one run at a time keeps them from
    // importing and queueing the same playlist twice.
    private val runLock = Mutex()

    init {
        pusher.start()
        appScope.launch {
            var shown = emptyMap<Long, String>()
            pusher.problems.collect { problems ->
                val settled = shown.filter { (id, reason) -> problems[id] != reason }
                _status.update { status ->
                    status.copy(failures = status.failures.filterNot { (id, reason) -> settled[id] == reason } + problems)
                }
                shown = problems
            }
        }
    }

    override suspend fun syncYouTubeMusic(): Result<CrossSyncReport> = sync(null)

    override suspend fun syncYouTubeMusicPlaylist(localPlaylistId: Long): Result<CrossSyncReport> = sync(localPlaylistId)

    override fun syncInBackground(localPlaylistId: Long?) {
        val status = _status.value
        if (if (localPlaylistId == null) status.running else localPlaylistId in status.syncing) return
        appScope.launch { sync(localPlaylistId) }
    }

    override fun retryChanges(playlistId: Long) {
        appScope.launch(ioDispatcher) { playlistDao.requeueOutgoing(playlistId, includeNoMatch = true) }
    }

    override fun settleRemovedOnline(playlistId: Long, removeHere: Boolean) {
        appScope.launch(ioDispatcher) {
            val removed = playlistDao.outgoing(playlistId).filter { it.kind == OutgoingKind.REMOVED_ONLINE.name }
            if (removeHere) {
                removed.forEach { item ->
                    item.songId?.let { playlistDao.removeMember(playlistId, it) }
                }
                playlistDao.deleteOutgoing(playlistId, removed.map { it.itemKey })
            } else {
                playlistDao.upsertOutgoing(removed.map { it.copy(kind = OutgoingKind.KEPT_LOCAL.name) })
            }
        }
    }

    private suspend fun sync(localPlaylistId: Long?): Result<CrossSyncReport> {
        // Shown right away, also while another run still holds the lock.
        if (localPlaylistId != null) _status.update { it.copy(syncing = it.syncing + localPlaylistId) }
        val result = try {
            runLock.withLock { withContext(ioDispatcher) { Result.success(runSync(localPlaylistId)) } }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        } finally {
            _status.update { current ->
                val left = if (localPlaylistId == null) emptySet() else current.syncing - localPlaylistId
                current.copy(syncing = left, done = 0, total = 0)
            }
        }
        val target = localPlaylistId?.let { "playlist=$it" } ?: "all"
        result.onSuccess { CrossSyncLog.step("sync $target done: $it") }
            .onFailure { CrossSyncLog.problem("sync $target failed", it) }
        _status.update {
            it.copy(
                lastReport = result.getOrNull() ?: it.lastReport,
                lastError = result.exceptionOrNull()?.toUserMessage("Couldn't sync your playlists."),
            )
        }
        telemetry.record(
            "crossSync",
            "${if (localPlaylistId == null) "all" else "playlist"}:${if (result.isSuccess) "ok" else "error"}",
        )
        return result
    }

    private suspend fun runSync(localPlaylistId: Long?): CrossSyncReport {
        // Auto-links only exist so an opened online playlist can show its online tracks;
        // they are not user-managed cross-sync targets, so leave them out of the run.
        val links = playlistRepository.crossSyncLinks()
            .filterNot { it.autoLinked }
            .filter { localPlaylistId == null || it.localPlaylistId == localPlaylistId }
        if (links.isEmpty()) {
            if (localPlaylistId != null) throw UserFacingException("This playlist doesn't sync with an online one.")
            return CrossSyncReport(playlistsSynced = 0, tracksMatched = 0, tracksNotFound = 0, playlistsFailed = 0)
        }
        val ids = links.mapTo(HashSet()) { it.localPlaylistId }
        CrossSyncLog.step("sync starts: playlists=$ids")
        _status.update { it.copy(syncing = it.syncing + ids, done = 0, total = links.size, lastError = null) }
        // Public playlists load without an account, so a library that can't be read only stops what needs it.
        val libraries = links.mapTo(LinkedHashSet()) { it.service }.associateWith { service ->
            accounts.of(service).refreshLibrary().getOrElse { error ->
                if (error is CancellationException) throw error
                CrossSyncLog.problem("sync goes on without the ${service.label} library", error)
                null
            }
        }
        val run = SyncRun(libraries, linkedPlaylists.libraryMatcher())
        var total = CrossSyncReport(playlistsSynced = 0, tracksMatched = 0, tracksNotFound = 0, playlistsFailed = 0)
        links.forEach { link ->
            val id = link.localPlaylistId
            val outcome = try {
                syncPlaylist(link, run)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val reason = error.toUserMessage("Couldn't load this playlist from ${link.service.label}.")
                CrossSyncLog.problem("sync playlist=$id online=${link.remotePlaylistId} failed", error)
                _status.update { it.copy(failures = it.failures + (id to reason)) }
                null
            }
            total = if (outcome == null) {
                total.copy(playlistsFailed = total.playlistsFailed + 1)
            } else {
                _status.update { status ->
                    val unsent = pusher.problems.value[id]
                    status.copy(failures = if (unsent == null) status.failures - id else status.failures + (id to unsent))
                }
                total + outcome
            }
            _status.update { it.copy(syncing = it.syncing - id, done = it.done + 1) }
        }
        if (total.playlistsSynced == 0) {
            throw UserFacingException(
                _status.value.failures[links.first().localPlaylistId].takeIf { links.size == 1 }
                    ?: "None of your playlists could be loaded.",
            )
        }
        return total
    }

    private inner class SyncRun(val libraries: Map<OnlineService, YouTubeMusicLibrary?>, val matcher: OwnedSongMatcher) {
        private var blockChecked = false
        private var blockedReason: String? = null

        suspend fun downloadsBlockedReason(): String? {
            if (!blockChecked) {
                blockedReason = trackDownloader.downloadBlockedReason()
                blockChecked = true
            }
            return blockedReason
        }
    }

    private suspend fun syncPlaylist(link: CrossSyncPlaylistLink, run: SyncRun): CrossSyncReport {
        val playlistId = link.localPlaylistId
        val library = run.libraries[link.service]
        val followOnly = library?.canOnlyFollow(link.remotePlaylistId) ?: link.followOnly
        if (followOnly != link.followOnly) playlistDao.setLinkFollowOnly(playlistId, followOnly)
        val tracks = accounts.of(link.service).currentPlaylistTracks(link.remotePlaylistId).getOrThrow()
        CrossSyncLog.step(
            "playlist=$playlistId online=${link.remotePlaylistId}: ${tracks.size} songs online, followOnly=$followOnly, " +
                "keepsOffline=${link.keepsOffline}, firstLoad=${link.lastSyncedAtSec == null}",
        )
        if (link.fromYouTubeMusic) {
            library?.playlists?.firstOrNull { it.id.removePrefix("VL") == link.remotePlaylistId.removePrefix("VL") }
                ?.let { followOnlineDetails(playlistId, it, followOnly) }
        }
        val nowSec = Instant.now().epochSecond
        linkedPlaylists.recordListing(
            remotePlaylistId = link.remotePlaylistId,
            tracks = tracks,
            firstLoad = link.lastSyncedAtSec == null,
            loadedAtSec = nowSec,
        )
        linkedPlaylists.backOwnedSongs(playlistId, run.matcher)
        // Songs are matched to online rows first, so nothing the online playlist already has is sent to it again.
        val pushed = if (followOnly) {
            PlaylistChangePusher.Outcome()
        } else {
            val members = playlistDao.playlistSongIds(playlistId).chunked(LOOKUP_CHUNK).flatMap { songDao.getByIds(it) }
            val uploadable = playlistDao.onlineItems(playlistId).map { it.toRemoteTrack() }
                .filter { it.canGoTo(link.service) }.mapTo(HashSet()) { it.sourceId }
            playlistDao.queueUnlistedForUpload(playlistId, members, uploadable, nowSec)
            playlistDao.requeueOutgoing(playlistId, includeNoMatch = false)
            pusher.push(playlistId)
        }
        playlistRepository.markYouTubeMusicPlaylistSynced(playlistId, nowSec)
        val missing = linkedPlaylists.missingFiles(playlistId)
        val listed = playlistDao.onlineItems(playlistId).distinctBy { it.remoteTrackId }.size
        var queued = 0
        var paused = 0
        val wanted = if (link.keepsOffline) linkedPlaylists.withoutRemovedServers(missing) else emptyList()
        val blocked = if (wanted.isNotEmpty()) run.downloadsBlockedReason() else null
        if (wanted.isNotEmpty()) {
            if (blocked != null) paused = wanted.size else queued = trackDownloader.enqueue(playlistId, wanted)
        }
        val changes = playlistDao.outgoing(playlistId).groupingBy { it.kind }.eachCount()
        CrossSyncLog.step(
            "playlist=$playlistId synced: listed=$listed missing=${missing.size} queued=$queued paused=$paused " +
                "sent=${pushed.pushed} notSent=${pushed.failed} changes=$changes blocked=$blocked",
        )
        return CrossSyncReport(
            playlistsSynced = 1,
            tracksMatched = listed - missing.size,
            tracksNotFound = missing.size,
            playlistsFailed = 0,
            downloadsQueued = queued,
            tracksPushed = pushed.pushed,
            tracksPushFailed = pushed.failed,
            downloadsPaused = paused,
            downloadsPausedReason = blocked,
        )
    }

    private suspend fun followOnlineDetails(playlistId: Long, online: YouTubeMusicPlaylist, followOnly: Boolean) {
        val here = playlistDao.observePlaylist(playlistId).first() ?: return
        // The name of a playlist that can't be edited online is the user's own; so is a cover they picked.
        val renamedHere = followOnly || !online.isOwn || linkedPlaylists.nameJustSent(online.id) ||
            (playlistDao.youtubeMusicLink(playlistId)?.nameChangedAtMs ?: 0) > 0
        if (!renamedHere && online.title.isNotBlank() && online.title != here.name) {
            playlistDao.renamePlaylist(playlistId, online.title)
        }
        val cover = online.thumbnailUrl ?: return
        val followsCover = here.customArtworkUri?.startsWith("http") ?: true
        if (followsCover && cover != here.customArtworkUri) playlistDao.setCustomArtwork(playlistId, cover)
    }

    private operator fun CrossSyncReport.plus(other: CrossSyncReport) = CrossSyncReport(
        playlistsSynced = playlistsSynced + other.playlistsSynced,
        tracksMatched = tracksMatched + other.tracksMatched,
        tracksNotFound = tracksNotFound + other.tracksNotFound,
        playlistsFailed = playlistsFailed + other.playlistsFailed,
        downloadsQueued = downloadsQueued + other.downloadsQueued,
        tracksPushed = tracksPushed + other.tracksPushed,
        tracksPushFailed = tracksPushFailed + other.tracksPushFailed,
        downloadsPaused = downloadsPaused + other.downloadsPaused,
        downloadsPausedReason = downloadsPausedReason ?: other.downloadsPausedReason,
    )

    private companion object {
        const val LOOKUP_CHUNK = 500
    }
}
