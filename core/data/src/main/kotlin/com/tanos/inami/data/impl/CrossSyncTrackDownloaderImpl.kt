package com.tanos.inami.data.impl

import com.tanos.inami.model.spotifyUri
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.CrossSyncDownloadRequest
import com.tanos.inami.data.CrossSyncRetry
import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.SoulseekStandingSource
import com.tanos.inami.model.SoulseekAccess
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.TrackDownloadStart
import com.tanos.inami.data.internal.pickAnotherCopy
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.effectiveDownloadSource
import com.tanos.inami.model.StreamSource
import java.time.Instant
import java.util.Optional
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Downloads songs for playlist rows. Every download is a saved row first, so progress, failures and switching off all
 * work from the same list, also after a restart.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
internal class CrossSyncTrackDownloaderImpl @Inject constructor(
    private val downloadControllerSlot: Optional<SoulseekDownloadController>,
    private val soulseekStanding: Optional<SoulseekStandingSource>,
    private val settingsRepository: SettingsRepository,
    private val downloadRepository: DownloadRepository,
    private val libraryRepository: LibraryRepository,
    @param:LocalBackend private val playlistRepository: PlaylistRepository,
    private val metadataRepository: MetadataRepository,
    private val streamingRepository: dagger.Lazy<StreamingRepository>,
    private val linkedPlaylists: LinkedPlaylistStore,
    private val downloadFolder: DownloadFolderAccess,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : CrossSyncTrackDownloader {

    private class SoulseekJob(val pending: PendingPlaylistTrack, val format: DownloadFormat)

    private val soulseekJobs = Channel<SoulseekJob>(Channel.UNLIMITED)
    private val enqueueLock = Mutex()

    /** Finished downloads whose file never turned up; scanning for them again each time would not help. */
    private val unlinkable: MutableSet<String> = ConcurrentHashMap.newKeySet()

    init {
        appScope.launch {
            playlistRepository.reconcilePendingCrossSyncDownloads()
            failInterruptedSoulseekDownloads()
            launch { for (job in soulseekJobs) runSoulseekDownload(job) }
            followDownloads()
        }
    }

    override suspend fun downloadBlockedReason(): String? {
        val settings = settingsRepository.observeSettings().first()
        val controller = downloadControllerSlot.getOrNull() ?: return "Downloads aren't part of this version of Inami."
        if (settings.networking.offlineMode) return "Turn offline mode off to download songs."
        val soulseek = settings.effectiveDownloadSource == StreamLikeDownloadSource.SOULSEEK
        if (soulseek) {
            when (soulseekStanding.getOrNull()?.standing?.first()?.access) {
                null, SoulseekAccess.SIGNED_OUT -> return "Sign in to Soulseek to download songs."
                SoulseekAccess.SHARING_OFF -> return "Turn Soulseek sharing on to download songs."
                SoulseekAccess.STARTER, SoulseekAccess.OPEN -> Unit
            }
        }
        // Soulseek has a place of its own while no folder is chosen.
        return downloadFolder.check()?.takeUnless { soulseek && it == DownloadFolderProblem.NOT_CHOSEN }?.message
    }

    override suspend fun enqueue(playlistId: Long, requests: List<CrossSyncDownloadRequest>): Int =
        enqueueLock.withLock {
            val controller = downloadControllerSlot.getOrNull() ?: return 0
            val settings = settingsRepository.observeSettings().first()
            // Overlapping requests for one playlist must not download the same song twice.
            val running = playlistRepository.observePendingCrossSyncDownloads(playlistId).first()
                .filter { it.state == PendingCrossSyncState.ACTIVE }
                .mapTo(HashSet()) { it.remoteTrack.sourceId }
            val fresh = requests.distinctBy { it.track.sourceId }.filterNot { it.track.sourceId in running }
            CrossSyncLog.step(
                "downloads playlist=$playlistId: asked=${requests.size} new=${fresh.size} running=${running.size} " +
                    "source=${settings.effectiveDownloadSource}",
            )
            fresh.forEach { request ->
                currentCoroutineContext().ensureActive()
                val download = request.replacement ?: request.track
                val soulseek = settings.effectiveDownloadSource == StreamLikeDownloadSource.SOULSEEK ||
                    download.backend == StreamSource.SOULSEEK
                if (soulseek) {
                    val pending = record(playlistId, request, SOULSEEK_ID + UUID.randomUUID())
                    soulseekJobs.send(SoulseekJob(pending, settings.defaultDownloadFormat))
                } else {
                    // A started download is always recorded, even when cancelled now, so switching off can find it.
                    withContext(NonCancellable) {
                        settle(playlistId, request, controller.startQuietDownload(download, settings.defaultDownloadFormat))
                    }
                }
            }
            fresh.size
        }

    private suspend fun settle(playlistId: Long, request: CrossSyncDownloadRequest, start: TrackDownloadStart) {
        when (start) {
            is TrackDownloadStart.Queued -> try {
                record(playlistId, request, start.downloadId)
            } catch (error: Exception) {
                downloadRepository.cancel(start.downloadId)
                throw error
            }
            is TrackDownloadStart.Failed -> fail(record(playlistId, request, FAILED_ID + UUID.randomUUID()), start.reason)
            is TrackDownloadStart.Saved -> {
                val pending = record(playlistId, request, SOULSEEK_ID + UUID.randomUUID())
                linkFinished(listOf(Finished(pending, start.libraryUri)))
            }
            TrackDownloadStart.Asked, TrackDownloadStart.WaitingForWifi ->
                fail(record(playlistId, request, FAILED_ID + UUID.randomUUID()), NOT_STARTED)
        }
    }

    private suspend fun record(
        playlistId: Long,
        request: CrossSyncDownloadRequest,
        downloadId: String,
    ): PendingPlaylistTrack {
        playlistRepository.recordPendingCrossSyncDownload(playlistId, request, downloadId)
        return PendingPlaylistTrack(
            playlistId = playlistId,
            remoteTrack = request.track,
            downloadId = downloadId,
            position = request.position,
            createdAtSec = Instant.now().epochSecond,
            replacement = request.replacement,
        )
    }

    private suspend fun fail(pending: PendingPlaylistTrack, reason: String) {
        CrossSyncLog.problem(
            "download ${pending.remoteTrack.sourceId} for playlist=${pending.playlistId} failed: " +
                ProviderDiagnostics.redact(reason),
        )
        playlistRepository.markPendingCrossSyncDownloadTerminal(
            downloadId = pending.downloadId,
            state = PendingCrossSyncState.FAILED,
            errorReason = reason,
        )
    }

    override suspend fun retry(pending: PendingPlaylistTrack, retry: CrossSyncRetry): Boolean {
        val replacement = when (retry) {
            CrossSyncRetry.SameCopy -> pending.replacement
            is CrossSyncRetry.AnotherCopy -> {
                val copy = findAnotherCopy(pending) ?: run {
                    fail(pending, "No other copy of this song was found.")
                    return false
                }
                if (retry.keepDetails) {
                    copy.copy(
                        title = pending.remoteTrack.title,
                        artist = pending.remoteTrack.artist ?: copy.artist,
                        album = pending.remoteTrack.album ?: copy.album,
                        thumbnailUrl = pending.remoteTrack.thumbnailUrl ?: copy.thumbnailUrl,
                    )
                } else {
                    copy
                }
            }
        }
        return enqueue(
            playlistId = pending.playlistId,
            requests = listOf(CrossSyncDownloadRequest(pending.remoteTrack, pending.position, replacement)),
        ) == 1
    }

    private suspend fun findAnotherCopy(pending: PendingPlaylistTrack): RemoteTrack? {
        val original = pending.remoteTrack
        val played = original.takeIf { it.spotifyUri != null }?.let { streamingRepository.get().playableTrack(it).getOrNull() }
        val failedIds = setOfNotNull(original.sourceId, pending.replacement?.sourceId, played?.sourceId)
        val query = listOfNotNull(original.artist?.takeIf(String::isNotBlank), original.title).joinToString(" ")
        val results = streamingRepository.get().wantedUploads(query, ANOTHER_COPY_SEARCH_LIMIT)
            .first { it !is InamiResult.Loading }
        val candidates = (results as? InamiResult.Success)?.data.orEmpty()
        return pickAnotherCopy(original, candidates, failedIds)
    }

    override suspend fun remove(pending: PendingPlaylistTrack) {
        if (!pending.isSoulseek) runCatching { downloadRepository.cancel(pending.downloadId) }
        playlistRepository.removePendingCrossSyncDownload(pending.downloadId)
    }

    override suspend fun removeAll(pending: List<PendingPlaylistTrack>) {
        runCatching { downloadRepository.cancel(pending.filterNot { it.isSoulseek }.map { it.downloadId }) }
        pending.forEach { playlistRepository.removePendingCrossSyncDownload(it.downloadId) }
    }

    // Soulseek transfers live in this process only; one that a restart cut off can't go on by itself.
    private suspend fun failInterruptedSoulseekDownloads() {
        playlistRepository.pendingCrossSyncDownloads()
            .filter { it.isSoulseek && it.state == PendingCrossSyncState.ACTIVE }
            .forEach { fail(it, "Inami closed before the song was saved.") }
    }

    private suspend fun runSoulseekDownload(job: SoulseekJob) {
        val pending = job.pending
        val controller = downloadControllerSlot.getOrNull() ?: return
        try {
            coroutineScope {
                val transfer = launch {
                    val start = controller.startQuietDownload(pending.replacement ?: pending.remoteTrack, job.format)
                    withContext(NonCancellable) {
                        when (start) {
                            is TrackDownloadStart.Saved -> linkFinished(listOf(Finished(pending, start.libraryUri)))
                            is TrackDownloadStart.Failed -> fail(pending, start.reason)
                            is TrackDownloadStart.Queued -> settle(
                                pending.playlistId,
                                CrossSyncDownloadRequest(pending.remoteTrack, pending.position, pending.replacement),
                                start,
                            )
                            TrackDownloadStart.Asked, TrackDownloadStart.WaitingForWifi -> fail(pending, NOT_STARTED)
                        }
                    }
                }
                // Its row going away is how switching off or removing the song stops the transfer.
                val watcher = launch {
                    playlistRepository.observeAllPendingCrossSyncDownloads()
                        .first { all -> all.none { it.downloadId == pending.downloadId } }
                    transfer.cancel()
                }
                transfer.join()
                watcher.cancel()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            fail(pending, error.toUserMessage("The Soulseek download failed."))
        }
    }

    private suspend fun followDownloads() {
        val pending = playlistRepository.observeAllPendingCrossSyncDownloads()
        val states = pending.map { it.isNotEmpty() }.distinctUntilChanged().flatMapLatest { any ->
            if (!any) {
                flowOf(emptyMap())
            } else {
                downloadRepository.observeAllDownloads().map { records -> records.associate { it.id to it.state.step() } }
            }
        }.distinctUntilChanged()
        combine(pending, states) { rows, steps -> rows.takeIf { it.isNotEmpty() }?.let { steps } }
            .conflate()
            .collect { steps ->
                if (steps == null) return@collect
                try {
                    applySteps(steps)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    android.util.Log.w(TAG, "Following playlist downloads failed", error)
                }
            }
    }

    /** Progress updates arrive many times a second; only a change of step matters here. */
    private fun DownloadState.step(): DownloadState = if (this is DownloadState.Running) DownloadState.Queued else this

    private suspend fun applySteps(steps: Map<String, DownloadState>) {
        val nowSec = Instant.now().epochSecond
        val finished = ArrayList<Finished>()
        // Read again: the rows may have changed while the last batch was scanned in.
        playlistRepository.pendingCrossSyncDownloads().forEach { pending ->
            val active = pending.state == PendingCrossSyncState.ACTIVE
            when (val step = steps[pending.downloadId]) {
                null -> if (active && !pending.isSoulseek && nowSec - pending.createdAtSec > UNKNOWN_GRACE_SEC) {
                    fail(pending, "The download stopped before the song was saved.")
                }
                is DownloadState.Completed ->
                    if (pending.downloadId !in unlinkable) finished += Finished(pending, step.libraryUri)
                is DownloadState.Failed -> if (active) fail(pending, step.reason)
                is DownloadState.WaitingForPermission -> if (active) fail(pending, step.reason)
                DownloadState.Cancelled -> if (active) {
                    playlistRepository.markPendingCrossSyncDownloadTerminal(
                        downloadId = pending.downloadId,
                        state = PendingCrossSyncState.CANCELLED,
                        errorReason = "Download cancelled",
                    )
                }
                DownloadState.Queued, is DownloadState.Running ->
                    if (!active) playlistRepository.markPendingCrossSyncDownloadActive(pending.downloadId)
                DownloadState.Paused -> Unit
            }
        }
        if (finished.isNotEmpty()) linkFinished(finished)
    }

    private class Finished(val pending: PendingPlaylistTrack, val libraryUri: String?)

    /** Saved files are in the library already; one scan looks for those that aren't. */
    private suspend fun linkFinished(finished: List<Finished>) {
        var songs = linkedPlaylists.downloadedSongs()
        val unseen = finished.any {
            it.pending.state == PendingCrossSyncState.ACTIVE &&
                songs.find(it.libraryUri, it.pending.replacement ?: it.pending.remoteTrack) == null
        }
        if (unseen) {
            libraryRepository.rescanAndAwaitSettled()
            songs = linkedPlaylists.downloadedSongs()
        }
        val linked = ArrayList<Pair<Long, RemoteTrack>>()
        finished.forEach { item ->
            val pending = item.pending
            val downloaded = pending.replacement ?: pending.remoteTrack
            val songId = songs.find(item.libraryUri, downloaded)?.id
            if (songId == null) {
                unlinkable += pending.downloadId
                fail(pending, "The song was downloaded, but didn't show up in your library.")
                return@forEach
            }
            val added = playlistRepository.replacePendingCrossSyncDownload(
                playlistId = pending.playlistId,
                remoteTrackId = pending.remoteTrack.sourceId,
                localSongId = songId,
                downloadId = pending.downloadId,
            )
            CrossSyncLog.step(
                "download ${pending.remoteTrack.sourceId} for playlist=${pending.playlistId} is song=$songId, inPlaylist=$added",
            )
            if (added) {
                linked += songId to downloaded
            } else {
                // The row left the playlist while the song was downloading; the song stays in the library.
                playlistRepository.removePendingCrossSyncDownload(pending.downloadId)
            }
        }
        if (linked.isEmpty()) return
        appScope.launch {
            val settings = settingsRepository.observeSettings().first()
            linked.forEach { (songId, track) ->
                try {
                    metadataRepository.enrichDownloadedTrack(settings, songId, track)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    android.util.Log.w(TAG, "Metadata for a downloaded song failed", error)
                }
            }
        }
    }

    private val PendingPlaylistTrack.isSoulseek: Boolean
        get() = downloadId.startsWith(SOULSEEK_ID)

    private companion object {
        const val TAG = "PlaylistDownloads"
        const val SOULSEEK_ID = "soulseek:"
        const val FAILED_ID = "failed:"
        const val NOT_STARTED = "The download didn't start. Try again."
        const val UNKNOWN_GRACE_SEC = 60L
        const val ANOTHER_COPY_SEARCH_LIMIT = 15
    }
}
