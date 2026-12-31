package com.tanos.inami.provider.soulseek.data

import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.DownloadNetworkGate
import com.tanos.inami.data.SoulseekStandingSource
import com.tanos.inami.model.SoulseekAccess
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.impl.rescanAndAwaitSettled
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekSearchItem
import dagger.Lazy
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.tanos.inami.data.LibraryUpgradeController
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.LOSSLESS_AUDIO_EXTENSIONS
import com.tanos.inami.data.LibraryUpgradeBlocker
import com.tanos.inami.data.LibraryUpgradeItem
import com.tanos.inami.data.LibraryUpgradePhase
import com.tanos.inami.data.LibraryUpgradeState
import com.tanos.inami.data.LibraryUpgradeStatus
import com.tanos.inami.data.LibraryUpgradeSummary
import com.tanos.inami.data.needsLosslessUpgrade
import com.tanos.inami.data.isUpgradable
import com.tanos.inami.data.isWorking
import com.tanos.inami.data.SongLinks


/**
 * Finds lossy local songs and swaps each for a lossless Soulseek copy: download, index, enrich with the
 * original's tags, then move the original to the recycling bin. Runs in the application scope so a batch
 * survives leaving the screen; the original is only recycled once its replacement is in the library.
 */
@Singleton
internal class LibraryUpgradeControllerImpl @Inject constructor(
    @param:LocalBackend private val music: MusicRepository,
    private val settings: SettingsRepository,
    private val library: LibraryRepository,
    private val metadata: Lazy<MetadataRepository>,
    private val recyclingBin: RecyclingBinRepository,
    private val songLinks: SongLinks,
    private val soulseek: Lazy<SoulseekRepository>,
    private val downloadFolder: DownloadFolderAccess,
    standing: SoulseekStandingSource,
    private val networkGate: DownloadNetworkGate,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : LibraryUpgradeController {
    private val _state = MutableStateFlow(LibraryUpgradeState())
    override val state: StateFlow<LibraryUpgradeState> = _state.asStateFlow()

    private var job: Job? = null

    override fun scan() {
        if (job?.isActive == true) return
        _state.update { it.copy(phase = LibraryUpgradePhase.SCANNING, scanError = null, lastRun = null) }
        job = appScope.launch {
            try {
                val songs = music.observeSongs().first().filter { it.source == SongSource.LOCAL }
                val candidates = songs.asSequence()
                    .filter(Song::needsLosslessUpgrade)
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, Song::artist).thenBy(String.CASE_INSENSITIVE_ORDER, Song::title))
                    .map { LibraryUpgradeItem(it, LibraryUpgradeStatus.Waiting) }
                    .toList()
                _state.update {
                    it.copy(
                        phase = LibraryUpgradePhase.READY,
                        items = candidates,
                        selectedIds = candidates.mapTo(HashSet()) { item -> item.song.id },
                        librarySize = songs.size,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Quality scan failed", error)
                _state.update {
                    it.copy(
                        phase = if (it.items.isEmpty()) LibraryUpgradePhase.IDLE else LibraryUpgradePhase.READY,
                        scanError = error.toUserMessage("Couldn't read your library"),
                    )
                }
            }
        }
    }

    override val blocker: Flow<LibraryUpgradeBlocker?> = combine(
        settings.observeSettings().map { it.soulseekEnabled to it.downloadTreeUri }.distinctUntilChanged(),
        standing.standing.map { it.access }.distinctUntilChanged(),
        networkGate.mustWait,
        downloadFolder.problem,
    ) { (enabled, _), access, mustWait, _ ->
        when {
            !enabled -> LibraryUpgradeBlocker.SOULSEEK_DISABLED
            access == SoulseekAccess.SIGNED_OUT -> LibraryUpgradeBlocker.SOULSEEK_SIGNED_OUT
            access == SoulseekAccess.SHARING_OFF -> LibraryUpgradeBlocker.SHARING_OFF
            downloadFolder.check() != null -> LibraryUpgradeBlocker.NO_DOWNLOAD_FOLDER
            mustWait -> LibraryUpgradeBlocker.WAITS_FOR_WIFI
            else -> null
        }
    }.distinctUntilChanged()

    override fun toggle(songId: Long) = updateIdle { state ->
        val upgradable = state.items.any { it.song.id == songId && it.status.isUpgradable }
        if (!upgradable) return@updateIdle state
        val selected = if (songId in state.selectedIds) state.selectedIds - songId else state.selectedIds + songId
        state.copy(selectedIds = selected)
    }

    override fun selectAll() = updateIdle { state ->
        state.copy(selectedIds = state.items.filter { it.status.isUpgradable }.mapTo(HashSet()) { it.song.id })
    }

    override fun clearSelection() = updateIdle { it.copy(selectedIds = emptySet()) }

    override fun dismiss(songId: Long) = updateIdle { state ->
        state.copy(
            items = state.items.filterNot { it.song.id == songId },
            selectedIds = state.selectedIds - songId,
        )
    }

    override fun dismissLastRun() = _state.update { it.copy(lastRun = null) }

    override fun retryIssues() {
        val issues = _state.value.items
            .filter { it.status is LibraryUpgradeStatus.NotFound || it.status is LibraryUpgradeStatus.Failed }
            .mapTo(HashSet()) { it.song.id }
        if (issues.isEmpty()) return
        updateIdle { it.copy(selectedIds = it.selectedIds + issues) }
        start(onlyIds = issues)
    }

    override fun start(onlyIds: Set<Long>?) {
        if (job?.isActive == true) return
        val snapshot = _state.value
        val queue = snapshot.items
            .filter { it.status.isUpgradable && it.song.id in snapshot.selectedIds }
            .filter { onlyIds == null || it.song.id in onlyIds }
            .map { it.song.id }
        if (queue.isEmpty()) return
        _state.update {
            it.copy(
                phase = LibraryUpgradePhase.UPGRADING,
                runTotal = queue.size,
                runDone = 0,
                lastRun = null,
                blocker = null,
            )
        }
        job = appScope.launch {
            var cancelled = false
            try {
                val appSettings = settings.observeSettings().first()
                val blocker = blocker.first()
                if (blocker != null) {
                    _state.update { it.copy(blocker = blocker) }
                    return@launch
                }
                val tree = requireNotNull(appSettings.downloadTreeUri)
                queue.forEachIndexed { index, songId ->
                    if (networkGate.mustWaitNow()) {
                        _state.update { it.copy(blocker = LibraryUpgradeBlocker.WAITS_FOR_WIFI) }
                        return@launch
                    }
                    _state.update { it.copy(currentId = songId, runDone = index) }
                    upgrade(songId, tree, appSettings)
                }
            } catch (cancel: CancellationException) {
                cancelled = true
                throw cancel
            } finally {
                finishRun(queue.toSet(), cancelled)
            }
        }
    }

    override fun cancel() {
        val running = job ?: return
        if (!running.isActive) return
        _state.update { it.copy(phase = LibraryUpgradePhase.CANCELLING) }
        running.cancel()
    }

    private fun finishRun(queue: Set<Long>, cancelled: Boolean) {
        _state.update { state ->
            val items = state.items.map { item ->
                if (item.status.isWorking) item.copy(status = LibraryUpgradeStatus.Waiting) else item
            }
            val run = items.filter { it.song.id in queue }
            state.copy(
                phase = LibraryUpgradePhase.READY,
                items = items,
                currentId = null,
                runDone = state.runTotal,
                lastRun = if (state.blocker != null) {
                    null
                } else {
                    LibraryUpgradeSummary(
                        upgraded = run.count { it.status is LibraryUpgradeStatus.Upgraded },
                        notFound = run.count { it.status is LibraryUpgradeStatus.NotFound },
                        failed = run.count { it.status is LibraryUpgradeStatus.Failed },
                        cancelled = cancelled,
                    )
                },
            )
        }
    }

    private suspend fun upgrade(songId: Long, tree: String, appSettings: AppSettings) {
        try {
            val original = music.getSong(songId)
            if (original == null) {
                setStatus(songId, LibraryUpgradeStatus.Failed("No longer in your library"))
                return
            }
            setStatus(songId, LibraryUpgradeStatus.Searching)
            val ranked = soulseek.get().rankMatches(original.artist, original.title, preferLossless = true)
            val peers = losslessUpgradeCandidates(original, ranked)
            if (peers.isEmpty()) {
                setStatus(songId, LibraryUpgradeStatus.NotFound)
                return
            }
            val knownIds = music.observeSongs().first().mapTo(HashSet(), Song::id)
            var lastError: String? = null
            var localFile: String? = null
            for ((attempt, peer) in peers.withIndex()) {
                setStatus(songId, LibraryUpgradeStatus.Downloading(peer.username, attempt + 1, peers.size))
                val result = try {
                    withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) { soulseek.get().download(peer, tree) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Download from ${peer.username} failed", error)
                    lastError = error.toUserMessage("Download failed")
                    continue
                }
                when {
                    result == null -> lastError = "Download timed out"
                    !result.ok -> lastError = result.message ?: "Download failed"
                    else -> {
                        localFile = result.localFile.orEmpty()
                        break
                    }
                }
            }
            if (localFile == null) {
                setStatus(songId, LibraryUpgradeStatus.Failed(lastError ?: "Every peer failed"))
                return
            }

            setStatus(songId, LibraryUpgradeStatus.Indexing)
            val replacement = awaitReplacement(localFile, original, knownIds)
            if (replacement == null) {
                setStatus(
                    songId,
                    LibraryUpgradeStatus.Failed("Downloaded, but the library did not pick it up. Rescan and retry."),
                )
                return
            }

            enrich(replacement, original, appSettings)
            val upgraded = music.getSong(replacement.id) ?: replacement
            // Before the original goes: once it is purged, its places in playlists go with it.
            songLinks.move(fromId = original.id, toId = replacement.id)
            val recycled = runCatching { recyclingBin.recycle(listOf(original.id)) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrDefault(false)
            _state.update { state ->
                state.copy(
                    items = state.items.map { item ->
                        if (item.song.id == songId) {
                            item.copy(status = LibraryUpgradeStatus.Upgraded(upgraded, recycled))
                        } else {
                            item
                        }
                    },
                    selectedIds = state.selectedIds - songId,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Upgrade of $songId failed", error)
            setStatus(songId, LibraryUpgradeStatus.Failed(error.toUserMessage("Upgrade failed")))
        }
    }

    private suspend fun awaitReplacement(localFile: String, original: Song, knownIds: Set<Long>): Song? {
        fun pick(songs: List<Song>): Song? =
            songs.firstOrNull { localFile.isNotEmpty() && it.sourceUri == localFile }
                ?: songs.firstOrNull { song ->
                    song.id !in knownIds && !song.needsLosslessUpgrade() && sameTrack(song, original)
                }

        withTimeoutOrNull(QUICK_INDEX_TIMEOUT_MS) { music.observeSongs().mapNotNull(::pick).first() }
            ?.let { return it }
        library.rescanAndAwaitSettled()
        return withTimeoutOrNull(QUICK_INDEX_TIMEOUT_MS) { music.observeSongs().mapNotNull(::pick).first() }
    }

    private suspend fun enrich(replacement: Song, original: Song, appSettings: AppSettings) {
        val customCategories = appSettings.customMetadataProviders
            .filter { it.enabled }
            .mapTo(HashSet()) { it.category }
        if (appSettings.metadataEnricherOptions.isEmpty() && customCategories.isEmpty()) return
        setStatus(original.id, LibraryUpgradeStatus.Enriching)
        runCatching {
            metadata.get().enrich(
                songId = replacement.id,
                input = MetadataInput(
                    title = original.title,
                    artist = original.artist,
                    album = original.album,
                    durationMs = replacement.durationMs.takeIf { it > 0L } ?: original.durationMs,
                ),
                options = appSettings.metadataEnricherOptions,
                customProviderCategories = customCategories.takeIf { it.isNotEmpty() },
            )
        }.onFailure { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Enrichment of ${replacement.id} failed; keeping downloaded tags", error)
        }
    }

    private fun setStatus(songId: Long, status: LibraryUpgradeStatus) = _state.update { state ->
        state.copy(items = state.items.map { if (it.song.id == songId) it.copy(status = status) else it })
    }

    private inline fun updateIdle(crossinline transform: (LibraryUpgradeState) -> LibraryUpgradeState) {
        if (job?.isActive == true) return
        _state.update { transform(it) }
    }

    private companion object {
        const val TAG = "LibraryUpgrade"
        const val DOWNLOAD_TIMEOUT_MS = 10 * 60_000L
        const val QUICK_INDEX_TIMEOUT_MS = 8_000L
    }
}

private const val MAX_PEER_ATTEMPTS = 3
private const val MIN_DURATION_TOLERANCE_S = 5
private const val DURATION_TOLERANCE_RATIO = 0.03


internal fun losslessUpgradeCandidates(original: Song, ranked: SoulseekRanked): List<SoulseekSearchItem> {
    if (!original.needsLosslessUpgrade()) return emptyList()
    val pool = ranked.alternates.ifEmpty { listOfNotNull(ranked.best) }
    return pool.asSequence()
        .filter { it.sizeBytes > 0L }
        .filter { it.fileName.substringAfterLast('.', "").lowercase() in LOSSLESS_AUDIO_EXTENSIONS }
        .filter { durationsAgree(original.durationMs, it.durationSeconds) }
        .distinctBy { it.username }
        .take(MAX_PEER_ATTEMPTS)
        .toList()
}

private fun durationsAgree(originalMs: Long, candidateSeconds: Int?): Boolean {
    if (originalMs <= 0L || candidateSeconds == null || candidateSeconds <= 0) return true
    val originalSeconds = (originalMs / 1_000L).toInt()
    val tolerance = max(MIN_DURATION_TOLERANCE_S, (originalSeconds * DURATION_TOLERANCE_RATIO).toInt())
    return abs(originalSeconds - candidateSeconds) <= tolerance
}

private fun sameTrack(candidate: Song, original: Song): Boolean {
    val wanted = "${original.artist} ${original.title}".matchTokens()
    if (wanted.isEmpty()) return false
    val found = "${candidate.artist} ${candidate.title}".matchTokens()
    return found.count { it in wanted } * 2 >= wanted.size
}

private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{Nd}]+")

private fun String.matchTokens(): Set<String> =
    lowercase().split(NON_ALPHANUMERIC).filterTo(HashSet()) { it.length > 1 }
