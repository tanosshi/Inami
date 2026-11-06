package com.tanos.inami.data.impl

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.AutoDownloadActivity
import com.tanos.inami.data.AutoDownloadScope
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicAutoDownloadState
import com.tanos.inami.data.YouTubeMusicAutoDownloader
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.database.CrossSyncPlaylistLinkEntity
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.YouTubeMusicPlaylist
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
internal class YouTubeMusicAutoDownloaderImpl @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val crossSyncRepository: CrossSyncRepository,
    @param:LocalBackend private val playlistRepository: PlaylistRepository,
    private val playlistDao: PlaylistDao,
    private val downloadRepository: DownloadRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : YouTubeMusicAutoDownloader {

    private val started = AtomicBoolean(false)
    private val linkLock = Mutex()
    private val syncing: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    private val manualRun = AtomicReference<Job?>(null)

    // null until the first decision, so a collector never acts on a position nobody chose.
    private val desired = AutoDownloadScope.entries.associateWith { MutableStateFlow<Boolean?>(null) }

    private val _state = MutableStateFlow(YouTubeMusicAutoDownloadState())
    override val state: StateFlow<YouTubeMusicAutoDownloadState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val messages: Flow<String> = _messages.asSharedFlow()

    override fun start() {
        if (!started.compareAndSet(false, true)) return
        AutoDownloadScope.entries.forEach { scope -> appScope.launch(ioDispatcher) { follow(scope) } }
        appScope.launch(ioDispatcher) {
            val settings = settingsRepository.observeSettings().first()
            AutoDownloadScope.entries.forEach { scope ->
                if (!settings.isOn(scope)) desired.getValue(scope).compareAndSet(null, false)
            }
        }
    }

    override fun setEnabled(scope: AutoDownloadScope, enabled: Boolean) {
        start()
        desired.getValue(scope).value = enabled
        appScope.launch(ioDispatcher) {
            when (scope) {
                AutoDownloadScope.PLAYLISTS -> settingsRepository.setYouTubeMusicAutoDownloadPlaylists(enabled)
                AutoDownloadScope.LIKED -> settingsRepository.setYouTubeMusicAutoDownloadLiked(enabled)
            }
        }
    }

    override fun downloadAllNow() {
        start()
        val current = manualRun.get()
        if (current?.isActive == true) {
            _messages.tryEmit("Downloads are already being prepared.")
            return
        }
        val job = appScope.launch(ioDispatcher, start = CoroutineStart.LAZY) {
            val settings = settingsRepository.observeSettings().first()
            val chosen = AutoDownloadScope.entries.filter(settings::isOn)
            prepare(scopes = chosen.ifEmpty { AutoDownloadScope.entries }.toSet(), manual = true)
        }
        if (manualRun.compareAndSet(current, job)) job.start() else job.cancel()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun follow(scope: AutoDownloadScope) {
        // collectLatest cancels and joins the previous run before the next position is handled.
        desired.getValue(scope).filterNotNull().collectLatest { enabled ->
            if (enabled) {
                delay(SETTLE_MS)
                prepare(setOf(scope), manual = false)
            } else {
                undo(scope)
            }
        }
    }

    private suspend fun prepare(scopes: Set<AutoDownloadScope>, manual: Boolean) {
        val settings = settingsRepository.observeSettings().first()
        if (settings.downloadTreeUri.isNullOrBlank()) {
            _messages.tryEmit("Choose a download folder before starting YouTube Music downloads.")
            return
        }
        val library = youtubeMusicRepository.refreshLibrary().getOrElse { error ->
            if (error is CancellationException) throw error
            _messages.tryEmit(error.toUserMessage("Couldn't load your YouTube Music library."))
            return
        }
        val selected = library.playlists.filter { it.scope in scopes }
        if (selected.isEmpty()) {
            _messages.tryEmit(
                if (scopes == setOf(AutoDownloadScope.LIKED)) "No Liked songs playlist was found."
                else "There are no YouTube Music playlists to download.",
            )
            return
        }
        var queued = 0
        var matched = 0
        var failed = 0
        var paused = 0
        var pausedReason: String? = null
        try {
            selected.forEachIndexed { index, playlist ->
                currentCoroutineContext().ensureActive()
                setActivity(scopes, manual, AutoDownloadActivity.Preparing(index, selected.size))
                val owner = when {
                    !manual -> playlist.scope.name
                    settingsRepository.observeSettings().first().isOn(playlist.scope) -> playlist.scope.name
                    else -> MANUAL_OWNER
                }
                val playlistId = linkLock.withLock { withContext(NonCancellable) { claim(playlist, owner) } }
                // A switch and "Download everything now" can reach the same playlist; one sync per playlist.
                if (!syncing.add(playlistId)) return@forEachIndexed
                try {
                    crossSyncRepository.syncYouTubeMusicPlaylist(
                        localPlaylistId = playlistId,
                        strategy = settings.crossSyncStrategy,
                        method = settings.crossSyncMethod,
                    ).onSuccess { report ->
                        queued += report.downloadsQueued
                        matched += report.tracksMatched
                        paused += report.downloadsPaused
                        pausedReason = pausedReason ?: report.downloadsPausedReason
                    }.onFailure { error ->
                        if (error is CancellationException) throw error
                        failed++
                    }
                } finally {
                    syncing.remove(playlistId)
                }
            }
        } finally {
            setActivity(scopes, manual, AutoDownloadActivity.Idle)
        }
        _messages.tryEmit(
            buildString {
                append("Queued $queued downloads; $matched songs already on this device.")
                if (failed > 0) append(" $failed playlists couldn't be loaded.")
                if (paused > 0) append(" $paused downloads waiting: ${pausedReason.orEmpty()}")
            },
        )
    }

    private suspend fun claim(playlist: YouTubeMusicPlaylist, owner: String): Long {
        val remoteId = playlist.id.withoutBrowsePrefix()
        val existing = playlistDao.youtubeMusicLinks()
            .firstOrNull { it.remotePlaylistId.withoutBrowsePrefix() == remoteId }
        val now = Instant.now().epochSecond
        if (existing == null) {
            return playlistDao.insertAutoDownloadCopy(
                playlist = PlaylistEntity(
                    name = playlist.title,
                    createdAtSec = now,
                    customArtworkUri = playlist.thumbnailUrl,
                ),
                link = CrossSyncPlaylistLinkEntity(
                    localPlaylistId = 0,
                    provider = YOUTUBE_MUSIC,
                    remotePlaylistId = playlist.id,
                    createdAtSec = now,
                    primarySource = CrossSyncPrimary.YOUTUBE_MUSIC.name,
                    missingTrackPolicy = CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD.name,
                    autoDownloadOwner = owner,
                    autoDownloadCreatedPlaylist = true,
                ),
            )
        }
        if (existing.autoDownloadOwner != null) return existing.localPlaylistId
        // A playlist the user leads from this device keeps leading; only an opened online playlist switches over.
        playlistDao.upsertCrossSyncLink(
            existing.copy(
                primarySource = if (existing.autoLinked) CrossSyncPrimary.YOUTUBE_MUSIC.name else existing.primarySource,
                missingTrackPolicy = CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD.name,
                autoLinked = false,
                autoDownloadOwner = owner,
                autoDownloadCreatedPlaylist = false,
                restorePrimarySource = existing.primarySource,
                restoreMissingTrackPolicy = existing.missingTrackPolicy,
                restoreAutoLinked = existing.autoLinked,
            ),
        )
        return existing.localPlaylistId
    }

    private suspend fun undo(scope: AutoDownloadScope) = withContext(NonCancellable) {
        manualRun.get()?.cancelAndJoin()
        val claims = playlistDao.autoDownloadClaims(scope.name)
        if (claims.isEmpty()) return@withContext
        setActivity(scope, AutoDownloadActivity.Undoing)
        var cancelled = 0
        var removed = 0
        try {
            linkLock.withLock {
                claims.forEach { link ->
                    playlistDao.pendingCrossSyncDownloadsFor(link.localPlaylistId).forEach { pending ->
                        if (pending.terminalState == null) {
                            runCatching { downloadRepository.cancel(pending.downloadId) }
                            cancelled++
                        }
                        playlistDao.deletePendingCrossSyncDownload(pending.downloadId)
                    }
                    if (link.autoDownloadCreatedPlaylist) {
                        playlistDao.deleteYouTubeMusicRemoteItems(link.remotePlaylistId)
                        playlistRepository.deletePlaylist(link.localPlaylistId)
                        removed++
                    } else {
                        playlistDao.upsertCrossSyncLink(link.restored())
                    }
                }
            }
        } finally {
            setActivity(scope, AutoDownloadActivity.Idle)
        }
        val summary = listOfNotNull(
            cancelled.takeIf { it > 0 }?.let { "cancelled ${counted(it, "download", "downloads")}" },
            removed.takeIf { it > 0 }?.let { "removed ${counted(it, "playlist copy", "playlist copies")}" },
        ).joinToString(" and ").ifEmpty { "restored ${counted(claims.size, "playlist", "playlists")}" }
        _messages.tryEmit("Downloads off: $summary. Songs already downloaded stay in your library.")
    }

    private fun setActivity(scopes: Set<AutoDownloadScope>, manual: Boolean, activity: AutoDownloadActivity) {
        if (manual) _state.update { it.copy(manual = activity) } else scopes.forEach { setActivity(it, activity) }
    }

    private fun setActivity(scope: AutoDownloadScope, activity: AutoDownloadActivity) {
        _state.update {
            when (scope) {
                AutoDownloadScope.PLAYLISTS -> it.copy(playlists = activity)
                AutoDownloadScope.LIKED -> it.copy(liked = activity)
            }
        }
    }

    private companion object {
        /** Long enough that switching straight back off never creates anything. */
        const val SETTLE_MS = 1_200L
        const val MANUAL_OWNER = "MANUAL"
        const val YOUTUBE_MUSIC = "YOUTUBE_MUSIC"
    }
}

private val YouTubeMusicPlaylist.scope: AutoDownloadScope
    get() = if (isLikedSongs) AutoDownloadScope.LIKED else AutoDownloadScope.PLAYLISTS

private fun AppSettings.isOn(scope: AutoDownloadScope): Boolean = when (scope) {
    AutoDownloadScope.PLAYLISTS -> youtubeMusicAutoDownloadPlaylists
    AutoDownloadScope.LIKED -> youtubeMusicAutoDownloadLiked
}

private fun String.withoutBrowsePrefix(): String = removePrefix("VL")

private fun counted(count: Int, one: String, many: String): String = "$count ${if (count == 1) one else many}"

private fun CrossSyncPlaylistLinkEntity.restored() = copy(
    primarySource = restorePrimarySource ?: primarySource,
    missingTrackPolicy = restoreMissingTrackPolicy ?: CrossSyncMissingTrackPolicy.SHOW_ONLINE.name,
    autoLinked = restoreAutoLinked,
    autoDownloadOwner = null,
    autoDownloadCreatedPlaylist = false,
    restorePrimarySource = null,
    restoreMissingTrackPolicy = null,
    restoreAutoLinked = false,
)
